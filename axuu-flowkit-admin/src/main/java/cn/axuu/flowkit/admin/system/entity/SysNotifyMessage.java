package cn.axuu.flowkit.admin.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 站内信（按全局统一 username 收件，不依赖本地 sys_user.id）。 */
@TableName("sys_notify_message")
public class SysNotifyMessage {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String username;
    public String templateCode;
    public String type;
    public String title;
    public String content;
    public String bizKey;
    public Integer readFlag;
    public LocalDateTime readTime;
    public LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getUsername() { return username; }
    public void setUsername(String v) { username = v; }
    public String getTemplateCode() { return templateCode; }
    public void setTemplateCode(String v) { templateCode = v; }
    public String getType() { return type; }
    public void setType(String v) { type = v; }
    public String getTitle() { return title; }
    public void setTitle(String v) { title = v; }
    public String getContent() { return content; }
    public void setContent(String v) { content = v; }
    public String getBizKey() { return bizKey; }
    public void setBizKey(String v) { bizKey = v; }
    public Integer getReadFlag() { return readFlag; }
    public void setReadFlag(Integer v) { readFlag = v; }
    public LocalDateTime getReadTime() { return readTime; }
    public void setReadTime(LocalDateTime v) { readTime = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
}
