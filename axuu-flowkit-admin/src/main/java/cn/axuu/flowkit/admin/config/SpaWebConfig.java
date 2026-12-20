package cn.axuu.flowkit.admin.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

import java.io.IOException;

/**
 * 一体化部署（M21）：axuu-flowkit-admin-ui 的 dist 拷入 resources/static 后，本应用同源直出。
 * SPA fallback：非 /api、非实体资产的未命中路径一律回 index.html（history 路由深链刷新不再 404）；
 * 带扩展名的资源缺失保持 404（防 js/css 404 被 html 顶替成更难查的白屏）。
 */
@Configuration
public class SpaWebConfig implements WebMvcConfigurer {
    private final OperLogInterceptor operLogInterceptor;

    public SpaWebConfig(OperLogInterceptor operLogInterceptor) {
        this.operLogInterceptor = operLogInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(operLogInterceptor).addPathPatterns("/api/admin/**");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .setCachePeriod(3600)
                .resourceChain(true)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(String resourcePath, Resource location) throws IOException {
                        Resource hit = super.getResource(resourcePath, location);
                        if (hit != null) return hit;
                        if (resourcePath.startsWith("api/")) return null;
                        if (resourcePath.contains(".")) return null;
                        return super.getResource("index.html", location);
                    }
                });
    }
}