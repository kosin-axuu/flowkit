package cn.axuu.flowkit.admin.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 租户注册表：code 即引擎 tenantId（Q10-A，不另造租户体系）。 */
@TableName("sys_tenant")
public class SysTenant {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String code;
    public String name;
    public String domain;
    public Integer status;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getCode() { return code; }
    public void setCode(String v) { code = v; }
    public String getName() { return name; }
    public void setName(String v) { name = v; }
    public String getDomain() { return domain; }
    public void setDomain(String v) { domain = v; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer v) { status = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime v) { updatedAt = v; }
}