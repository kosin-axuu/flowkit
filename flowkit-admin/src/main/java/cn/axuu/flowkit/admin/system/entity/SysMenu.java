package cn.axuu.flowkit.admin.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import java.util.List;

/** 菜单/权限项：type M目录 C菜单 F按钮；perms 字符串即 @PreAuthorize 校验点。 */
@TableName("sys_menu")
public class SysMenu {
    @TableId(type = IdType.AUTO)
    public Long id;
    public Long parentId;
    public String name;
    public String type;
    public String path;
    public String component;
    public String perms;
    public String icon;
    public Integer sort;
    public Integer visible;
    public Integer status;
    public LocalDateTime createdAt;
    @TableField(exist = false)
    public List<SysMenu> children;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long v) { parentId = v; }
    public String getName() { return name; }
    public void setName(String v) { name = v; }
    public String getType() { return type; }
    public void setType(String v) { type = v; }
    public String getPath() { return path; }
    public void setPath(String v) { path = v; }
    public String getComponent() { return component; }
    public void setComponent(String v) { component = v; }
    public String getPerms() { return perms; }
    public void setPerms(String v) { perms = v; }
    public String getIcon() { return icon; }
    public void setIcon(String v) { icon = v; }
    public Integer getSort() { return sort; }
    public void setSort(Integer v) { sort = v; }
    public Integer getVisible() { return visible; }
    public void setVisible(Integer v) { visible = v; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer v) { status = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public List<SysMenu> getChildren() { return children; }
    public void setChildren(List<SysMenu> v) { children = v; }
}