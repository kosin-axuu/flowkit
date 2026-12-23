package cn.axuu.flowkit.flowable.open.web;

import cn.axuu.flowkit.flowable.common.ApiResponse;
import cn.axuu.flowkit.flowable.common.BizException;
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

    @Operation(summary = "查询部门列表", description = "所需权限：org:query（仅限 orgMode=SELF_MANAGED 在引擎内建表维护组织的应用）。")
    @GetMapping("/depts")
    public ApiResponse<List<Map<String, Object>>> listDepts() {
        return ApiResponse.ok(orgService.listDepts(requireSelfManagedTenant()));
    }

    @Operation(summary = "查询人员列表", description = "所需权限：org:query（仅限 orgMode=SELF_MANAGED 在引擎内建表维护组织的应用）。")
    @GetMapping("/users")
    public ApiResponse<List<Map<String, Object>>> listUsers(
            @RequestParam(required = false) String deptCode,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(orgService.listUsers(requireSelfManagedTenant(), deptCode, status, keyword));
    }

    @Operation(summary = "查询角色与数据权限列表", description = "所需权限：org:query（仅限 orgMode=SELF_MANAGED 在引擎内建表维护组织的应用）。")
    @GetMapping("/roles")
    public ApiResponse<List<Map<String, Object>>> listRoles() {
        return ApiResponse.ok(orgService.listRoles(requireSelfManagedTenant()));
    }

    @Operation(summary = "批量同步部门组织", description = "所需权限：org:sync（且接入申请已指定 orgMode=SELF_MANAGED，租户固定为 systemCode）。")
    @PostMapping("/sync/depts")
    public ApiResponse<Map<String, Object>> syncDepts(@RequestBody OpenOrgRequests.SyncDeptsReq req) {
        String tenantId = requireSelfManagedTenant();
        return ApiResponse.ok(orgService.syncDepts(tenantId, req == null ? null : req.mode(), req == null ? null : req.items()));
    }

    @Operation(summary = "批量同步人员", description = "所需权限：org:sync（且接入申请已指定 orgMode=SELF_MANAGED，租户固定为 systemCode）。")
    @PostMapping("/sync/users")
    public ApiResponse<Map<String, Object>> syncUsers(@RequestBody OpenOrgRequests.SyncUsersReq req) {
        String tenantId = requireSelfManagedTenant();
        return ApiResponse.ok(orgService.syncUsers(tenantId, req == null ? null : req.mode(), req == null ? null : req.items()));
    }

    @Operation(summary = "批量同步角色与数据权限", description = "所需权限：org:sync（且接入申请已指定 orgMode=SELF_MANAGED，租户固定为 systemCode）。")
    @PostMapping("/sync/roles")
    public ApiResponse<Map<String, Object>> syncRoles(@RequestBody OpenOrgRequests.SyncRolesReq req) {
        String tenantId = requireSelfManagedTenant();
        return ApiResponse.ok(orgService.syncRoles(tenantId, req == null ? null : req.mode(), req == null ? null : req.items()));
    }

    private static String requireSelfManagedTenant() {
        OpenContext ctx = OpenContext.get();
        if (!ctx.isSelfManagedOrg() || ctx.tenantId == null || ctx.tenantId.isBlank()) {
            throw new BizException("当前应用使用公司公共人事 OA（orgMode=PUBLIC_OA），不在引擎内建表维护组织数据；请走公司公共人事 OA 系统，或接入时指定 orgMode=SELF_MANAGED 自维护组织");
        }
        return ctx.tenantId;
    }
}
