
-- 秒杀失败补偿脚本

local voucherId = ARGV[1]
local userId = ARGV[2]

-- Redis 库存 Key
local stockKey = "voucher:seckill:" .. voucherId

-- 用户下单记录 Key
local orderKey = "voucher:order:" .. voucherId

-- 只有成功移除用户下单记录，才恢复库存
local removed = redis.call("srem", orderKey, userId)

if removed == 1 then
    redis.call("incrby", stockKey, 1)
    return 1
end

-- 防止重复补偿
return 0
