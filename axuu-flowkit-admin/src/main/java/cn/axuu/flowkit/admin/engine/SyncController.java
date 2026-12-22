package cn.axuu.flowkit.admin.engine;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.admin.common.ApiResponse;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.system.entity.AdminSyncTask;
import cn.axuu.flowkit.admin.system.mapper.AdminSyncTaskMapper;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 同步运维面：队列查看/手动重试/全量重放/引擎侧回读（M1 验收就靠它）。
 */
@RestController
@RequestMapping("/api/admin/sync")
public class SyncController {
    private final AdminSyncTaskMapper taskMapper;
    private final SyncTaskService queue;
    private final OrgSyncService orgSync;
    private final Map<String, EngineIdentityClient> clients;

    public SyncController(AdminSyncTaskMapper taskMapper, SyncTaskService queue, OrgSyncService orgSync,
                          List<EngineIdentityClient> clientList) {
        this.taskMapper = taskMapper;
        this.queue = queue;
        this.orgSync = orgSync;
        this.clients = clientList.stream().collect(Collectors.toMap(EngineIdentityClient::engine, Function.identity()));
    }

    @GetMapping("/tasks")
    @PreAuthorize("@perm.has('system:role:list')")
    public ApiResponse<Page<AdminSyncTask>> tasks(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size,
                                                  @RequestParam(required = false) String status) {
        QueryWrapper<AdminSyncTask> qw = new QueryWrapper<>();
        if (status != null && !status.isBlank()) qw.eq("status", status);
        return ApiResponse.ok(taskMapper.selectPage(new Page<>(page, size), qw.orderByDesc("id")));
    }

    @PostMapping("/tasks/{id}/retry")
    @PreAuthorize("@perm.has('system:role:update')")
    public ApiResponse<Void> retry(@PathVariable Long id) {
        queue.retryNow(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/replay")
    @PreAuthorize("@perm.has('system:role:update')")
    public ApiResponse<Integer> replay() {
        return ApiResponse.ok(orgSync.replayAll());
    }

    /**
     * 清空队列（演示重置/排障用）。
     */
    @DeleteMapping("/tasks/clear")
    @PreAuthorize("@perm.has('system:role:update')")
    public ApiResponse<Integer> clear() {
        return ApiResponse.ok(taskMapper.delete(new QueryWrapper<AdminSyncTask>().isNotNull("id")));
    }

    /**
     * 回读引擎身份（验收：admin 建的用户在 10081/10082 查得到）。
     */
    @GetMapping("/engines/{engine}/users/{username}")
    @PreAuthorize("@perm.has('system:user:list')")
    public ApiResponse<JsonNode> engineUser(@PathVariable String engine, @PathVariable String username) {
        EngineIdentityClient c = clients.get(engine);
        if (c == null) throw new BizException("未知引擎: " + engine);
        return ApiResponse.ok(c.getUser(username));
    }

    @GetMapping("/engines/{engine}/groups/{id}")
    @PreAuthorize("@perm.has('system:user:list')")
    public ApiResponse<JsonNode> engineGroup(@PathVariable String engine, @PathVariable String id) {
        EngineIdentityClient c = clients.get(engine);
        if (c == null) throw new BizException("未知引擎: " + engine);
        return ApiResponse.ok(c.getGroup(id));
    }
}