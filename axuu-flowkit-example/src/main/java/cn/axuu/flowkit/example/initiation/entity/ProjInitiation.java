package cn.axuu.flowkit.example.initiation.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("biz_proj_initiation")
public class ProjInitiation {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String businessKey;
    public String projectName;
    public String projectType;
    public BigDecimal amount;
    public String department;
    public String applicant;
    public Integer packed;
    public BigDecimal hoursPlan;
    public BigDecimal budgetTotal;
    public String status;
    public String engine;
    public String processInstanceId;
    public Integer approved;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    @TableLogic
    public Integer deleted;

    public Long getId() {
        return id;
    }

    public void setId(Long v) {
        id = v;
    }

    public String getBusinessKey() {
        return businessKey;
    }

    public void setBusinessKey(String v) {
        businessKey = v;
    }

    public String getProjectName() {
        return projectName;
    }

    public void setProjectName(String v) {
        projectName = v;
    }

    public String getProjectType() {
        return projectType;
    }

    public void setProjectType(String v) {
        projectType = v;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal v) {
        amount = v;
    }

    public String getDepartment() {
        return department;
    }

    public void setDepartment(String v) {
        department = v;
    }

    public String getApplicant() {
        return applicant;
    }

    public void setApplicant(String v) {
        applicant = v;
    }

    public Integer getPacked() {
        return packed;
    }

    public void setPacked(Integer v) {
        packed = v;
    }

    public BigDecimal getHoursPlan() {
        return hoursPlan;
    }

    public void setHoursPlan(BigDecimal v) {
        hoursPlan = v;
    }

    public BigDecimal getBudgetTotal() {
        return budgetTotal;
    }

    public void setBudgetTotal(BigDecimal v) {
        budgetTotal = v;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String v) {
        status = v;
    }

    public String getEngine() {
        return engine;
    }

    public void setEngine(String v) {
        engine = v;
    }

    public String getProcessInstanceId() {
        return processInstanceId;
    }

    public void setProcessInstanceId(String v) {
        processInstanceId = v;
    }

    public Integer getApproved() {
        return approved;
    }

    public void setApproved(Integer v) {
        approved = v;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime v) {
        createdAt = v;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime v) {
        updatedAt = v;
    }

    public Integer getDeleted() {
        return deleted;
    }

    public void setDeleted(Integer v) {
        deleted = v;
    }
}
