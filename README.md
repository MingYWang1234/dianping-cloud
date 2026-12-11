# 本地生活点评平台（后端）

基于 Spring Boot 的本地生活点评平台后端，按业务拆分为用户、店铺、优惠券、探店笔记四个服务，由网关统一接入，服务之间通过 Dubbo 调用。

作者：[MingYWang1234](https://github.com/MingYWang1234)

## 技术栈

- Spring Boot 2.6、Spring Cloud Gateway、Spring Cloud Alibaba Sentinel
- Dubbo 3、ZooKeeper（服务注册与调用）
- MySQL、MyBatis-Plus
- Redis（Redisson）、Caffeine、Lua 脚本
- RabbitMQ

## 功能模块

- 网关：路由转发，登录校验与 Token 刷新
- 用户：短信验证码登录、登录态校验，并通过 Dubbo 向其他服务提供用户信息查询
- 店铺：缓存查询，处理缓存穿透、缓存击穿和缓存雪崩；店铺变更后通过 RabbitMQ 通知各服务删除缓存
- 优惠券秒杀：Lua 脚本原子校验库存和一人一单，消息队列异步写入订单，并配有库存回补的 Lua 脚本
- 探店笔记：笔记与评论、点赞、关注与关注推送（Feed 流）、图片上传
- 限流：Sentinel 对店铺和优惠券接口限流

## 模块结构

| 模块 | 端口 | 说明 |
| --- | --- | --- |
| dp-gateway | 8080 | 网关 |
| user-service | 8081 | 用户 |
| blog-service | 8082 | 探店笔记 |
| shop-service | 8083 | 店铺 |
| voucher-service | 8084 | 优惠券与秒杀 |
| dp-common | 无 | 公共工具、缓存工具、分布式锁、ID 生成器 |
| dp-api | 无 | Dubbo 接口定义 |

## 快速开始

1. 启动 MySQL、Redis、RabbitMQ、ZooKeeper。
2. 导入数据表：tb_user、tb_user_info、tb_shop、tb_shop_type、tb_voucher、tb_seckill_voucher、tb_voucher_order、tb_blog、tb_blog_comments、tb_follow。
3. 按本机环境修改各服务 `src/main/resources/application.yaml` 中的连接信息。
4. 依次启动 user、shop、voucher、blog 服务，最后启动网关，通过 `http://localhost:8080` 访问。

## 架构说明

```
请求 → dp-gateway(8080)：登录校验、刷新 Token、向下游透传 userId
        ├─ user-service(8081)     短信验证码登录、用户信息（经 Dubbo 提供给其他服务）
        ├─ shop-service(8083)     商铺查询：Caffeine → Redis → MySQL
        ├─ blog-service(8082)     探店笔记、点赞、关注推送
        └─ voucher-service(8084)  优惠券与秒杀下单、订单异步落库
```

秒杀下单链路：

```
网关校验登录 → Sentinel 限流 → Lua 脚本原子校验库存与一人一单并预扣库存
→ Redis 自增生成订单号 → 发送 RabbitMQ 消息并等待确认
→ 消费者创建订单（stock > 0 条件更新 + (user_id, voucher_id) 联合唯一索引）
```

- 发送结果为 NACK 或消息无法路由时，执行 Lua 脚本回补库存；等待确认超时按结果未知处理，不回补。
- 缓存一致性：事务提交后删除缓存，并通过 RabbitMQ Fanout 通知所有实例删除各自的本地 Caffeine 缓存。

## 压测数据

测试环境：单台笔记本（锐龙 7 5800H，16 线程，16GB 内存），压测工具 JMeter 5.6.3，压测机与全部服务运行在同一台机器上，Redis 在同一局域网的虚拟机中。以下数据只说明同一环境下的相对差距，不代表生产环境容量。

| 场景 | 测试条件 | 结果 |
| --- | --- | --- |
| 商铺详情，走多级缓存 | 200 个线程循环请求 GET /shop/1，预热 20 秒后统计 60 秒 | QPS 约 2.1 万，平均 8.7ms，P99 14ms |
| 商铺详情，不走缓存 | 同上，绕过缓存直接查询 MySQL | QPS 约 1500，平均 124.85ms，P99 169ms |
| 秒杀正确性 | 1000 个用户在 1 秒内各请求一次，库存 100 张，共三轮 | 每轮恰好生成 100 单，0 超卖，0 重复下单，MySQL 与 Redis 库存同时归零 |
| 秒杀吞吐 | Python 脚本，库存给足，1000 个请求同时发起 | 约 790–815 次/秒，中位响应时间 100–111ms，P99 231–284ms |

说明：

- 走多级缓存的一轮有 0.14% 的请求失败，原因是压测机一侧端口被占满（`Address already in use: connect`），不是服务端错误，因此 2.1 万 QPS 是一个偏保守的下限。
- 秒杀正确性测试中，1000 个用户在 1 秒内集中启动，平均响应时间为 1124–1397ms；查看分段耗时，建立连接的中位耗时为 629ms。把启动时间拉长到 10 秒后，中位响应时间为 16ms，P99 为 128ms。
