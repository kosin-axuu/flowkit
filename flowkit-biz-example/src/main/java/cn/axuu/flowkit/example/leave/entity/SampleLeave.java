package cn.axuu.flowkit.example.leave.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("sample_leave")
public class SampleLeave {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String businessKey;
    public String applicant;
    public String leaveType;
    public Integer days;
    public String reason;
    public String status;
    public String processInstanceId;
    public String engine;
    public Integer approved;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    @TableLogic
    public Integer deleted;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getBusinessKey() { return businessKey; }
    public void setBusinessKey(String v) { businessKey = v; }
    public String getApplicant() { return applicant; }
    public void setApplicant(String v) { applicant = v; }
    public String getLeaveType() { return leaveType; }
    public void setLeaveType(String v) { leaveType = v; }
    public Integer getDays() { return days; }
    public void setDays(Integer v) { days = v; }
    public String getReason() { return reason; }
    public void setReason(String v) { reason = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public String getProcessInstanceId() { return processInstanceId; }
    public void setProcessInstanceId(String v) { processInstanceId = v; }
    public String getEngine() { return engine; }
    public void setEngine(String v) { engine = v; }
    public Integer getApproved() { return approved; }
    public void setApproved(Integer v) { approved = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime v) { updatedAt = v; }
    public Integer getDeleted() { return deleted; }
    public void setDeleted(Integer v) { deleted = v; }
}
