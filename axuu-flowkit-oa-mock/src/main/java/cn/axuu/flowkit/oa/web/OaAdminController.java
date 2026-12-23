package cn.axuu.flowkit.oa.web;

import cn.axuu.flowkit.oa.common.ApiResponse;
import cn.axuu.flowkit.oa.common.OaDtos;
import cn.axuu.flowkit.oa.service.OaAdminService;
import cn.axuu.flowkit.oa.service.OaDirectoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 内置管理页使用的维护接口；与目录接口共用可选 HMAC 保护。 */
@Tag(name = "OA - 主数据维护")
@RestController
@RequestMapping("/api/oa/admin")
public class OaAdminController {
    private final OaAdminService admin;
    private final OaDirectoryService directory;

    public OaAdminController(OaAdminService admin, OaDirectoryService directory) {
        this.admin = admin; this.directory = directory;
    }

    @Operation(summary = "组织概览")
    @GetMapping("/summary")
    public ApiResponse<Map<String, Object>> summary() { return ApiResponse.ok(directory.summary()); }

    @Operation(summary = "新增或更新部门")
    @PostMapping("/depts")
    public ApiResponse<Map<String, Object>> saveDept(@Valid @RequestBody OaDtos.DeptReq req) {
        return ApiResponse.ok(admin.saveDept(req));
    }

    @Operation(summary = "删除部门")
    @DeleteMapping("/depts/{deptCode}")
    public ApiResponse<Void> deleteDept(@PathVariable String deptCode) {
        admin.deleteDept(deptCode); return ApiResponse.ok(null);
    }

    @Operation(summary = "新增或更新岗位")
    @PostMapping("/positions")
    public ApiResponse<Map<String, Object>> savePosition(@Valid @RequestBody OaDtos.PositionReq req) {
        return ApiResponse.ok(admin.savePosition(req));
    }

    @Operation(summary = "删除岗位")
    @DeleteMapping("/positions/{positionCode}")
    public ApiResponse<Void> deletePosition(@PathVariable String positionCode) {
        admin.deletePosition(positionCode); return ApiResponse.ok(null);
    }

    @Operation(summary = "新增或更新角色")
    @PostMapping("/roles")
    public ApiResponse<Map<String, Object>> saveRole(@Valid @RequestBody OaDtos.RoleReq req) {
        return ApiResponse.ok(admin.saveRole(req));
    }

    @Operation(summary = "删除角色")
    @DeleteMapping("/roles/{roleCode}")
    public ApiResponse<Void> deleteRole(@PathVariable String roleCode) {
        admin.deleteRole(roleCode); return ApiResponse.ok(null);
    }

    @Operation(summary = "管理端人员列表", description = "包含停用人员；可按 deptCode / roleCode / status / keyword 过滤。")
    @GetMapping("/employees")
    public ApiResponse<List<Map<String, Object>>> employees(@RequestParam(required = false) String deptCode,
                                                             @RequestParam(required = false) String roleCode,
                                                             @RequestParam(required = false) Integer status,
                                                             @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(directory.listUsers(deptCode, roleCode, status, keyword));
    }

    @Operation(summary = "新增或更新人员并覆盖角色")
    @PostMapping("/employees")
    public ApiResponse<Map<String, Object>> saveEmployee(@Valid @RequestBody OaDtos.EmployeeReq req) {
        return ApiResponse.ok(admin.saveEmployee(req));
    }

    @Operation(summary = "删除人员")
    @DeleteMapping("/employees/{username}")
    public ApiResponse<Void> deleteEmployee(@PathVariable String username) {
        admin.deleteEmployee(username); return ApiResponse.ok(null);
    }
}
