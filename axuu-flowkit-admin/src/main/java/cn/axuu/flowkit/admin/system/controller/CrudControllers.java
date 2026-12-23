package cn.axuu.flowkit.admin.system.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.system.dto.Reqs;
import cn.axuu.flowkit.admin.system.entity.SysMenu;
import cn.axuu.flowkit.admin.system.entity.SysPost;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 岗位/菜单/租户三个薄 Controller，就近放一个文件（CRUD 形状一致，演示仓库不铺陈）。
 */
final class CrudControllers {
    private CrudControllers() {
    }
}

@RestController
@RequestMapping("/api/admin/system/posts")
class PostController {
    private final PlainCrudService service;

    PostController(PlainCrudService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@perm.has('system:post:list')")
    public ApiResponse<Page<SysPost>> page(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(service.postPage(page, size));
    }

    @GetMapping("/all")
    @PreAuthorize("@perm.has('system:post:list')")
    public ApiResponse<List<SysPost>> list() {
        return ApiResponse.ok(service.postList());
    }

    @PostMapping
    @PreAuthorize("@perm.has('system:post:create')")
    public ApiResponse<SysPost> create(@Valid @RequestBody Reqs.PostReq req) {
        return ApiResponse.ok(service.postCreate(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@perm.has('system:post:update')")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Reqs.PostReq req) {
        service.postUpdate(id, req);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('system:post:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        service.postDelete(id);
        return ApiResponse.ok(null);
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