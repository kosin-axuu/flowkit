package cn.axuu.flowkit.admin.system.controller;

import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.system.dto.Reqs;
import cn.axuu.flowkit.admin.system.entity.SysDept;
import cn.axuu.flowkit.admin.system.service.SysDeptService;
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

@RestController
@RequestMapping("/api/admin/system/depts")
public class DeptController {
    private final SysDeptService service;

    public DeptController(SysDeptService service) {
        this.service = service;
    }

    @GetMapping("/tree")
    @PreAuthorize("@perm.has('system:dept:list')")
    public ApiResponse<List<SysDept>> tree() {
        return ApiResponse.ok(service.tree());
    }

    @PostMapping
    @PreAuthorize("@perm.has('system:dept:create')")
    public ApiResponse<SysDept> create(@Valid @RequestBody Reqs.DeptReq req) {
        return ApiResponse.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@perm.has('system:dept:update')")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Reqs.DeptReq req) {
        service.update(id, req);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('system:dept:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.ok(null);
    }
}