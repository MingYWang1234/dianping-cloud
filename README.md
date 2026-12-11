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
