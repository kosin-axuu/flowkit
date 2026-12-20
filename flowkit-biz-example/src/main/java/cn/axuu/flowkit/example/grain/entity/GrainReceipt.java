package cn.axuu.flowkit.example.grain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("biz_grain_receipt")
public class GrainReceipt {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String businessKey;
    public String plateNo;
    public String variety;
    public String grade;
    public String carrier;
    public String houseCode;
    public BigDecimal grossWeight;
    public BigDecimal tareWeight;
    public BigDecimal netWeight;
    public BigDecimal moisture;
    public BigDecimal impurity;
    public String foodSafety;
    public String judgement;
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
    public String getPlateNo() { return plateNo; }
    public void setPlateNo(String v) { plateNo = v; }
    public String getVariety() { return variety; }
    public void setVariety(String v) { variety = v; }
    public String getGrade() { return grade; }
    public void setGrade(String v) { grade = v; }
    public String getCarrier() { return carrier; }
    public void setCarrier(String v) { carrier = v; }
    public String getHouseCode() { return houseCode; }
    public void setHouseCode(String v) { houseCode = v; }
    public BigDecimal getGrossWeight() { return grossWeight; }
    public void setGrossWeight(BigDecimal v) { grossWeight = v; }
    public BigDecimal getTareWeight() { return tareWeight; }
    public void setTareWeight(BigDecimal v) { tareWeight = v; }
    public BigDecimal getNetWeight() { return netWeight; }
    public void setNetWeight(BigDecimal v) { netWeight = v; }
    public BigDecimal getMoisture() { return moisture; }
    public void setMoisture(BigDecimal v) { moisture = v; }
    public BigDecimal getImpurity() { return impurity; }
    public void setImpurity(BigDecimal v) { impurity = v; }
    public String getFoodSafety() { return foodSafety; }
    public void setFoodSafety(String v) { foodSafety = v; }
    public String getJudgement() { return judgement; }
    public void setJudgement(String v) { judgement = v; }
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
