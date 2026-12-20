package cn.axuu.flowkit.admin.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 身份同步补偿任务（ADR-0012 单向推送的失败兜底）。 */
@TableName("admin_sync_task")
public class AdminSyncTask {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String engine;
    public String entityType;
    public String entityId;
    public String op;
    public String payload;
    public String status;
    public Integer retries;
    public String lastError;
    public LocalDateTime nextRetryAt;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getEngine() { return engine; }
    public void setEngine(String v) { engine = v; }
    public String getEntityType() { return entityType; }
    public void setEntityType(String v) { entityType = v; }
    public String getEntityId() { return entityId; }
    public void setEntityId(String v) { entityId = v; }
    public String getOp() { return op; }
    public void setOp(String v) { op = v; }
    public String getPayload() { return payload; }
    public void setPayload(String v) { payload = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public Integer getRetries() { return retries; }
    public void setRetries(Integer v) { retries = v; }
    public String getLastError() { return lastError; }
    public void setLastError(String v) { lastError = v; }
    public LocalDateTime getNextRetryAt() { return nextRetryAt; }
    public void setNextRetryAt(LocalDateTime v) { nextRetryAt = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime v) { updatedAt = v; }
}