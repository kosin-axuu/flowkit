package cn.axuu.flowkit.admin.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/** 操作审计日志（sys_oper_log）。 */
@TableName("sys_oper_log")
public class SysOperLog {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String module;
    public String opType;
    public String opDesc;
    public String operator;
    public Long operatorId;
    public String requestUri;
    public String requestParam;
    public Integer responseCode;
    public String errorMsg;
    public String ip;
    public Long costMs;
    public LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long v) { id = v; }
    public String getModule() { return module; }
    public void setModule(String v) { module = v; }
    public String getOpType() { return opType; }
    public void setOpType(String v) { opType = v; }
    public String getOpDesc() { return opDesc; }
    public void setOpDesc(String v) { opDesc = v; }
    public String getOperator() { return operator; }
    public void setOperator(String v) { operator = v; }
    public Long getOperatorId() { return operatorId; }
    public void setOperatorId(Long v) { operatorId = v; }
    public String getRequestUri() { return requestUri; }
    public void setRequestUri(String v) { requestUri = v; }
    public String getRequestParam() { return requestParam; }
    public void setRequestParam(String v) { requestParam = v; }
    public Integer getResponseCode() { return responseCode; }
    public void setResponseCode(Integer v) { responseCode = v; }
    public String getErrorMsg() { return errorMsg; }
    public void setErrorMsg(String v) { errorMsg = v; }
    public String getIp() { return ip; }
    public void setIp(String v) { ip = v; }
    public Long getCostMs() { return costMs; }
    public void setCostMs(Long v) { costMs = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime v) { createdAt = v; }
}
