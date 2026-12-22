package cn.axuu.flowkit.flowable.open.web;

import cn.axuu.flowkit.flowable.common.ApiResponse;
import cn.axuu.flowkit.flowable.open.dto.OpenOrgRequests;
import cn.axuu.flowkit.flowable.open.service.OpenOrgService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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

/**
 * 管理端 HMAC-SHA256 组织/人员/角色/数据权限管理接口（{@code /api/open/admin/org/**}）。
 * <p>
 * 供 {@code axuu-flowkit-admin} 经 HTTP/HMAC 代理调用（管理端不直连引擎数据库），亦可供单引擎运维脚本直调。
 */
@Tag(name = "Open - 管理端组织与数据权限（HMAC · Flowable）",
        description = "HMAC-SHA256 验签接口：供 axuu-flowkit-admin 或运维脚本管理本引擎的部门、人员、角色与数据权限。")
@RestController
@RequestMapping("/api/open/admin/org")
public class OpenAdminOrgController {
    private final OpenOrgService orgService;

    public OpenAdminOrgController(OpenOrgService orgService) {
        this.orgService = orgService;
    }

    @Operation(summary = "查询引擎身份模式配置")
    @GetMapping("/config")
    public ApiResponse<Map<String, Object>> config() {
        return ApiResponse.ok(orgService.identityConfig());
    }

    @Operation(summary = "查询部门列表")
    @GetMapping("/depts")
    public ApiResponse<List<Map<String, Object>>> listDepts(@RequestParam(required = false) String tenantId) {
        return ApiResponse.ok(orgService.listDepts(tenantId));
    }

    @Operation(summary = "新增或更新部门")
    @PostMapping("/depts")
    public ApiResponse<Map<String, Object>> saveDept(
            @RequestParam(required = false) String tenantId,
            @RequestBody OpenOrgRequests.DeptItem body) {
        return ApiResponse.ok(orgService.saveDept(tenantId, body));
    }

    @Operation(summary = "删除部门")
    @DeleteMapping("/depts/{deptCode}")
    public ApiResponse<Void> deleteDept(
            @PathVariable String deptCode,
            @RequestParam(required = false) String tenantId) {
        orgService.deleteDept(tenantId, deptCode);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "查询人员列表")
    @GetMapping("/users")
    public ApiResponse<List<Map<String, Object>>> listUsers(
            @RequestParam(required = false) String tenantId,
            @RequestParam(required = false) String deptCode,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(orgService.listUsers(tenantId, deptCode, status, keyword));
    }

    @Operation(summary = "新增或更新人员")
    @PostMapping("/users")
    public ApiResponse<Map<String, Object>> saveUser(
            @RequestParam(required = false) String tenantId,
            @RequestBody OpenOrgRequests.UserItem body) {
        return ApiResponse.ok(orgService.saveUser(tenantId, body));
    }

    @Operation(summary = "删除人员")
    @DeleteMapping("/users/{username}")
    public ApiResponse<Void> deleteUser(
            @PathVariable String username,
            @RequestParam(required = false) String tenantId) {
        orgService.deleteUser(tenantId, username);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "查询角色与数据权限列表")
    @GetMapping("/roles")
    public ApiResponse<List<Map<String, Object>>> listRoles(@RequestParam(required = false) String tenantId) {
        return ApiResponse.ok(orgService.listRoles(tenantId));
    }

    @Operation(summary = "新增或更新角色与数据权限")
    @PostMapping("/roles")
    public ApiResponse<Map<String, Object>> saveRole(
            @RequestParam(required = false) String tenantId,
            @RequestBody OpenOrgRequests.RoleItem body) {
        return ApiResponse.ok(orgService.saveRole(tenantId, body));
    }

    @Operation(summary = "删除角色")
    @DeleteMapping("/roles/{roleCode}")
    public ApiResponse<Void> deleteRole(
            @PathVariable String roleCode,
            @RequestParam(required = false) String tenantId) {
        orgService.deleteRole(tenantId, roleCode);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "管理端批量同步部门")
    @PostMapping("/sync/depts")
    public ApiResponse<Map<String, Object>> syncDepts(@RequestBody OpenOrgRequests.SyncDeptsReq req) {
        return ApiResponse.ok(orgService.syncDepts(
                req == null ? null : req.tenantId(),
                req == null ? null : req.mode(),
                req == null ? null : req.items()));
    }

    @Operation(summary = "管理端批量同步人员")
    @PostMapping("/sync/users")
    public ApiResponse<Map<String, Object>> syncUsers(@RequestBody OpenOrgRequests.SyncUsersReq req) {
        return ApiResponse.ok(orgService.syncUsers(
                req == null ? null : req.tenantId(),
                req == null ? null : req.mode(),
                req == null ? null : req.items()));
    }

    @Operation(summary = "管理端批量同步角色")
    @PostMapping("/sync/roles")
    public ApiResponse<Map<String, Object>> syncRoles(@RequestBody OpenOrgRequests.SyncRolesReq req) {
        return ApiResponse.ok(orgService.syncRoles(
                req == null ? null : req.tenantId(),
                req == null ? null : req.mode(),
                req == null ? null : req.items()));
    }
}
