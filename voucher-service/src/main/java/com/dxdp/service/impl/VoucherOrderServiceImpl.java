package com.dxdp.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.dxdp.dto.Result;
import com.dxdp.dto.VoucherOrderMessage;
import com.dxdp.entity.SeckillVoucher;
import com.dxdp.entity.VoucherOrder;
import com.dxdp.mapper.VoucherOrderMapper;
import com.dxdp.mq.VoucherOrderProducer;
import com.dxdp.service.ISeckillVoucherService;
import com.dxdp.service.IVoucherOrderService;
import com.dxdp.utils.RedisIdWorker;
import com.dxdp.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.Collections;

/**
 * 秒杀订单服务：Redis Lua 预扣库存，RabbitMQ 异步创建订单，MySQL 保证最终一致性。
 */
@Slf4j
@Service
public class VoucherOrderServiceImpl
        extends ServiceImpl<VoucherOrderMapper, VoucherOrder>
        implements IVoucherOrderService {

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private RedisIdWorker redisIdWorker;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private VoucherOrderProducer voucherOrderProducer;

    /** Redis 秒杀资格校验、库存扣减脚本。 */
    private static final DefaultRedisScript<Long> SECKILL_SCRIPT;

    /** RabbitMQ 明确发送失败时，用于恢复 Redis 库存和用户购买标记的补偿脚本。 */
    private static final DefaultRedisScript<Long> SECKILL_COMPENSATE_SCRIPT;

    static {
        SECKILL_SCRIPT = new DefaultRedisScript<>();
        SECKILL_SCRIPT.setLocation(new ClassPathResource("seckill.lua"));
        SECKILL_SCRIPT.setResultType(Long.class);

        SECKILL_COMPENSATE_SCRIPT = new DefaultRedisScript<>();
        SECKILL_COMPENSATE_SCRIPT.setLocation(
                new ClassPathResource("seckill-compensate.lua"));
        SECKILL_COMPENSATE_SCRIPT.setResultType(Long.class);
    }

    /**
     * 秒杀入口：先由 Redis Lua 原子校验资格并预扣库存，再将订单消息发送到 RabbitMQ。
     */
    @Override
    public Result seckillVoucher(Long voucherId) {
        if (voucherId == null) {
            return Result.fail("优惠券 ID 不能为空");
        }

        Long userId = UserHolder.getUser().getId();
        long orderId = redisIdWorker.nextId("order");

        // 1. 执行 Lua：0=成功，1=库存不足，2=重复下单。
        Long result;
        try {
            result = stringRedisTemplate.execute(
                    SECKILL_SCRIPT,
                    Collections.<String>emptyList(),
                    voucherId.toString(),
                    userId.toString(),
                    String.valueOf(orderId)
            );
        } catch (Exception e) {
            // Redis 执行结果异常时无法确定脚本是否已经执行，不进行盲目补偿。
            log.error("执行秒杀 Lua 脚本异常，voucherId={}, userId={}, orderId={}",
                    voucherId, userId, orderId, e);
            return Result.fail("秒杀请求状态暂时无法确认，请稍后查询");
        }

        if (result == null) {
            return Result.fail("秒杀请求处理失败");
        }
        if (result == 1L) {
            return Result.fail("库存不足");
        }
        if (result == 2L) {
            return Result.fail("不能重复下单");
        }
        if (result != 0L) {
            log.error("秒杀 Lua 返回未知结果，result={}, orderId={}", result, orderId);
            return Result.fail("秒杀请求处理失败");
        }

        // 2. Lua 成功后，发送 RabbitMQ 订单消息。
        VoucherOrderMessage message = new VoucherOrderMessage(
                orderId, userId, voucherId);

        try {
            voucherOrderProducer.sendOrderMessage(message);
        } catch (VoucherOrderProducer.PublishException e) {
            log.error("RabbitMQ 订单消息发送异常，orderId={}", orderId, e);

            // 只有生产者明确确认消息未被 Broker 接收时，才允许恢复 Redis 预扣库存。
            if (!e.isSafeToCompensate()) {
                log.error("订单消息发送结果未知，不执行 Redis 补偿，orderId={}", orderId);
                return Result.fail("订单请求状态确认中，请勿重复提交，稍后查询订单");
            }

            try {
                Long compensationResult = stringRedisTemplate.execute(
                        SECKILL_COMPENSATE_SCRIPT,
                        Collections.<String>emptyList(),
                        voucherId.toString(),
                        userId.toString()
                );

                if (compensationResult != null && compensationResult == 1L) {
                    log.warn("Redis 库存补偿成功，orderId={}", orderId);
                    return Result.fail("订单消息发送失败，秒杀资格已释放，请重试");
                }

                log.error("Redis 库存补偿未生效，result={}, orderId={}",
                        compensationResult, orderId);
                return Result.fail("订单发送失败，库存补偿未成功，请联系管理员");
            } catch (Exception compensationException) {
                log.error("Redis 库存补偿执行异常，orderId={}",
                        orderId, compensationException);
                return Result.fail("订单发送失败，库存补偿状态未知，请勿重复提交");
            }
        }

        // 3. RabbitMQ 已确认接收消息，返回订单 ID。
        return Result.ok(orderId);
    }

    /**
     * RabbitMQ 消费端调用此方法创建 MySQL 订单。
     * 库存扣减和订单保存处于同一个事务中；订单表联合唯一索引作为一人一单的最终保障。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result createVoucherOrder(VoucherOrder voucherOrder) {
        if (voucherOrder == null
                || voucherOrder.getId() == null
                || voucherOrder.getUserId() == null
                || voucherOrder.getVoucherId() == null) {
            return Result.fail("订单信息不完整");
        }

        Long userId = voucherOrder.getUserId();
        Long voucherId = voucherOrder.getVoucherId();

        // 1. 幂等检查：消息重复投递时，已有订单直接返回业务失败，消费者可正常 ACK。
        int count = query()
                .eq("user_id", userId)
                .eq("voucher_id", voucherId)
                .count();
        if (count > 0) {
            log.warn("用户已购买该优惠券，忽略重复消息，userId={}, voucherId={}, orderId={}",
                    userId, voucherId, voucherOrder.getId());
            return Result.fail("用户已经购买过一次");
        }

        // 2. MySQL 原子扣减库存，避免并发消费导致超卖。
        UpdateWrapper<SeckillVoucher> updateWrapper = new UpdateWrapper<>();
        updateWrapper
                .setSql("stock = stock - 1")
                .eq("voucher_id", voucherId)
                .gt("stock", 0);

        boolean stockUpdated = seckillVoucherService.update(updateWrapper);
        if (!stockUpdated) {
            log.warn("MySQL 库存不足或优惠券不存在，voucherId={}, userId={}",
                    voucherId, userId);
            return Result.fail("扣减库存失败，库存不足或优惠券不存在");
        }

        // 3. 保存订单。保存失败必须抛异常，让事务回滚上面的库存扣减。
        boolean saved = save(voucherOrder);
        if (!saved) {
            throw new IllegalStateException(
                    "订单保存失败，orderId=" + voucherOrder.getId());
        }

        log.info("MySQL 订单创建成功，orderId={}, userId={}, voucherId={}",
                voucherOrder.getId(), userId, voucherId);
        return Result.ok(voucherOrder.getId());
    }
}
