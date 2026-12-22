package cn.axuu.flowkit.admin.engine;

import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.config.AdminProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Camunda 7 身份 REST：/user（读取走 /profile 子资源）/group。路径以 7.24 jar 内注解实证（ADR-0008）。引擎侧密码仅为演示常量（认证走 admin，ADR-0012）。
 * 停用用户 = 从引擎删除身份记录（candidate 计算在 admin 侧完成，引擎保留的仅是解析用身份）。
 */
@Component
public class CamundaIdentityClient implements EngineIdentityClient {
    private static final String ENGINE_PASSWORD = "***";

    private final RestClient rest;

    public CamundaIdentityClient(AdminProperties props) {
        this.rest = RestClient.builder().baseUrl(props.getEngines().getCamundaBaseUrl()).build();
    }

    @Override
    public String engine() {
        return Constants.ENGINE_CAMUNDA;
    }

    @Override
    public void upsertUser(Payloads.UserPayload p) {
        // 7.24 实测：POST /user/create 的 body 必须是嵌套 {"profile":{...},"password":"..."}
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("id", p.username());
        profile.put("firstName", p.nickname());
        profile.put("lastName", p.username());
        profile.put("email", p.email() == null ? p.username() + "@flowkit.local" : p.email());
        if (getUser(p.username()) == null) {
            post("/user/create", Map.of("profile", profile, "password", ENGINE_PASSWORD));
        } else {
            put("/user/" + p.username() + "/profile", profile);
        }
    }

    @Override
    public void deleteUser(String username) {
        delete("/user/" + username);
    }

    @Override
    public void upsertGroup(Payloads.GroupPayload p) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", p.id());
        body.put("name", p.name());
        body.put("type", "WORKFLOW");
        if (getJson("/group/" + p.id()) == null) {
            post("/group/create", body);
        } else {
            try {
                put("/group/" + p.id(), body);
            } catch (RuntimeException ignore) { /* 改名同步尽力而为（7.24 该 PUT 在部分场景会 500），成员关系更重要 */ }
        }
        // 7.24 实证：加成员是 PUT /group/{id}/members/{userId}（POST 会 405）
        if (p.members() != null) p.members().forEach(m -> putMember(p.id(), m));
        if (p.removed() != null) p.removed().forEach(m -> delete("/group/" + p.id() + "/members/" + m));
    }

    @Override
    public void deleteGroup(String id) {
        delete("/group/" + id);
    }

    /**
     * Camunda 7.24 实证（jar 内注解）：用户读取是 GET /user/{id}/profile，没有 GET /user/{id}。
     */
    @Override
    public JsonNode getUser(String username) {
        return getJson("/user/" + username + "/profile");
    }

    @Override
    public JsonNode getGroup(String id) {
        return getJson("/group/" + id);
    }

    /**
     * 7.24 实测：重复 PUT 成员 -> 500 ProcessEnginePersistenceException（不是 409）。
     * 因此目标态=先 DELETE（404 容忍）再 PUT（净新增不会再撞键）。
     */
    private void putMember(String gid, String uid) {
        delete("/group/" + gid + "/members/" + uid);
        try {
            put("/group/" + gid + "/members/" + uid, null);
        } catch (RestClientResponseException e) {
            int s = e.getStatusCode().value();
            if (s == 404) throw e; // 目标用户还不存在：留待重试（顺序修复后正常不会再发生）
            throw e;
        }
    }

    private JsonNode getJson(String path) {
        try {
            return rest.get().uri(path).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) return null;
            throw e;
        }
    }

    private void post(String path, Object body) {
        var spec = rest.post().uri(path);
        if (body != null) spec = spec.body(body);
        spec.retrieve().toBodilessEntity();
    }

    private void put(String path, Object body) {
        var spec = rest.put().uri(path);
        if (body != null) spec = spec.body(body);
        spec.retrieve().toBodilessEntity();
    }

    private void delete(String path) {
        try {
            rest.delete().uri(path).retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() != 404) throw e;
        }
    }
}