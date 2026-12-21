package cn.axuu.flowkit.open.client;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * FlowKit 开放接口客户端请求与响应 DTO（兼容 JDK 8+，与引擎端 {@code OpenRequests} 字段完全一致）。
 * <p>
 * 每个 DTO 均提供标准 JavaBean {@code getXxx()} 访问器，同时保留与 Java record 一致的同名访问方法以便无缝升级。
 */
public final class OpenModels {
    private OpenModels() {
    }

    // ================= 请求体 =================

    /**
     * 提交接入申请请求体（{@code POST /api/open/access-applications}）。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class AccessApplyReq {
        private final String systemCode;
        private final String systemName;
        private final List<String> clients;
        private final List<String> actions;
        private final String reason;
        private final String owner;
        private final String callbackUrl;
        private final String env;
        private final String tenantId;

        @JsonCreator
        public AccessApplyReq(
                @JsonProperty("systemCode") String systemCode,
                @JsonProperty("systemName") String systemName,
                @JsonProperty("clients") List<String> clients,
                @JsonProperty("actions") List<String> actions,
                @JsonProperty("reason") String reason,
                @JsonProperty("owner") String owner,
                @JsonProperty("callbackUrl") String callbackUrl,
                @JsonProperty("env") String env,
                @JsonProperty("tenantId") String tenantId) {
            this.systemCode = systemCode;
            this.systemName = systemName;
            this.clients = clients;
            this.actions = actions;
            this.reason = reason;
            this.owner = owner;
            this.callbackUrl = callbackUrl;
            this.env = env;
            this.tenantId = tenantId;
        }

        /** 不绑定租户（使用公共流程）的便捷构造方法。 */
        public AccessApplyReq(String systemCode, String systemName, List<String> clients, List<String> actions,
                              String reason, String owner, String callbackUrl, String env) {
            this(systemCode, systemName, clients, actions, reason, owner, callbackUrl, env, null);
        }

        @JsonProperty("systemCode") public String getSystemCode() { return systemCode; }
        @JsonProperty("systemName") public String getSystemName() { return systemName; }
        @JsonProperty("clients") public List<String> getClients() { return clients; }
        @JsonProperty("actions") public List<String> getActions() { return actions; }
        @JsonProperty("reason") public String getReason() { return reason; }
        @JsonProperty("owner") public String getOwner() { return owner; }
        @JsonProperty("callbackUrl") public String getCallbackUrl() { return callbackUrl; }
        @JsonProperty("env") public String getEnv() { return env; }
        @JsonProperty("tenantId") public String getTenantId() { return tenantId; }

