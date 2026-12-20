package cn.axuu.flowkit.admin.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("sys_notify_template")
public class SysNotifyTemplate {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String code;
    public String name;
    public String type;
    public String template;
    public Integer status;
    public LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getCode() { return code; }
    public void setCode(String v) { code = v; }
    public String getName() { return name; }
    public void setName(String v) { name = v; }
    public String getType() { return type; }
    public void setType(String v) { type = v; }
    public String getTemplate() { return template; }
    public void setTemplate(String v) { template = v; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer v) { status = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
}