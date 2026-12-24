package cn.axuu.flowkit.admin.model.service;

import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.admin.config.AdminProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

/**
 * Flowable 仓库/运行 REST（flowable-rest 实证路径，前缀 flowable-base-url=/process-api）。
 * 只放 M2 需要的定义生命周期动作；实例运维动作按 ROADMAP 归 M5。
 */
@Component
public class EngineFlowableClient implements EngineGateway {
    private final RestClient rest;

    public EngineFlowableClient(AdminProperties props) {
        this.rest = RestClient.builder().baseUrl(props.getEngines().getFlowableBaseUrl()).build();
    }

    @Override public String engine() { return cn.axuu.flowkit.admin.common.Constants.ENGINE_FLOWABLE; }

    /**
     * Flowable 7.1 实证（jar 源码）：POST /repository/deployments 仅接受 multipart/form-data，
     * 字段 deploymentName/tenantId，文件部件名任意（作为引擎内资源名）。
     */
    @Override
    public DeployResult deploy(String name, String tenantId, String resourceName, String xml) {
        var parts = new org.springframework.util.LinkedMultiValueMap<String, Object>();
        parts.add("deploymentName", name);
        if (tenantId != null && !tenantId.isBlank()) parts.add("tenantId", tenantId);
        parts.add("resource", new org.springframework.core.io.ByteArrayResource(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            @Override public String getFilename() { return resourceName; }
        });
        JsonNode resp = rest.post().uri("/repository/deployments")
                .contentType(org.springframework.http.MediaType.MULTIPART_FORM_DATA)
                .body(parts).retrieve().body(JsonNode.class);
        if (resp == null || resp.path("id").isMissingNode()) throw new IllegalStateException("部署无响应 id");
        String deploymentId = resp.path("id").asText();
        JsonNode defs = definitionsOf(deploymentId);
        JsonNode def = defs.path("data").path(0);
        if (def.isMissingNode()) throw new IllegalStateException("部署成功但查不到定义");
        return new DeployResult(deploymentId, def.path("id").asText(), def.path("version").asInt());
    }

    public JsonNode definitionsOf(String deploymentId) {
        return rest.get().uri("/repository/process-definitions?deploymentId=" + deploymentId).retrieve().body(JsonNode.class);
    }

    @Override public JsonNode definition(String id) {
        try { return rest.get().uri("/repository/process-definitions/" + id).retrieve().body(JsonNode.class); }
        catch (RestClientResponseException e) { if (e.getStatusCode().value() == 404) return null; throw e; }
    }

    /** 挂起/激活（7.1 jar 实证）：PUT /repository/process-definitions/{id} + {"action":"suspend|activate",
     *  includeProcessInstances:false} —— 老实例继续跑，只拦新发起（芋道同款语义）。 */
    @Override public void updateState(String definitionId, boolean suspended) {
        rest.put().uri("/repository/process-definitions/" + definitionId)
                .body(Map.of("action", suspended ? "suspend" : "activate", "includeProcessInstances", false))
                .retrieve().toBodilessEntity();
    }

    @Override public void deleteDeployment(String id, boolean cascade) {
        rest.delete().uri("/repository/deployments/" + id + "?cascade=" + cascade).retrieve().toBodilessEntity();
    }

    @Override public JsonNode startInstance(String definitionId, String businessKey, Map<String, Object> variables) {
        var spec = rest.post().uri("/runtime/process-instances");
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("processDefinitionId", definitionId);
        if (businessKey != null) body.put("businessKey", businessKey);
        if (variables != null && !variables.isEmpty()) {
            body.put("variables", variables.entrySet().stream()
                    .map(e -> Map.of("name", e.getKey(), "type", guessType(e.getValue()), "value", e.getValue())).toList());
        }
        return spec.body(body).retrieve().body(JsonNode.class);
    }

    @Override public JsonNode tasksOf(String processInstanceId) {
        return rest.get().uri("/runtime/tasks?processInstanceId=" + processInstanceId).retrieve().body(JsonNode.class);
    }

