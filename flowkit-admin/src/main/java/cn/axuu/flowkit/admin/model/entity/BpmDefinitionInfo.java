package cn.axuu.flowkit.admin.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 定义快照：引擎 ProcessDefinition 不给加列，业务扩展字段唯一归宿（ADR-0013）。 */
@TableName("bpm_process_definition_info")
public class BpmDefinitionInfo {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String engine;
    public String definitionId;
    public String deploymentId;
    public Long modelId;
    public String flowKey;
    public Integer version;
    public String name;
    public Long formId;
    public String formType;
    public String formAdapterCode;
    public String formConf;
    public String formFields;
    public String simpleJson;
    public String modelXml;
    public String candidateReport;
    public String fieldPerms;
    public String tenantId;
    public Integer suspended;
    public String remark;
    public LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getEngine() { return engine; }
    public void setEngine(String v) { engine = v; }
    public String getDefinitionId() { return definitionId; }
    public void setDefinitionId(String v) { definitionId = v; }
    public String getDeploymentId() { return deploymentId; }
    public void setDeploymentId(String v) { deploymentId = v; }
    public Long getModelId() { return modelId; }
    public void setModelId(Long v) { modelId = v; }
    public String getFlowKey() { return flowKey; }
    public void setFlowKey(String v) { flowKey = v; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer v) { version = v; }
    public String getName() { return name; }
    public void setName(String v) { name = v; }
    public Long getFormId() { return formId; }
    public void setFormId(Long v) { formId = v; }
    public String getFormType() { return formType; }
    public void setFormType(String v) { formType = v; }
    public String getFormAdapterCode() { return formAdapterCode; }
    public void setFormAdapterCode(String v) { formAdapterCode = v; }
    public String getFormConf() { return formConf; }
    public void setFormConf(String v) { formConf = v; }
    public String getFormFields() { return formFields; }
    public void setFormFields(String v) { formFields = v; }
    public String getSimpleJson() { return simpleJson; }
    public void setSimpleJson(String v) { simpleJson = v; }
    public String getModelXml() { return modelXml; }
    public void setModelXml(String v) { modelXml = v; }
    public String getCandidateReport() { return candidateReport; }
    public String getFieldPerms() { return fieldPerms; }
    public void setFieldPerms(String v) { fieldPerms = v; }
    public void setCandidateReport(String v) { candidateReport = v; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String v) { tenantId = v; }
    public Integer getSuspended() { return suspended; }
    public void setSuspended(Integer v) { suspended = v; }
    public String getRemark() { return remark; }
    public void setRemark(String v) { remark = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
}