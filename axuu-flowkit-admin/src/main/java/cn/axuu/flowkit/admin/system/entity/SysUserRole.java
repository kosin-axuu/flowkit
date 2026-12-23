package cn.axuu.flowkit.admin.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/** 账号-角色关联表（按全局统一 username 绑定，不强依赖本地 sys_user.id）。 */
@TableName("sys_user_role")
public class SysUserRole {
    public String username;
    public Long roleId;

    public String getUsername() { return username; }
    public void setUsername(String v) { username = v; }
    public Long getRoleId() { return roleId; }
    public void setRoleId(Long v) { roleId = v; }
}
