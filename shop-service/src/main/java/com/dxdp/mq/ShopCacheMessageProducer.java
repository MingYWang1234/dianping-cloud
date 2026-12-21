package com.dxdp.mq;

import com.dxdp.config.ShopCacheRabbitConfig;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Component
public class ShopCacheMessageProducer {

    @Resource
    private RabbitTemplate rabbitTemplate;

    public void sendInvalidateMessage(Long shopId) {

        rabbitTemplate.convertAndSend(
                ShopCacheRabbitConfig.SHOP_CACHE_EXCHANGE,
                "",
                String.valueOf(shopId)
        );
    }
}