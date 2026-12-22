package cn.axuu.flowkit.flowable.open.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;

/**
 * 引擎自治组织/人员/角色/数据权限请求体定义（Java record + OpenAPI 3 注解）。
 */
public final class OpenOrgRequests {
    private OpenOrgRequests() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenOrgDeptReq", description = "部门组织节点")
    public record DeptItem(
            @Schema(description = "部门编码（租户内唯一）", example = "TECH", requiredMode = Schema.RequiredMode.REQUIRED)
            String deptCode,
            @Schema(description = "上级部门编码（根部门为空字符串或 null）", example = "ROOT")
            String parentCode,
            @Schema(description = "部门名称", example = "研发中心", requiredMode = Schema.RequiredMode.REQUIRED)
            String name,
            @Schema(description = "部门负责人账号（选填）", example = "zhang")
            String leaderUser,
            @Schema(description = "排序值（默认 0）", example = "10")
            Integer sort,
            @Schema(description = "状态：1=启用，0=停用（默认 1）", example = "1")
            Integer status,
            @Schema(description = "扩展字段（选填）")
            Map<String, Object> ext) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenOrgUserReq", description = "人员信息")
    public record UserItem(
            @Schema(description = "用户账号（租户内唯一）", example = "zhang", requiredMode = Schema.RequiredMode.REQUIRED)
            String username,
            @Schema(description = "姓名/昵称", example = "张三", requiredMode = Schema.RequiredMode.REQUIRED)
            String nickname,
            @Schema(description = "所属部门编码", example = "TECH")
            String deptCode,
            @Schema(description = "邮箱（选填）", example = "zhang@example.com")
            String email,
            @Schema(description = "手机号（选填）", example = "13800000001")
            String mobile,
            @Schema(description = "状态：1=启用，0=停用（默认 1）", example = "1")
            Integer status,
            @Schema(description = "绑定的角色编码列表（传入时覆盖绑定；null 表示不改现有角色）")
            List<String> roleCodes,
            @Schema(description = "扩展字段（选填）")
            Map<String, Object> ext) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenOrgRoleReq", description = "角色与数据权限配置")
    public record RoleItem(
            @Schema(description = "角色编码（租户内唯一）", example = "DEPT_MGR", requiredMode = Schema.RequiredMode.REQUIRED)
            String roleCode,
            @Schema(description = "角色名称", example = "部门经理", requiredMode = Schema.RequiredMode.REQUIRED)
            String name,
            @Schema(description = "数据权限范围", allowableValues = {"ALL", "DEPT_AND_CHILD", "DEPT_ONLY", "CUSTOM_DEPT", "SELF"}, example = "DEPT_AND_CHILD")
            String dataScope,
            @Schema(description = "状态：1=启用，0=停用（默认 1）", example = "1")
            Integer status,
            @Schema(description = "备注（选填）")
            String remark,
            @Schema(description = "自定义部门编码列表（当 dataScope=CUSTOM_DEPT 时生效）")
            List<String> customDeptCodes,
            @Schema(description = "角色下人员账号列表（传入时覆盖成员关系；null 表示不改）")
            List<String> usernames) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenOrgSyncDeptsReq", description = "批量同步部门组织请求体")
    public record SyncDeptsReq(
            @Schema(description = "同步模式：INCREMENTAL（增量幂等，默认）或 FULL（全量：缺失部门逻辑停用）", allowableValues = {"INCREMENTAL", "FULL"}, example = "INCREMENTAL")
            String mode,
            @Schema(description = "租户编码（开放接口自动取授权租户，管理接口可显式指定）")
            String tenantId,
            @Schema(description = "部门列表", requiredMode = Schema.RequiredMode.REQUIRED)
            List<DeptItem> items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenOrgSyncUsersReq", description = "批量同步人员请求体")
    public record SyncUsersReq(
            @Schema(description = "同步模式：INCREMENTAL（增量幂等，默认）或 FULL（全量：缺失人员逻辑停用并返回在办任务提醒）", allowableValues = {"INCREMENTAL", "FULL"}, example = "INCREMENTAL")
            String mode,
            @Schema(description = "租户编码（开放接口自动取授权租户，管理接口可显式指定）")
            String tenantId,
            @Schema(description = "人员列表", requiredMode = Schema.RequiredMode.REQUIRED)
            List<UserItem> items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenOrgSyncRolesReq", description = "批量同步角色与数据权限请求体")
    public record SyncRolesReq(
            @Schema(description = "同步模式：INCREMENTAL（增量幂等，默认）或 FULL（全量：缺失角色逻辑停用）", allowableValues = {"INCREMENTAL", "FULL"}, example = "INCREMENTAL")
            String mode,
            @Schema(description = "租户编码（开放接口自动取授权租户，管理接口可显式指定）")
            String tenantId,
            @Schema(description = "角色列表", requiredMode = Schema.RequiredMode.REQUIRED)
            List<RoleItem> items) {
    }
}
