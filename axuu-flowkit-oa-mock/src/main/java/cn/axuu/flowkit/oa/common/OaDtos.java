package cn.axuu.flowkit.oa.common;

import jakarta.validation.constraints.NotBlank;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** OA 管理端和目录端的请求模型，集中放置以便接口契约一眼可见。 */
public final class OaDtos {
    private OaDtos() {}

    public record DeptReq(@NotBlank String deptCode, @NotBlank String deptName, String parentCode,
                          String leaderUser, Integer sort, Integer status) {}

    public record PositionReq(@NotBlank String positionCode, @NotBlank String positionName,
                              Integer sort, Integer status, String remark) {}

    public record RoleReq(@NotBlank String roleCode, @NotBlank String roleName, String dataScope,
                          List<String> customDeptCodes, Integer sort, Integer status, String remark) {}

    public record EmployeeReq(@NotBlank String username, String employeeNo, @NotBlank String displayName,
                              @NotBlank String deptCode, String positionCode, String email, String mobile,
                              LocalDate hireDate, Integer sort, Integer status, String remark, List<String> roles) {}

    public record BatchCheckReq(List<String> users, List<String> roles, List<String> usernames,
                                List<String> roleCodes, List<String> tokens) {
        public List<String> allUsers() {
            LinkedHashSet<String> out = new LinkedHashSet<>();
            add(out, users);
            add(out, usernames);
            return new ArrayList<>(out);
        }

        public List<String> allRoles() {
            LinkedHashSet<String> out = new LinkedHashSet<>();
            add(out, roles);
            add(out, roleCodes);
            return new ArrayList<>(out);
        }

        private static void add(LinkedHashSet<String> out, List<String> values) {
            if (values == null) return;
            for (String v : values) if (v != null && !v.isBlank()) out.add(v.trim());
        }
    }
}
