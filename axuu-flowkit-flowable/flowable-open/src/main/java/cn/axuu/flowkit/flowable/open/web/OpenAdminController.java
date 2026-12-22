package cn.axuu.flowkit.flowable.open.web;

import cn.axuu.flowkit.flowable.open.dto.OpenRequests;
import cn.axuu.flowkit.flowable.open.security.OpenApiInterceptor;
import cn.axuu.flowkit.flowable.open.security.OpenScopes;
import cn.axuu.flowkit.flowable.open.service.OpenAccessService;
import cn.axuu.flowkit.flowable.open.service.OpenRuntimeService;
import cn.axuu.flowkit.flowable.open.store.OpenStore;

import cn.axuu.flowkit.flowable.common.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 开放接入管理接口（供 {@code axuu-flowkit-admin} 代理或单引擎管理员脚本调用）。
 * <p>
 * 鉴权方式：由 {@link OpenApiInterceptor} 执行 HMAC-SHA256 验签，所有接口须携带以下 2 个请求头：
 * <ul>
 *   <li>{@code X-FK-Timestamp}：毫秒级 Unix 时间戳（与服务端时钟偏差须在 ±5 分钟内）</li>
 *   <li>{@code X-FK-Signature}：{@code hex(HMAC-SHA256(secret, timestamp + "." + HTTP_METHOD + "." + requestURI))}，
 *       密钥读取 {@code flowkit.open.admin-secret}（未配置时回退 {@code flowkit.bridge.hook-secret}）</li>
 * </ul>
 * 分页接口统一返回 {@code {records, total, current, size}}，单页上限 200 条。
 */
@Tag(name = "Open - 接入管理接口（HMAC 验签 · Flowable）",
        description = "管理端/运维侧接口，用于绑定接入审批流、管理申请与授权、查看审计与业务实例、重试回调及作废实例。"
                + "所有接口须携带 X-FK-Timestamp 与 X-FK-Signature 请求头。")
@RestController
@RequestMapping("/api/open/admin")
public class OpenAdminController {
    private final OpenAccessService access;
    private final OpenRuntimeService runtime;
    private final OpenStore store;

    public OpenAdminController(OpenAccessService access, OpenRuntimeService runtime, OpenStore store) {
        this.access = access;
        this.runtime = runtime;
        this.store = store;
    }

    /**
     * 查询当前绑定的接入审批流程配置（来源：{@code flowkit.open.access-process-key} 或运行时覆盖）。
     *
     * @return 绑定信息（{@code processKey}、{@code remark}、{@code source}、{@code updatedAt}）；尚未配置时为 {@code null}
     */
    @Operation(summary = "查询接入审批流绑定", description = "返回当前引擎用于处理 /api/open/access-applications 的流程定义 key（来自 flowkit.open.access-process-key 配置或运行时覆盖）；未配置时返回 null。")
    @GetMapping("/binding")
    public ApiResponse<Map<String, Object>> binding() {
        return ApiResponse.ok(access.binding());
    }

    /**
     * 运行时覆盖当前引擎的接入审批流程绑定（持久化请同步配置 {@code flowkit.open.access-process-key}）。
     *
     * @param body 流程 key 与备注，详见 {@link OpenRequests.SaveBindingReq}
     * @return 更新后的绑定信息
     */
    @Operation(summary = "保存接入审批流绑定（运行时生效）", description = "运行时覆盖当前引擎接入审批流程定义 key（持久化请在配置中指定 flowkit.open.access-process-key）；末节点办理时须写入变量 approved=true/false。")
    @PutMapping("/binding")
    public ApiResponse<Map<String, Object>> saveBinding(@RequestBody OpenRequests.SaveBindingReq body) {
        String pk = body == null ? null : body.processKey();
        String remark = body == null ? null : body.remark();
        return ApiResponse.ok(access.saveBinding(pk, remark));
    }

