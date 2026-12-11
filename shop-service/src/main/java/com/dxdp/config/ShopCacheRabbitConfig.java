package com.dxdp.config;

import org.springframework.amqp.core.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ShopCacheRabbitConfig {

    // 店铺缓存失效广播交换机
    public static final String SHOP_CACHE_EXCHANGE =
            "dp.shop.cache.invalidate.exchange";

    // 创建 Fanout 交换机
    @Bean
    public FanoutExchange shopCacheInvalidateExchange() {
        return new FanoutExchange(
                SHOP_CACHE_EXCHANGE,
                true,
                false
        );
    }

    // 每个服务实例创建自己的独立队列
    @Bean
    public Queue shopCacheInvalidateQueue() {
        return new AnonymousQueue();
    }

    // 将当前实例的队列绑定到 Fanout 交换机
    @Bean
    public Binding shopCacheInvalidateBinding(
            @Qualifier("shopCacheInvalidateQueue") Queue queue,
            @Qualifier("shopCacheInvalidateExchange") FanoutExchange exchange) {

        return BindingBuilder.bind(queue).to(exchange);
    }
}