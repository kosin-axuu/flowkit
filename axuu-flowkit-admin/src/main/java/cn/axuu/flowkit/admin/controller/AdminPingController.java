package cn.axuu.flowkit.admin.controller;

import cn.axuu.flowkit.admin.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.Map;

/** 骨架冒烟：GET /api/admin/ping 返回应用与两个引擎的 REST 基址，供 M1 联调确认装配。 */
@RestController
@RequestMapping("/api/admin")
public class AdminPingController {

    @GetMapping("/ping")
    public ApiResponse<Map<String, Object>> ping() {
        return ApiResponse.ok(Map.of(
                "app", "axuu-flowkit-admin",
                "phase", "M1-skeleton",
                "time", OffsetDateTime.now().toString(),
                "engines", Map.of(
                        "camunda", "http://localhost:10081/engine-rest",
                        "flowable", "http://localhost:10082(process-api/dmn-api/cmmn-api/idm-api)")));
    }
}