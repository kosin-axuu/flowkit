package cn.axuu.flowkit.admin.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 流程模板（M8）：绑定已部署定义的业务发起入口（芋道"流程展示层"语义）。
 */
@TableName("bpm_template")
public class BpmTemplate {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String name;
    public String icon;
    public String description;
    public Long categoryId;
    public String engine;
    public String definitionId;
    public String flowKey;
    public String processName;
    public Long formId;
    public Integer status;
    public Integer sort;
    public LocalDateTime createdAt;
    public Integer deleted;

    public Long getId() {
        return id;
    }

    public void setId(Long v) {
        id = v;
    }

    public String getName() {
        return name;
    }

    public void setName(String v) {
        name = v;
    }

    public String getIcon() {
        return icon;
    }

    public void setIcon(String v) {
        icon = v;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String v) {
        description = v;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long v) {
        categoryId = v;
    }

    public String getEngine() {
        return engine;
    }

    public void setEngine(String v) {
        engine = v;
    }

    public String getDefinitionId() {
        return definitionId;
    }

    public void setDefinitionId(String v) {
        definitionId = v;
    }

    public String getFlowKey() {
        return flowKey;
    }

    public void setFlowKey(String v) {
        flowKey = v;
    }

    public String getProcessName() {
        return processName;
    }

    public void setProcessName(String v) {
        processName = v;
    }

    public Long getFormId() {
        return formId;
    }

    public void setFormId(Long v) {
        formId = v;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer v) {
        status = v;
    }

    public Integer getSort() {
        return sort;
    }

    public void setSort(Integer v) {
        sort = v;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime v) {
        createdAt = v;
    }

    public Integer getDeleted() {
        return deleted;
    }

    public void setDeleted(Integer v) {
        deleted = v;
    }
}