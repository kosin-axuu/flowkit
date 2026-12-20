package cn.axuu.flowkit.admin.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 角色：code 同时是引擎候选组 id（ADR-0017 部署期展开 candidateGroups 用）。 */
@TableName("sys_role")
public class SysRole {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String code;
    public String name;
    public Integer sort;
    public String dataScope;
    public Integer status;
    public String remark;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    @TableLogic
    public Integer deleted;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getCode() { return code; }
    public void setCode(String v) { code = v; }
    public String getName() { return name; }
    public void setName(String v) { name = v; }
    public Integer getSort() { return sort; }
    public void setSort(Integer v) { sort = v; }
    public String getDataScope() { return dataScope; }
    public void setDataScope(String v) { dataScope = v; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer v) { status = v; }
    public String getRemark() { return remark; }
    public void setRemark(String v) { remark = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime v) { updatedAt = v; }
    public Integer getDeleted() { return deleted; }
    public void setDeleted(Integer v) { deleted = v; }
}