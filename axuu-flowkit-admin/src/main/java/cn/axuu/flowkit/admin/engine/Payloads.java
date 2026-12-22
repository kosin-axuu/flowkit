package cn.axuu.flowkit.admin.engine;

import java.util.List;

/**
 * 同步载荷（Jackson 序列化后存 admin_sync_task.payload）。
 */
public final class Payloads {
    private Payloads() {
    }

    /**
     * 用户载荷：username 即引擎 principal；groups=角色码+dept-N（组不存在时引擎侧幂等创建由 upsertGroup 保证）。
     */
    public record UserPayload(String username, String nickname, String email, List<String> groups) {
    }

    /**
     * 组载荷：members=期望成员全量（增量 add），removed=需回收的旧成员。
     */
    public record GroupPayload(String id, String name, List<String> members, List<String> removed) {
    }
}