        @JsonIgnore public String systemCode() { return systemCode; }
        @JsonIgnore public String systemName() { return systemName; }
        @JsonIgnore public List<String> clients() { return clients; }
        @JsonIgnore public List<String> actions() { return actions; }
        @JsonIgnore public String reason() { return reason; }
        @JsonIgnore public String owner() { return owner; }
        @JsonIgnore public String callbackUrl() { return callbackUrl; }
        @JsonIgnore public String env() { return env; }
        @JsonIgnore public String tenantId() { return tenantId; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof AccessApplyReq)) return false;
            AccessApplyReq that = (AccessApplyReq) o;
            return Objects.equals(systemCode, that.systemCode)
                    && Objects.equals(systemName, that.systemName)
                    && Objects.equals(clients, that.clients)
                    && Objects.equals(actions, that.actions)
                    && Objects.equals(reason, that.reason)
                    && Objects.equals(owner, that.owner)
                    && Objects.equals(callbackUrl, that.callbackUrl)
                    && Objects.equals(env, that.env)
                    && Objects.equals(tenantId, that.tenantId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(systemCode, systemName, clients, actions, reason, owner, callbackUrl, env, tenantId);
        }

        @Override
        public String toString() {
            return "AccessApplyReq{systemCode='" + systemCode + "', systemName='" + systemName
                    + "', clients=" + clients + ", actions=" + actions + ", reason='" + reason
                    + "', owner='" + owner + "', callbackUrl='" + callbackUrl + "', env='" + env
                    + "', tenantId='" + tenantId + "'}";
        }
    }

    /**
     * 发起流程实例请求体（{@code POST /api/open/instances/start}）。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class StartInstanceReq {
        private final String processKey;
        private final String businessKey;
        private final String callbackUrl;
        private final Map<String, Object> variables;

        @JsonCreator
        public StartInstanceReq(
                @JsonProperty("processKey") String processKey,
                @JsonProperty("businessKey") String businessKey,
                @JsonProperty("callbackUrl") String callbackUrl,
                @JsonProperty("variables") Map<String, Object> variables) {
            this.processKey = processKey;
            this.businessKey = businessKey;
            this.callbackUrl = callbackUrl;
            this.variables = variables;
        }

        public StartInstanceReq(String processKey, String businessKey, Map<String, Object> variables) {
            this(processKey, businessKey, null, variables);
        }

        @JsonProperty("processKey") public String getProcessKey() { return processKey; }
        @JsonProperty("businessKey") public String getBusinessKey() { return businessKey; }
        @JsonProperty("callbackUrl") public String getCallbackUrl() { return callbackUrl; }
        @JsonProperty("variables") public Map<String, Object> getVariables() { return variables; }

        @JsonIgnore public String processKey() { return processKey; }
        @JsonIgnore public String businessKey() { return businessKey; }
        @JsonIgnore public String callbackUrl() { return callbackUrl; }
        @JsonIgnore public Map<String, Object> variables() { return variables; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof StartInstanceReq)) return false;
            StartInstanceReq that = (StartInstanceReq) o;
            return Objects.equals(processKey, that.processKey)
                    && Objects.equals(businessKey, that.businessKey)
                    && Objects.equals(callbackUrl, that.callbackUrl)
                    && Objects.equals(variables, that.variables);
        }

        @Override
        public int hashCode() {
            return Objects.hash(processKey, businessKey, callbackUrl, variables);
        }

        @Override
        public String toString() {
            return "StartInstanceReq{processKey='" + processKey + "', businessKey='" + businessKey
                    + "', callbackUrl='" + callbackUrl + "', variables=" + variables + '}';
        }
    }

    /**
     * 办理（完成）任务请求体（{@code POST /api/open/tasks/{taskId}/complete}）。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class CompleteTaskReq {
        private final String message;
        private final Map<String, Object> variables;
        private final List<String> ccUsers;

        @JsonCreator
        public CompleteTaskReq(
                @JsonProperty("message") String message,
                @JsonProperty("variables") Map<String, Object> variables,
                @JsonProperty("ccUsers") List<String> ccUsers) {
            this.message = message;
            this.variables = variables;
            this.ccUsers = ccUsers;
        }

        public CompleteTaskReq(String message, Map<String, Object> variables) {
            this(message, variables, null);
        }

        @JsonProperty("message") public String getMessage() { return message; }
        @JsonProperty("variables") public Map<String, Object> getVariables() { return variables; }
        @JsonProperty("ccUsers") public List<String> getCcUsers() { return ccUsers; }

        @JsonIgnore public String message() { return message; }
        @JsonIgnore public Map<String, Object> variables() { return variables; }
        @JsonIgnore public List<String> ccUsers() { return ccUsers; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CompleteTaskReq)) return false;
            CompleteTaskReq that = (CompleteTaskReq) o;
            return Objects.equals(message, that.message)
                    && Objects.equals(variables, that.variables)
                    && Objects.equals(ccUsers, that.ccUsers);
        }

        @Override
        public int hashCode() {
            return Objects.hash(message, variables, ccUsers);
        }

        @Override
        public String toString() {
            return "CompleteTaskReq{message='" + message + "', variables=" + variables + ", ccUsers=" + ccUsers + '}';
        }
    }

    /**
     * 退回任务请求体（{@code POST /api/open/tasks/{taskId}/return}）。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class ReturnTaskReq {
        private final String toKey;
        private final String reason;

        @JsonCreator
        public ReturnTaskReq(
                @JsonProperty("toKey") String toKey,
                @JsonProperty("reason") String reason) {
            this.toKey = toKey;
            this.reason = reason;
        }

        @JsonProperty("toKey") public String getToKey() { return toKey; }
        @JsonProperty("reason") public String getReason() { return reason; }

        @JsonIgnore public String toKey() { return toKey; }
        @JsonIgnore public String reason() { return reason; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ReturnTaskReq)) return false;
            ReturnTaskReq that = (ReturnTaskReq) o;
            return Objects.equals(toKey, that.toKey) && Objects.equals(reason, that.reason);
        }

        @Override
        public int hashCode() {
            return Objects.hash(toKey, reason);
        }

        @Override
        public String toString() {
            return "ReturnTaskReq{toKey='" + toKey + "', reason='" + reason + "'}";
        }
    }

    /**
     * 任务加签请求体（{@code POST /api/open/tasks/{taskId}/sign}）。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class SignTaskReq {
        private final String type;
        private final List<String> users;
        private final String reason;

        @JsonCreator
        public SignTaskReq(
                @JsonProperty("type") String type,
                @JsonProperty("users") List<String> users,
                @JsonProperty("reason") String reason) {
            this.type = type;
            this.users = users;
            this.reason = reason;
        }

        @JsonProperty("type") public String getType() { return type; }
        @JsonProperty("users") public List<String> getUsers() { return users; }
        @JsonProperty("reason") public String getReason() { return reason; }

        @JsonIgnore public String type() { return type; }
        @JsonIgnore public List<String> users() { return users; }
        @JsonIgnore public String reason() { return reason; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SignTaskReq)) return false;
            SignTaskReq that = (SignTaskReq) o;
            return Objects.equals(type, that.type)
                    && Objects.equals(users, that.users)
                    && Objects.equals(reason, that.reason);
        }

        @Override
        public int hashCode() {
            return Objects.hash(type, users, reason);
        }

        @Override
        public String toString() {
            return "SignTaskReq{type='" + type + "', users=" + users + ", reason='" + reason + "'}";
        }
    }

    /**
     * 手动抄送请求体（{@code POST /api/open/instances/{processInstanceId}/cc}）。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class CcReq {
        private final List<String> users;
        private final String reason;

        @JsonCreator
        public CcReq(
                @JsonProperty("users") List<String> users,
                @JsonProperty("reason") String reason) {
            this.users = users;
            this.reason = reason;
        }

        @JsonProperty("users") public List<String> getUsers() { return users; }
        @JsonProperty("reason") public String getReason() { return reason; }

        @JsonIgnore public List<String> users() { return users; }
        @JsonIgnore public String reason() { return reason; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CcReq)) return false;
            CcReq that = (CcReq) o;
            return Objects.equals(users, that.users) && Objects.equals(reason, that.reason);
        }

        @Override
        public int hashCode() {
            return Objects.hash(users, reason);
        }

        @Override
        public String toString() {
            return "CcReq{users=" + users + ", reason='" + reason + "'}";
        }
    }

    // ================= 常用响应体 =================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class ApplyResult {
        private final String applyNo;
        private final String status;
        private final String processInstanceId;

        @JsonCreator
        public ApplyResult(
                @JsonProperty("applyNo") String applyNo,
                @JsonProperty("status") String status,
                @JsonProperty("processInstanceId") String processInstanceId) {
            this.applyNo = applyNo;
            this.status = status;
            this.processInstanceId = processInstanceId;
        }

        @JsonProperty("applyNo") public String getApplyNo() { return applyNo; }
        @JsonProperty("status") public String getStatus() { return status; }
        @JsonProperty("processInstanceId") public String getProcessInstanceId() { return processInstanceId; }

        @JsonIgnore public String applyNo() { return applyNo; }
        @JsonIgnore public String status() { return status; }
        @JsonIgnore public String processInstanceId() { return processInstanceId; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ApplyResult)) return false;
            ApplyResult that = (ApplyResult) o;
            return Objects.equals(applyNo, that.applyNo)
                    && Objects.equals(status, that.status)
                    && Objects.equals(processInstanceId, that.processInstanceId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(applyNo, status, processInstanceId);
        }

        @Override
        public String toString() {
            return "ApplyResult{applyNo='" + applyNo + "', status='" + status
                    + "', processInstanceId='" + processInstanceId + "'}";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class ApplyStatus {
        private final String applyNo;
        private final String status;
        private final String systemCode;
        private final String env;
        private final String tenantId;
        private final String decidedAt;

        @JsonCreator
        public ApplyStatus(
                @JsonProperty("applyNo") String applyNo,
                @JsonProperty("status") String status,
                @JsonProperty("systemCode") String systemCode,
                @JsonProperty("env") String env,
                @JsonProperty("tenantId") String tenantId,
                @JsonProperty("decidedAt") String decidedAt) {
            this.applyNo = applyNo;
            this.status = status;
            this.systemCode = systemCode;
            this.env = env;
            this.tenantId = tenantId;
            this.decidedAt = decidedAt;
        }

        @JsonProperty("applyNo") public String getApplyNo() { return applyNo; }
        @JsonProperty("status") public String getStatus() { return status; }
        @JsonProperty("systemCode") public String getSystemCode() { return systemCode; }
        @JsonProperty("env") public String getEnv() { return env; }
        @JsonProperty("tenantId") public String getTenantId() { return tenantId; }
        @JsonProperty("decidedAt") public String getDecidedAt() { return decidedAt; }

        @JsonIgnore public String applyNo() { return applyNo; }
        @JsonIgnore public String status() { return status; }
        @JsonIgnore public String systemCode() { return systemCode; }
        @JsonIgnore public String env() { return env; }
        @JsonIgnore public String tenantId() { return tenantId; }
        @JsonIgnore public String decidedAt() { return decidedAt; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ApplyStatus)) return false;
            ApplyStatus that = (ApplyStatus) o;
            return Objects.equals(applyNo, that.applyNo)
                    && Objects.equals(status, that.status)
                    && Objects.equals(systemCode, that.systemCode)
                    && Objects.equals(env, that.env)
                    && Objects.equals(tenantId, that.tenantId)
                    && Objects.equals(decidedAt, that.decidedAt);
        }

        @Override
        public int hashCode() {
            return Objects.hash(applyNo, status, systemCode, env, tenantId, decidedAt);
        }

        @Override
        public String toString() {
            return "ApplyStatus{applyNo='" + applyNo + "', status='" + status
                    + "', systemCode='" + systemCode + "', env='" + env
                    + "', tenantId='" + tenantId + "', decidedAt='" + decidedAt + "'}";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class StartResult {
        private final String engine;
        private final String tenantId;
        private final String processKey;
        private final String businessKey;
        private final String processInstanceId;
        private final String definitionId;

        @JsonCreator
        public StartResult(
                @JsonProperty("engine") String engine,
                @JsonProperty("tenantId") String tenantId,
                @JsonProperty("processKey") String processKey,
                @JsonProperty("businessKey") String businessKey,
                @JsonProperty("processInstanceId") String processInstanceId,
                @JsonProperty("definitionId") String definitionId) {
            this.engine = engine;
            this.tenantId = tenantId;
            this.processKey = processKey;
            this.businessKey = businessKey;
            this.processInstanceId = processInstanceId;
            this.definitionId = definitionId;
        }

        @JsonProperty("engine") public String getEngine() { return engine; }
        @JsonProperty("tenantId") public String getTenantId() { return tenantId; }
        @JsonProperty("processKey") public String getProcessKey() { return processKey; }
        @JsonProperty("businessKey") public String getBusinessKey() { return businessKey; }
        @JsonProperty("processInstanceId") public String getProcessInstanceId() { return processInstanceId; }
        @JsonProperty("definitionId") public String getDefinitionId() { return definitionId; }

        @JsonIgnore public String engine() { return engine; }
        @JsonIgnore public String tenantId() { return tenantId; }
        @JsonIgnore public String processKey() { return processKey; }
        @JsonIgnore public String businessKey() { return businessKey; }
        @JsonIgnore public String processInstanceId() { return processInstanceId; }
        @JsonIgnore public String definitionId() { return definitionId; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof StartResult)) return false;
            StartResult that = (StartResult) o;
            return Objects.equals(engine, that.engine)
                    && Objects.equals(tenantId, that.tenantId)
                    && Objects.equals(processKey, that.processKey)
                    && Objects.equals(businessKey, that.businessKey)
                    && Objects.equals(processInstanceId, that.processInstanceId)
                    && Objects.equals(definitionId, that.definitionId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(engine, tenantId, processKey, businessKey, processInstanceId, definitionId);
        }

        @Override
        public String toString() {
            return "StartResult{engine='" + engine + "', tenantId='" + tenantId
                    + "', processKey='" + processKey + "', businessKey='" + businessKey
                    + "', processInstanceId='" + processInstanceId + "', definitionId='" + definitionId + "'}";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class CurrentNode {
        private final String taskId;
        private final String key;
        private final String name;
        private final String assignee;

        @JsonCreator
        public CurrentNode(
                @JsonProperty("taskId") String taskId,
                @JsonProperty("key") String key,
                @JsonProperty("name") String name,
                @JsonProperty("assignee") String assignee) {
            this.taskId = taskId;
            this.key = key;
            this.name = name;
            this.assignee = assignee;
        }

        @JsonProperty("taskId") public String getTaskId() { return taskId; }
        @JsonProperty("key") public String getKey() { return key; }
        @JsonProperty("name") public String getName() { return name; }
        @JsonProperty("assignee") public String getAssignee() { return assignee; }

        @JsonIgnore public String taskId() { return taskId; }
        @JsonIgnore public String key() { return key; }
        @JsonIgnore public String name() { return name; }
        @JsonIgnore public String assignee() { return assignee; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CurrentNode)) return false;
            CurrentNode that = (CurrentNode) o;
            return Objects.equals(taskId, that.taskId)
                    && Objects.equals(key, that.key)
                    && Objects.equals(name, that.name)
                    && Objects.equals(assignee, that.assignee);
        }

        @Override
        public int hashCode() {
            return Objects.hash(taskId, key, name, assignee);
        }

        @Override
        public String toString() {
            return "CurrentNode{taskId='" + taskId + "', key='" + key
                    + "', name='" + name + "', assignee='" + assignee + "'}";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class InstanceInfo {
        private final String engine;
        private final String tenantId;
        private final String processInstanceId;
        private final String processKey;
        private final String processName;
        private final String businessKey;
        private final String startUser;
        private final boolean running;
        private final String status;
        private final Boolean approved;
        private final List<CurrentNode> currentNodes;
        private final String callbackStatus;
        private final String finishedAt;
        private final String createdAt;

        @JsonCreator
        public InstanceInfo(
                @JsonProperty("engine") String engine,
                @JsonProperty("tenantId") String tenantId,
                @JsonProperty("processInstanceId") String processInstanceId,
                @JsonProperty("processKey") String processKey,
                @JsonProperty("processName") String processName,
                @JsonProperty("businessKey") String businessKey,
                @JsonProperty("startUser") String startUser,
                @JsonProperty("running") boolean running,
                @JsonProperty("status") String status,
                @JsonProperty("approved") Boolean approved,
                @JsonProperty("currentNodes") List<CurrentNode> currentNodes,
                @JsonProperty("callbackStatus") String callbackStatus,
                @JsonProperty("finishedAt") String finishedAt,
                @JsonProperty("createdAt") String createdAt) {
            this.engine = engine;
            this.tenantId = tenantId;
            this.processInstanceId = processInstanceId;
            this.processKey = processKey;
            this.processName = processName;
            this.businessKey = businessKey;
            this.startUser = startUser;
            this.running = running;
            this.status = status;
            this.approved = approved;
            this.currentNodes = currentNodes;
            this.callbackStatus = callbackStatus;
            this.finishedAt = finishedAt;
            this.createdAt = createdAt;
        }

        @JsonProperty("engine") public String getEngine() { return engine; }
        @JsonProperty("tenantId") public String getTenantId() { return tenantId; }
        @JsonProperty("processInstanceId") public String getProcessInstanceId() { return processInstanceId; }
        @JsonProperty("processKey") public String getProcessKey() { return processKey; }
        @JsonProperty("processName") public String getProcessName() { return processName; }
        @JsonProperty("businessKey") public String getBusinessKey() { return businessKey; }
        @JsonProperty("startUser") public String getStartUser() { return startUser; }
        @JsonProperty("running") public boolean isRunning() { return running; }
        @JsonProperty("status") public String getStatus() { return status; }
        @JsonProperty("approved") public Boolean getApproved() { return approved; }
        @JsonProperty("currentNodes") public List<CurrentNode> getCurrentNodes() { return currentNodes; }
        @JsonProperty("callbackStatus") public String getCallbackStatus() { return callbackStatus; }
        @JsonProperty("finishedAt") public String getFinishedAt() { return finishedAt; }
        @JsonProperty("createdAt") public String getCreatedAt() { return createdAt; }

        @JsonIgnore public String engine() { return engine; }
        @JsonIgnore public String tenantId() { return tenantId; }
        @JsonIgnore public String processInstanceId() { return processInstanceId; }
        @JsonIgnore public String processKey() { return processKey; }
        @JsonIgnore public String processName() { return processName; }
        @JsonIgnore public String businessKey() { return businessKey; }
        @JsonIgnore public String startUser() { return startUser; }
        @JsonIgnore public boolean running() { return running; }
        @JsonIgnore public String status() { return status; }
        @JsonIgnore public Boolean approved() { return approved; }
        @JsonIgnore public List<CurrentNode> currentNodes() { return currentNodes; }
        @JsonIgnore public String callbackStatus() { return callbackStatus; }
        @JsonIgnore public String finishedAt() { return finishedAt; }
        @JsonIgnore public String createdAt() { return createdAt; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof InstanceInfo)) return false;
            InstanceInfo that = (InstanceInfo) o;
            return running == that.running
                    && Objects.equals(engine, that.engine)
                    && Objects.equals(tenantId, that.tenantId)
                    && Objects.equals(processInstanceId, that.processInstanceId)
                    && Objects.equals(processKey, that.processKey)
                    && Objects.equals(processName, that.processName)
                    && Objects.equals(businessKey, that.businessKey)
                    && Objects.equals(startUser, that.startUser)
                    && Objects.equals(status, that.status)
                    && Objects.equals(approved, that.approved)
                    && Objects.equals(currentNodes, that.currentNodes)
                    && Objects.equals(callbackStatus, that.callbackStatus)
                    && Objects.equals(finishedAt, that.finishedAt)
                    && Objects.equals(createdAt, that.createdAt);
        }

        @Override
        public int hashCode() {
            return Objects.hash(engine, tenantId, processInstanceId, processKey, processName, businessKey,
                    startUser, running, status, approved, currentNodes, callbackStatus, finishedAt, createdAt);
        }

        @Override
        public String toString() {
            return "InstanceInfo{engine='" + engine + "', tenantId='" + tenantId
                    + "', processInstanceId='" + processInstanceId + "', processKey='" + processKey
                    + "', processName='" + processName + "', businessKey='" + businessKey
                    + "', startUser='" + startUser + "', running=" + running + ", status='" + status
                    + "', approved=" + approved + ", currentNodes=" + currentNodes
                    + ", callbackStatus='" + callbackStatus + "', finishedAt='" + finishedAt
                    + "', createdAt='" + createdAt + "'}";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class ReturnableNode {
        private final String key;
        private final String name;

        @JsonCreator
        public ReturnableNode(
                @JsonProperty("key") String key,
                @JsonProperty("name") String name) {
            this.key = key;
            this.name = name;
        }

        @JsonProperty("key") public String getKey() { return key; }
        @JsonProperty("name") public String getName() { return name; }

        @JsonIgnore public String key() { return key; }
        @JsonIgnore public String name() { return name; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ReturnableNode)) return false;
            ReturnableNode that = (ReturnableNode) o;
            return Objects.equals(key, that.key) && Objects.equals(name, that.name);
        }

        @Override
        public int hashCode() {
            return Objects.hash(key, name);
        }

        @Override
        public String toString() {
            return "ReturnableNode{key='" + key + "', name='" + name + "'}";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class DeployResult {
        private final String deploymentId;
        private final String definitionId;
        private final int version;
        private final String tenantId;

        @JsonCreator
        public DeployResult(
                @JsonProperty("deploymentId") String deploymentId,
                @JsonProperty("definitionId") String definitionId,
                @JsonProperty("version") int version,
                @JsonProperty("tenantId") String tenantId) {
            this.deploymentId = deploymentId;
            this.definitionId = definitionId;
            this.version = version;
            this.tenantId = tenantId;
        }

        @JsonProperty("deploymentId") public String getDeploymentId() { return deploymentId; }
        @JsonProperty("definitionId") public String getDefinitionId() { return definitionId; }
        @JsonProperty("version") public int getVersion() { return version; }
        @JsonProperty("tenantId") public String getTenantId() { return tenantId; }

        @JsonIgnore public String deploymentId() { return deploymentId; }
        @JsonIgnore public String definitionId() { return definitionId; }
        @JsonIgnore public int version() { return version; }
        @JsonIgnore public String tenantId() { return tenantId; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DeployResult)) return false;
            DeployResult that = (DeployResult) o;
            return version == that.version
                    && Objects.equals(deploymentId, that.deploymentId)
                    && Objects.equals(definitionId, that.definitionId)
                    && Objects.equals(tenantId, that.tenantId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(deploymentId, definitionId, version, tenantId);
        }

        @Override
        public String toString() {
            return "DeployResult{deploymentId='" + deploymentId + "', definitionId='" + definitionId
                    + "', version=" + version + ", tenantId='" + tenantId + "'}";
        }
    }
}
