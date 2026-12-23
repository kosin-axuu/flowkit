package cn.axuu.flowkit.oa.web;

import cn.axuu.flowkit.oa.common.ApiResponse;
import cn.axuu.flowkit.oa.service.OaDirectoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Tag(name = "OA - 健康检查")
@RestController
@RequestMapping("/api/oa")
public class OaHealthController {
    private final OaDirectoryService directory;
    private final boolean authRequired;

    public OaHealthController(OaDirectoryService directory,
                              @Value("${flowkit.oa.auth-secret:}") String authSecret) {
        this.directory = directory;
        this.authRequired = authSecret != null && !authSecret.isBlank();
    }

    @Operation(summary = "探活与认证模式", description = "唯一不要求 HMAC 的 /api/oa 路径，供管理页与引擎探活。")
    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "UP");
        m.put("service", "axuu-flowkit-oa-mock");
        m.put("time", LocalDateTime.now().toString());
        m.put("authRequired", authRequired);
        m.put("summary", directory.summary());
        return ApiResponse.ok(m);
    }
}
