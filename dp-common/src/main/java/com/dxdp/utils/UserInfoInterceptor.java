package com.dxdp.utils;

import com.dxdp.dto.UserDTO;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * 微服务版登录拦截器：不再查 Redis 校验 token，
 * 登录校验已由网关完成，这里只负责从请求头 user-info 中取出 userId 并保存到 ThreadLocal。
 */
public class UserInfoInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String userId = request.getHeader("user-info");
        if (userId == null || userId.trim().isEmpty()) {
            // 理论上不会走到这里：需要登录的路径网关已拦截，白名单路径没有 userId 也正常
            return true;
        }
        UserDTO user = new UserDTO();
        user.setId(Long.valueOf(userId));
        UserHolder.saveUser(user);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserHolder.removeUser();
    }
}
