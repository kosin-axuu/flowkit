package cn.axuu.flowkit.admin.system.controller;

import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.model.service.HistoryCleanupJob;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** M21 运维端点：手动触发历史清理（通配权限的超管可用）。 */
@RestController
@RequestMapping("/api/admin/system")
public class CleanupController {
    private final HistoryCleanupJob job;

    public CleanupController(HistoryCleanupJob job) { this.job = job; }

    @PostMapping("/cleanup/run")
    @PreAuthorize("@perm.has('system:cleanup')")
    public ApiResponse<Map<String, Integer>> run() { return ApiResponse.ok(job.runOnce()); }
}