package cn.axuu.flowkit.admin.system.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.model.service.NotifyService;
import cn.axuu.flowkit.admin.security.LoginPrincipal;
import cn.axuu.flowkit.admin.system.entity.SysNotifyMessage;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 站内信（消息中心）。 */
@RestController
@RequestMapping("/api/admin/system/notifications")
public class NoticeController {
    private final NotifyService service;

    public NoticeController(NotifyService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("@perm.has('system:notice:list')")
    public ApiResponse<Page<SysNotifyMessage>> mine(@AuthenticationPrincipal LoginPrincipal p,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "10") int size,
                                                    @RequestParam(required = false) Boolean unread) {
        return ApiResponse.ok(service.mine(p.username(), page, size, unread));
    }

    @GetMapping("/unread-count")
    @PreAuthorize("@perm.has('system:notice:list')")
    public ApiResponse<Long> unreadCount(@AuthenticationPrincipal LoginPrincipal p) {
        return ApiResponse.ok(service.unreadCount(p.username()));
    }

    @PostMapping("/{id}/read")
    @PreAuthorize("@perm.has('system:notice:update')")
    public ApiResponse<Void> read(@AuthenticationPrincipal LoginPrincipal p, @PathVariable Long id) {
        service.markRead(id, p.username());
        return ApiResponse.ok(null);
    }

    @PostMapping("/read-all")
    @PreAuthorize("@perm.has('system:notice:update')")
    public ApiResponse<Void> readAll(@AuthenticationPrincipal LoginPrincipal p) {
        service.markAllRead(p.username());
        return ApiResponse.ok(null);
    }
}