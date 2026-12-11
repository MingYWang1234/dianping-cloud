package com.dxdp.config;

import com.alibaba.csp.sentinel.adapter.spring.webmvc.callback.BlockExceptionHandler;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.alibaba.csp.sentinel.slots.block.flow.FlowException;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowException;
import com.alibaba.csp.sentinel.slots.system.SystemBlockException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.dxdp.dto.Result;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Sentinel 限流/熔断后的统一返回：
 * 默认返回纯文本 "Blocked by Sentinel (flow limiting)"，这里改成项目统一的 Result JSON，
 * 并按异常类型区分是限流、熔断降级还是热点参数限流，方便前端和排查。
 */
@Component
public class SentinelBlockHandler implements BlockExceptionHandler {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       BlockException e) throws IOException {
        Result result;
        if (e instanceof FlowException) {
            result = Result.fail("请求过于频繁，请稍后再试");
        } else if (e instanceof ParamFlowException) {
            result = Result.fail("该参数访问过于频繁，请稍后再试");
        } else if (e instanceof DegradeException) {
            result = Result.fail("服务繁忙，已触发熔断降级");
        } else if (e instanceof AuthorityException) {
            result = Result.fail("无权访问");
        } else if (e instanceof SystemBlockException) {
            result = Result.fail("系统保护已触发，请稍后再试");
        } else {
            result = Result.fail("请求被限流");
        }
        response.setStatus(200);
        response.setContentType("application/json;charset=utf-8");
        response.getWriter().write(MAPPER.writeValueAsString(result));
    }
}
