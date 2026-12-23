package cn.axuu.flowkit.flowable.open.dto;

import cn.axuu.flowkit.flowable.open.security.OpenOrgMode;
import cn.axuu.flowkit.flowable.open.security.OpenScopes;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 开放接口请求体定义（Java record + OpenAPI 3 注解）。
 * <p>
 * 仅用于明确 HTTP 入参结构与 Swagger 文档；JSON 键名与原有 {@code Map} 完全一致，
 * 所有记录均启用 {@code ignoreUnknown = true} 以保持向前兼容。
 */
public final class OpenRequests {
    private OpenRequests() {
    }

    /**
     * 提交接入申请请求体（{@code POST /api/open/access-applications}）。
     *
     * @param systemCode  接入系统唯一编码（必填），与 {@code env} 共同作为数据隔离边界
     * @param systemName  接入系统名称（必填）
     * @param clients     申请放行的调用端列表（必填，非空）：{@code web} / {@code app} / {@code server}
     * @param actions     申请放行的动作权限列表（必填，非空），取值见 {@link OpenScopes#ALL}
     * @param reason      接入用途与申请说明（必填）
     * @param owner       系统负责人账号（必填）；当 {@code flowkit.open.strict-identity=true} 时需为引擎已存在用户
     * @param callbackUrl 回调地址（选填，仅支持 {@code http://} 或 {@code https://}）；审批结果与未单独指定回调的业务实例办结通知均 POST 到此地址
     * @param env            目标环境（必填）：{@code dev} / {@code test} / {@code prod}；同一 {@code (systemCode, env)} 不可同时存在两条审批中的申请
     * @param tenantId       可选绑定的引擎租户编码（选填，最长 32 字符；当 {@code orgMode=SELF_MANAGED} 时强制绑定为 {@code systemCode}；留空表示使用公共/无租户流程定义）
     * @param orgMode        组织架构模式（选填，默认 {@link OpenOrgMode#PUBLIC_OA}=复用公司公共人事 OA，禁止申请 {@code org:sync}；{@link OpenOrgMode#SELF_MANAGED}=在引擎内建表自维护独立组织并强制绑定 {@code tenantId=systemCode}，自动开通 {@code org:sync}/{@code org:query}）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenAccessApplyReq", description = "提交接入申请请求体",
            requiredProperties = {"systemCode", "systemName", "clients", "actions", "reason", "owner", "env"})
    public record AccessApplyReq(
            @Schema(description = "接入系统唯一编码（与 env 共同决定数据隔离边界；orgMode=SELF_MANAGED 时强制作为 tenantId，长度须 <= 32）", example = "crm", requiredMode = Schema.RequiredMode.REQUIRED)
            String systemCode,
            @Schema(description = "接入系统中文名称", example = "客户管理系统", requiredMode = Schema.RequiredMode.REQUIRED)
            String systemName,
            @ArraySchema(
                    minItems = 1,
                    arraySchema = @Schema(description = "申请放行的调用端列表（非空）", example = "[\"web\",\"server\"]", requiredMode = Schema.RequiredMode.REQUIRED),
                    schema = @Schema(allowableValues = {"web", "app", "server"}, example = "server"))
            List<String> clients,
            @ArraySchema(
                    minItems = 1,
                    arraySchema = @Schema(description = "申请放行的动作权限列表（非空）", example = "[\"instance:start\",\"instance:query\",\"task:query\",\"task:complete\"]", requiredMode = Schema.RequiredMode.REQUIRED),
                    schema = @Schema(allowableValues = {
                            "instance:start", "instance:query", "instance:withdraw", "instance:variable",
                            "task:query", "task:claim", "task:complete", "task:return",
                            "task:transfer", "task:delegate", "task:sign", "task:urge", "task:cc",
                            "org:sync", "org:query"
                    }, example = "instance:start"))
            List<String> actions,
            @Schema(description = "接入用途与申请说明", example = "请假与合同审批接入", requiredMode = Schema.RequiredMode.REQUIRED)
            String reason,
            @Schema(description = "负责人账号（strict-identity=true 时须为引擎已存在用户）", example = "admin", requiredMode = Schema.RequiredMode.REQUIRED)
            String owner,
            @Schema(description = "审批结果及默认业务办结回调地址（选填，仅支持 http:// 或 https://）", example = "http://localhost:10084/api/biz/hooks/flowkit")
            String callbackUrl,
            @Schema(description = "目标环境", allowableValues = {"dev", "test", "prod"}, example = "dev", requiredMode = Schema.RequiredMode.REQUIRED)
            String env,
            @Schema(description = "可选绑定的引擎租户编码（最长 32 字符；orgMode=SELF_MANAGED 时自动且强制等于 systemCode；留空表示公共流程）", example = "crm")
            String tenantId,
            @Schema(description = "组织架构模式（PUBLIC_OA=默认复用公司公共人事 OA，禁止 org:sync；SELF_MANAGED=在引擎内建表自维护组织并强制绑定 tenantId=systemCode，自动开通 org:sync/org:query）", allowableValues = {"PUBLIC_OA", "SELF_MANAGED"}, defaultValue = "PUBLIC_OA", example = "PUBLIC_OA")
            OpenOrgMode orgMode) {

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("systemCode", systemCode);
            m.put("systemName", systemName);
            m.put("clients", clients);
            m.put("actions", actions);
            m.put("reason", reason);
            m.put("owner", owner);
            m.put("callbackUrl", callbackUrl);
            m.put("env", env);
            m.put("tenantId", tenantId);
            m.put("orgMode", (orgMode == null ? OpenOrgMode.PUBLIC_OA : orgMode).name());
            return m;
        }
    }

    /**
     * 发起流程实例请求体（{@code POST /api/open/instances/start}）。
     *
     * @param processKey  已部署且处于激活状态的流程定义 key（必填），自动取最新版本
     * @param businessKey 业务单据号（必填），在当前 {@code (systemCode, env)} 下用于查询与隔离
     * @param callbackUrl 本实例专属办结回调地址（选填，仅支持 {@code http://} 或 {@code https://}）；不传则继承授权申请时填写的默认回调地址
     * @param variables   初始流程变量（选填）；系统会自动附加内部变量 {@code _flowkit_start_by} 与 {@code _flowkit_system}
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenStartInstanceReq", description = "发起流程实例请求体")
    public record StartInstanceReq(
            @Schema(description = "已部署且激活的流程定义 key（自动取最新版本）", example = "leave", requiredMode = Schema.RequiredMode.REQUIRED)
            String processKey,
            @Schema(description = "业务单据号（用于后续按单号查询）", example = "LEAVE-1001", requiredMode = Schema.RequiredMode.REQUIRED)
            String businessKey,
            @Schema(description = "本实例专属办结回调地址（选填，http/https；不传则继承授权默认回调地址）", example = "http://localhost:10084/api/biz/hooks/flowkit")
            String callbackUrl,
            @Schema(description = "初始流程变量键值对（选填）", example = "{\"days\":3,\"reason\":\"年假\"}")
            Map<String, Object> variables,
            @Schema(description = "可选：按节点 taskDefinitionKey 预指定各节点处理人（值支持单账号、role:角色码或账号列表；自动写入变量 nodeAssignees 并供 BPMN 表达式 ${nodeAssignees.xxx} 或自动回填使用）",
                    example = "{\"deptApprove\":\"zhang\",\"financeApprove\":[\"li\",\"wang\"]}")
            Map<String, Object> nodeAssignees) {

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("processKey", processKey);
            m.put("businessKey", businessKey);
            m.put("callbackUrl", callbackUrl);
            m.put("variables", variables);
            if (nodeAssignees != null) m.put("nodeAssignees", nodeAssignees);
            return m;
        }
    }

    /**
     * 写入流程变量请求体（{@code PUT /api/open/instances/{processInstanceId}/variables}）。
     * <p>
     * 服务端同时兼容标准包装格式 {@code {"variables": {...}}} 与扁平直传格式 {@code {"amount": 500}}。
     *
     * @param variables 待写入或覆盖的流程变量键值对（非空）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenSetVariablesReq", description = "写入流程变量请求体（同时兼容扁平 JSON 直传）")
    public record SetVariablesReq(
            @Schema(description = "待写入或覆盖的流程变量键值对（非空）", example = "{\"amount\":500,\"urgent\":true}", requiredMode = Schema.RequiredMode.REQUIRED)
            Map<String, Object> variables) {
    }

    /**
     * 办理（完成）任务请求体（{@code POST /api/open/tasks/{taskId}/complete}）。
     *
     * @param message   审批意见/备注（选填）
     * @param variables 随本次办理提交的流程变量（选填）；审批通过/驳回建议通过变量（如 {@code approved=true/false}）传递
     * @param ccUsers   本次办理同步抄送的用户账号列表（选填）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenCompleteTaskReq", description = "办理（完成）任务请求体")
    public record CompleteTaskReq(
            @Schema(description = "审批意见（选填）", example = "同意申请")
            String message,
            @Schema(description = "随办理提交的流程变量（选填，例如 approved=true/false）", example = "{\"approved\":true}")
            Map<String, Object> variables,
            @ArraySchema(
                    arraySchema = @Schema(description = "同步抄送的用户账号列表（选填）", example = "[\"li\",\"wang\"]"),
                    schema = @Schema(example = "li"))
            List<String> ccUsers,
            @Schema(description = "可选：审批后按节点 key 动态指定或覆盖后续节点处理人（如 {\"financeApprove\":\"wang\"}）",
                    example = "{\"financeApprove\":\"wang\"}")
            Map<String, Object> nextNodeAssignees,
            @ArraySchema(
                    arraySchema = @Schema(description = "可选：直接指定即将产生的下一节点处理人（单人设为 assignee，多人设为候选人；支持 role:角色码）", example = "[\"wang\"]"),
                    schema = @Schema(example = "wang"))
            List<String> nextAssignees) {

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("message", message);
            m.put("variables", variables);
            m.put("ccUsers", ccUsers);
            if (nextNodeAssignees != null) m.put("nextNodeAssignees", nextNodeAssignees);
            if (nextAssignees != null) m.put("nextAssignees", nextAssignees);
            return m;
        }
    }

    /**
     * 退回任务请求体（{@code POST /api/open/tasks/{taskId}/return}）。
     *
     * @param toKey  目标上游用户任务节点 key（必填，不可为当前节点；建议先调 {@code GET /api/open/tasks/{taskId}/returnable-nodes} 获取）
     * @param reason 退回原因（选填，会写入审批意见并通知发起人）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenReturnTaskReq", description = "退回任务请求体")
    public record ReturnTaskReq(
            @Schema(description = "目标上游用户任务节点 key（不可为当前节点，需沿顺序流可达当前节点）", example = "t1", requiredMode = Schema.RequiredMode.REQUIRED)
            String toKey,
            @Schema(description = "退回原因（选填）", example = "请补充附件材料")
            String reason) {

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("toKey", toKey);
            m.put("reason", reason);
            return m;
        }
    }

    /**
     * 指定目标用户请求体（用于任务转办 {@code transfer} / 委派 {@code delegate}）。
     *
     * @param to 目标办理人账号（必填）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenTargetUserReq", description = "指定目标办理人请求体")
    public record TargetUserReq(
            @Schema(description = "目标用户账号", example = "wang", requiredMode = Schema.RequiredMode.REQUIRED)
            String to) {

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("to", to);
            return m;
        }
    }

    /**
     * 任务加签请求体（{@code POST /api/open/tasks/{taskId}/sign}）。
     *
     * @param type   加签类型（选填，默认 {@code before}）：{@code before}=前加签（全部办完后回到原办理人），{@code after}=后加签（全部办完后自动完成父任务）；同一父任务不可混用
     * @param users  被加签人账号列表（必填，非空；会自动忽略当前父任务办理人本人，去重/剔除后至少需剩 1 人）
     * @param reason 加签说明（选填）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenSignTaskReq", description = "任务加签请求体", requiredProperties = {"users"})
    public record SignTaskReq(
            @Schema(description = "加签类型（默认 before）：before=前加签，after=后加签；同一父任务活跃加签不可混用",
                    allowableValues = {"before", "after"}, defaultValue = "before", example = "before")
            String type,
            @ArraySchema(
                    minItems = 1,
                    arraySchema = @Schema(description = "被加签人账号列表（非空；不能仅包含当前办理人本人）", example = "[\"li\",\"wang\"]", requiredMode = Schema.RequiredMode.REQUIRED),
                    schema = @Schema(example = "li"))
            List<String> users,
            @Schema(description = "加签说明（选填）", example = "请法务与财务先会签")
            String reason) {

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", type);
            m.put("users", users);
            m.put("reason", reason);
            return m;
        }
    }

    /**
     * 手动抄送请求体（{@code POST /api/open/instances/{processInstanceId}/cc}）。
     *
     * @param users  被抄送人账号列表（必填，非空，服务端自动去重）
     * @param reason 抄送说明（选填，最长保留 500 字符）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenCcReq", description = "流程手动抄送请求体", requiredProperties = {"users"})
    public record CcReq(
            @ArraySchema(
                    minItems = 1,
                    arraySchema = @Schema(description = "被抄送人账号列表（非空，自动去重）", example = "[\"boss\",\"fin1\"]", requiredMode = Schema.RequiredMode.REQUIRED),
                    schema = @Schema(example = "boss"))
            List<String> users,
            @Schema(description = "抄送说明（选填）", example = "请知悉审批进展")
            String reason) {

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("users", users);
            m.put("reason", reason);
            return m;
        }
    }

    /**
     * 绑定接入审批流程请求体（{@code PUT /api/open/admin/binding}）。
     *
     * @param processKey 已部署且处于激活状态的接入审批流程定义 key（必填）；其末节点办理时须写入变量 {@code approved=true/false}
     * @param remark     绑定备注（选填）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenSaveBindingReq", description = "保存接入审批流程绑定请求体")
    public record SaveBindingReq(
            @Schema(description = "已部署且激活的接入审批流程 key（末节点须写入 approved=true/false）", example = "open_access_approval", requiredMode = Schema.RequiredMode.REQUIRED)
            String processKey,
            @Schema(description = "备注说明（选填）", example = "默认接入发码审批流")
            String remark) {
    }

    /**
     * 管理员作废（撤销）在途实例请求体（{@code POST /api/open/admin/instances/{processInstanceId}/cancel}）。
     *
     * @param reason 作废原因（选填，默认「管理员撤销」）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenCancelInstanceReq", description = "管理员作废流程实例请求体")
    public record CancelInstanceReq(
            @Schema(description = "作废原因（选填，默认「管理员撤销」）", example = "业务单据作废，管理员强制终止")
            String reason) {
    }

    /**
     * 管理员原生 Java API 部署 BPMN 请求体（{@code POST /api/open/admin/deploy}，支持可选 {@code tenantId}）。
     *
     * @param name         部署名称（选填，默认取 {@code resourceName}）
     * @param tenantId     目标租户编码（选填，留空表示部署为公共/无租户定义）
     * @param resourceName BPMN 资源文件名（选填，默认 {@code process.bpmn20.xml}，须以 {@code .bpmn} 或 {@code .bpmn20.xml} 结尾）
     * @param xml          BPMN 2.0 XML 完整内容（必填）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "OpenDeployReq", description = "管理员部署 BPMN 请求体（支持可选 tenantId）")
    public record DeployReq(
            @Schema(description = "部署名称（选填）", example = "请假审批@leave")
            String name,
            @Schema(description = "目标租户编码（选填，留空表示公共定义）", example = "SUB-A")
            String tenantId,
            @Schema(description = "资源文件名（选填，默认 process.bpmn20.xml）", example = "leave.bpmn20.xml")
            String resourceName,
            @Schema(description = "BPMN 2.0 XML 内容", requiredMode = Schema.RequiredMode.REQUIRED)
            String xml) {
    }
}
