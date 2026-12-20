package cn.axuu.flowkit.admin.system.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.system.dto.Reqs;
import cn.axuu.flowkit.admin.system.entity.SysUser;
import cn.axuu.flowkit.admin.system.service.SysUserService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/system/users")
public class UserController {
    private final SysUserService service;

    public UserController(SysUserService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@perm.has('system:user:list')")
    public ApiResponse<Page<SysUser>> page(@RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "10") int size,
                                           @RequestParam(required = false) String keyword,
                                           @RequestParam(required = false) Integer status,
                                           @RequestParam(required = false) Long deptId) {
        return ApiResponse.ok(service.page(page, size, keyword, status, deptId));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@perm.has('system:user:list')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping
    @PreAuthorize("@perm.has('system:user:create')")
    public ApiResponse<SysUser> create(@Valid @RequestBody Reqs.UserReq req) {
        return ApiResponse.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@perm.has('system:user:update')")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Reqs.UserReq req) {
        service.update(id, req);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('system:user:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.ok(null);
    }

    @PutMapping("/{id}/password")
    @PreAuthorize("@perm.has('system:user:update')")
    public ApiResponse<Void> resetPassword(@PathVariable Long id, @Valid @RequestBody Reqs.PasswordReq req) {
        service.resetPassword(id, req.newPassword());
        return ApiResponse.ok(null);
    }
}