package cn.axuu.flowkit.admin.system.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.system.entity.SysOperLog;
import cn.axuu.flowkit.admin.system.service.OperLogService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/system/operlogs")
public class OperLogController {
    private final OperLogService service;

    public OperLogController(OperLogService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@perm.has('system:operlog:list')")
    public ApiResponse<Page<SysOperLog>> page(@RequestParam(defaultValue = "1") int page,
                                              @RequestParam(defaultValue = "10") int size,
                                              @RequestParam(required = false) String module,
                                              @RequestParam(required = false) String opType,
                                              @RequestParam(required = false) String operator,
                                              @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(service.page(page, size, module, opType, operator, keyword));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('system:operlog:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.ok(null);
    }

    @DeleteMapping
    @PreAuthorize("@perm.has('system:operlog:delete')")
    public ApiResponse<Void> clear() {
        service.clear();
        return ApiResponse.ok(null);
    }
}
