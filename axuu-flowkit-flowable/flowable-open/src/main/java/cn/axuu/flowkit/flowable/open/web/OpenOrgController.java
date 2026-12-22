package cn.axuu.flowkit.flowable.open.web;

import cn.axuu.flowkit.flowable.common.ApiResponse;
import cn.axuu.flowkit.flowable.open.dto.OpenOrgRequests;
import cn.axuu.flowkit.flowable.open.security.OpenContext;
import cn.axuu.flowkit.flowable.open.service.OpenOrgService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 外部业务系统批量同步与查询组织/人员/角色/数据权限接口（持 {@code X-FK-App} 授权码直调，零依赖 admin）。
 * <p>
 * 所需权限：同步需 {@code org:sync}，查询需 {@code org:query}；数据自动隔离在授权码绑定的 {@code tenantId} 下。
 */
@Tag(name = "Open - 引擎自治组织与权限同步（Flowable）",
        description = "外部业务系统持授权码批量同步原系统的部门、人员、角色与数据权限至本引擎，或查询当前引擎组织架构与身份模式。")
@RestController
@RequestMapping("/api/open/org")
public class OpenOrgController {
    private final OpenOrgService orgService;

    public OpenOrgController(OpenOrgService orgService) {
        this.orgService = orgService;
    }

    @Operation(summary = "查询当前引擎身份模式配置", description = "所需权限：org:query。返回 flowkit.open.identity.* 配置（external / managed、校验与兜底策略）。")
    @GetMapping("/identity-config")
    public ApiResponse<Map<String, Object>> identityConfig() {
        return ApiResponse.ok(orgService.identityConfig());
    }

    @Operation(summary = "查询部门列表", description = "所需权限：org:query。按授权码绑定租户隔离返回全部部门节点。")
    @GetMapping("/depts")
    public ApiResponse<List<Map<String, Object>>> listDepts() {
        return ApiResponse.ok(orgService.listDepts(OpenContext.get().tenantId));
    }

    @Operation(summary = "查询人员列表", description = "所需权限：org:query。按授权码绑定租户隔离查询人员及其角色列表。")
    @GetMapping("/users")
    public ApiResponse<List<Map<String, Object>>> listUsers(
            @RequestParam(required = false) String deptCode,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(orgService.listUsers(OpenContext.get().tenantId, deptCode, status, keyword));
    }

    @Operation(summary = "查询角色与数据权限列表", description = "所需权限：org:query。返回角色、dataScope、自定义部门范围及成员列表。")
    @GetMapping("/roles")
    public ApiResponse<List<Map<String, Object>>> listRoles() {
        return ApiResponse.ok(orgService.listRoles(OpenContext.get().tenantId));
    }

    @Operation(summary = "批量同步部门组织", description = "所需权限：org:sync。支持 INCREMENTAL（增量幂等）与 FULL（全量：缺失部门逻辑停用），自动防环并维护 ancestors。")
    @PostMapping("/sync/depts")
    public ApiResponse<Map<String, Object>> syncDepts(@RequestBody OpenOrgRequests.SyncDeptsReq req) {
        String tenantId = OpenContext.get().tenantId;
        return ApiResponse.ok(orgService.syncDepts(tenantId, req == null ? null : req.mode(), req == null ? null : req.items()));
    }

    @Operation(summary = "批量同步人员", description = "所需权限：org:sync。支持 INCREMENTAL / FULL；全量模式下缺失人员仅逻辑停用并返回在办任务告警。")
    @PostMapping("/sync/users")
    public ApiResponse<Map<String, Object>> syncUsers(@RequestBody OpenOrgRequests.SyncUsersReq req) {
        String tenantId = OpenContext.get().tenantId;
        return ApiResponse.ok(orgService.syncUsers(tenantId, req == null ? null : req.mode(), req == null ? null : req.items()));
    }

    @Operation(summary = "批量同步角色与数据权限", description = "所需权限：org:sync。支持同步角色、dataScope（ALL/DEPT_AND_CHILD/DEPT_ONLY/CUSTOM_DEPT/SELF）、自定义部门及成员绑定。")
    @PostMapping("/sync/roles")
    public ApiResponse<Map<String, Object>> syncRoles(@RequestBody OpenOrgRequests.SyncRolesReq req) {
        String tenantId = OpenContext.get().tenantId;
        return ApiResponse.ok(orgService.syncRoles(tenantId, req == null ? null : req.mode(), req == null ? null : req.items()));
    }
}
