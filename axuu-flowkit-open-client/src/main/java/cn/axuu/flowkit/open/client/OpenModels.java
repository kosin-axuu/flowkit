package cn.axuu.flowkit.open.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Map;

/**
 * FlowKit 开放接口客户端请求与响应 DTO（Java 17 record，与引擎端 {@code OpenRequests} 字段完全一致）。
 */
public final class OpenModels {
    private OpenModels() {
    }

    // ================= 请求体 =================

    /**
     * 提交接入申请请求体（{@code POST /api/open/access-applications}）。
     *
     * @param systemCode     接入系统唯一编码（必填；当 {@code orgMode=SELF_MANAGED} 时作为绑定租户 ID，长度须 <= 32）
     * @param systemName     接入系统名称（必填）
     * @param clients        调用端列表（必填，非空）：{@code web} / {@code app} / {@code server}
     * @param actions        动作权限列表（必填，非空），见 {@link OpenScopes}
     * @param reason         申请说明（必填）
     * @param owner          负责人账号（必填）
     * @param callbackUrl    审批结果及默认业务办结回调地址（选填，http/https）
     * @param env            目标环境（必填）：{@code dev} / {@code test} / {@code prod}
     * @param tenantId       可选绑定的引擎租户编码（选填，最长 32 字符；{@code orgMode=SELF_MANAGED} 时强制等于 {@code systemCode}）
     * @param orgMode        组织架构模式（默认 {@link OpenOrgMode#PUBLIC_OA}=复用公司公共人事 OA；{@link OpenOrgMode#SELF_MANAGED}=自维护并强制绑定 {@code tenantId=systemCode}）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AccessApplyReq(
            String systemCode, String systemName, List<String> clients, List<String> actions,
            String reason, String owner, String callbackUrl, String env, String tenantId,
            OpenOrgMode orgMode) {
        /** 使用公司公共人事 OA（{@link OpenOrgMode#PUBLIC_OA}）、不绑定租户的便捷构造方法。 */
        public AccessApplyReq(String systemCode, String systemName, List<String> clients, List<String> actions,
                              String reason, String owner, String callbackUrl, String env) {
            this(systemCode, systemName, clients, actions, reason, owner, callbackUrl, env, null, OpenOrgMode.PUBLIC_OA);
        }

        /** 指定租户且使用公司公共人事 OA（{@link OpenOrgMode#PUBLIC_OA}）的便捷构造方法。 */
        public AccessApplyReq(String systemCode, String systemName, List<String> clients, List<String> actions,
                              String reason, String owner, String callbackUrl, String env, String tenantId) {
            this(systemCode, systemName, clients, actions, reason, owner, callbackUrl, env, tenantId, OpenOrgMode.PUBLIC_OA);
        }

        /** 自维护组织人员（{@link OpenOrgMode#SELF_MANAGED}）的便捷工厂（自动绑定 {@code tenantId = systemCode}）。 */
        public static AccessApplyReq selfManaged(String systemCode, String systemName, List<String> clients, List<String> actions,
                                                 String reason, String owner, String callbackUrl, String env) {
            return new AccessApplyReq(systemCode, systemName, clients, actions, reason, owner, callbackUrl, env, systemCode, OpenOrgMode.SELF_MANAGED);
        }
    }

    /**
     * 发起流程实例请求体（{@code POST /api/open/instances/start}）。
     *
     * @param processKey  流程定义 key（必填，取当前租户/公共最新激活版本）
     * @param businessKey 业务单据号（必填）
     * @param callbackUrl 本实例专属办结回调地址（选填，不传继承授权默认回调）
     * @param variables   初始流程变量（选填）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StartInstanceReq(
            String processKey, String businessKey, String callbackUrl,
            Map<String, Object> variables, Map<String, Object> nodeAssignees) {
        public StartInstanceReq(String processKey, String businessKey, String callbackUrl, Map<String, Object> variables) {
            this(processKey, businessKey, callbackUrl, variables, null);
        }

        public StartInstanceReq(String processKey, String businessKey, Map<String, Object> variables) {
            this(processKey, businessKey, null, variables, null);
        }
    }

    /**
     * 办理（完成）任务请求体（{@code POST /api/open/tasks/{taskId}/complete}）。
     *
     * @param message           审批意见（选填）
     * @param variables         提交变量（选填，如 {@code {"approved": true}}）
     * @param ccUsers           同步抄送人账号列表（选填）
     * @param nextNodeAssignees 审批后按节点 key 动态指定/覆盖后续节点处理人（选填）
     * @param nextAssignees     直接指定即将产生的下一节点处理人列表（选填）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CompleteTaskReq(
            String message, Map<String, Object> variables, List<String> ccUsers,
            Map<String, Object> nextNodeAssignees, List<String> nextAssignees) {
        public CompleteTaskReq(String message, Map<String, Object> variables, List<String> ccUsers) {
            this(message, variables, ccUsers, null, null);
        }

        public CompleteTaskReq(String message, Map<String, Object> variables) {
            this(message, variables, null, null, null);
        }
    }

    /**
     * 退回任务请求体（{@code POST /api/open/tasks/{taskId}/return}）。
     *
     * @param toKey  目标上游节点 key（必填）
     * @param reason 退回原因（选填）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReturnTaskReq(String toKey, String reason) {
    }

    /**
     * 任务加签请求体（{@code POST /api/open/tasks/{taskId}/sign}）。
     *
     * @param type   {@code before}（默认）或 {@code after}
     * @param users  被加签人账号列表（必填，非空）
     * @param reason 加签说明（选填）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SignTaskReq(String type, List<String> users, String reason) {
    }

    /**
     * 手动抄送请求体（{@code POST /api/open/instances/{processInstanceId}/cc}）。
     *
     * @param users  被抄送人账号列表（必填，非空）
     * @param reason 抄送说明（选填）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CcReq(List<String> users, String reason) {
    }

    // ================= 常用响应体 =================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ApplyResult(String applyNo, String status, String processInstanceId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ApplyStatus(String applyNo, String status, String systemCode, String env, String tenantId, String decidedAt) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record StartResult(String engine, String tenantId, String processKey, String businessKey,
                              String processInstanceId, String definitionId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CurrentNode(String taskId, String key, String name, String assignee) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record InstanceInfo(String engine, String tenantId, String processInstanceId, String processKey,
                               String processName, String businessKey, String startUser, boolean running,
                               String status, Boolean approved, List<CurrentNode> currentNodes,
                               String callbackStatus, String finishedAt, String createdAt) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReturnableNode(String key, String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DeployResult(String deploymentId, String definitionId, int version, String tenantId) {
    }
}
