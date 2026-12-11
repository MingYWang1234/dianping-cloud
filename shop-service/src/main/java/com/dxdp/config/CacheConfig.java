package com.dxdp.config;

import com.dxdp.entity.Shop;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Configuration
public class CacheConfig {

    /**
     * 店铺本地缓存
     */
    @Bean
    public Cache<Long, Optional<Shop>> shopLocalCache() {
        return Caffeine.newBuilder()
                // 初始容量
                .initialCapacity(100)

                // 最大缓存数量
                .maximumSize(10000)

                // 写入后30秒过期
                .expireAfterWrite(30, TimeUnit.SECONDS)

                // 开启缓存统计
                .recordStats()

                .build();
    }
}