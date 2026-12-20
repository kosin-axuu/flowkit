package cn.axuu.flowkit.admin.model.controller;

import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.model.service.BiService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 流程 BI（M17）：只读聚合，权限 bpm:bi:view。 */
@RestController
@RequestMapping("/api/admin/bpm/bi")
public class BiController {
    private final BiService bi;

    public BiController(BiService bi) { this.bi = bi; }

    @GetMapping("/overview")
    @PreAuthorize("@perm.has('bpm:bi:view')")
    public ApiResponse<Map<String, Object>> overview(@RequestParam(defaultValue = "7") int days) { return ApiResponse.ok(bi.overview(days)); }

    @GetMapping("/trend")
    @PreAuthorize("@perm.has('bpm:bi:view')")
    public ApiResponse<List<Map<String, Object>>> trend(@RequestParam(defaultValue = "14") int days) { return ApiResponse.ok(bi.trend(days)); }

    @GetMapping("/node-stats")
    @PreAuthorize("@perm.has('bpm:bi:view')")
    public ApiResponse<List<Map<String, Object>>> nodeStats(@RequestParam(defaultValue = "30") int days, @RequestParam(defaultValue = "10") int top) {
        return ApiResponse.ok(bi.nodeStats(days, top));
    }

    @GetMapping("/pending")
    @PreAuthorize("@perm.has('bpm:bi:view')")
    public ApiResponse<List<Map<String, Object>>> pending(@RequestParam(defaultValue = "10") int top) { return ApiResponse.ok(bi.pendingTop(top)); }

    @GetMapping("/returns")
    @PreAuthorize("@perm.has('bpm:bi:view')")
    public ApiResponse<Map<String, Object>> returns(@RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "10") int size) { return ApiResponse.ok(bi.returnsPage(page, size)); }
}