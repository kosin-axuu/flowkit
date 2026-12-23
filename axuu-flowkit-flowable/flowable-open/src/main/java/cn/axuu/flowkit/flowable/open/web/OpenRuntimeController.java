package cn.axuu.flowkit.flowable.open.web;

import cn.axuu.flowkit.flowable.open.dto.OpenRequests;
import cn.axuu.flowkit.flowable.open.security.OpenApiInterceptor;
import cn.axuu.flowkit.flowable.open.service.OpenRuntimeService;

import cn.axuu.flowkit.flowable.common.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 持授权码的开放运行接口（单引擎直调，路径不含 {@code engine}）。
 * <p>
 * 统一鉴权、动作权限校验与审计落库由 {@link OpenApiInterceptor} 完成。所有接口均须携带以下 3 个请求头：
 * <ul>
 *   <li>{@code X-FK-App}：应用授权码，格式 {@code fk_{8位前缀}_{密钥}}</li>
 *   <li>{@code X-FK-Client}：调用端标识（{@code web} / {@code app} / {@code server}），须已获得授权</li>
 *   <li>{@code X-FK-Operator}：当前业务操作人账号；{@code flowkit.open.strict-identity=true} 时会校验引擎用户存在性</li>
 * </ul>
 * 数据隔离：所有查询与操作均按授权码所属 {@code (systemCode, env)} 强隔离，无法跨系统或跨环境访问。
 * 鉴权失败返回 HTTP 401；业务校验失败返回 HTTP 400（{@code {"ok":false,"data":null,"error":"..."}}）。
 */
@Tag(name = "Open - 流程运行接口（Flowable）",
        description = "持授权码直调本引擎的流程实例与任务接口。所有接口必传请求头 X-FK-App、X-FK-Client、X-FK-Operator，按 (systemCode, env) 隔离。")
@RestController
@RequestMapping("/api/open")
public class OpenRuntimeController {
    private final OpenRuntimeService runtime;

    public OpenRuntimeController(OpenRuntimeService runtime) {
        this.runtime = runtime;
    }

    // ================= 实例 =================

