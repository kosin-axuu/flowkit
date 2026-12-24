package cn.axuu.flowkit.admin.model.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog;
import cn.axuu.flowkit.admin.model.service.InstanceService;
import cn.axuu.flowkit.admin.security.LoginPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 实例运维（M4b）：带归因发起、我发起的、撤回、撤销。
 */
@RestController
@RequestMapping("/api/admin/bpm/instances")
public class InstanceController {
    private final InstanceService service;
    private final cn.axuu.flowkit.admin.model.service.PrintService printService;

    public InstanceController(InstanceService service, cn.axuu.flowkit.admin.model.service.PrintService printService) {
        this.service = service;
        this.printService = printService;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "AdminStartInstanceReq", description = "管理台发起流程实例请求体")
    public record StartInstanceReq(
            @Schema(description = "业务单据号（选填）", example = "LEAVE-1001")
            String businessKey,
            @Schema(description = "初始流程变量键值对（选填，供网关条件/EL 表达式 ${xxx} 与表单回显使用）", example = "{\"days\":3,\"amount\":5000,\"approved\":true}")
            Map<String, Object> variables,
            @Schema(description = "可选：按节点 taskDefinitionKey 预指定各节点处理人（支持单账号、role:角色码或逗号分隔多账号）", example = "{\"deptApprove\":\"zhang\",\"financeApprove\":\"li\"}")
            Map<String, Object> nodeAssignees) {
    }

    /**
     * 工作台发起：支持传入业务单号、初始流程变量 variables 及按节点预指定处理人 nodeAssignees。
     */
    @Operation(summary = "发起流程实例", description = "按已部署流程定义 ID 发起实例，支持传入 businessKey、初始流程变量 variables 与按节点预指定处理人 nodeAssignees。")
    @PostMapping("/start/{engine}/{definitionId}")
    @PreAuthorize("@perm.has('bpm:instance:start')")
    public ApiResponse<com.fasterxml.jackson.databind.JsonNode> start(@PathVariable String engine,
                                                                      @PathVariable String definitionId,
                                                                      @AuthenticationPrincipal LoginPrincipal p,
                                                                      @RequestBody(required = false) StartInstanceReq body) {
        Map<String, Object> vars = new java.util.LinkedHashMap<>(body == null || body.variables() == null ? Map.of() : body.variables());
        if (body != null && body.nodeAssignees() != null && !body.nodeAssignees().isEmpty()) {
            vars.put("nodeAssignees", body.nodeAssignees());
        }
        String bk = body == null ? null : body.businessKey();
        return ApiResponse.ok(service.start(engine, definitionId, bk, vars, p.username()));
    }

    /** 查询当前登录人发起的流程实例分页列表。 */
    @GetMapping("/mine")
    @PreAuthorize("@perm.has('bpm:task:list')")
    public ApiResponse<Page<BpmInstanceStartLog>> mine(@AuthenticationPrincipal LoginPrincipal p,
                                                       @RequestParam(defaultValue = "1") int page,
                                                       @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(service.mine(p.username(), page, size));
    }

    /** 发起人或上一节点办理人撤回流程实例至最近办结节点（要求后续节点尚未认领）。 */
    @PostMapping("/{engine}/{processInstanceId}/withdraw")
    @PreAuthorize("@perm.has('bpm:task:withdraw')")
    public ApiResponse<Void> withdraw(@PathVariable String engine, @PathVariable String processInstanceId,
                                      @AuthenticationPrincipal LoginPrincipal p) {
        service.withdraw(engine, processInstanceId, p.username());
        return ApiResponse.ok(null);
    }

    /** 终止/撤销在途流程实例（写入终止原因）。 */
    @PostMapping("/{engine}/{processInstanceId}/cancel")
    @PreAuthorize("@perm.has('bpm:instance:cancel')")
    public ApiResponse<Void> cancel(@PathVariable String engine, @PathVariable String processInstanceId,
                                    @AuthenticationPrincipal LoginPrincipal p,
                                    @RequestBody(required = false) Map<String, String> body) {
        service.cancel(engine, processInstanceId, body == null ? null : body.get("reason"), p);
        return ApiResponse.ok(null);
    }

    // ---- M5 实例运维：轨迹 / 变量 / 迁移（实证端点见 InstanceService 与引擎客户端注释） ----

