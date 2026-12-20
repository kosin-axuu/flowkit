package cn.axuu.flowkit.admin.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/** 关联表（复合主键，无独立 id；MP 全列 insert / wrapper delete）。 */
@TableName("sys_role_menu")
public class SysRoleMenu {
    public Long roleId;
    public Long menuId;

    public Long getRoleId() { return roleId; }
    public void setRoleId(Long v) { roleId = v; }
    public Long getMenuId() { return menuId; }
    public void setMenuId(Long v) { menuId = v; }
}