
package com.dxdp.mq;

import com.dxdp.config.VoucherOrderRabbitConfig;
import com.dxdp.dto.VoucherOrderMessage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Component
public class VoucherOrderProducer {

    @Resource
    private RabbitTemplate rabbitTemplate;

    @Resource
    private ObjectMapper objectMapper;

    public void sendOrderMessage(VoucherOrderMessage orderMessage) {
        byte[] body;
        // 1. 序列化订单消息
        try {
            body = objectMapper.writeValueAsBytes(orderMessage);
        } catch (JsonProcessingException e) {
            throw new PublishException("订单消息序列化失败", e, true);
        }
        // 2. 构建持久化消息
        Message message = MessageBuilder
                .withBody(body)
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();

        // 3. 创建消息关联 ID
        CorrelationData correlationData =
                new CorrelationData(String.valueOf(orderMessage.getOrderId()));
        // 4. 发送消息
        try {
            rabbitTemplate.send(
                    VoucherOrderRabbitConfig.VOUCHER_ORDER_EXCHANGE,
                    VoucherOrderRabbitConfig.VOUCHER_ORDER_ROUTING_KEY,
                    message,
                    correlationData
            );
        } catch (AmqpException e) {
            throw new PublishException(
                    "RabbitMQ 发送异常，消息结果未知", e, false);
        }
        // 5. 等待 Broker 确认
        try {
            CorrelationData.Confirm confirm =
                    correlationData.getFuture().get(5, TimeUnit.SECONDS);

            if (!confirm.isAck()) {
                throw new PublishException(
                        "RabbitMQ 返回 NACK", true);
            }
            // 6. 检查消息是否成功路由到队列
            if (correlationData.getReturnedMessage() != null) {
                throw new PublishException(
                        "RabbitMQ 消息没有成功路由到队列", true);
            }
            log.info("RabbitMQ 订单消息确认成功，orderId={}",
                    orderMessage.getOrderId());
        } catch (TimeoutException e) {
            throw new PublishException(
                    "等待 RabbitMQ 确认超时，发送结果未知", e, false);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PublishException(
                    "等待 RabbitMQ 确认时线程中断，结果未知", e, false);

        } catch (ExecutionException e) {
            throw new PublishException(
                    "RabbitMQ 确认结果异常，结果未知", e, false);
        }
    }
    /**
     * 发布异常：标记是否可以安全执行 Redis 补偿
     */
    public static class PublishException extends RuntimeException {
        private final boolean safeToCompensate;
        public PublishException(String message, boolean safeToCompensate) {
            super(message);
            this.safeToCompensate = safeToCompensate;
        }
        public PublishException(
                String message,
                Throwable cause,
                boolean safeToCompensate) {
            super(message, cause);
            this.safeToCompensate = safeToCompensate;
        }
        public boolean isSafeToCompensate() {
            return safeToCompensate;
        }
    }
}
