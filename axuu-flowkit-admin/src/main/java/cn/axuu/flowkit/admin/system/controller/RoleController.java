package cn.axuu.flowkit.admin.system.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.system.dto.Reqs;
import cn.axuu.flowkit.admin.system.entity.SysRole;
import cn.axuu.flowkit.admin.system.service.SysRoleService;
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

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/system/roles")
public class RoleController {
    private final SysRoleService service;

    public RoleController(SysRoleService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("@perm.has('system:role:list')")
    public ApiResponse<Page<SysRole>> page(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size,
                                           @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(service.page(page, size, keyword));
    }

    @GetMapping("/all")
    @PreAuthorize("@perm.has('system:role:list')")
    public ApiResponse<List<SysRole>> listAll() { return ApiResponse.ok(service.listAll()); }

    @GetMapping("/{id}/menus")
    @PreAuthorize("@perm.has('system:role:list')")
    public ApiResponse<List<Long>> menuIds(@PathVariable Long id) { return ApiResponse.ok(service.menuIdsOf(id)); }

    @PostMapping
    @PreAuthorize("@perm.has('system:role:create')")
    public ApiResponse<SysRole> create(@Valid @RequestBody Reqs.RoleReq req) { return ApiResponse.ok(service.create(req)); }

    @PutMapping("/{id}")
    @PreAuthorize("@perm.has('system:role:update')")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Reqs.RoleReq req) { service.update(id, req); return ApiResponse.ok(null); }

    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('system:role:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) { service.delete(id); return ApiResponse.ok(null); }

    @PutMapping("/{id}/menus")
    @PreAuthorize("@perm.has('system:role:update')")
    public ApiResponse<Void> assignMenus(@PathVariable Long id, @RequestBody Reqs.IdsReq req) { service.assignMenus(id, req.ids()); return ApiResponse.ok(null); }

    @GetMapping("/{id}/members")
    @PreAuthorize("@perm.has('system:role:list')")
    public ApiResponse<List<Map<String, Object>>> members(@PathVariable Long id) { return ApiResponse.ok(service.membersOf(id)); }

    @PutMapping("/{id}/members")
    @PreAuthorize("@perm.has('system:role:update')")
    public ApiResponse<Void> assignMembers(@PathVariable Long id, @RequestBody Reqs.UsernamesReq req) {
        service.assignMembers(id, req == null ? List.of() : req.usernames());
        return ApiResponse.ok(null);
    }
}