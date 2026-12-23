package cn.axuu.flowkit.admin.system.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * 请求 DTO 集中放这里（小而直白，够用即可）。
 */
public final class Reqs {
    private Reqs() {
    }

    public record LoginReq(@NotBlank String username, @NotBlank String password) {
    }

    public record UserReq(@NotBlank String username, @NotBlank String nickname, String password,
                          String email, String mobile, Long deptId, Integer status, String remark,
                          List<Long> roleIds, List<Long> postIds) {
    }

    public record DeptReq(Long parentId, @NotBlank String name, Long leaderUserId, Integer sort, Integer status,
                          String tenantId) {
    }

    public record PostReq(@NotBlank String code, @NotBlank String name, Integer sort, Integer status) {
    }

    public record RoleReq(@NotBlank String code, @NotBlank String name, Integer sort, String dataScope, Integer status,
                          String remark) {
    }

    public record MenuReq(Long parentId, @NotBlank String name, String type, String path, String component,
                          String perms, String icon, Integer sort, Integer visible, Integer status) {
    }

    public record TenantReq(@NotBlank String code, @NotBlank String name, String domain, Integer status) {
    }

    public record IdsReq(List<Long> ids) {
    }

    public record UsernamesReq(List<String> usernames) {
    }

    public record PasswordReq(@NotBlank String newPassword) {
    }
}