package com.dxdp.config;

import com.dxdp.utils.UserInfoInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class MvcConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 登录校验已交给网关，这里只解析网关透传的 user-info 头
        registry.addInterceptor(new UserInfoInterceptor())
                .addPathPatterns("/**")
                .order(0);
    }
}
