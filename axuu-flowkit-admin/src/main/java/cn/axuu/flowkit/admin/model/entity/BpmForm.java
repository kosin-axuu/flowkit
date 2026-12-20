package cn.axuu.flowkit.admin.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 动态表单：form-create 规则串（M4 渲染，M2 只做 CRUD 与快照）。 */
@TableName("bpm_form")
public class BpmForm {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String name;
    public String remark;
    public String conf;
    public String fields;
    public Integer status;
    public String tenantId;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    @TableLogic
    public Integer deleted;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getName() { return name; }
    public void setName(String v) { name = v; }
    public String getRemark() { return remark; }
    public void setRemark(String v) { remark = v; }
    public String getConf() { return conf; }
    public void setConf(String v) { conf = v; }
    public String getFields() { return fields; }
    public void setFields(String v) { fields = v; }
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
}