package cn.axuu.flowkit.admin.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 流程模型（设计物，存 admin 侧，ADR-0013）。key 建后不可改。 */
@TableName("bpm_model")
public class BpmModel {
    @TableId(type = IdType.AUTO)
    public Long id;
    @TableField("`key`") // MySQL 保留字，MP 生成 SQL 必须反引号包裹
    public String key;
    public String name;
    public Long categoryId;
    public String engine;
    public String type;
    public String formType;
    public Long formId;
    public String formAdapterCode;
    public String bpmnXml;
    public String simpleJson;
    public String fieldPerms;
    public String status;
    public String latestDeploymentId;
    public String latestDefinitionId;
    public String tenantId;
    public String managerUserIds;
    public Integer visible;
    public Integer allowCancelRunning;
    public Integer allowWithdraw;
    public String icon;
    public String remark;
    public Integer sort;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    @TableLogic
    public Integer deleted;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getKey() { return key; }
    public void setKey(String v) { key = v; }
    public String getName() { return name; }
    public void setName(String v) { name = v; }
    public Long getCategoryId() { return categoryId; }
    public void setCategoryId(Long v) { categoryId = v; }
    public String getEngine() { return engine; }
    public void setEngine(String v) { engine = v; }
    public String getType() { return type; }
    public void setType(String v) { type = v; }
    public String getFormType() { return formType; }
    public void setFormType(String v) { formType = v; }
    public Long getFormId() { return formId; }
    public void setFormId(Long v) { formId = v; }
    public String getFormAdapterCode() { return formAdapterCode; }
    public void setFormAdapterCode(String v) { formAdapterCode = v; }
    public String getBpmnXml() { return bpmnXml; }
    public void setBpmnXml(String v) { bpmnXml = v; }
    public String getSimpleJson() { return simpleJson; }
    public String getFieldPerms() { return fieldPerms; }
    public void setFieldPerms(String v) { fieldPerms = v; }
    public void setSimpleJson(String v) { simpleJson = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public String getLatestDeploymentId() { return latestDeploymentId; }
    public void setLatestDeploymentId(String v) { latestDeploymentId = v; }
    public String getLatestDefinitionId() { return latestDefinitionId; }
    public void setLatestDefinitionId(String v) { latestDefinitionId = v; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String v) { tenantId = v; }
    public String getManagerUserIds() { return managerUserIds; }
    public void setManagerUserIds(String v) { managerUserIds = v; }
    public Integer getVisible() { return visible; }
    public void setVisible(Integer v) { visible = v; }
    public Integer getAllowCancelRunning() { return allowCancelRunning; }
    public void setAllowCancelRunning(Integer v) { allowCancelRunning = v; }
    public Integer getAllowWithdraw() { return allowWithdraw; }
    public void setAllowWithdraw(Integer v) { allowWithdraw = v; }
    public String getIcon() { return icon; }
    public void setIcon(String v) { icon = v; }
    public String getRemark() { return remark; }
    public void setRemark(String v) { remark = v; }
    public Integer getSort() { return sort; }
    public void setSort(Integer v) { sort = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime v) { updatedAt = v; }
    public Integer getDeleted() { return deleted; }
    public void setDeleted(Integer v) { deleted = v; }
}