    /** 分页查询流程实例列表（基于引擎历史表，支持按 status=all/running/finished 与关键词/精确实例 ID 过滤）。 */
    @GetMapping("/running/{engine}")
    @PreAuthorize("@perm.has('bpm:instance:list')")
    public ApiResponse<Map<String, Object>> running(@PathVariable String engine, @AuthenticationPrincipal LoginPrincipal p,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "10") int size,
                                                    @RequestParam(required = false) String keyword,
                                                    @RequestParam(defaultValue = "all") String status) {
        return ApiResponse.ok(service.running(engine, p, page, size, keyword, status));
    }

    /** 查询流程实例变量（在途实例读运行时变量，已办结实例自动回落读历史变量）。 */
    @GetMapping("/{engine}/{processInstanceId}/variables")
    @PreAuthorize("@perm.has('bpm:instance:list')")
    public ApiResponse<com.fasterxml.jackson.databind.JsonNode> variables(@PathVariable String engine, @PathVariable String processInstanceId,
                                                                          @AuthenticationPrincipal LoginPrincipal p) {
        return ApiResponse.ok(service.variables(engine, processInstanceId, p));
    }

    /** 查询流程实例流转轨迹、审批意见与 BPMN XML（供流程图高亮追踪）。 */
    @GetMapping("/{engine}/{processInstanceId}/trace")
    @PreAuthorize("@perm.has('bpm:instance:trace')")
    public ApiResponse<Map<String, Object>> trace(@PathVariable String engine, @PathVariable String processInstanceId,
                                                  @AuthenticationPrincipal LoginPrincipal p) {
        return ApiResponse.ok(service.trace(engine, processInstanceId, p));
    }

    /**
     * M15 打印导出：format=html 预览（自包含审批单，含打印/下载工具条）；format=pdf 本机 Chrome headless 渲染。
     */
    @GetMapping("/{engine}/{processInstanceId}/print")
    @PreAuthorize("@perm.has('bpm:instance:print')")
    public org.springframework.http.ResponseEntity<byte[]> print(@PathVariable String engine, @PathVariable String processInstanceId,
                                                                 @RequestParam(defaultValue = "html") String format,
                                                                 @AuthenticationPrincipal LoginPrincipal p,
                                                                 jakarta.servlet.http.HttpServletRequest req) {
        boolean defPort = ("http".equals(req.getScheme()) && req.getServerPort() == 80) || ("https".equals(req.getScheme()) && req.getServerPort() == 443);
        String apiBase = req.getScheme() + "://" + req.getServerName() + (defPort ? "" : ":" + req.getServerPort()) + "/api/admin";
        String html = printService.buildHtml(engine, processInstanceId, p, apiBase);
        if ("pdf".equalsIgnoreCase(format)) {
            byte[] pdf = printService.toPdf(html);
            String fn = printService.fileName(null, processInstanceId);
            String enc = URLEncoder.encode(fn, StandardCharsets.UTF_8).replace("+", "%20");
            return org.springframework.http.ResponseEntity.ok()
                    .contentType(org.springframework.http.MediaType.APPLICATION_PDF)
                    .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                            "inline; filename=\"print-" + processInstanceId.substring(0, Math.min(8, processInstanceId.length())) + ".pdf\"; filename*=UTF-8''" + enc)
                    .body(pdf);
        }
        return org.springframework.http.ResponseEntity.ok()
                .contentType(new org.springframework.http.MediaType("text", "html", StandardCharsets.UTF_8))
                .body(html.getBytes(StandardCharsets.UTF_8));
    }

    @PutMapping("/{engine}/{processInstanceId}/variables")
    @PreAuthorize("@perm.has('bpm:instance:variable')")
    public ApiResponse<JsonNode> putVariables(@PathVariable String engine, @PathVariable String processInstanceId,
                                              @AuthenticationPrincipal LoginPrincipal p,
                                              @RequestBody Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        Map<String, Object> vars = (Map<String, Object>) body.getOrDefault("variables", Map.of());
        return ApiResponse.ok(service.setVariables(engine, processInstanceId, vars, p));
    }

    @DeleteMapping("/{engine}/{processInstanceId}/variables/{name}")
    @PreAuthorize("@perm.has('bpm:instance:variable')")
    public ApiResponse<JsonNode> deleteVariable(@PathVariable String engine, @PathVariable String processInstanceId,
                                                @AuthenticationPrincipal LoginPrincipal p, @PathVariable String name) {
        return ApiResponse.ok(service.removeVariable(engine, processInstanceId, name, p));
    }

    @GetMapping("/{engine}/{processInstanceId}/migration")
    @PreAuthorize("@perm.has('bpm:instance:migrate')")
    public ApiResponse<Map<String, Object>> migrationPreview(@PathVariable String engine, @PathVariable String processInstanceId,
                                                             @AuthenticationPrincipal LoginPrincipal p,
                                                             @RequestParam String targetDefinitionId) {
        return ApiResponse.ok(service.migrationPreview(engine, processInstanceId, targetDefinitionId, p));
    }

    @PostMapping("/{engine}/{processInstanceId}/migration")
    @PreAuthorize("@perm.has('bpm:instance:migrate')")
    public ApiResponse<Void> migrate(@PathVariable String engine, @PathVariable String processInstanceId,
                                     @AuthenticationPrincipal LoginPrincipal p,
                                     @RequestBody Map<String, Object> body) {
        String tgt = String.valueOf(body.get("targetDefinitionId"));
        @SuppressWarnings("unchecked")
        List<Map<String, String>> maps = (List<Map<String, String>>) body.getOrDefault("mappings", List.of());
        service.migrate(engine, processInstanceId, tgt, maps, p);
        return ApiResponse.ok(null);
    }
}
