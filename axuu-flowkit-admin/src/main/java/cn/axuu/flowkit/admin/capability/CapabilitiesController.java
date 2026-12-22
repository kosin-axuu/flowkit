package cn.axuu.flowkit.admin.capability;

import cn.axuu.flowkit.admin.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 能力注册表端点（M16）：登录即可读（前端壳动态消费，不含敏感信息）。
 */
@RestController
@RequestMapping("/api/admin/capabilities")
public class CapabilitiesController {
    private final CapabilityService svc;

    public CapabilitiesController(CapabilityService svc) {
        this.svc = svc;
    }

    @GetMapping
    public ApiResponse<Map<String, List<Capability>>> all() {
        return ApiResponse.ok(svc.all());
    }

    @GetMapping("/group")
    public ApiResponse<List<Capability>> group(@RequestParam String group) {
        return ApiResponse.ok(svc.group(group));
    }
}