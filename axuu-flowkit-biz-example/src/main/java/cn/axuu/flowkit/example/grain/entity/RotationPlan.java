package cn.axuu.flowkit.example.grain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("biz_rotation_plan")
public class RotationPlan {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String businessKey;
    public String houseCode;
    public String variety;
    public BigDecimal planOutTon;
    public String basis;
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
    public String getHouseCode() { return houseCode; }
    public void setHouseCode(String v) { houseCode = v; }
    public String getVariety() { return variety; }
    public void setVariety(String v) { variety = v; }
    public BigDecimal getPlanOutTon() { return planOutTon; }
    public void setPlanOutTon(BigDecimal v) { planOutTon = v; }
    public String getBasis() { return basis; }
    public void setBasis(String v) { basis = v; }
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