    /**
     * 分页查询接入申请记录（按 id 倒序，关联返回授权状态及未清除的明文授权码 {@code plainCode}）。
     *
     * @param page       页码（从 1 开始，默认 1）
     * @param size       每页条数（默认 10，最大 200）
     * @param status     可选，审批状态精确过滤（{@code PENDING} / {@code APPROVED} / {@code REJECTED}）
     * @param systemCode 可选，系统编码模糊匹配
     * @param env        可选，环境精确过滤（{@code dev} / {@code test} / {@code prod}）
     * @param tenantId   可选，租户编码精确过滤
     * @return 分页对象 {@code {records, total, current, size}}
     */
    @Operation(summary = "分页查询接入申请", description = "按 id 倒序分页查询接入申请及对应授权状态；未回调/未确认交付的记录包含一次性 plainCode。")
    @GetMapping("/applies")
    public ApiResponse<Map<String, Object>> applies(
            @Parameter(description = "页码（从 1 开始）", example = "1")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页条数（最大 200）", example = "10")
            @RequestParam(defaultValue = "10") int size,
            @Parameter(description = "审批状态（精确匹配）", schema = @Schema(allowableValues = {"PENDING", "APPROVED", "REJECTED"}))
            @RequestParam(required = false) String status,
            @Parameter(description = "系统编码（模糊匹配）", example = "crm")
            @RequestParam(required = false) String systemCode,
            @Parameter(description = "目标环境（精确匹配）", schema = @Schema(allowableValues = {"dev", "test", "prod"}))
            @RequestParam(required = false) String env,
            @Parameter(description = "租户编码（精确匹配）", example = "SUB-A")
            @RequestParam(required = false) String tenantId) {
        return ApiResponse.ok(access.page(page, size, status, systemCode, env, tenantId));
    }

    /**
     * 吊销指定接入申请对应的授权码（立即失效，同时清除残留明文）。
     *
     * @param id 接入申请主键 ID（必填）
     */
    @Operation(summary = "吊销授权码", description = "将对应申请生成的授权码状态置为禁用并清除明文，吊销后立即无法调用运行接口。")
    @PostMapping("/applies/{id}/revoke")
    public ApiResponse<Void> revoke(
            @Parameter(description = "接入申请主键 ID", required = true)
            @PathVariable long id) {
        access.revoke(id);
        return ApiResponse.ok(null);
    }

    /**
     * 确认已人工交付授权码，立即清除数据库中的明文 {@code plainCode}。
     *
     * @param id 接入申请主键 ID（必填）
     */
    @Operation(summary = "确认授权码已交付", description = "适用于未配置 callbackUrl 的离线发码场景；管理员复制交付后调用以永久清除明文 plainCode。")
    @PostMapping("/applies/{id}/delivered")
    public ApiResponse<Void> delivered(
            @Parameter(description = "接入申请主键 ID", required = true)
            @PathVariable long id) {
        access.markDelivered(id);
        return ApiResponse.ok(null);
    }

    /**
     * 手动重发接入申请的审批结果回调（不受自动重试 5 次上限限制）。
     *
     * @param id 接入申请主键 ID（必填，须已结束审批且配置了 {@code callbackUrl}）
     */
    @Operation(summary = "重发接入审批回调", description = "对已结束审批且配置了 callbackUrl 的申请立即重新推送回调通知；成功后自动清除明文授权码。")
    @PostMapping("/applies/{id}/retry-callback")
    public ApiResponse<Void> retryApplyCallback(
            @Parameter(description = "接入申请主键 ID", required = true)
            @PathVariable long id) {
        access.retryCallback(id);
        return ApiResponse.ok(null);
    }

    /**
     * 分页查询开放接口调用审计日志（按 id 倒序）。
     *
     * @param page       页码（从 1 开始，默认 1）
     * @param size       每页条数（默认 15，最大 200）
     * @param systemCode 可选，系统编码模糊匹配
     * @param action     可选，动作权限精确匹配（如 {@code instance:start}）
     * @return 分页对象 {@code {records, total, current, size}}
     */
    @Operation(summary = "分页查询调用审计日志", description = "按 id 倒序查询所有运行接口的调用记录（含鉴权失败记录）。")
    @GetMapping("/audits")
    public ApiResponse<Map<String, Object>> audits(
            @Parameter(description = "页码（从 1 开始）", example = "1")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页条数（最大 200）", example = "15")
            @RequestParam(defaultValue = "15") int size,
            @Parameter(description = "系统编码（模糊匹配）", example = "crm")
            @RequestParam(required = false) String systemCode,
            @Parameter(description = "动作权限标识（精确匹配）", example = "instance:start")
            @RequestParam(required = false) String action) {
        return ApiResponse.ok(store.pageAudits(page, size, systemCode, action));
    }

