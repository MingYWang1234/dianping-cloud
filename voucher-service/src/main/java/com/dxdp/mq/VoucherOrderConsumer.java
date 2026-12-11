
package com.dxdp.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.dxdp.config.VoucherOrderRabbitConfig;
import com.dxdp.dto.Result;
import com.dxdp.dto.VoucherOrderMessage;
import com.dxdp.entity.VoucherOrder;
import com.dxdp.service.IVoucherOrderService;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import com.rabbitmq.client.Channel;

import javax.annotation.Resource;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class VoucherOrderConsumer {

    @Resource
    private ObjectMapper objectMapper;

    @Resource
    private IVoucherOrderService voucherOrderService;

    @Resource
    private RedissonClient redissonClient;

    @RabbitListener(
        queues = VoucherOrderRabbitConfig.VOUCHER_ORDER_QUEUE,
        containerFactory = "voucherOrderListenerContainerFactory"
    )
    public void handleVoucherOrder(
            Message message,
            Channel channel) throws IOException {

        long deliveryTag =
                message.getMessageProperties().getDeliveryTag();

        RLock lock = null;
        boolean locked = false;

        try {
            // 1. JSON 转换为订单消息 DTO
            VoucherOrderMessage orderMessage =
                    objectMapper.readValue(
                            message.getBody(),
                            VoucherOrderMessage.class
                    );

            // 2. 获取用户分布式锁
            lock = redissonClient.getLock(
                    "lock:order:" + orderMessage.getUserId()
            );

            locked = lock.tryLock(3, TimeUnit.SECONDS);

            if (!locked) {
                // 获取锁失败，重新放回队列
                channel.basicNack(deliveryTag, false, true);
                return;
            }

            // 3. DTO 转换为数据库订单实体
            VoucherOrder order = new VoucherOrder();
            order.setId(orderMessage.getOrderId());
            order.setUserId(orderMessage.getUserId());
            order.setVoucherId(orderMessage.getVoucherId());

            // 4. 调用原有事务方法创建订单
            Result result =
                    voucherOrderService.createVoucherOrder(order);

            // 5. 业务处理完成后确认消息
            if (Boolean.TRUE.equals(result.getSuccess())) {
                log.info("秒杀订单创建成功，orderId={}",
                        order.getId());
            } else {
                log.warn("订单业务处理未成功，orderId={}，原因={}",
                        order.getId(), result.getErrorMsg());
            }

            channel.basicAck(deliveryTag, false);

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();

            log.error("获取订单锁时被中断", e);
            channel.basicNack(deliveryTag, false, true);

        } catch (Exception e) {

            log.error("RabbitMQ订单消费失败", e);

            // 暂时重新入队，后续增加延迟重试和死信队列
            channel.basicNack(deliveryTag, false, true);

        } finally {

            if (locked && lock != null
                    && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }
}