    /**
     * 发起流程实例（自动取已部署且激活的最新版本）。
     * <p>
     * 所需权限：{@code instance:start}。
     * 若配置了回调地址（本次入参优先，否则继承授权默认 {@code callbackUrl}），实例办结后后台每 8 秒轮询检测
     * （发起 5 秒后生效），并 POST 推送 {@code event="process.completed"} 回调（失败最多重试 5 次）。
     *
     * @param idem 可选幂等键（请求头 {@code Idempotency-Key}，去首尾空格并截断至 64 字符，按授权维度隔离）；重复提交直接返回首次响应
     * @param body 发起参数，详见 {@link OpenRequests.StartInstanceReq}
     * @return {@code data} 包含 {@code engine}、{@code processKey}、{@code businessKey}、{@code processInstanceId}、{@code definitionId}
     */
    @Operation(
            summary = "发起流程实例",
            description = "所需权限：instance:start。按 processKey 启动已发布且激活的最新版本，并自动写入内部变量 _flowkit_start_by 与 _flowkit_system。"
                    + "传入 Idempotency-Key 可保证同授权下重复调用幂等返回首次结果。")
    @PostMapping("/instances/start")
    public ApiResponse<Object> start(
            @Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER,
                    description = "可选幂等键（按授权维度去重，最长 64 字符）；重复提交直接返回首次成功响应",
                    example = "crm-leave-1001")
            @RequestHeader(value = "Idempotency-Key", required = false) String idem,
            @RequestBody OpenRequests.StartInstanceReq body) {
        return ApiResponse.ok(runtime.start(idem, body == null ? Map.of() : body.toMap()));
    }

    /**
     * 按业务单号查询流程实例列表（按创建时间倒序）。
     * <p>
     * 所需权限：{@code instance:query}。仅返回当前 {@code (systemCode, env)} 发起的实例。
     *
     * @param businessKey 业务单据号（必填，精确匹配）
     * @return 实例列表，每项包含 {@code engine}、{@code processInstanceId}、{@code processKey}、{@code processName}、
     *         {@code businessKey}、{@code startUser}、{@code running}、{@code status}（{@code RUNNING}/{@code COMPLETED}）、
     *         {@code approved}（布尔或 null）、{@code currentNodes}（在办节点列表）、{@code callbackStatus}、{@code finishedAt}、{@code createdAt}
     */
    @Operation(
            summary = "按业务单号查询实例",
            description = "所需权限：instance:query。在当前 (systemCode, env) 下精确匹配 businessKey，按 id 倒序返回实例及当前在办节点 currentNodes。")
    @GetMapping("/instances")
    public ApiResponse<List<Map<String, Object>>> query(
            @Parameter(description = "业务单据号（精确匹配）", example = "LEAVE-1001", required = true)
            @RequestParam String businessKey) {
        return ApiResponse.ok(runtime.byBusinessKey(businessKey));
    }

    @Operation(
            summary = "分页查询本应用实例",
            description = "所需权限：instance:query。按当前 (systemCode, env) 分页查询业务流程实例。")
    @GetMapping("/instances/page")
    public ApiResponse<Map<String, Object>> pageInstances(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String businessKey) {
        return ApiResponse.ok(runtime.pageVisibleInstances(page, size, status, businessKey));
    }

    /**
     * 查询指定流程实例当前的在办任务列表（按创建时间升序）。
     * <p>
     * 所需权限：{@code task:query}。
     *
     * @param processInstanceId 流程实例 ID（必填，须归属当前系统与环境）
     * @return 任务列表，每项包含 {@code taskId}、{@code name}、{@code taskDefinitionKey}、{@code assignee}、
     *         {@code processInstanceId}、{@code processDefinitionId}、{@code parentTaskId}、{@code createTime}、{@code businessKey}
     */
    @Operation(
            summary = "查询实例当前任务",
            description = "所需权限：task:query。返回指定在途流程实例下的所有未办结任务，按创建时间升序排列。")
    @GetMapping("/instances/{processInstanceId}/tasks")
    public ApiResponse<List<Map<String, Object>>> instanceTasks(
            @Parameter(description = "流程实例 ID", required = true)
            @PathVariable String processInstanceId) {
        return ApiResponse.ok(runtime.tasksOf(processInstanceId));
    }

    /**
     * 查询流程实例的流转轨迹与审批意见（在途与已办结均支持）。
     * <p>
     * 所需权限：{@code instance:query}。
     *
     * @param processInstanceId 流程实例 ID（必填）
     * @return {@code data} 包含 {@code running}、{@code processInstanceId}、{@code businessKey}、{@code processName}、
     *         {@code startUser}、{@code activities}（历史节点列表）与 {@code comments}（审批意见列表）
     */
    @Operation(
            summary = "查询流程轨迹与审批意见",
            description = "所需权限：instance:query。返回实例基础信息、历史活动轨迹 activities（含起止时间与耗时）及审批意见 comments。")
    @GetMapping("/instances/{processInstanceId}/trace")
    public ApiResponse<Map<String, Object>> trace(
            @Parameter(description = "流程实例 ID", required = true)
            @PathVariable String processInstanceId) {
        return ApiResponse.ok(runtime.trace(processInstanceId));
    }

    /**
     * 读取流程实例变量（在途读运行时变量，已办结读历史变量，自动过滤 {@code _flowkit_*} 内部变量）。
     * <p>
     * 所需权限：{@code instance:query}。
     *
     * @param processInstanceId 流程实例 ID（必填）
     * @return 业务流程变量键值对
     */
    @Operation(
            summary = "读取流程变量",
            description = "所需权限：instance:query。在途实例读取运行时变量，已办结实例读取历史变量；自动剔除 _flowkit_ 前缀的内部变量。")
    @GetMapping("/instances/{processInstanceId}/variables")
    public ApiResponse<Map<String, Object>> getVariables(
            @Parameter(description = "流程实例 ID", required = true)
            @PathVariable String processInstanceId) {
        return ApiResponse.ok(runtime.getVariables(processInstanceId));
    }

    /**
     * 写入或覆盖在途流程实例的变量（已办结实例禁止修改）。
     * <p>
     * 所需权限：{@code instance:variable}。
     * 同时兼容标准包装格式 {@code {"variables": {"amount": 500}}} 与扁平直传格式 {@code {"amount": 500}}。
     *
     * @param processInstanceId 流程实例 ID（必填，须处于运行中）
     * @param body              待写入变量（包装在 {@code variables} 字段内或扁平直传，至少 1 个键值对）
     * @return 写入后完整的业务流程变量（已过滤 {@code _flowkit_*}）
     */
    @Operation(
            summary = "写入/覆盖流程变量",
            description = "所需权限：instance:variable。仅允许修改在途实例变量；同时兼容 {\"variables\":{...}} 与扁平 {...} 两种请求体格式。返回更新后的全部业务变量。")
    @PutMapping("/instances/{processInstanceId}/variables")
    public ApiResponse<Map<String, Object>> setVariables(
            @Parameter(description = "流程实例 ID（须在途）", required = true)
            @PathVariable String processInstanceId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    description = "待写入变量（支持 variables 包装格式或扁平 JSON 直传）",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = OpenRequests.SetVariablesReq.class),
                            examples = {
                                    @ExampleObject(name = "标准包装格式", value = "{\"variables\":{\"amount\":500,\"urgent\":true}}"),
                                    @ExampleObject(name = "扁平直传格式", value = "{\"amount\":500,\"urgent\":true}")
                            }))
            @RequestBody Map<String, Object> body) {
        return ApiResponse.ok(runtime.setVariables(processInstanceId, body));
    }

    /**
     * 撤回本人在该实例上最近办结的节点。
     * <p>
     * 所需权限：{@code instance:withdraw}。
     * 仅在以下条件同时满足时允许撤回：当前 {@code X-FK-Operator} 在该实例有已办结任务、当前所有在办任务均<strong>无人认领</strong>、
     * 且本人原节点沿 BPMN 顺序流可达当前在办节点。如需管理员强制作废在途实例，请走 {@code POST /api/open/admin/instances/{pid}/cancel}。
     *
     * @param processInstanceId 流程实例 ID（必填）
     */
    @Operation(
            summary = "撤回已办节点",
            description = "所需权限：instance:withdraw。将流程退回至当前操作人(X-FK-Operator)最近办结的节点；要求所有后继在办任务尚未被任何人认领且沿顺序流可达。")
    @PostMapping("/instances/{processInstanceId}/withdraw")
    public ApiResponse<Void> withdraw(
            @Parameter(description = "流程实例 ID", required = true)
            @PathVariable String processInstanceId) {
        runtime.withdraw(processInstanceId);
        return ApiResponse.ok(null);
    }

    /**
     * 手动将流程实例抄送给指定用户列表（写入抄送记录与抄送通知）。
     * <p>
     * 所需权限：{@code task:cc}。
     *
     * @param processInstanceId 流程实例 ID（必填）
     * @param body              抄送人列表与可选说明，详见 {@link OpenRequests.CcReq}
     * @return 实际去重后写入的抄送人数
     */
    @Operation(
            summary = "手动抄送流程",
            description = "所需权限：task:cc。将指定实例抄送给一批用户（自动去重），返回实际抄送人数。")
    @PostMapping("/instances/{processInstanceId}/cc")
    public ApiResponse<Integer> cc(
            @Parameter(description = "流程实例 ID", required = true)
            @PathVariable String processInstanceId,
            @RequestBody OpenRequests.CcReq body) {
        return ApiResponse.ok(runtime.cc(processInstanceId, body == null ? Map.of() : body.toMap()));
    }

    // ================= 任务 =================

    /**
     * 查询当前操作人（{@code X-FK-Operator}）的待办任务列表。
     * <p>
     * 所需权限：{@code task:query}。
     * 合并返回本人直接办理、作为候选人及所属候选组的在办任务（按创建时间倒序），
     * 自动隐藏存在待处理（{@code WAIT}）加签子任务的父任务。
     *
     * @param businessKey 可选业务单据号（精确过滤）
     * @return 待办任务列表（含 {@code businessKey}、{@code processKey}、{@code processName} 等字段）
     */
    @Operation(
            summary = "查询我的待办任务",
            description = "所需权限：task:query。按请求头 X-FK-Operator 查询当前 (systemCode, env) 下的待办（含直接办理、候选人、以及可选 groups 参数指定的候选组），自动隐藏存在未完成加签子任务的父任务。")
    @GetMapping("/tasks/todo")
    public ApiResponse<List<Map<String, Object>>> todo(
            @Parameter(description = "可选，按业务单据号精确过滤", example = "LEAVE-1001")
            @RequestParam(required = false) String businessKey,
            @Parameter(description = "可选，当前操作人所属候选组/角色列表（支持逗号分隔或重复传参，如 groups=dept_mgr,finance）", example = "dept_mgr,finance")
            @RequestParam(required = false) List<String> groups) {
        return ApiResponse.ok(runtime.todo(businessKey, groups));
    }

    /**
     * 查询当前操作人（{@code X-FK-Operator}）的已办任务列表（按完成时间倒序，最多返回最近 200 条引擎记录中归属本系统的任务）。
     * <p>
     * 所需权限：{@code task:query}。
     *
     * @param businessKey 可选业务单据号（精确过滤）
     * @return 已办任务列表，每项包含 {@code taskId}、{@code name}、{@code taskDefinitionKey}、{@code assignee}、
     *         {@code processInstanceId}、{@code startTime}、{@code endTime}、{@code businessKey}、{@code processKey}、{@code processName}
     */
    @Operation(
            summary = "查询我的已办任务",
            description = "所需权限：task:query。按请求头 X-FK-Operator 查询已办结任务（从引擎最近 200 条中过滤当前系统与环境），支持按 businessKey 精确过滤。")
    @GetMapping("/tasks/done")
    public ApiResponse<List<Map<String, Object>>> done(
            @Parameter(description = "可选，按业务单据号精确过滤", example = "LEAVE-1001")
            @RequestParam(required = false) String businessKey) {
        return ApiResponse.ok(runtime.done(businessKey));
    }

    /**
     * 按业务单据号查询所有运行中实例的当前在办任务。
     * <p>
     * 所需权限：{@code task:query}。
     *
     * @param businessKey 业务单据号（必填，精确匹配）
     * @return 在办任务列表
     */
    @Operation(
            summary = "按业务单号查询当前任务",
            description = "所需权限：task:query。查询当前 (systemCode, env) 下该 businessKey 对应的所有 RUNNING 实例的当前在办任务。")
    @GetMapping("/tasks")
    public ApiResponse<List<Map<String, Object>>> tasksByBk(
            @Parameter(description = "业务单据号（精确匹配）", example = "LEAVE-1001", required = true)
            @RequestParam String businessKey) {
        return ApiResponse.ok(runtime.tasksByBusinessKey(businessKey));
    }

    /**
     * 认领（签收）候选任务，将办理人设为当前 {@code X-FK-Operator}。
     * <p>
     * 所需权限：{@code task:claim}。
     *
     * @param taskId 任务 ID（必填）
     */
    @Operation(summary = "认领任务", description = "所需权限：task:claim。将指定候选任务签收给当前操作人(X-FK-Operator)。")
    @PostMapping("/tasks/{taskId}/claim")
    public ApiResponse<Void> claim(
            @Parameter(description = "任务 ID", required = true)
            @PathVariable String taskId) {
        runtime.claim(taskId);
        return ApiResponse.ok(null);
    }

    /**
     * 取消认领任务，将办理人置空回退至候选池。
     * <p>
     * 所需权限：{@code task:claim}。
     *
     * @param taskId 任务 ID（必填）
     */
    @Operation(summary = "取消认领任务", description = "所需权限：task:claim。清空任务当前办理人，释放回候选池。")
    @PostMapping("/tasks/{taskId}/unclaim")
    public ApiResponse<Void> unclaim(
            @Parameter(description = "任务 ID", required = true)
            @PathVariable String taskId) {
        runtime.unclaim(taskId);
        return ApiResponse.ok(null);
    }

    /**
     * 办理（完成）任务。
     * <p>
     * 所需权限：{@code task:complete}。
     * 若当前任务存在未完成的后加签子任务，将拒绝完成；若当前任务本身是加签子任务，会在最后一个子任务完成时自动推进父任务
     * （前加签交还原办理人，后加签自动完成父任务）。
     *
     * @param taskId 任务 ID（必填）
     * @param body   可选办理参数（意见、变量、抄送人），详见 {@link OpenRequests.CompleteTaskReq}
     */
    @Operation(
            summary = "办理（完成）任务",
            description = "所需权限：task:complete。支持附带审批意见 message、流程变量 variables（通过/驳回均走变量如 approved=true/false）及同步抄送 ccUsers。"
                    + "存在未完成后加签子任务时禁止直接办理；完成加签子任务时自动结算父任务。")
    @PostMapping("/tasks/{taskId}/complete")
    public ApiResponse<Void> complete(
            @Parameter(description = "任务 ID", required = true)
            @PathVariable String taskId,
            @RequestBody(required = false) OpenRequests.CompleteTaskReq body) {
        runtime.complete(taskId, body == null ? null : body.toMap());
        return ApiResponse.ok(null);
    }

    /**
     * 查询当前任务允许退回的上游节点列表。
     * <p>
     * 所需权限：{@code task:query}。
     * 通过 BPMN 反向遍历上游 {@code userTask} 并与本实例已办结的历史活动求交集得出。
     *
     * @param taskId 当前在办任务 ID（必填）
     * @return 可退回节点列表，每项包含 {@code key}（节点定义 ID）与 {@code name}（节点名称）
     */
    @Operation(
            summary = "查询可退回节点",
            description = "所需权限：task:query。返回沿 BPMN 顺序流位于当前节点上游且本实例已实际执行过的用户任务节点列表（字段：key、name）。")
    @GetMapping("/tasks/{taskId}/returnable-nodes")
    public ApiResponse<List<Map<String, String>>> returnableNodes(
            @Parameter(description = "当前在办任务 ID", required = true)
            @PathVariable String taskId) {
        return ApiResponse.ok(runtime.returnableNodes(taskId));
    }

    /**
     * 将当前任务退回至指定的上游节点。
     * <p>
     * 所需权限：{@code task:return}。退回前会校验 {@code toKey} 沿顺序流可达当前节点，并写入退回意见与发起人通知。
     *
     * @param taskId 当前在办任务 ID（必填）
     * @param body   退回目标节点与原因，详见 {@link OpenRequests.ReturnTaskReq}
     */
    @Operation(
            summary = "退回任务",
            description = "所需权限：task:return。将当前在办节点退回至指定上游节点 toKey（建议先调用 returnable-nodes 查询），同时记录审批意见并通知流程发起人。")
    @PostMapping("/tasks/{taskId}/return")
    public ApiResponse<Void> ret(
            @Parameter(description = "当前在办任务 ID", required = true)
            @PathVariable String taskId,
            @RequestBody OpenRequests.ReturnTaskReq body) {
        runtime.returnTask(taskId, body == null ? Map.of() : body.toMap());
        return ApiResponse.ok(null);
    }

    /**
     * 转办任务：直接将办理人更换为目标用户（完成后不再回到原办理人）。
     * <p>
     * 所需权限：{@code task:transfer}。
     *
     * @param taskId 任务 ID（必填）
     * @param body   目标办理人，详见 {@link OpenRequests.TargetUserReq}
     */
    @Operation(summary = "转办任务", description = "所需权限：task:transfer。直接将任务办理人变更给目标用户 to，不再回到原办理人。")
    @PostMapping("/tasks/{taskId}/transfer")
    public ApiResponse<Void> transfer(
            @Parameter(description = "任务 ID", required = true)
            @PathVariable String taskId,
            @RequestBody OpenRequests.TargetUserReq body) {
        runtime.transfer(taskId, body == null ? Map.of() : body.toMap());
        return ApiResponse.ok(null);
    }

    /**
     * 委派任务：临时委托目标用户协助处理，对方调用 {@code resolve} 归还后回到原办理人。
     * <p>
     * 所需权限：{@code task:delegate}。
     *
     * @param taskId 任务 ID（必填）
     * @param body   被委派人，详见 {@link OpenRequests.TargetUserReq}
     */
    @Operation(summary = "委派任务", description = "所需权限：task:delegate。将任务临时委派给目标用户 to，对方处理后需调用 /resolve 归还给原办理人。")
    @PostMapping("/tasks/{taskId}/delegate")
    public ApiResponse<Void> delegate(
            @Parameter(description = "任务 ID", required = true)
            @PathVariable String taskId,
            @RequestBody OpenRequests.TargetUserReq body) {
        runtime.delegate(taskId, body == null ? Map.of() : body.toMap());
        return ApiResponse.ok(null);
    }

    /**
     * 归还（解决）被委派的任务，使其回到原委派人手中。
     * <p>
     * 所需权限：{@code task:delegate}。
     *
     * @param taskId 被委派的任务 ID（必填）
     */
    @Operation(summary = "归还委派任务", description = "所需权限：task:delegate。被委派人完成协助后调用，将任务归还给原办理人。")
    @PostMapping("/tasks/{taskId}/resolve")
    public ApiResponse<Void> resolve(
            @Parameter(description = "任务 ID", required = true)
            @PathVariable String taskId) {
        runtime.resolve(taskId);
        return ApiResponse.ok(null);
    }

    /**
     * 催办当前在办任务（向当前办理人或全部候选人/候选组成员发送催办通知，自动排除操作人本人）。
     * <p>
     * 所需权限：{@code task:urge}。
     *
     * @param taskId 任务 ID（必填）
     * @return 实际通知的人数
     */
    @Operation(summary = "催办任务", description = "所需权限：task:urge。若任务已认领则通知当前办理人，否则通知所有候选人及候选组成员（排除操作人本人），返回通知人数。")
    @PostMapping("/tasks/{taskId}/urge")
    public ApiResponse<Integer> urge(
            @Parameter(description = "任务 ID", required = true)
            @PathVariable String taskId) {
        return ApiResponse.ok(runtime.urge(taskId));
    }

    /**
     * 前加签 / 后加签：为已认领的父任务创建会签子任务。
     * <p>
     * 所需权限：{@code task:sign}。
     * 父任务必须已被认领，且同一父任务下的活跃加签不可混用 {@code before} 与 {@code after}。
     * 前加签会临时释放父任务办理人，待所有子任务完成后自动交还；后加签待所有子任务完成后自动完成父任务。
     *
     * @param taskId 父任务 ID（必填，须已被认领）
     * @param body   加签类型、用户列表与原因，详见 {@link OpenRequests.SignTaskReq}
     * @return 该父任务下的全部加签记录列表（含 {@code subTaskId}、{@code signType}、{@code assignee}、{@code status} 等）
     */
    @Operation(
            summary = "任务加签（前加签/后加签）",
            description = "所需权限：task:sign。要求父任务已被认领；type=before（默认）为前加签，type=after 为后加签，不可混用。"
                    + "返回该父任务下的全部加签记录。")
    @PostMapping("/tasks/{taskId}/sign")
    public ApiResponse<List<Map<String, Object>>> sign(
            @Parameter(description = "父任务 ID（须已被认领）", required = true)
            @PathVariable String taskId,
            @RequestBody OpenRequests.SignTaskReq body) {
        return ApiResponse.ok(runtime.sign(taskId, body == null ? Map.of() : body.toMap()));
    }

    /**
     * 减签：取消尚未办理（{@code status=WAIT}）的加签子任务。
     * <p>
     * 所需权限：{@code task:sign}。若该子任务是父任务最后一个待办加签，会自动触发父任务结算。
     *
     * @param subTaskId 加签子任务 ID（必填）
     */
    @Operation(
            summary = "减签（取消加签子任务）",
            description = "所需权限：task:sign。删除处于 WAIT 状态的加签子任务并标记为 CANCELED；若为最后一个活跃加签，则自动结算父任务。")
    @PostMapping("/tasks/{subTaskId}/sign-remove")
    public ApiResponse<Void> signRemove(
            @Parameter(description = "加签子任务 ID（注意不是父任务 ID）", required = true)
            @PathVariable String subTaskId) {
        runtime.signRemove(subTaskId);
        return ApiResponse.ok(null);
    }

    /**
     * 查询某父任务下的全部加签记录（按 id 升序）。
     * <p>
     * 所需权限：{@code task:query}。
     *
     * @param taskId 父任务 ID（必填）
     * @return 加签记录列表，每项包含 {@code id}、{@code processInstanceId}、{@code parentTaskId}、{@code parentName}、
     *         {@code subTaskId}、{@code signType}、{@code originalAssignee}、{@code assignee}、
     *         {@code status}（{@code WAIT}/{@code DONE}/{@code CANCELED}）、{@code reason}、{@code creator}、{@code createdAt}
     */
    @Operation(
            summary = "查询加签记录",
            description = "所需权限：task:query。查询指定父任务下的全部加签记录（状态：WAIT / DONE / CANCELED）。")
    @GetMapping("/tasks/{taskId}/signs")
    public ApiResponse<List<Map<String, Object>>> signRows(
            @Parameter(description = "父任务 ID", required = true)
            @PathVariable String taskId) {
        return ApiResponse.ok(runtime.signRows(taskId));
    }
}