    // ---- M4 任务域 ----
    @Override
    public com.fasterxml.jackson.databind.JsonNode candidateTasks(String username, java.util.List<String> groupIds, int window) {
        // Flowable REST：分别按 candidateUser 与 candidateGroups 查询再合并，避免用户拥有角色组时漏掉直接指定给本人的候选任务
        var arr = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
        if (username != null && !username.isBlank()) {
            String u = java.net.URLEncoder.encode(username.trim(), java.nio.charset.StandardCharsets.UTF_8);
            JsonNode byUser = get("/runtime/tasks?candidateUser=" + u + "&size=" + window + "&sort=createTime&order=desc");
            if (byUser != null && byUser.path("data").isArray()) byUser.path("data").forEach(arr::add);
        }
        if (groupIds != null && !groupIds.isEmpty()) {
            String groups = groupIds.stream().filter(g -> g != null && !g.isBlank()).map(String::trim)
                    .collect(java.util.stream.Collectors.joining(","));
            if (!groups.isEmpty()) {
                String ge = java.net.URLEncoder.encode(groups, java.nio.charset.StandardCharsets.UTF_8);
                JsonNode byGroups = get("/runtime/tasks?candidateGroups=" + ge + "&size=" + window + "&sort=createTime&order=desc");
                if (byGroups != null && byGroups.path("data").isArray()) byGroups.path("data").forEach(arr::add);
            }
        }
        return arr;
    }

    @Override
    public com.fasterxml.jackson.databind.JsonNode assignedTasks(String username, int window) {
        String u = java.net.URLEncoder.encode(username.trim(), java.nio.charset.StandardCharsets.UTF_8);
        return get("/runtime/tasks?assignee=" + u + "&size=" + window + "&sort=createTime&order=desc");
    }

    @Override
    public com.fasterxml.jackson.databind.JsonNode allActiveTasks(int window) {
        return get("/runtime/tasks?size=" + window + "&sort=createTime&order=desc");
    }

    @Override
    public com.fasterxml.jackson.databind.JsonNode taskIdentityLinks(String taskId) {
        try {
            return get("/runtime/tasks/" + taskId + "/identitylinks");
        } catch (Exception ignored) {
            return null;
        }
    }

    @Override
    public com.fasterxml.jackson.databind.JsonNode doneTasks(String username, int window) {
        return get("/history/historic-task-instances?taskAssignee=" + username + "&finished=true&size=" + window + "&sort=endTime&order=desc");
    }

    @Override
    public com.fasterxml.jackson.databind.JsonNode startedInstances(String username, int window) {
        return get("/history/historic-process-instances?startedBy=" + username + "&size=" + window + "&sort=startTime&order=desc");
    }

    /** 运行时优先，已办结任务回落历史端点（工作台已办详情共用）。 */
    @Override
    public com.fasterxml.jackson.databind.JsonNode task(String taskId) {
        try { return get("/runtime/tasks/" + taskId); }
        catch (org.springframework.web.client.HttpClientErrorException.NotFound e) {
            return get("/history/historic-task-instances?taskId=" + taskId).path("data").path(0);
        }
    }

    /** 7.1 实测：REST action 只有 complete/claim/delegate/resolve；改派与取消认领走 PUT /runtime/tasks/{id} 更新 assignee（""=释放）。 */
    @Override public void claim(String taskId, String username) { action(taskId, Map.of("action", "claim", "assignee", username)); }
    @Override
    public String createSubTask(String name, String assignee, String parentTaskId, String description) {
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("name", name);
        body.put("assignee", assignee);
        body.put("parentTaskId", parentTaskId);
        if (description != null) body.put("description", description);
        JsonNode resp = rest.post().uri("/runtime/tasks").contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(body).retrieve().body(JsonNode.class);
        return resp == null ? null : resp.path("id").asText(null);
    }

    @Override
    public void deleteTask(String taskId) {
        rest.delete().uri("/runtime/tasks/" + taskId).retrieve().toBodilessEntity();
    }

