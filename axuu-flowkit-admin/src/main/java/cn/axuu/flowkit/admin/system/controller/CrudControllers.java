package cn.axuu.flowkit.admin.system.controller;

import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.system.dto.Reqs;
import cn.axuu.flowkit.admin.system.entity.SysMenu;
import cn.axuu.flowkit.admin.system.entity.SysTenant;
import cn.axuu.flowkit.admin.system.service.PlainCrudService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 菜单/租户薄 Controller。
 */
final class CrudControllers {
    private CrudControllers() {
    }
}

@RestController
@RequestMapping("/api/admin/system/menus")
class MenuController {
    private final PlainCrudService service;

    MenuController(PlainCrudService service) {
        this.service = service;
    }

    @GetMapping("/tree")
    @PreAuthorize("@perm.has('system:menu:list')")
    public ApiResponse<List<SysMenu>> tree() {
        return ApiResponse.ok(service.menuTree());
    }

    @PostMapping
    @PreAuthorize("@perm.has('system:menu:create')")
    public ApiResponse<SysMenu> create(@Valid @RequestBody Reqs.MenuReq req) {
        return ApiResponse.ok(service.menuCreate(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@perm.has('system:menu:update')")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Reqs.MenuReq req) {
        service.menuUpdate(id, req);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('system:menu:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        service.menuDelete(id);
        return ApiResponse.ok(null);
    }
}

@RestController
@RequestMapping("/api/admin/system/tenants")
class TenantController {
    private final PlainCrudService service;

    TenantController(PlainCrudService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@perm.has('system:tenant:list')")
    public ApiResponse<List<SysTenant>> list() {
        return ApiResponse.ok(service.tenantList());
    }

    @PostMapping
    @PreAuthorize("@perm.has('system:tenant:create')")
    public ApiResponse<SysTenant> create(@Valid @RequestBody Reqs.TenantReq req) {
        return ApiResponse.ok(service.tenantCreate(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@perm.has('system:tenant:update')")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Reqs.TenantReq req) {
        service.tenantUpdate(id, req);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('system:tenant:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        service.tenantDelete(id);
        return ApiResponse.ok(null);
    }
}