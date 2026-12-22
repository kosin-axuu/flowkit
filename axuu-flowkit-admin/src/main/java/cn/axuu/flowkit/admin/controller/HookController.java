package cn.axuu.flowkit.admin.controller;

import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.model.entity.BpmHookLog;
import cn.axuu.flowkit.admin.model.service.HookService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 引擎桥接入口（M5b）：不走 JWT，走 HMAC 签名（SecurityConfig 放行 + verify 前置）。
 * 响应体复用 ApiResponse 包壳——引擎侧 FkHookClient 按 data 取值。
 */
@RestController
@RequestMapping("/api/admin/hooks")
public class HookController {
    private final HookService service;

    public HookController(HookService service) {
        this.service = service;
    }

    @PostMapping("/timeout")
    public ApiResponse<Map<String, Object>> timeout(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                                    @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                                    @RequestBody String raw) {
        service.verify(ts, sig, raw);
        return ApiResponse.ok(service.timeout(raw));
    }

    @PostMapping("/resolve-assignee")
    public ApiResponse<Map<String, Object>> resolveAssignee(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                                            @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                                            @RequestBody String raw) {
        service.verify(ts, sig, raw);
        return ApiResponse.ok(service.resolveAssignee(raw));
    }

    /**
     * 回调留痕查询（运维页/BI 数据源）。
     */
    @GetMapping("/logs")
    @PreAuthorize("@perm.has('bpm:instance:list')")
    public ApiResponse<List<BpmHookLog>> logs(@RequestParam(required = false) String engine,
                                              @RequestParam(required = false) String processInstanceId,
                                              @RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.ok(service.recent(engine, processInstanceId, limit));
    }
}