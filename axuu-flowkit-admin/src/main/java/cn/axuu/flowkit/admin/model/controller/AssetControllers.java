package cn.axuu.flowkit.admin.model.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.model.entity.BpmCategory;
import cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo;
import cn.axuu.flowkit.admin.model.entity.BpmForm;
import cn.axuu.flowkit.admin.model.entity.BpmTemplate;
import cn.axuu.flowkit.admin.model.service.AssetService;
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

import java.util.List;
import java.util.Map;

/** 流程资产端点（M8）：分类/表单/定义快照/模板，四枚薄 Controller 就近一篇（CRUD 形状一致，延续 CrudControllers 惯例）。 */
final class AssetControllers {
    private AssetControllers() {}
}

@RestController
@RequestMapping("/api/admin/bpm/categories")
class CategoryCrudController {
    private final AssetService svc;
    CategoryCrudController(AssetService svc) { this.svc = svc; }

    @GetMapping
    @PreAuthorize("@perm.has('bpm:category:list')")
    public ApiResponse<List<BpmCategory>> list(@RequestParam(required = false) Integer status) {
        return ApiResponse.ok(svc.categories(status));
    }
    @PostMapping
    @PreAuthorize("@perm.has('bpm:category:create')")
    public ApiResponse<BpmCategory> create(@RequestBody Map<String, Object> req) { return ApiResponse.ok(svc.categoryCreate(req)); }
    @PutMapping("/{id}")
    @PreAuthorize("@perm.has('bpm:category:update')")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> req) { svc.categoryUpdate(id, req); return ApiResponse.ok(null); }
    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('bpm:category:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) { svc.categoryDelete(id); return ApiResponse.ok(null); }
}

@RestController
@RequestMapping("/api/admin/bpm/forms")
class FormCrudController {
    private final AssetService svc;
    FormCrudController(AssetService svc) { this.svc = svc; }

    @GetMapping
    @PreAuthorize("@perm.has('bpm:form:list')")
    public ApiResponse<Page<BpmForm>> page(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size,
                                           @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(svc.forms(page, size, keyword));
    }
    @GetMapping("/all")
    @PreAuthorize("@perm.has('bpm:form:list')")
    public ApiResponse<List<BpmForm>> all() { return ApiResponse.ok(svc.formAll()); }
    @PostMapping
    @PreAuthorize("@perm.has('bpm:form:create')")
    public ApiResponse<BpmForm> create(@RequestBody Map<String, Object> req) { return ApiResponse.ok(svc.formCreate(req)); }
    @PutMapping("/{id}")
    @PreAuthorize("@perm.has('bpm:form:update')")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> req) { svc.formUpdate(id, req); return ApiResponse.ok(null); }
    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('bpm:form:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) { svc.formDelete(id); return ApiResponse.ok(null); }
}

@RestController
@RequestMapping("/api/admin/bpm/definitions")
class DefinitionQueryController {
    private final AssetService svc;
    DefinitionQueryController(AssetService svc) { this.svc = svc; }

    /** 定义快照分页（流程定义页数据源；默认 latestOnly=true 仅返回每个流程的最新版本）。 */
    @GetMapping
    @PreAuthorize("@perm.has('bpm:definition:list')")
    public ApiResponse<Page<BpmDefinitionInfo>> page(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size,
                                                     @RequestParam(required = false) String engine,
                                                     @RequestParam(required = false) String keyword,
                                                     @RequestParam(required = false) Integer suspended,
                                                     @RequestParam(defaultValue = "true") boolean latestOnly) {
        Page<BpmDefinitionInfo> p = svc.definitions(page, size, engine, keyword, suspended, latestOnly);
        p.getRecords().forEach(d -> d.setModelXml(null)); // 列表不带 XML 大字段，详情接口再给
        return ApiResponse.ok(p);
    }

    /** 定义详情（含 modelXml/candidateReport/formConf——设计器回显与轨迹叠加数据源）。 */
    @GetMapping("/{definitionId}")
    @PreAuthorize("@perm.has('bpm:definition:list')")
    public ApiResponse<BpmDefinitionInfo> detail(@PathVariable String definitionId) {
        BpmDefinitionInfo d = svc.definition(definitionId);
        return ApiResponse.ok(d);
    }
}

@RestController
@RequestMapping("/api/admin/bpm/templates")
class TemplateCrudController {
    private final AssetService svc;
    TemplateCrudController(AssetService svc) { this.svc = svc; }

    @GetMapping
    @PreAuthorize("@perm.has('bpm:template:list')")
    public ApiResponse<Page<BpmTemplate>> page(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size,
                                              @RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) Long categoryId,
                                              @RequestParam(required = false) Integer status) {
        return ApiResponse.ok(svc.templates(page, size, keyword, categoryId, status));
    }
    /** 发起大厅（模板库卡片）。 */
    @GetMapping("/enabled")
    @PreAuthorize("@perm.has('bpm:template:list')")
    public ApiResponse<List<BpmTemplate>> enabled() { return ApiResponse.ok(svc.templateEnabled()); }
    @PostMapping
    @PreAuthorize("@perm.has('bpm:template:create')")
    public ApiResponse<BpmTemplate> create(@RequestBody Map<String, Object> req) { return ApiResponse.ok(svc.templateCreate(req)); }
    @PutMapping("/{id}")
    @PreAuthorize("@perm.has('bpm:template:update')")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> req) { svc.templateUpdate(id, req); return ApiResponse.ok(null); }
    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('bpm:template:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) { svc.templateDelete(id); return ApiResponse.ok(null); }
}