package cn.axuu.flowkit.flowable.open.config;

import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * 为 Swagger / OpenAPI 文档自动补充 {@code /api/open/**} 的公共鉴权请求头。
 * <p>
 * 仅在类路径存在 {@code springdoc-openapi} 时生效，不增加 {@code flowable-open} 的运行时强依赖。
 */
@Configuration
@ConditionalOnClass(name = "org.springdoc.core.customizers.OpenApiCustomizer")
public class OpenSwaggerConfig {

    @Bean
    public OpenApiCustomizer openApiAuthHeadersCustomizer() {
        return openApi -> {
            if (openApi.getPaths() == null) return;
            openApi.getPaths().forEach((path, item) -> {
                if (path == null || !path.startsWith("/api/open/")) return;
                if (path.startsWith("/api/open/access-applications")) return;
                if (path.startsWith("/api/open/admin")) {
                    item.readOperations().forEach(op -> {
                        addHeader(op, "X-FK-Timestamp",
                                "请求发起时的毫秒级 Unix 时间戳（与服务端时钟偏差须在 ±5 分钟内）",
                                new StringSchema().example("1766025600000"));
                        addHeader(op, "X-FK-Signature",
                                "HMAC-SHA256 十六进制小写签名，签名原文：{timestamp}.{HTTP_METHOD}.{requestURI}，密钥取 flowkit.open.admin-secret（回退 flowkit.bridge.hook-secret）",
                                new StringSchema().example("a1b2c3d4..."));
                    });
                    return;
                }
                item.readOperations().forEach(op -> {
                    addHeader(op, "X-FK-App",
                            "应用授权码（格式：fk_{8位前缀}_{密钥}）",
                            new StringSchema().example("fk_a1b2c3d4_0123456789abcdef0123456789abcdef"));
                    addHeader(op, "X-FK-Client",
                            "调用端标识，须包含在当前授权码已批准的 clients 列表中",
                            new StringSchema()._enum(List.of("web", "app", "server")).example("server"));
                    addHeader(op, "X-FK-Operator",
                            "当前业务操作人账号（用于记录发起人/办理人/审计；flowkit.open.strict-identity=true 时须为引擎已存在用户）",
                            new StringSchema().example("zhang"));
                });
            });
        };
    }

    private static void addHeader(io.swagger.v3.oas.models.Operation op, String name, String desc, Schema<?> schema) {
        if (op.getParameters() != null && op.getParameters().stream().anyMatch(p -> name.equalsIgnoreCase(p.getName()))) {
            return;
        }
        op.addParametersItem(new HeaderParameter()
                .name(name)
                .description(desc)
                .required(true)
                .schema(schema));
    }
}
