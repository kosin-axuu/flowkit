package cn.axuu.flowkit.admin.model.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.model.entity.BpmModel;
import cn.axuu.flowkit.admin.model.service.BpmnValidator;
import cn.axuu.flowkit.admin.model.service.ModelService;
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

import java.util.Map;

/** 模型生命周期端点族（bpm:model:* / bpm:definition:*）。 */
@RestController
@RequestMapping("/api/admin/bpm")
public class ModelController {
    private final ModelService service;
    private final cn.axuu.flowkit.admin.model.service.ModelTransferService transfer;

    public ModelController(ModelService service, cn.axuu.flowkit.admin.model.service.ModelTransferService transfer) { this.service = service; this.transfer = transfer; }

    @GetMapping("/models")
    @PreAuthorize("@perm.has('bpm:model:list')")
    public ApiResponse<Page<BpmModel>> page(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size,
                                            @RequestParam(required = false) String keyword, @RequestParam(required = false) String engine,
                                            @RequestParam(required = false) String status, @RequestParam(required = false) Long categoryId) {
        return ApiResponse.ok(service.page(page, size, keyword, engine, status, categoryId));
    }

    @GetMapping("/models/{id}")
    @PreAuthorize("@perm.has('bpm:model:list')")
    public ApiResponse<BpmModel> detail(@PathVariable Long id) { return ApiResponse.ok(service.get(id)); }

    @PostMapping("/models")
    @PreAuthorize("@perm.has('bpm:model:create')")
    public ApiResponse<BpmModel> create(@RequestBody BpmModel req) { return ApiResponse.ok(service.create(req)); }

    @PutMapping("/models/{id}")
    @PreAuthorize("@perm.has('bpm:model:update')")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody BpmModel req) { service.updateMeta(id, req); return ApiResponse.ok(null); }

    @PutMapping("/models/{id}/xml")
    @PreAuthorize("@perm.has('bpm:model:update')")
    public ApiResponse<Void> saveXml(@PathVariable Long id, @RequestBody Map<String, String> body) {
        service.saveXml(id, body.get("xml"));
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/models/{id}")
    @PreAuthorize("@perm.has('bpm:model:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) { service.delete(id); return ApiResponse.ok(null); }

    @PostMapping("/models/{id}/validate")
    @PreAuthorize("@perm.has('bpm:model:update')")
    public ApiResponse<BpmnValidator.Result> validate(@PathVariable Long id) { return ApiResponse.ok(service.validate(id)); }

    @PutMapping("/models/{id}/field-perms")
    @PreAuthorize("@perm.has('bpm:model:update')")
    public ApiResponse<Void> saveFieldPerms(@PathVariable Long id,
                                            @RequestBody java.util.Map<String, java.util.Map<String, String>> perms) {
        service.saveFieldPerms(id, perms);
        return ApiResponse.ok(null);
    }

    // ---- M22 导入/导出 ----

    @PostMapping("/models/import")
    @PreAuthorize("@perm.has('bpm:model:create')")
    public ApiResponse<cn.axuu.flowkit.admin.model.entity.BpmModel> importBpmn(
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            @RequestParam(required = false) String engine,
            @RequestParam(required = false) String key) {
        try {
            return ApiResponse.ok(transfer.importBpmn(file.getBytes(), file.getOriginalFilename(), engine, key));
        } catch (java.io.IOException e) {
            throw new cn.axuu.flowkit.admin.common.BizException("读取上传文件失败");
        }
    }

    @GetMapping("/models/{id}/export")
    @PreAuthorize("@perm.has('bpm:model:export')")
    public org.springframework.http.ResponseEntity<byte[]> exportOne(@PathVariable Long id) {
        byte[] body = transfer.exportOne(id);
        return org.springframework.http.ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.attachment().filename(transfer.filenameOf(id)).build().toString())
                .contentType(org.springframework.http.MediaType.APPLICATION_XML)
                .body(body);
    }

    @PostMapping("/models/export-zip")
    @PreAuthorize("@perm.has('bpm:model:export')")
    public org.springframework.http.ResponseEntity<byte[]> exportZip(@RequestBody cn.axuu.flowkit.admin.system.dto.Reqs.IdsReq req) {
        byte[] body = transfer.exportZip(req.ids());
        return org.springframework.http.ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.attachment().filename("flowkit-models.zip").build().toString())
                .contentType(org.springframework.http.MediaType.parseMediaType("application/zip"))
                .body(body);
    }

    @PostMapping("/models/{id}/deploy")
    @PreAuthorize("@perm.has('bpm:model:deploy')")
    public ApiResponse<Map<String, Object>> deploy(@PathVariable Long id) { return ApiResponse.ok(service.deploy(id)); }

    @GetMapping("/models/{id}/definitions")
    @PreAuthorize("@perm.has('bpm:definition:list')")
    public ApiResponse<Object> snapshots(@PathVariable Long id) { return ApiResponse.ok(service.snapshots(id)); }

    @PostMapping("/definitions/{definitionId}/suspend")
    @PreAuthorize("@perm.has('bpm:definition:update')")
    public ApiResponse<Void> suspend(@PathVariable String definitionId) { service.setSuspended(definitionId, true); return ApiResponse.ok(null); }

    @PostMapping("/definitions/{definitionId}/activate")
    @PreAuthorize("@perm.has('bpm:definition:update')")
    public ApiResponse<Void> activate(@PathVariable String definitionId) { service.setSuspended(definitionId, false); return ApiResponse.ok(null); }

    @DeleteMapping("/definitions/{definitionId}/deployment")
    @PreAuthorize("@perm.has('bpm:definition:update')")
    public ApiResponse<Void> deleteDeployment(@PathVariable String definitionId, @RequestParam(defaultValue = "false") boolean force) {
        service.deleteDeployment(definitionId, force);
        return ApiResponse.ok(null);
    }

    /** M2 验收专用：发起实例 + 查任务（正式版发起走 M4 工作台）。 */
    @PostMapping("/definitions/{definitionId}/start-demo")
    @PreAuthorize("@perm.has('bpm:definition:update')")
    public ApiResponse<JsonNode> startDemo(@PathVariable String definitionId, @RequestBody(required = false) Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        Map<String, Object> vars = body == null ? Map.of() : (Map<String, Object>) body.getOrDefault("variables", Map.of());
        String bk = body == null ? null : (String) body.get("businessKey");
        return ApiResponse.ok(service.startDemo(definitionId, bk, vars));
    }

    @GetMapping("/instances/{processInstanceId}/tasks")
    @PreAuthorize("@perm.has('bpm:task:list')")
        public ApiResponse<JsonNode> tasks(@PathVariable String processInstanceId,
                                       @RequestParam(defaultValue = "flowable") String engine) {
        return ApiResponse.ok(service.demoTasks(engine, processInstanceId));
}
}
