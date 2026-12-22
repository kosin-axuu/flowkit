package cn.axuu.flowkit.admin.capability;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 内置能力贡献者（M16）。新增能力=新增一个 @Component implements CapabilityContributor。
 */
@Component
class AssignStrategyContributor implements CapabilityContributor {
    public String group() {
        return "assign";
    }

    public List<Capability> list() {
        return List.of(
                Capability.of("assign", "ROLE", "角色（部署期展开为候选组）", "DEPLOY", "ROLE_CODE", "StrategyTranslator 部署期展开；组成员由 admin 同步"),
                Capability.of("assign", "DEPT", "部门（dept-编号 候选组）", "DEPLOY", "DEPT_ID", "部门整体入引擎候选组"),
                Capability.of("assign", "USER", "指定账号", "DEPLOY", "USER_CSV", "逗号分隔账号直写 candidateUsers"),
                Capability.of("assign", "START_USER_DEPT_LEADER", "发起人部门负责人", "RUNTIME", "NONE", "fkAssignListener 即时解析发起部门 leader"),
                Capability.of("assign", "FORM_USER", "表单字段指定人", "RUNTIME", "VARIABLE", "M11 延后派单队列：事务提交后读表单变量指派"));
    }
}

@Component
class CcStrategyContributor implements CapabilityContributor {
    public String group() {
        return "cc";
    }

    public List<Capability> list() {
        return List.of(
                Capability.of("cc", "ROLE", "角色成员", "RUNTIME", "ROLE_CODE", "M13 办结时展开角色成员抄送"),
                Capability.of("cc", "DEPT", "部门人员", "RUNTIME", "DEPT_ID", "M13 办结时展开部门人员抄送"),
                Capability.of("cc", "USER", "指定账号", "RUNTIME", "USER_CSV", "M13 办结时直抄名单"));
    }
}

@Component
class FieldPermContributor implements CapabilityContributor {
    public String group() {
        return "fieldperm";
    }

    public List<Capability> list() {
        return List.of(
                Capability.of("fieldperm", "EDIT", "可写", "UI", "NONE", "默认档：随表单提交"),
                Capability.of("fieldperm", "READ", "只读", "UI", "NONE", "展示不可改，服务端丢弃其提交值"),
                Capability.of("fieldperm", "REQUIRED", "必填", "UI", "NONE", "可写且缺失被服务端 400 拒绝"),
                Capability.of("fieldperm", "HIDDEN", "隐藏", "UI", "NONE", "办理人不可见，服务端丢弃其提交值"));
    }
}

@Component
class FormFieldTypeContributor implements CapabilityContributor {
    public String group() {
        return "formtype";
    }

    public List<Capability> list() {
        return List.of(
                Capability.of("formtype", "string", "单行文本", "UI", "NONE", "FormRender el-input"),
                Capability.of("formtype", "textarea", "多行文本", "UI", "NONE", "FormRender textarea"),
                Capability.of("formtype", "number", "数字", "UI", "NONE", "FormRender el-input-number"),
                Capability.of("formtype", "boolean", "开关", "UI", "NONE", "FormRender el-switch"),
                Capability.of("formtype", "select", "下拉", "UI", "NONE", "FormRender el-select（options 逗号分隔）"),
                Capability.of("formtype", "date", "日期", "UI", "NONE", "FormRender el-date-picker YYYY-MM-DD"));
    }
}

@Component
class EngineContributor implements CapabilityContributor {
    public String group() {
        return "engine";
    }

    public List<Capability> list() {
        return List.of(
                Capability.of("engine", "flowable", "Flowable 7", "PROBE", "NONE", "在线状态由 CapabilityService 30s 缓存探活回填 enabled"),
                Capability.of("engine", "camunda", "Camunda 7", "PROBE", "NONE", "同上"));
    }
}

@Component
class NotifyChannelContributor implements CapabilityContributor {
    public String group() {
        return "notify";
    }

    public List<Capability> list() {
        return List.of(
                Capability.of("notify", "SITE", "站内信", "RUNTIME", "NONE", "M4b 已上线：消息中心/抄送/催办共用"),
                Capability.off("notify", "MAIL", "邮件", "RUNTIME", "NONE", "M19 占位：flowkit.mail.enabled=true + spring.mail.* 后启用"),
                Capability.off("notify", "ROBOT", "机器人（企微/钉钉）", "RUNTIME", "NONE", "M19 三期规划位"));
    }
}