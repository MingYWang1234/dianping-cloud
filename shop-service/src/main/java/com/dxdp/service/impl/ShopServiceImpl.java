package com.dxdp.service.impl;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.dxdp.dto.Result;
import com.dxdp.entity.Shop;
import com.dxdp.mapper.ShopMapper;
import com.dxdp.mq.ShopCacheMessageProducer;
import com.dxdp.service.IShopService;
import com.dxdp.utils.RedisData;
import com.dxdp.utils.SystemConstants;
import com.github.benmanes.caffeine.cache.Cache;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.geo.*;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.dxdp.utils.RedisConstants.*;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @since 2021-12-22
 */
@Service
@Slf4j
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private Cache<Long, Optional<Shop>> shopLocalCache;
    @Resource
    private ShopCacheMessageProducer shopCacheMessageProducer;
    @Resource
    private RedissonClient redissonClient;

    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);

    @Override
    public Result queryById(Long id) {
        // 1. 查询 Caffeine 本地缓存
        Optional<Shop> cached = shopLocalCache.getIfPresent(id);
        // 2. 本地缓存命中，直接返回
        if (cached != null) {
            return Result.ok(cached.orElse(null));
        }
        // 3. 本地缓存未命中，查询 Redis 和 MySQL
        Shop shop = queryWithMutex(id);
        // 4. 将查询结果写入 Caffeine
        shopLocalCache.put(id, Optional.ofNullable(shop));
        return Result.ok(shop);
    }
    public Shop queryWithMutex(Long id) {
        String key = CACHE_SHOP_KEY + id;
        while (true) {
            // 1. 先查询 Redis
            String shopJson = stringRedisTemplate
                    .opsForValue().get(key);
            if (StrUtil.isNotBlank(shopJson)) {
                return JSONUtil.toBean(shopJson, Shop.class);
            }
            // 2. 命中空值缓存，说明店铺不存在
            if (shopJson != null) {
                return null;
            }
            // 3. 获取 Redisson 分布式锁
            RLock lock = redissonClient.getLock(
                    LOCK_SHOP_KEY + "mutex:" + id
            );
            boolean locked = false;
            try {
                // 最多等待100毫秒
                // 不指定租约时间，使用 Redisson 看门狗机制
                locked = lock.tryLock(100, TimeUnit.MILLISECONDS);
                // 获取锁失败，稍后重新查询
                if (!locked) {
                    Thread.sleep(50);
                    continue;
                }
                // 4. 双重检查 Redis
                shopJson = stringRedisTemplate
                        .opsForValue().get(key);

                if (StrUtil.isNotBlank(shopJson)) {
                    return JSONUtil.toBean(shopJson, Shop.class);
                }
                if (shopJson != null) {
                    return null;
                }
                // 5. 查询 MySQL
                Shop shop = getById(id);
                if (shop == null) {
                    // 缓存空值，防止缓存穿透
                    stringRedisTemplate.opsForValue().set(
                            key,
                            "",
                            CACHE_NULL_TTL,
                            TimeUnit.MINUTES
                    );
                    return null;
                }
                // 6. 写入 Redis
                stringRedisTemplate.opsForValue().set(
                        key,
                        JSONUtil.toJsonStr(shop),
                        CACHE_SHOP_TTL + RandomUtil.randomLong(10),
                        TimeUnit.MINUTES
                );
                return shop;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("查询店铺被中断", e);
            } finally {
                // 只有成功获取锁，并且当前线程仍然持有锁，才允许释放
                if (locked && lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            }
        }
    }
    public Shop queryWithLogicalExpire(Long id) {
        String key = CACHE_SHOP_KEY + id;
        String shopJson = stringRedisTemplate.opsForValue().get(key);
        if (StrUtil.isBlank(shopJson)) {
            // 逻辑过期方案依赖预热，未预热的数据直接返回 null
            return null;
        }
        RedisData redisData = JSONUtil.toBean(shopJson, RedisData.class);
        Shop shop = JSONUtil.toBean((JSONObject) redisData.getData(), Shop.class);
        LocalDateTime expireTime = redisData.getExpireTime();
        // 未过期直接返回
        if (expireTime.isAfter(LocalDateTime.now())) {
            return shop;
        }
        // 已过期，尝试获取互斥锁并异步重建
        String lockKey = LOCK_SHOP_KEY + id;
        if (tryLock(lockKey)) {
            CACHE_REBUILD_EXECUTOR.submit(() -> {
                try {
                    this.saveShop2Redis(id, CACHE_SHOP_TTL * 60);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    unLock(lockKey);
                }
            });
        }
        // 返回过期的商铺信息
        return shop;
    }

    private boolean tryLock(String key) {
        Boolean b = stringRedisTemplate.opsForValue()
                .setIfAbsent(key, "1", LOCK_SHOP_TTL, TimeUnit.SECONDS);
        return BooleanUtil.isTrue(b);
    }

    private void unLock(String key) {
        stringRedisTemplate.delete(key);
    }

    public void saveShop2Redis(Long id, Long expireSeconds) {
        Shop shop = getById(id);
        RedisData redisData = new RedisData();
        redisData.setData(shop);
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(expireSeconds));
        stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id, JSONUtil.toJsonStr(redisData));
    }

    @Override
    @Transactional
    public Result update(Shop shop) {
        Long id = shop.getId();
        if (id == null) {
            return Result.fail("商铺id不能为空");
        }
        // 1. 更新数据库
        updateById(shop);
        // 2. 注册事务提交后的回调
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        // 3. 删除 Redis 缓存
                        try {
                            stringRedisTemplate.delete(CACHE_SHOP_KEY + id);
                        } catch (Exception e) {
                            log.error("删除Redis缓存失败，shopId={}", id, e);
                        }
                        // 4. 清除当前实例的 Caffeine
                        shopLocalCache.invalidate(id);
                        // 5. 通过 RabbitMQ 广播缓存失效消息
                        try {
                            shopCacheMessageProducer.sendInvalidateMessage(id);
                            log.info("已发送店铺缓存失效消息，shopId={}", id);
                        } catch (Exception e) {
                            log.error("发送缓存失效消息失败，shopId={}", id, e);
                        }
                    }
                }
        );
        return Result.ok();
    }
    @Override
    public Result queryShopByType(Integer typeId, Integer current, Double x, Double y) {
        // 不需要坐标查询时直接分页
        if (x == null || y == null) {
            Page<Shop> page = query()
                    .eq("type_id", typeId)
                    .page(new Page<>(current, SystemConstants.DEFAULT_PAGE_SIZE));
            return Result.ok(page.getRecords());
        }
        // 计算分页参数
        int from = (current - 1) * SystemConstants.DEFAULT_PAGE_SIZE;
        int end = current * SystemConstants.DEFAULT_PAGE_SIZE;
        // 基于 Redis GEO 按距离查询
        String key = SHOP_GEO_KEY + typeId;
        GeoResults<RedisGeoCommands.GeoLocation<String>> results = stringRedisTemplate.opsForGeo()
                .radius(key,
                        new Circle(new Point(x, y), new Distance(5000)),
                        RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs()
                                .includeDistance().sortAscending().limit(end));
        if (results == null) {
            return Result.ok(Collections.emptyList());
        }
        List<GeoResult<RedisGeoCommands.GeoLocation<String>>> list = results.getContent();
        if (list.size() <= from) {
            return Result.ok(Collections.emptyList());
        }
        List<Long> ids = new ArrayList<>(list.size());
        Map<String, Distance> distanceMap = new HashMap<>(list.size());
        list.stream().skip(from).forEach(result -> {
            String shopIdStr = result.getContent().getName();
            ids.add(Long.valueOf(shopIdStr));
            distanceMap.put(shopIdStr, result.getDistance());
        });
        // 按 GEO 返回顺序查询店铺
        String idStr = StrUtil.join(",", ids);
        List<Shop> shopList = query()
                .in("id", ids)
                .last("ORDER BY FIELD(id," + idStr + ")")
                .list();
        for (Shop shop : shopList) {
            shop.setDistance(distanceMap.get(shop.getId().toString()).getValue());
        }
        return Result.ok(shopList);
    }
}