    /** 实测：PUT {"assignee":null} 即释放认领（"" 会被 isNotEmpty 门跳过）。 */
    @Override public void unclaim(String taskId) { put(taskId, java.util.Collections.singletonMap("assignee", null)); }
    @Override public void transfer(String taskId, String toUsername) { put(taskId, Map.of("assignee", toUsername)); }
    @Override public void delegate(String taskId, String toUsername) { action(taskId, Map.of("action", "delegate", "assignee", toUsername)); }
    @Override public void resolve(String taskId, String username) { action(taskId, Map.of("action", "resolve")); }

    @Override
    public void complete(String taskId, String username, java.util.Map<String, Object> variables) {
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("action", "complete");
        if (variables != null && !variables.isEmpty()) {
            body.put("variables", variables.entrySet().stream()
                    .map(en -> Map.of("name", en.getKey(), "type", guessType(en.getValue()), "value", en.getValue())).toList());
        }
        action(taskId, body);
    }

    @Override
    public void comment(String taskId, String type, String message) {
        // 7.1 实证：CommentRequest 有 saveProcessInstanceId 开关，不置 true 则评论不挂流程实例，按 pid 历史查询为空
        rest.post().uri("/runtime/tasks/" + taskId + "/comments")
                .body(Map.of("type", type, "message", message, "saveProcessInstanceId", true))
                .retrieve().toBodilessEntity();
    }

    @Override
    public com.fasterxml.jackson.databind.JsonNode instanceVariables(String processInstanceId) {
        return get("/runtime/process-instances/" + processInstanceId + "/variables");
    }

    @Override
    public com.fasterxml.jackson.databind.JsonNode processComments(String processInstanceId) {
        return get("/history/historic-process-instances/" + processInstanceId + "/comments");
    }

    private com.fasterxml.jackson.databind.JsonNode get(String path) {
        return rest.get().uri(path).retrieve().body(com.fasterxml.jackson.databind.JsonNode.class);
    }

    /** 7.1 实证：POST /runtime/process-instances/{id}/change-state {cancelActivityIds, startActivityIds}。 */
    @Override
    public void changeState(String processInstanceId, java.util.List<String> cancelActivityIds, String startActivityId) {
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("cancelActivityIds", cancelActivityIds);
        body.put("startActivityIds", java.util.List.of(startActivityId));
        rest.post().uri("/runtime/process-instances/" + processInstanceId + "/change-state")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(body).retrieve().toBodilessEntity();
    }

    /** deleteReason 是 query param（7.1 api 实证）。 */
    @Override
    public void terminateInstance(String processInstanceId, String reason) {
        String q = reason == null ? "" : "?deleteReason=" + java.net.URLEncoder.encode(reason, java.nio.charset.StandardCharsets.UTF_8);
        rest.delete().uri("/runtime/process-instances/" + processInstanceId + q).retrieve().toBodilessEntity();
    }

    private void put(String taskId, java.util.Map<String, Object> body) {

        rest.put().uri("/runtime/tasks/" + taskId).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(body).retrieve().toBodilessEntity();
    }

    private void action(String taskId, java.util.Map<String, Object> body) {
        rest.post().uri("/runtime/tasks/" + taskId).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(body).retrieve().toBodilessEntity();
    }

    private static String guessType(Object v) {
        if (v instanceof Integer) return "integer";
        if (v instanceof Long) return "long";
        if (v instanceof Double || v instanceof Float || v instanceof java.math.BigDecimal) return "double";
        if (v instanceof Boolean) return "boolean";
        return "string";
    }
    // ================= M5 实例运维（flowable-rest 7.1 sources 实证） =================

    @Override
    public JsonNode instance(String processInstanceId) {
        try { return get("/runtime/process-instances/" + processInstanceId); }
        catch (RestClientResponseException e) { if (e.getStatusCode().value() == 404) return null; throw e; }
    }

    /** 7.1 实证：GET /history/historic-variable-instances?processInstanceId= → {data:[{variable:{name,type,value}}]}，此处归一为 [{name,type,value}]。 */
    @Override
    public JsonNode historyVariables(String processInstanceId) {
        JsonNode n = get("/history/historic-variable-instances?processInstanceId=" + processInstanceId + "&size=500");
        var factory = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;
        var arr = factory.arrayNode();
        JsonNode data = n == null ? arr : (n.isArray() ? n : n.path("data"));
        if (data.isArray()) for (JsonNode x : data) {
            JsonNode v = x.path("variable");
            var o = factory.objectNode();
            o.set("name", v.hasNonNull("name") ? v.get("name") : x.path("name"));
            o.set("type", v.path("type"));
            o.set("value", v.get("value"));
            arr.add(o);
        }
        return arr;
    }

