package cn.axuu.flowkit.camunda.open.config;

import cn.axuu.flowkit.camunda.open.security.OpenApiInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 注册 /api/open/** 拦截器并启用定时轮询（接入发码 & 业务流办结回调）。
 */
@Configuration
@EnableScheduling
public class OpenWebConfig implements WebMvcConfigurer {
    private final OpenApiInterceptor interceptor;

    public OpenWebConfig(OpenApiInterceptor interceptor) {
        this.interceptor = interceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor).addPathPatterns("/api/open/**");
    }
}
