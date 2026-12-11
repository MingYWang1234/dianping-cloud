
package com.dxdp.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;

@Configuration
public class VoucherOrderRabbitConfig {

    // 订单交换机
    public static final String VOUCHER_ORDER_EXCHANGE =
            "dp.voucher.order.exchange";

    // 订单队列
    public static final String VOUCHER_ORDER_QUEUE =
            "dp.voucher.order.queue";

    // 路由键
    public static final String VOUCHER_ORDER_ROUTING_KEY =
            "voucher.order";

    // 1. 创建 Direct Exchange
    @Bean("voucherOrderExchange")
    public DirectExchange voucherOrderExchange() {
        return new DirectExchange(
                VOUCHER_ORDER_EXCHANGE,
                true,
                false
        );
    }

    // 2. 创建持久化订单队列
    @Bean("voucherOrderQueue")
    public Queue voucherOrderQueue() {
        return new Queue(
                VOUCHER_ORDER_QUEUE,
                true
        );
    }

    // 3. 将队列绑定到交换机
    @Bean("voucherOrderBinding")
    public Binding voucherOrderBinding(
            @Qualifier("voucherOrderQueue") Queue queue,
            @Qualifier("voucherOrderExchange") DirectExchange exchange) {

        return BindingBuilder
                .bind(queue)
                .to(exchange)
                .with(VOUCHER_ORDER_ROUTING_KEY);
    }

    @Bean("voucherOrderListenerContainerFactory")
    public SimpleRabbitListenerContainerFactory voucherOrderListenerContainerFactory(
            ConnectionFactory connectionFactory) {

        SimpleRabbitListenerContainerFactory factory =
                new SimpleRabbitListenerContainerFactory();

        factory.setConnectionFactory(connectionFactory);

        // 手动 ACK
        factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);

        // 每个消费者一次只处理一条消息
        factory.setPrefetchCount(1);

        return factory;
    }
}
