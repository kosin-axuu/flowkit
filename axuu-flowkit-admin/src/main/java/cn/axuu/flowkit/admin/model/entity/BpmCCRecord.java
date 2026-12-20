package cn.axuu.flowkit.admin.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 抄送记录（M13）：节点办结时按 ccStrategy/ccParam 展开到人，一人一行。 */
@TableName("bpm_cc_record")
public class BpmCCRecord {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String engine;
    public String processInstanceId;
    public String definitionId;
    public String activityId;
    public String nodeName;
    public String processName;
    public String userName;    // 被抄送人（sys_user.username）
    public String fromUser;    // 谁办结触发的
    public Integer readFlag;   // M11 约定数字：0 未读 1 已读
    public LocalDateTime createdAt;
    public LocalDateTime readAt;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getEngine() { return engine; }
    public void setEngine(String v) { engine = v; }
    public String getProcessInstanceId() { return processInstanceId; }
    public void setProcessInstanceId(String v) { processInstanceId = v; }
    public String getDefinitionId() { return definitionId; }
    public void setDefinitionId(String v) { definitionId = v; }
    public String getActivityId() { return activityId; }
    public void setActivityId(String v) { activityId = v; }
    public String getNodeName() { return nodeName; }
    public void setNodeName(String v) { nodeName = v; }
    public String getProcessName() { return processName; }
    public void setProcessName(String v) { processName = v; }
    public String getUserName() { return userName; }
    public void setUserName(String v) { userName = v; }
    public String getFromUser() { return fromUser; }
    public void setFromUser(String v) { fromUser = v; }
    public Integer getReadFlag() { return readFlag; }
    public void setReadFlag(Integer v) { readFlag = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getReadAt() { return readAt; }
    public void setReadAt(LocalDateTime v) { readAt = v; }
}