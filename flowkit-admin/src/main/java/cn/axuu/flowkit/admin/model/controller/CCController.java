package cn.axuu.flowkit.admin.model.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.model.entity.BpmCCRecord;
import cn.axuu.flowkit.admin.model.service.CcService;
import cn.axuu.flowkit.admin.security.LoginPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 我的抄送（M13）：只操作本人记录，权限走菜单 F（bpm:cc:query / bpm:cc:read）。 */
@RestController
@RequestMapping("/api/admin/bpm/cc")
public class CCController {
    private final CcService cc;

    public CCController(CcService cc) { this.cc = cc; }

    @GetMapping
    @PreAuthorize("@perm.has('bpm:cc:query')")
    public ApiResponse<Page<BpmCCRecord>> page(@AuthenticationPrincipal LoginPrincipal p,
                                               @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size,
                                               @RequestParam(required = false) Integer readFlag) {
        return ApiResponse.ok(cc.page(p.username(), readFlag, page, size));
    }

    @GetMapping("/unread")
    @PreAuthorize("@perm.has('bpm:cc:query')")
    public ApiResponse<Long> unread(@AuthenticationPrincipal LoginPrincipal p) { return ApiResponse.ok(cc.unread(p.username())); }

    @PutMapping("/{id}/read")
    @PreAuthorize("@perm.has('bpm:cc:read')")
    public ApiResponse<Void> read(@AuthenticationPrincipal LoginPrincipal p, @PathVariable Long id) { cc.markRead(id, p.username()); return ApiResponse.ok(null); }

    @PutMapping("/read-all")
    @PreAuthorize("@perm.has('bpm:cc:read')")
    public ApiResponse<Void> readAll(@AuthenticationPrincipal LoginPrincipal p) { cc.markAllRead(p.username()); return ApiResponse.ok(null); }

    @DeleteMapping("/{id}")
    @PreAuthorize("@perm.has('bpm:cc:query')")
    public ApiResponse<Void> del(@AuthenticationPrincipal LoginPrincipal p, @PathVariable Long id) { cc.deleteOwn(id, p.username()); return ApiResponse.ok(null); }
}