package cn.axuu.flowkit.admin.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 工作台发起归因（REST 无认证上下文，发起人由 admin 记录；运行时状态仍在引擎，ADR-0014）。 */
@TableName("bpm_instance_start_log")
public class BpmInstanceStartLog {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String engine;
    public String processInstanceId;
    public String definitionId;
    public String flowKey;
    public String processName;
    public String businessKey;
    public String startUser;
    public LocalDateTime createdAt;

    /** 动态查询自引擎历史表的实例状态：RUNNING（运行中）/ COMPLETED（已完结）/ CANCELLED（已撤销）。 */
    @TableField(exist = false)
    public String status;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getEngine() { return engine; }
    public void setEngine(String v) { engine = v; }
    public String getProcessInstanceId() { return processInstanceId; }
    public void setProcessInstanceId(String v) { processInstanceId = v; }
    public String getDefinitionId() { return definitionId; }
    public void setDefinitionId(String v) { definitionId = v; }
    public String getFlowKey() { return flowKey; }
    public void setFlowKey(String v) { flowKey = v; }
    public String getProcessName() { return processName; }
    public void setProcessName(String v) { processName = v; }
    public String getBusinessKey() { return businessKey; }
    public void setBusinessKey(String v) { businessKey = v; }
    public String getStartUser() { return startUser; }
    public void setStartUser(String v) { startUser = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
}