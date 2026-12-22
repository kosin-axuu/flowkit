package cn.axuu.flowkit.admin.open;

import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.common.BizException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 开放接入管理端薄代理（需管理台 Bearer JWT 登录并校验 {@code @PreAuthorize} 按钮权限）。
 * <p>
 * 外部业务系统的 {@code /api/open/**} 全部由各引擎（{@code camunda-open} / {@code flowable-open}）独立承接与落库；
 * 本控制器仅负责将管理台请求按 {@code engine} 参数（{@code flowable} / {@code camunda}）转发到对应引擎的
 * {@code /api/open/admin/**}，并自动附加 HMAC-SHA256 签名请求头（{@code X-FK-Timestamp}、{@code X-FK-Signature}）。
 */
@Tag(name = "管理台 - 开放接入代理", description = "管理台统一入口：按 engine 参数签名转发至 flowable / camunda 各自的 /api/open/admin/**")
@RestController
@RequestMapping("/api/admin/open")
public class AdminOpenController {
    private final String camundaRoot;
    private final String flowableRoot;
    private final String hookSecret;
    private final ObjectMapper json;
    private final RestClient http;

    public AdminOpenController(
            @Value("${flowkit.engines.camunda-base-url:http://localhost:10081/engine-rest}") String camundaRest,
            @Value("${flowkit.engines.flowable-base-url:http://localhost:10082/process-api}") String flowableRest,
            @Value("${flowkit.hook-secret:}") String hookSecret,
            ObjectMapper json) {
        this.camundaRoot = stripSuffix(camundaRest, "/engine-rest");
        this.flowableRoot = stripSuffix(flowableRest, "/process-api");
        this.hookSecret = hookSecret == null ? "" : hookSecret;
        this.json = json;
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(5));
        rf.setReadTimeout(Duration.ofSeconds(15));
        this.http = RestClient.builder().requestFactory(rf).build();
    }

    /**
     * 查询指定引擎当前绑定的接入审批流程配置（权限：{@code system:access:list}）。
     *
     * @param engine 目标引擎（默认 {@code flowable}）：{@code flowable} / {@code camunda}
     * @return 绑定记录；尚未配置时为 {@code null}
     */
    @Operation(summary = "查询接入审批流绑定", description = "转发至目标引擎 GET /api/open/admin/binding。")
    @GetMapping("/binding")
    @PreAuthorize("@perm.has('system:access:list')")
    public ApiResponse<JsonNode> binding(
            @Parameter(description = "目标引擎", schema = @Schema(allowableValues = {"flowable", "camunda"}, defaultValue = "flowable"))
            @RequestParam(defaultValue = "flowable") String engine) {
        return ApiResponse.ok(forward(engine, "GET", "/api/open/admin/binding", null, null));
    }

    /**
     * 保存指定引擎的接入审批流程绑定（权限：{@code system:access:update}）。
     *
     * @param body 目标引擎、流程定义 key 与备注，详见 {@link SaveBindingReq}
     * @return 保存后的绑定记录
     */
    @Operation(summary = "保存接入审批流绑定", description = "转发至目标引擎 PUT /api/open/admin/binding。")
    @PutMapping("/binding")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<JsonNode> saveBinding(@RequestBody SaveBindingReq body) {
        String engine = (body == null || body.engine() == null || body.engine().isBlank()) ? "flowable" : body.engine();
        return ApiResponse.ok(forward(engine, "PUT", "/api/open/admin/binding", null, body));
    }

    /**
     * 分页查询指定引擎的接入申请记录（权限：{@code system:access:list}）。
     *
     * @param engine     目标引擎（默认 {@code flowable}）：{@code flowable} / {@code camunda}
     * @param page       页码（从 1 开始，默认 1）
     * @param size       每页条数（默认 10，最大 200）
     * @param status     可选，审批状态精确过滤（{@code PENDING} / {@code APPROVED} / {@code REJECTED}）
     * @param systemCode 可选，系统编码模糊匹配
     * @param env        可选，环境精确过滤（{@code dev} / {@code test} / {@code prod}）
     * @return 分页对象 {@code {records, total, current, size}}
     */
    @Operation(summary = "分页查询接入申请", description = "转发至目标引擎 GET /api/open/admin/applies。")
    @GetMapping("/applies")
    @PreAuthorize("@perm.has('system:access:list')")
    public ApiResponse<JsonNode> applies(
            @Parameter(description = "目标引擎", schema = @Schema(allowableValues = {"flowable", "camunda"}, defaultValue = "flowable"))
            @RequestParam(defaultValue = "flowable") String engine,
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
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("page", page);
        q.put("size", size);
        if (status != null) q.put("status", status);
        if (systemCode != null) q.put("systemCode", systemCode);
        if (env != null) q.put("env", env);
        if (tenantId != null) q.put("tenantId", tenantId);
        return ApiResponse.ok(forward(engine, "GET", "/api/open/admin/applies", q, null));
    }

    /**
     * 吊销指定接入申请对应的授权码（权限：{@code system:access:update}）。
     *
     * @param engine 目标引擎（默认 {@code flowable}）
     * @param id     接入申请主键 ID
     */
    @Operation(summary = "吊销授权码", description = "转发至目标引擎 POST /api/open/admin/applies/{id}/revoke。")
    @PostMapping("/applies/{id}/revoke")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<Void> revoke(
            @Parameter(description = "目标引擎", schema = @Schema(allowableValues = {"flowable", "camunda"}, defaultValue = "flowable"))
            @RequestParam(defaultValue = "flowable") String engine,
            @Parameter(description = "接入申请主键 ID", required = true)
            @PathVariable long id) {
        forward(engine, "POST", "/api/open/admin/applies/" + id + "/revoke", null, null);
        return ApiResponse.ok(null);
    }

    /**
     * 确认人工交付授权码并清除明文（权限：{@code system:access:update}）。
     *
     * @param engine 目标引擎（默认 {@code flowable}）
     * @param id     接入申请主键 ID
     */
    @Operation(summary = "确认授权码已交付", description = "转发至目标引擎 POST /api/open/admin/applies/{id}/delivered。")
    @PostMapping("/applies/{id}/delivered")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<Void> delivered(
            @Parameter(description = "目标引擎", schema = @Schema(allowableValues = {"flowable", "camunda"}, defaultValue = "flowable"))
            @RequestParam(defaultValue = "flowable") String engine,
            @Parameter(description = "接入申请主键 ID", required = true)
            @PathVariable long id) {
        forward(engine, "POST", "/api/open/admin/applies/" + id + "/delivered", null, null);
        return ApiResponse.ok(null);
    }

    /**
     * 手动重发接入申请审批结果回调（权限：{@code system:access:update}）。
     *
     * @param engine 目标引擎（默认 {@code flowable}）
     * @param id     接入申请主键 ID
     */
    @Operation(summary = "重发接入审批回调", description = "转发至目标引擎 POST /api/open/admin/applies/{id}/retry-callback。")
    @PostMapping("/applies/{id}/retry-callback")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<Void> retryApplyCallback(
            @Parameter(description = "目标引擎", schema = @Schema(allowableValues = {"flowable", "camunda"}, defaultValue = "flowable"))
            @RequestParam(defaultValue = "flowable") String engine,
            @Parameter(description = "接入申请主键 ID", required = true)
            @PathVariable long id) {
        forward(engine, "POST", "/api/open/admin/applies/" + id + "/retry-callback", null, null);
        return ApiResponse.ok(null);
    }

    /**
     * 分页查询开放接口调用审计日志（权限：{@code system:audit:list}）。
     *
     * @param engine     目标引擎（默认 {@code flowable}）
     * @param page       页码（从 1 开始，默认 1）
     * @param size       每页条数（默认 15，最大 200）
     * @param systemCode 可选，系统编码模糊匹配
     * @param action     可选，动作权限精确匹配
     * @return 分页对象 {@code {records, total, current, size}}
     */
    @Operation(summary = "分页查询调用审计日志", description = "转发至目标引擎 GET /api/open/admin/audits。")
    @GetMapping("/audits")
    @PreAuthorize("@perm.has('system:audit:list')")
    public ApiResponse<JsonNode> audits(
            @Parameter(description = "目标引擎", schema = @Schema(allowableValues = {"flowable", "camunda"}, defaultValue = "flowable"))
            @RequestParam(defaultValue = "flowable") String engine,
            @Parameter(description = "页码（从 1 开始）", example = "1")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页条数（最大 200）", example = "15")
            @RequestParam(defaultValue = "15") int size,
            @Parameter(description = "系统编码（模糊匹配）", example = "crm")
            @RequestParam(required = false) String systemCode,
            @Parameter(description = "动作权限标识（精确匹配）", example = "instance:start")
            @RequestParam(required = false) String action) {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("page", page);
        q.put("size", size);
        if (systemCode != null) q.put("systemCode", systemCode);
        if (action != null) q.put("action", action);
        return ApiResponse.ok(forward(engine, "GET", "/api/open/admin/audits", q, null));
    }

    /**
     * 分页查询开放业务流程实例台账（权限：{@code system:audit:list}）。
     *
     * @param engine      目标引擎（默认 {@code flowable}）
     * @param page        页码（从 1 开始，默认 1）
     * @param size        每页条数（默认 15，最大 200）
     * @param systemCode  可选，系统编码模糊匹配
     * @param env         可选，环境精确过滤（{@code dev} / {@code test} / {@code prod}）
     * @param status      可选，实例状态精确过滤（{@code RUNNING} / {@code COMPLETED}）
     * @param businessKey 可选，业务单据号模糊匹配
     * @return 分页对象 {@code {records, total, current, size}}
     */
    @Operation(summary = "分页查询开放业务实例", description = "转发至目标引擎 GET /api/open/admin/instances。")
    @GetMapping("/instances")
    @PreAuthorize("@perm.has('system:audit:list')")
    public ApiResponse<JsonNode> instances(
            @Parameter(description = "目标引擎", schema = @Schema(allowableValues = {"flowable", "camunda"}, defaultValue = "flowable"))
            @RequestParam(defaultValue = "flowable") String engine,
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
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("page", page);
        q.put("size", size);
        if (systemCode != null) q.put("systemCode", systemCode);
        if (env != null) q.put("env", env);
        if (tenantId != null) q.put("tenantId", tenantId);
        if (status != null) q.put("status", status);
        if (businessKey != null) q.put("businessKey", businessKey);
        return ApiResponse.ok(forward(engine, "GET", "/api/open/admin/instances", q, null));
    }

    /**
     * 手动重发业务流程实例的办结回调（权限：{@code system:access:update}）。
     *
     * @param engine 目标引擎（默认 {@code flowable}）
     * @param id     业务实例台账主键 ID（{@code open_biz_instance.id}）
     */
    @Operation(summary = "重发实例办结回调", description = "转发至目标引擎 POST /api/open/admin/instances/{id}/retry-callback。")
    @PostMapping("/instances/{id}/retry-callback")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<Void> retryInstanceCallback(
            @Parameter(description = "目标引擎", schema = @Schema(allowableValues = {"flowable", "camunda"}, defaultValue = "flowable"))
            @RequestParam(defaultValue = "flowable") String engine,
            @Parameter(description = "业务实例台账主键 ID", required = true)
            @PathVariable long id) {
        forward(engine, "POST", "/api/open/admin/instances/" + id + "/retry-callback", null, null);
        return ApiResponse.ok(null);
    }

    /**
     * 管理员作废（强制终止）在途流程实例（权限：{@code system:access:update}）。
     *
     * @param engine            目标引擎（默认 {@code flowable}）
     * @param processInstanceId 在途流程实例 ID
     * @param body              可选作废原因，详见 {@link CancelInstanceReq}
     */
    @Operation(summary = "管理员作废流程实例", description = "转发至目标引擎 POST /api/open/admin/instances/{processInstanceId}/cancel。")
    @PostMapping("/instances/{processInstanceId}/cancel")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<Void> cancel(
            @Parameter(description = "目标引擎", schema = @Schema(allowableValues = {"flowable", "camunda"}, defaultValue = "flowable"))
            @RequestParam(defaultValue = "flowable") String engine,
            @Parameter(description = "在途流程实例 ID", required = true)
            @PathVariable String processInstanceId,
            @RequestBody(required = false) CancelInstanceReq body) {
        forward(engine, "POST", "/api/open/admin/instances/" + processInstanceId + "/cancel", null, body);
        return ApiResponse.ok(null);
    }

    /**
     * 查询指定引擎支持的全部可申请动作权限列表（权限：{@code system:access:list}）。
     *
     * @param engine 目标引擎（默认 {@code flowable}）
     * @return 动作权限标识数组
     */
    @Operation(summary = "查询可选动作权限字典", description = "转发至目标引擎 GET /api/open/admin/scopes。")
    @GetMapping("/scopes")
    @PreAuthorize("@perm.has('system:access:list')")
    public ApiResponse<JsonNode> scopes(
            @Parameter(description = "目标引擎", schema = @Schema(allowableValues = {"flowable", "camunda"}, defaultValue = "flowable"))
            @RequestParam(defaultValue = "flowable") String engine) {
        return ApiResponse.ok(forward(engine, "GET", "/api/open/admin/scopes", null, null));
    }

    // ================= 引擎自治组织与数据权限代理（HTTP/HMAC，Admin 不直连引擎库） =================

    @Operation(summary = "查询引擎身份模式配置", description = "转发至目标引擎 GET /api/open/admin/org/config。")
    @GetMapping("/org/config")
    @PreAuthorize("@perm.has('system:access:list') or @perm.has('bpm:task:list') or @perm.has('bpm:task:handle') or @perm.has('bpm:instance:list') or @perm.has('bpm:model:list')")
    public ApiResponse<JsonNode> orgConfig(@RequestParam(defaultValue = "flowable") String engine) {
        return ApiResponse.ok(forward(engine, "GET", "/api/open/admin/org/config", null, null));
    }

    @Operation(summary = "查询引擎部门列表", description = "转发至目标引擎 GET /api/open/admin/org/depts。")
    @GetMapping("/org/depts")
    @PreAuthorize("@perm.has('system:access:list') or @perm.has('bpm:model:list') or @perm.has('bpm:model:update') or @perm.has('bpm:task:list')")
    public ApiResponse<JsonNode> orgDepts(
            @RequestParam(defaultValue = "flowable") String engine,
            @RequestParam(required = false) String tenantId) {
        Map<String, Object> q = tenantId == null ? null : Map.of("tenantId", tenantId);
        return ApiResponse.ok(forward(engine, "GET", "/api/open/admin/org/depts", q, null));
    }

    @Operation(summary = "新增或更新引擎部门", description = "转发至目标引擎 POST /api/open/admin/org/depts。")
    @PostMapping("/org/depts")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<JsonNode> saveOrgDept(
            @RequestParam(defaultValue = "flowable") String engine,
            @RequestParam(required = false) String tenantId,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> q = tenantId == null ? null : Map.of("tenantId", tenantId);
        return ApiResponse.ok(forward(engine, "POST", "/api/open/admin/org/depts", q, body));
    }

    @Operation(summary = "删除引擎部门", description = "转发至目标引擎 DELETE /api/open/admin/org/depts/{deptCode}。")
    @DeleteMapping("/org/depts/{deptCode}")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<Void> deleteOrgDept(
            @PathVariable String deptCode,
            @RequestParam(defaultValue = "flowable") String engine,
            @RequestParam(required = false) String tenantId) {
        Map<String, Object> q = tenantId == null ? null : Map.of("tenantId", tenantId);
        forward(engine, "DELETE", "/api/open/admin/org/depts/" + URLEncoder.encode(deptCode, StandardCharsets.UTF_8), q, null);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "查询引擎人员列表", description = "转发至目标引擎 GET /api/open/admin/org/users。")
    @GetMapping("/org/users")
    @PreAuthorize("@perm.has('system:access:list') or @perm.has('bpm:task:list') or @perm.has('bpm:task:handle') or @perm.has('bpm:instance:list') or @perm.has('bpm:model:list') or @perm.has('bpm:model:update')")
    public ApiResponse<JsonNode> orgUsers(
            @RequestParam(defaultValue = "flowable") String engine,
            @RequestParam(required = false) String tenantId,
            @RequestParam(required = false) String deptCode,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword) {
        Map<String, Object> q = new LinkedHashMap<>();
        if (tenantId != null) q.put("tenantId", tenantId);
        if (deptCode != null) q.put("deptCode", deptCode);
        if (status != null) q.put("status", status);
        if (keyword != null) q.put("keyword", keyword);
        return ApiResponse.ok(forward(engine, "GET", "/api/open/admin/org/users", q, null));
    }

    @Operation(summary = "新增或更新引擎人员", description = "转发至目标引擎 POST /api/open/admin/org/users。")
    @PostMapping("/org/users")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<JsonNode> saveOrgUser(
            @RequestParam(defaultValue = "flowable") String engine,
            @RequestParam(required = false) String tenantId,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> q = tenantId == null ? null : Map.of("tenantId", tenantId);
        return ApiResponse.ok(forward(engine, "POST", "/api/open/admin/org/users", q, body));
    }

    @Operation(summary = "删除引擎人员", description = "转发至目标引擎 DELETE /api/open/admin/org/users/{username}。")
    @DeleteMapping("/org/users/{username}")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<Void> deleteOrgUser(
            @PathVariable String username,
            @RequestParam(defaultValue = "flowable") String engine,
            @RequestParam(required = false) String tenantId) {
        Map<String, Object> q = tenantId == null ? null : Map.of("tenantId", tenantId);
        forward(engine, "DELETE", "/api/open/admin/org/users/" + URLEncoder.encode(username, StandardCharsets.UTF_8), q, null);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "查询引擎角色与数据权限列表", description = "转发至目标引擎 GET /api/open/admin/org/roles。")
    @GetMapping("/org/roles")
    @PreAuthorize("@perm.has('system:access:list') or @perm.has('bpm:model:list') or @perm.has('bpm:model:update') or @perm.has('bpm:task:list')")
    public ApiResponse<JsonNode> orgRoles(
            @RequestParam(defaultValue = "flowable") String engine,
            @RequestParam(required = false) String tenantId) {
        Map<String, Object> q = tenantId == null ? null : Map.of("tenantId", tenantId);
        return ApiResponse.ok(forward(engine, "GET", "/api/open/admin/org/roles", q, null));
    }

    @Operation(summary = "新增或更新引擎角色与数据权限", description = "转发至目标引擎 POST /api/open/admin/org/roles。")
    @PostMapping("/org/roles")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<JsonNode> saveOrgRole(
            @RequestParam(defaultValue = "flowable") String engine,
            @RequestParam(required = false) String tenantId,
            @RequestBody Map<String, Object> body) {
        Map<String, Object> q = tenantId == null ? null : Map.of("tenantId", tenantId);
        return ApiResponse.ok(forward(engine, "POST", "/api/open/admin/org/roles", q, body));
    }

    @Operation(summary = "删除引擎角色", description = "转发至目标引擎 DELETE /api/open/admin/org/roles/{roleCode}。")
    @DeleteMapping("/org/roles/{roleCode}")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<Void> deleteOrgRole(
            @PathVariable String roleCode,
            @RequestParam(defaultValue = "flowable") String engine,
            @RequestParam(required = false) String tenantId) {
        Map<String, Object> q = tenantId == null ? null : Map.of("tenantId", tenantId);
        forward(engine, "DELETE", "/api/open/admin/org/roles/" + URLEncoder.encode(roleCode, StandardCharsets.UTF_8), q, null);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "批量同步引擎组织数据", description = "转发至目标引擎 POST /api/open/admin/org/sync/{type}（depts / users / roles）。")
    @PostMapping("/org/sync/{type}")
    @PreAuthorize("@perm.has('system:access:update')")
    public ApiResponse<JsonNode> syncOrg(
            @PathVariable String type,
            @RequestParam(defaultValue = "flowable") String engine,
            @RequestBody Map<String, Object> body) {
        if (!"depts".equals(type) && !"users".equals(type) && !"roles".equals(type)) {
            throw new BizException("仅支持同步 depts / users / roles");
        }
        return ApiResponse.ok(forward(engine, "POST", "/api/open/admin/org/sync/" + type, null, body));
    }

    /**
     * 保存接入审批流程绑定请求体。
     *
     * @param engine     目标引擎（选填，默认 {@code flowable}）：{@code flowable} / {@code camunda}
     * @param processKey 已部署且激活的接入审批流程定义 key（必填）
     * @param remark     备注说明（选填）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "AdminOpenSaveBindingReq", description = "保存接入审批流程绑定请求体")
    public record SaveBindingReq(
            @Schema(description = "目标引擎（默认 flowable）", allowableValues = {"flowable", "camunda"}, defaultValue = "flowable", example = "flowable")
            String engine,
            @Schema(description = "已部署且激活的接入审批流程 key（末节点须写入 approved=true/false）", example = "open_access_approval", requiredMode = Schema.RequiredMode.REQUIRED)
            String processKey,
            @Schema(description = "备注说明（选填）", example = "默认接入发码审批流")
            String remark) {
    }

    /**
     * 管理员作废流程实例请求体。
     *
     * @param reason 作废原因（选填，默认「管理员撤销」）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "AdminOpenCancelInstanceReq", description = "管理员作废流程实例请求体")
    public record CancelInstanceReq(
            @Schema(description = "作废原因（选填，默认「管理员撤销」）", example = "业务单据作废，管理员强制终止")
            String reason) {
    }

    private JsonNode forward(String engine, String method, String path, Map<String, Object> query, Object body) {
        String root = switch (engine == null ? "" : engine.trim().toLowerCase()) {
            case "camunda" -> camundaRoot;
            case "flowable" -> flowableRoot;
            default -> throw new BizException("未知引擎: " + engine + "（仅支持 camunda / flowable）");
        };
        if (hookSecret.isBlank()) throw new BizException("缺少 flowkit.hook-secret，无法签名调用引擎开放管理接口");
        StringBuilder url = new StringBuilder(root).append(path);
        if (query != null && !query.isEmpty()) {
            boolean first = true;
            for (Map.Entry<String, Object> e : query.entrySet()) {
                if (e.getValue() == null || String.valueOf(e.getValue()).isBlank()) continue;
                url.append(first ? '?' : '&');
                first = false;
                url.append(e.getKey()).append('=').append(URLEncoder.encode(String.valueOf(e.getValue()), StandardCharsets.UTF_8));
            }
        }
        String ts = String.valueOf(System.currentTimeMillis());
        String sig = hmac(ts + "." + method.toUpperCase() + "." + path);
        try {
            RestClient.RequestBodySpec spec = http.method(org.springframework.http.HttpMethod.valueOf(method.toUpperCase()))
                    .uri(url.toString())
                    .header("X-FK-Timestamp", ts)
                    .header("X-FK-Signature", sig);
            JsonNode resp;
            if (body != null) {
                resp = spec.contentType(MediaType.APPLICATION_JSON)
                        .body(json.writeValueAsString(body))
                        .retrieve().body(JsonNode.class);
            } else {
                resp = spec.retrieve().body(JsonNode.class);
            }
            if (resp == null) return null;
            if (!resp.path("ok").asBoolean(true)) {
                throw new BizException(resp.path("error").asText("引擎返回失败"));
            }
            return resp.get("data");
        } catch (RestClientResponseException e) {
            String msg = e.getResponseBodyAsString();
            try {
                JsonNode err = json.readTree(msg);
                if (err.hasNonNull("error")) throw new BizException(err.get("error").asText());
            } catch (BizException be) { throw be; }
            catch (Exception ignored) {}
            throw new BizException("引擎 " + engine + " 返回 " + e.getStatusCode().value() + ": " + msg);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("无法连接引擎 " + engine + " (" + root + "): " + e.getMessage());
        }
    }

    private String hmac(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] dig = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { throw new BizException("HMAC 签名失败"); }
    }

    private static String stripSuffix(String url, String suffix) {
        String u = url == null ? "" : url.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (u.endsWith(suffix)) u = u.substring(0, u.length() - suffix.length());
        return u;
    }
}
