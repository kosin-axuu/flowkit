package cn.axuu.flowkit.admin.system.controller;

import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.security.UserDirectorySpi;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 只读用户目录查询接口（委托 {@link UserDirectorySpi}，供角色成员授权、任务改派/加签等选人组件调用）。
 */
@RestController
@RequestMapping("/api/admin/directory")
public class DirectoryController {
    private final UserDirectorySpi directory;

    public DirectoryController(UserDirectorySpi directory) {
        this.directory = directory;
    }

    @GetMapping("/users")
    public ApiResponse<List<UserDirectorySpi.UserProfile>> searchUsers(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.ok(directory.search(keyword, limit));
    }
}