    @Override
    public JsonNode runningInstances(int window) {
        return get("/runtime/process-instances?start=0&size=" + window);
    }

    @Override
    public JsonNode historicInstances(int window, String status) {
        String filter = "running".equalsIgnoreCase(status) ? "&finished=false"
                : ("finished".equalsIgnoreCase(status) ? "&finished=true" : "");
        return get("/history/historic-process-instances?sort=startTime&order=desc&start=0&size=" + window + filter);
    }

    @Override
    public JsonNode historicInstance(String processInstanceId) {
        try {
            return get("/history/historic-process-instances/" + processInstanceId);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) return null;
            throw e;
        }
    }

    /** 7.1 实证：无 /count 端点 → 取列表信封 total（size=1 只为拿信封）。 */
    @Override
    public int countRunningInstances() {
        JsonNode n = get("/runtime/process-instances?start=0&size=1");
        return n == null ? 0 : n.path("total").asInt(0);
    }

    /** 7.1 实证：PUT /runtime/process-instances/{id}/variables 收 RestVariable 数组 [{name,type,value}]，缺省 global 作用域，存在即覆盖。 */
    @Override
    public void upsertInstanceVariables(String processInstanceId, Map<String, Object> vars) {
        List<Map<String, Object>> list = vars.entrySet().stream()
                .map(en -> Map.of("name", en.getKey(), "type", guessType(en.getValue()), "value", en.getValue()))
                .map(m -> (Map<String, Object>) m).toList();
        rest.put().uri("/runtime/process-instances/" + processInstanceId + "/variables")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(list).retrieve().toBodilessEntity();
    }

    @Override
    public void deleteInstanceVariable(String processInstanceId, String name) {
        rest.delete().uri("/runtime/process-instances/" + processInstanceId + "/variables/"
                + java.net.URLEncoder.encode(name, java.nio.charset.StandardCharsets.UTF_8)).retrieve().toBodilessEntity();
    }

    /** 7.1 实证：GET /history/historic-activity-instances?processInstanceId=（响应 {data:[...]} 包壳，这里统一解包成数组）。 */
    @Override
    public JsonNode activityTrace(String processInstanceId) {
        JsonNode n = get("/history/historic-activity-instances?processInstanceId=" + processInstanceId + "&size=500");
        return n == null ? null : (n.isArray() ? n : n.path("data"));
    }

    /** flowable 7.1 无迁移 generate/validate REST（ProcessInstanceResource 全量实证仅 /migrate）→ null，由 InstanceService 本地 diff。 */
    @Override
    public JsonNode migrationGenerate(String sourceDefinitionId, String targetDefinitionId) { return null; }

    /** 7.1 实证：POST /runtime/process-instances/{id}/migrate，body 为 migrationDocument 原始 JSON（@RequestBody String），200 无内容。
     *  字段名出处 ProcessInstanceMigrationDocumentConstants（jar sources 逐行实证）：toProcessDefinitionId / activityMappings[{fromActivityId,toActivityId}]。 */
    @Override
    public void migrateInstance(String processInstanceId, String sourceDefinitionId, String targetDefinitionId, List<Map<String, String>> mappings) {
        Map<String, Object> doc = new java.util.LinkedHashMap<>();
        doc.put("toProcessDefinitionId", targetDefinitionId);
        if (mappings != null && !mappings.isEmpty()) {
            doc.put("activityMappings", mappings.stream().map(m -> (Object) Map.of(
                    "fromActivityId", m.get("from"), "toActivityId", m.get("to"))).toList());
        }
        String json;
        try { json = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(doc); }
        catch (Exception e) { throw new IllegalStateException("迁移文档序列化失败", e); }
        rest.post().uri("/runtime/process-instances/" + processInstanceId + "/migrate")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(json).retrieve().toBodilessEntity();
    }
}