    /**
     * 分页查询通过开放接口发起的业务流程实例台账（按 id 倒序）。
     *
     * @param page        页码（从 1 开始，默认 1）
     * @param size        每页条数（默认 15，最大 200）
     * @param systemCode  可选，系统编码模糊匹配
     * @param env         可选，环境精确匹配（{@code dev} / {@code test} / {@code prod}）
     * @param tenantId    可选，租户编码精确匹配
     * @param status      可选，实例状态精确匹配（{@code RUNNING} / {@code COMPLETED}）
     * @param businessKey 可选，业务单据号模糊匹配
     * @return 分页对象 {@code {records, total, current, size}}
     */
    @Operation(summary = "分页查询开放业务实例", description = "按 id 倒序查询通过 /api/open/instances/start 发起的流程实例台账及办结回调状态。")
    @GetMapping("/instances")
    public ApiResponse<Map<String, Object>> instances(
            @Parameter(description = "页码（从 1 开始）", example = "1")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页条数（最大 200）", example = "15")
            @RequestParam(defaultValue = "15") int size,
            @Parameter(description = "系统编码（模糊匹配）", example = "crm")
            @RequestParam(required = false) String systemCode,
            @Parameter(description = "目标环境（精确匹配）", schema = @Schema(allowableValues = {"dev", "test", "prod"}))
            @RequestParam(required = false) String env,
            @Parameter(description = "租户编码（精确匹配）", example = "SUB-A")
            @RequestParam(required = false) String tenantId,
            @Parameter(description = "实例状态（精确匹配）", schema = @Schema(allowableValues = {"RUNNING", "COMPLETED"}))
            @RequestParam(required = false) String status,
            @Parameter(description = "业务单据号（模糊匹配）", example = "LEAVE-1001")
            @RequestParam(required = false) String businessKey) {
        return ApiResponse.ok(runtime.pageInstances(page, size, systemCode, env, tenantId, status, businessKey));
    }

    /**
     * 手动重发业务流程实例的办结回调。
     *
     * @param id {@code open_biz_instance} 主键 ID（必填，须已 {@code COMPLETED} 且配置了回调地址）
     */
    @Operation(summary = "重发实例办结回调", description = "对已办结且配置了 callbackUrl 的业务实例立即重新推送 process.completed 回调。")
    @PostMapping("/instances/{id}/retry-callback")
    public ApiResponse<Void> retryInstanceCallback(
            @Parameter(description = "业务实例台账主键 ID（open_biz_instance.id）", required = true)
            @PathVariable long id) {
        runtime.retryInstanceCallback(id);
        return ApiResponse.ok(null);
    }

    /**
     * 管理员运维作废（强制终止）在途流程实例。
     * <p>
     * 仅限管理端使用，不暴露给普通业务系统授权码。若该实例在 {@code open_biz_instance} 中处于 {@code RUNNING}，
     * 会同步标记为 {@code COMPLETED}、{@code approved=0}，并按回调配置触发通知。
     *
     * @param processInstanceId 流程实例 ID（必填，须处于运行中）
     * @param body              可选作废原因，详见 {@link OpenRequests.CancelInstanceReq}
     */
    @Operation(summary = "管理员作废流程实例", description = "强制删除在途流程实例（运维操作，不对普通业务系统开放）；若存在台账记录则标记为 COMPLETED / approved=0。")
    @PostMapping("/instances/{processInstanceId}/cancel")
    public ApiResponse<Void> cancel(
            @Parameter(description = "在途流程实例 ID", required = true)
            @PathVariable String processInstanceId,
            @RequestBody(required = false) OpenRequests.CancelInstanceReq body) {
        runtime.adminCancel(processInstanceId, body == null ? null : body.reason());
        return ApiResponse.ok(null);
    }

    /**
     * 返回本引擎支持的全部可申请动作权限列表（按字典序排序）。
     *
     * @return 13 个动作权限标识列表，详见 {@link OpenScopes#ALL}
     */
    @Operation(summary = "查询可选动作权限字典", description = "返回接入申请时 actions 字段允许填写的全部 13 个动作权限标识（字典序）。")
    @GetMapping("/scopes")
    public ApiResponse<List<String>> scopes() {
        return ApiResponse.ok(OpenScopes.ALL.stream().sorted().toList());
    }

    /**
     * 通过引擎原生 Java API 部署 BPMN XML（支持可选 {@code tenantId}）。
     *
     * @param body 部署名称、可选租户、资源名与 BPMN XML，详见 {@link OpenRequests.DeployReq}
     * @return {@code data} 包含 {@code deploymentId}、{@code definitionId}、{@code version}、{@code tenantId}
     */
    @Operation(summary = "部署 BPMN（支持租户）", description = "使用引擎原生 Java API 部署 BPMN XML，支持指定 tenantId（绕过部分引擎 REST multipart 无法传 tenantId 的限制）。")
    @PostMapping("/deploy")
    public ApiResponse<Map<String, Object>> deploy(@RequestBody OpenRequests.DeployReq body) {
        return ApiResponse.ok(runtime.adminDeploy(body));
    }
}
