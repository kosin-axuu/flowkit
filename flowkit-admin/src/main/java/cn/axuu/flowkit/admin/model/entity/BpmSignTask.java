package cn.axuu.flowkit.admin.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 加签索引行（子任务本体在引擎 parentTaskId 树，ADR-0014 状态机由 admin 驱动）。 */
@TableName("bpm_sign_task")
public class BpmSignTask {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String engine;
    public String processInstanceId;
    public String parentTaskId;
    public String parentName;
    public String subTaskId;
    public String signType;
    public String originalAssignee;
    public String status;
    public String reason;
    public String creator;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getEngine() { return engine; }
    public void setEngine(String v) { engine = v; }
    public String getProcessInstanceId() { return processInstanceId; }
    public void setProcessInstanceId(String v) { processInstanceId = v; }
    public String getParentTaskId() { return parentTaskId; }
    public void setParentTaskId(String v) { parentTaskId = v; }
    public String getParentName() { return parentName; }
    public void setParentName(String v) { parentName = v; }
    public String getSubTaskId() { return subTaskId; }
    public void setSubTaskId(String v) { subTaskId = v; }
    public String getSignType() { return signType; }
    public void setSignType(String v) { signType = v; }
    public String getOriginalAssignee() { return originalAssignee; }
    public void setOriginalAssignee(String v) { originalAssignee = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public String getReason() { return reason; }
    public void setReason(String v) { reason = v; }
    public String getCreator() { return creator; }
    public void setCreator(String v) { creator = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime v) { updatedAt = v; }
}