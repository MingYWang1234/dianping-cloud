package com.dxdp.utils;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.dxdp.dto.UserDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Enumeration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Slf4j
public class RefreshTokenInterceptor implements HandlerInterceptor {

    private final StringRedisTemplate stringRedisTemplate;

    public RefreshTokenInterceptor(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 从请求头获取 token
        String token = request.getHeader("authorization");
// 1. 获取 Servlet 实际收到的所有请求头名称
        Enumeration<String> headerNames = request.getHeaderNames();
        StringBuilder names = new StringBuilder();
        while (headerNames != null && headerNames.hasMoreElements()) {
            names.append(headerNames.nextElement()).append(", ");
        }
// 2. 分别检查大小写形式
        String lowerToken = request.getHeader("authorization");
        String upperToken = request.getHeader("Authorization");
// 3. 检查 authorization 请求头数量
        Enumeration<String> authHeaders = request.getHeaders("authorization");
        int authCount = 0;
        while (authHeaders != null && authHeaders.hasMoreElements()) {
            authHeaders.nextElement();
            authCount++;
        }
// 4. 输出诊断信息，不打印 Token 原文
        log.info("[AuthDebug] 请求路径={}", request.getRequestURI());
        log.info("[AuthDebug] 实际收到的请求头名称={}", names);
        log.info("[AuthDebug] 小写读取成功={}", StrUtil.isNotBlank(lowerToken));
        log.info("[AuthDebug] 大写读取成功={}", StrUtil.isNotBlank(upperToken));
        log.info("[AuthDebug] authorization请求头数量={}", authCount);
        if (StrUtil.isBlank(token)) {
            // 未携带 token，放行后由 LoginInterceptor 判断是否需要拦截
            return true;
        }
        // 基于 token 查询 Redis 中的用户
        String tokenKey = RedisConstants.LOGIN_USER_KEY + token;
        Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries(tokenKey);
        log.info("[AuthDebug] Redis查询字段={}", entries.keySet());
        if (entries.isEmpty()) {
            // token 无效，放行后由 LoginInterceptor 决定（白名单路径可直接访问）
            return true;
        }
        // 转为 UserDTO 并保存到 ThreadLocal
        UserDTO userDTO = BeanUtil.fillBeanWithMap(entries, new UserDTO(), false);
        UserHolder.saveUser(userDTO);
        log.info("[AuthDebug] 用户保存成功，userId={}", userDTO.getId());
        // 刷新 token 有效期
        stringRedisTemplate.expire(tokenKey, RedisConstants.LOGIN_USER_TTL, TimeUnit.MINUTES);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        UserHolder.removeUser();
    }
}
