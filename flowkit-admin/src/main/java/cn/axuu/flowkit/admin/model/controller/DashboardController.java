package cn.axuu.flowkit.admin.model.controller;

import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.model.service.DashboardService;
import cn.axuu.flowkit.admin.security.LoginPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 驾驶舱聚合端点（M9）：登录即可见（首页卡片），明细数据权限在各自列表页把关。 */
@RestController
@RequestMapping("/api/admin/bpm/dashboard")
public class DashboardController {
    private final DashboardService service;

    public DashboardController(DashboardService service) { this.service = service; }

    @GetMapping
    public ApiResponse<Map<String, Object>> summary(@AuthenticationPrincipal LoginPrincipal p) {
        return ApiResponse.ok(service.summary(p));
    }
}