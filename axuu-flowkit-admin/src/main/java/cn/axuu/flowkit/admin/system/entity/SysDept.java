package cn.axuu.flowkit.admin.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import java.util.List;

/** 部门：parent_id=0 为根；leader_user_id 支撑"部门负责人"候选策略（ADR-0017）。 */
@TableName("sys_dept")
public class SysDept {
    @TableId(type = IdType.AUTO)
    public Long id;
    public Long parentId;
    public String name;
    public Long leaderUserId;
    public Integer sort;
    public Integer status;
    public String tenantId;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    @TableLogic
    public Integer deleted;
    @TableField(exist = false)
    public List<SysDept> children;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long v) { parentId = v; }
    public String getName() { return name; }
    public void setName(String v) { name = v; }
    public Long getLeaderUserId() { return leaderUserId; }
    public void setLeaderUserId(Long v) { leaderUserId = v; }
    public Integer getSort() { return sort; }
    public void setSort(Integer v) { sort = v; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer v) { status = v; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String v) { tenantId = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime v) { updatedAt = v; }
    public Integer getDeleted() { return deleted; }
    public void setDeleted(Integer v) { deleted = v; }
    public List<SysDept> getChildren() { return children; }
    public void setChildren(List<SysDept> v) { children = v; }
}