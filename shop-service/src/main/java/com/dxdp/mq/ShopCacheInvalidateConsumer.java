package com.dxdp.mq;

import com.dxdp.entity.Shop;
import com.github.benmanes.caffeine.cache.Cache;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Optional;

@Slf4j
@Component
public class ShopCacheInvalidateConsumer {

    @Resource
    private Cache<Long, Optional<Shop>> shopLocalCache;

    @RabbitListener(
        queues = "#{shopCacheInvalidateQueue.name}"
    )
    public void handleMessage(String message) {

        // 解析店铺 ID
        Long shopId = Long.valueOf(message);

        // 删除当前 JVM 的 Caffeine 缓存
        shopLocalCache.invalidate(shopId);

        log.info(
            "收到店铺缓存失效消息，shopId={}，已清理本地缓存",
            shopId
        );
    }
}