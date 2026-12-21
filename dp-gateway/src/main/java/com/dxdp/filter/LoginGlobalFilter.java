package com.dxdp.filter;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/**
 * 网关统一登录校验：
 * 1. 白名单路径直接放行
 * 2. 其他路径必须携带 authorization 头，且 Redis 中 token 有效
 * 3. 校验通过后把 userId 写入 user-info 头，传给下游服务
 */
@Component
public class LoginGlobalFilter implements GlobalFilter, Ordered {

    /** 不需要登录的路径，和原来各服务 MvcConfig 里的 excludePathPatterns 一致 */
    private static final List<String> WHITE_LIST = Arrays.asList(
            "/user/login", "/user/code",
            "/blog/hot",
            "/shop/**", "/shop-type/**",
            "/upload/**",
            "/voucher/**"
    );

    /** 与 RedisConstants.LOGIN_USER_KEY 保持一致 */
    private static final String LOGIN_USER_KEY = "login:token:";
    private static final long LOGIN_USER_TTL_MINUTES = 30;

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    @Autowired
    private ReactiveStringRedisTemplate redisTemplate;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().toString();
        if (WHITE_LIST.stream().anyMatch(p -> MATCHER.match(p, path))) {
            return chain.filter(exchange);
        }

        List<String> authHeaders = exchange.getRequest().getHeaders().get("authorization");
        String token = (authHeaders == null || authHeaders.isEmpty()) ? null : authHeaders.get(0);
        if (token == null || token.trim().isEmpty()) {
            return writeUnauthorized(exchange);
        }

        String key = LOGIN_USER_KEY + token;
        return redisTemplate.<String, String>opsForHash().get(key, "id")
                .defaultIfEmpty("")
                .flatMap(userId -> {
                    if (userId.isEmpty()) {
                        return writeUnauthorized(exchange);
                    }
                    // 续期
                    redisTemplate.expire(key, Duration.ofMinutes(LOGIN_USER_TTL_MINUTES)).subscribe();
                    // 把 userId 透传给下游
                    ServerHttpRequest request = exchange.getRequest().mutate()
                            .header("user-info", userId)
                            .build();
                    return chain.filter(exchange.mutate().request(request).build());
                });
    }

    private Mono<Void> writeUnauthorized(ServerWebExchange exchange) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"success\":false,\"errorMsg\":\"未登录\"}";
        DataBuffer buffer = response.bufferFactory()
                .wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return -1;
    }
}
