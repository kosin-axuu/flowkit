package cn.axuu.flowkit.admin.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * FORM_USER 延后派单队列（M11 正解）：assign 监听器跑在引擎命令事务内，读不到未提交的发起表单变量，
 * 故监听器只入队；表单事务提交后由 FormUserDispatchJob 回查变量并指派（失败重试，超限 DEAD）。
 */
@TableName("bpm_deferred_assign")
public class BpmDeferredAssign {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String engine;
    public String processInstanceId;
    public String activityId;
    public String variableName;
    public String status;   // PENDING/SUCCESS/FAILED/DEAD（状态机语义，非启停，按 M11 约定保留字符串）
    public Integer retries;
    public String lastError;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getEngine() { return engine; }
    public void setEngine(String v) { engine = v; }
    public String getProcessInstanceId() { return processInstanceId; }
    public void setProcessInstanceId(String v) { processInstanceId = v; }
    public String getActivityId() { return activityId; }
    public void setActivityId(String v) { activityId = v; }
    public String getVariableName() { return variableName; }
    public void setVariableName(String v) { variableName = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public Integer getRetries() { return retries; }
    public void setRetries(Integer v) { retries = v; }
    public String getLastError() { return lastError; }
    public void setLastError(String v) { lastError = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime v) { updatedAt = v; }
}