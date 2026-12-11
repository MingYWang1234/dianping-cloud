---
--- 秒杀券下单脚本：校验库存与一人一单，扣减库存后发送消息到 Stream
---

-- 优惠券id、用户id、订单ID
local voucherId = ARGV[1]
local userId = ARGV[2]
local orderId = ARGV[3]

-- 库存 key：voucher:seckill:voucherId
local stockKey = "voucher:seckill:" .. voucherId
-- 订单 key：每张券一个 Set，保存已下单用户
local orderKey = "voucher:order:" .. voucherId

-- 1. 判断库存是否充足（key 不存在时 GET 返回 false）
local stock = redis.call("get", stockKey)
if (not stock or tonumber(stock) <= 0) then
    return 1
end

-- 2. 判断用户是否已下单
if (redis.call("sismember", orderKey, userId) == 1) then
    return 2
end

-- 3. 扣减库存并记录下单用户
redis.call("incrby", stockKey, -1)
redis.call("sadd", orderKey, userId)

-- 4. 返回成功，由 Java 发送 RabbitMQ 消息
return 0
