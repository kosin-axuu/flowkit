package cn.axuu.flowkit.admin.model.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo;
import cn.axuu.flowkit.admin.model.entity.BpmFormAdapter;
import cn.axuu.flowkit.admin.model.service.CustomFormService;
import cn.axuu.flowkit.admin.model.service.FormAdapterService;
import cn.axuu.flowkit.admin.model.service.ModelService;
import cn.axuu.flowkit.admin.security.LoginPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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

@RestController
@RequestMapping("/api/admin/bpm")
public class FormAdapterController {
    private final FormAdapterService adapters;
    private final CustomFormService customForms;
    private final ModelService models;

    public FormAdapterController(FormAdapterService adapters, CustomFormService customForms, ModelService models) {
        this.adapters = adapters;
        this.customForms = customForms;
        this.models = models;
    }

    @GetMapping("/adapters")
    @PreAuthorize("@perm.has('bpm:adapter:list')")
    public ApiResponse<Page<BpmFormAdapter>> page(@RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "10") int size,
                                                  @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(adapters.page(page, size, keyword));
    }

    @GetMapping("/adapters/enabled")
    @PreAuthorize("@perm.has('bpm:model:list')")
    public ApiResponse<List<BpmFormAdapter>> enabled() {
        return ApiResponse.ok(adapters.enabled());
    }

    @PostMapping("/adapters")
    @PreAuthorize("@perm.has('bpm:adapter:create')")
    public ApiResponse<BpmFormAdapter> create(@RequestBody BpmFormAdapter req) {
        return ApiResponse.ok(adapters.create(req));
    }

    @PutMapping("/adapters/{id}")
    @PreAuthorize("@perm.has('bpm:adapter:update')")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody BpmFormAdapter req) {
        adapters.update(id, req);
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/adapters/{id}")
    @PreAuthorize("@perm.has('bpm:adapter:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        adapters.delete(id);
        return ApiResponse.ok(null);
    }

    /** 前端只打 admin：代理适配器发起表单。 */
    @GetMapping("/custom-form/start-form")
    @PreAuthorize("@perm.has('bpm:instance:start')")
    public ApiResponse<Map<String, Object>> startForm(@RequestParam String definitionId,
                                                      @AuthenticationPrincipal LoginPrincipal p) {
        BpmDefinitionInfo snap = models.snapshotOf(definitionId);
        if (snap == null) throw new cn.axuu.flowkit.admin.common.BizException("定义快照不存在");
        return ApiResponse.ok(customForms.startForm(snap, p.username()));
    }
}
