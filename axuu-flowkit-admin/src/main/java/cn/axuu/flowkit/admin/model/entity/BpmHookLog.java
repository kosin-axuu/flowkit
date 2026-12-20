package cn.axuu.flowkit.admin.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 引擎桥接回调留痕（M5b）：超时通知/派单解析的每次进出都记这里，UI 与二期流程 BI 的直接数据源。 */
@TableName("bpm_hook_log")
public class BpmHookLog {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String hookType;           // TIMEOUT / ASSIGN
    public String engine;
    public String processInstanceId;
    public String activityId;
    public String payload;
    public String result;
    public LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getHookType() { return hookType; }
    public void setHookType(String v) { hookType = v; }
    public String getEngine() { return engine; }
    public void setEngine(String v) { engine = v; }
    public String getProcessInstanceId() { return processInstanceId; }
    public void setProcessInstanceId(String v) { processInstanceId = v; }
    public String getActivityId() { return activityId; }
    public void setActivityId(String v) { activityId = v; }
    public String getPayload() { return payload; }
    public void setPayload(String v) { payload = v; }
    public String getResult() { return result; }
    public void setResult(String v) { result = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
}