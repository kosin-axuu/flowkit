package cn.axuu.flowkit.example.initiation.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("biz_budget_change")
public class BudgetChange {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String businessKey;
    public Long initiationId;
    public BigDecimal changeAmount;
    public String reason;
    public String applicant;
    public String status;
    public String engine;
    public String processInstanceId;
    public Integer approved;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    @TableLogic
    public Integer deleted;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getBusinessKey() { return businessKey; }
    public void setBusinessKey(String v) { businessKey = v; }
    public Long getInitiationId() { return initiationId; }
    public void setInitiationId(Long v) { initiationId = v; }
    public BigDecimal getChangeAmount() { return changeAmount; }
    public void setChangeAmount(BigDecimal v) { changeAmount = v; }
    public String getReason() { return reason; }
    public void setReason(String v) { reason = v; }
    public String getApplicant() { return applicant; }
    public void setApplicant(String v) { applicant = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public String getEngine() { return engine; }
    public void setEngine(String v) { engine = v; }
    public String getProcessInstanceId() { return processInstanceId; }
    public void setProcessInstanceId(String v) { processInstanceId = v; }
    public Integer getApproved() { return approved; }
    public void setApproved(Integer v) { approved = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime v) { updatedAt = v; }
    public Integer getDeleted() { return deleted; }
    public void setDeleted(Integer v) { deleted = v; }
}
