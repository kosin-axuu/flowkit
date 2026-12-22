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
 * Flowable 身份 REST（flowable-rest jar 实证路径）：/process-api/identity/users|groups，
 * 成员 POST /identity/groups/{gid}/members body={"id":userId}，DELETE /identity/groups/{gid}/members/{uid}。
 */
@Component
public class FlowableIdentityClient implements EngineIdentityClient {
    private static final String ENGINE_PASSWORD = "***";

    private final RestClient rest;

    public FlowableIdentityClient(AdminProperties props) {
        this.rest = RestClient.builder().baseUrl(props.getEngines().getFlowableBaseUrl()).build();
    }

    @Override
    public String engine() {
        return Constants.ENGINE_FLOWABLE;
    }

    @Override
    public void upsertUser(Payloads.UserPayload p) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", p.username());
        body.put("firstName", p.nickname());
        body.put("lastName", p.username());
        body.put("email", p.email() == null ? p.username() + "@flowkit.local" : p.email());
        if (getJson("/identity/users/" + p.username()) == null) {
            body.put("password", ENGINE_PASSWORD);
            post("/identity/users", body);
        } else {
            put("/identity/users/" + p.username(), body);
        }
    }

    @Override
    public void deleteUser(String username) {
        delete("/identity/users/" + username);
    }

    @Override
    public void upsertGroup(Payloads.GroupPayload p) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", p.id());
        body.put("name", p.name());
        body.put("type", "WORKFLOW");
        if (getJson("/identity/groups/" + p.id()) == null) post("/identity/groups", body);
        else put("/identity/groups/" + p.id(), body);
        if (p.members() != null) // 7.1 实证：MembershipRequest 字段是 userId（传 id 会 400 "UserId cannot be null"）
            p.members().forEach(m -> postMember(p.id(), m));
        if (p.removed() != null) p.removed().forEach(m -> delete("/identity/groups/" + p.id() + "/members/" + m));
    }

    @Override
    public void deleteGroup(String id) {
        delete("/identity/groups/" + id);
    }

    @Override
    public JsonNode getUser(String username) {
        return getJson("/identity/users/" + username);
    }

    @Override
    public JsonNode getGroup(String id) {
        return getJson("/identity/groups/" + id);
    }

    /**
     * 7.1 实证：重复成员返回 409 "already part of group"——目标态已达成，容忍。
     */
    private void postMember(String gid, String uid) {
        try {
            post("/identity/groups/" + gid + "/members", Map.of("userId", uid));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 409) return;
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
        rest.post().uri(path).body(body).retrieve().toBodilessEntity();
    }

    private void put(String path, Object body) {
        rest.put().uri(path).body(body).retrieve().toBodilessEntity();
    }

    private void delete(String path) {
        try {
            rest.delete().uri(path).retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() != 404) throw e;
        }
    }
}