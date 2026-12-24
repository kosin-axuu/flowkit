package cn.axuu.flowkit.admin.model.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.config.AdminProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;

/**
 * Camunda 7.24 REST 实证（engine-rest-core-jakarta jar 取证）：
 * 部署 multipart POST /deployment/create 且只能带文件部件（字符串字段触发 7.24 解析缺陷，实测 T1-T3 矩阵）；
 * 挂起 PUT /process-definition/{id}/suspended {"suspended":bool,"includeProcessInstances":false}；
 * 发起 POST /process-definition/{id}/start，变量是 map 形态 {name:{value,type}}；
 * 定义查询 GET /process-definition?deploymentId= 直接返回数组（对比 Flowable 的 {data:[...]}）。
 */
@Component
public class EngineCamundaClient implements EngineGateway {
    private final RestClient rest;
    private final RestClient openHttp;
    private final String hookSecret;
    private final ObjectMapper json;

    public EngineCamundaClient(AdminProperties props,
                               @Value("${flowkit.hook-secret:}") String hookSecret,
                               ObjectMapper json) {
        String base = props.getEngines().getCamundaBaseUrl();
        this.rest = RestClient.builder().baseUrl(base).build();
        String root = base == null ? "" : base.trim();
        while (root.endsWith("/")) root = root.substring(0, root.length() - 1);
        if (root.endsWith("/engine-rest")) root = root.substring(0, root.length() - "/engine-rest".length());
        this.openHttp = RestClient.builder().baseUrl(root).build();
        this.hookSecret = hookSecret == null ? "" : hookSecret;
        this.json = json;
    }

    @Override
    public String engine() {
        return Constants.ENGINE_CAMUNDA;
    }

    @Override
    public DeployResult deploy(String name, String tenantId, String resourceName, String xml) {
        // 带 tenantId 时改走 camunda-open 原生 Java API（绕过 7.24 REST multipart 无法传字符串字段的缺陷）
        if (tenantId != null && !tenantId.isBlank()) {
            return deployViaOpenAdmin(name, tenantId.trim(), resourceName, xml);
        }
        // 7.24 实证：任何字符串 form 字段（deploymentName/tenantId）都会被 servlet 解析器当成
        // 缺 filename 的"文件部件" -> InvalidRequestException。只发文件部件，name/tenant 走 admin 快照侧。
        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        parts.add(resourceName, new ByteArrayResource(xml.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return resourceName;
            }
        });
        JsonNode resp = rest.post().uri("/deployment/create").contentType(MediaType.MULTIPART_FORM_DATA)
                .body(parts).retrieve().body(JsonNode.class);
        if (resp == null || resp.path("id").isMissingNode()) throw new IllegalStateException("部署无响应 id");
        String deploymentId = resp.path("id").asText();
        JsonNode defs = rest.get().uri("/process-definition?deploymentId=" + deploymentId)
                .retrieve().body(JsonNode.class);
        if (defs == null || !defs.isArray() || defs.isEmpty()) throw new IllegalStateException("部署成功但查不到定义");
        JsonNode def = defs.get(0);
        return new DeployResult(deploymentId, def.path("id").asText(), def.path("version").asInt());
    }

    private DeployResult deployViaOpenAdmin(String name, String tenantId, String resourceName, String xml) {
        if (hookSecret.isBlank()) throw new BizException("缺少 flowkit.hook-secret，无法调用 Camunda 带租户部署接口");
        String path = "/api/open/admin/deploy";
        String ts = String.valueOf(System.currentTimeMillis());
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] dig = mac.doFinal((ts + ".POST." + path).getBytes(StandardCharsets.UTF_8));
            StringBuilder sig = new StringBuilder(dig.length * 2);
            for (byte b : dig) sig.append(String.format("%02x", b));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("name", name);
            body.put("tenantId", tenantId);
            body.put("resourceName", resourceName);
            body.put("xml", xml);
            JsonNode resp = openHttp.post().uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-FK-Timestamp", ts)
                    .header("X-FK-Signature", sig.toString())
                    .body(json.writeValueAsString(body))
                    .retrieve().body(JsonNode.class);
            if (resp == null || !resp.path("ok").asBoolean(false)) {
                throw new BizException(resp == null ? "Camunda 部署无响应" : resp.path("error").asText("Camunda 部署失败"));
            }
            JsonNode d = resp.path("data");
            return new DeployResult(d.path("deploymentId").asText(), d.path("definitionId").asText(), d.path("version").asInt());
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Camunda 带租户部署失败: " + e.getMessage(), e);
        }
    }

    @Override
    public JsonNode definition(String definitionId) {
        try {
            return rest.get().uri("/process-definition/" + definitionId).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) return null;
            throw e;
        }
    }

    @Override
    public void updateState(String definitionId, boolean suspended) {
        rest.put().uri("/process-definition/" + definitionId + "/suspended")
                .body(Map.of("suspended", suspended, "includeProcessInstances", false))
                .retrieve().toBodilessEntity();
    }

    @Override
    public void deleteDeployment(String deploymentId, boolean cascade) {
        rest.delete().uri("/deployment/" + deploymentId + "?cascade=" + cascade).retrieve().toBodilessEntity();
    }

    @Override
    public JsonNode startInstance(String definitionId, String businessKey, Map<String, Object> variables) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (businessKey != null) body.put("businessKey", businessKey);
        if (variables != null && !variables.isEmpty()) {
            Map<String, Object> vars = new LinkedHashMap<>();
            variables.forEach((k, v) -> {
                if (v instanceof Map<?, ?> || v instanceof java.util.Collection<?>) {
                    try {
                        vars.put(k, Map.of("value", json.writeValueAsString(v), "type", "String"));
                    } catch (Exception e) {
                        vars.put(k, Map.of("value", String.valueOf(v), "type", "String"));
                    }
                } else {
                    vars.put(k, Map.of("value", v, "type", guessType(v)));
                }
            });
            body.put("variables", vars);
        }
        return rest.post().uri("/process-definition/" + definitionId + "/start")
                .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
    }

    @Override
    public JsonNode tasksOf(String processInstanceId) {
        return rest.get().uri("/task?processInstanceId=" + processInstanceId).retrieve().body(JsonNode.class);
    }

    // ---- M4 任务域（camunda 端点：GET /task, POST /task/query, /task/{id}/claim|assignee|complete|delegate|resolve|comments） ----
    @Override
    public JsonNode candidateTasks(String username, java.util.List<String> groupIds, int window) {
        // Camunda 7 REST 查询参数为驼峰 candidateUser / candidateGroup（切勿写成 kebab-case，否则引擎会静默忽略并返回全量任务）；
        // 同传 candidateUser 与 candidateGroup 为 AND 语义，故分别查询后再由 TaskService 按 taskId 去重合并。
        java.util.List<JsonNode> merged = new java.util.ArrayList<>();
        if (username != null && !username.isBlank()) {
            String u = java.net.URLEncoder.encode(username.trim(), java.nio.charset.StandardCharsets.UTF_8);
            merged.add(rest.get().uri("/task?candidateUser=" + u + "&maxResults=" + window).retrieve().body(JsonNode.class));
        }
        if (groupIds != null) {
            for (String g : groupIds) {
                if (g == null || g.isBlank()) continue;
                String ge = java.net.URLEncoder.encode(g.trim(), java.nio.charset.StandardCharsets.UTF_8);
                merged.add(rest.get().uri("/task?candidateGroup=" + ge + "&maxResults=" + window).retrieve().body(JsonNode.class));
            }
        }
        var arr = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
        for (JsonNode n : merged) if (n != null && n.isArray()) n.forEach(arr::add);
        return arr;
    }

    @Override
    public JsonNode assignedTasks(String username, int window) {
        String u = java.net.URLEncoder.encode(username.trim(), java.nio.charset.StandardCharsets.UTF_8);
        return rest.get().uri("/task?assignee=" + u + "&maxResults=" + window).retrieve().body(JsonNode.class);
    }

    @Override
    public JsonNode allActiveTasks(int window) {
        return rest.get().uri("/task?maxResults=" + window).retrieve().body(JsonNode.class);
    }

    @Override
    public JsonNode taskIdentityLinks(String taskId) {
        try {
            return rest.get().uri("/task/" + taskId + "/identity-links").retrieve().body(JsonNode.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    /** camunda 历史端点是短路径 /history/task 与 /history/process-instance（flowable 是 /history/historic-*，实证方言差）。 */
    /**
     * 7.24 实测：GET /task 的 sortBy 白名单不含 createTime/startTime，在办任务无法引擎侧时间排序 → admin 侧统一倒序（TaskService）。
     */
    @Override
    public JsonNode doneTasks(String username, int window) {
        return rest.get().uri("/history/task?taskAssignee=" + username + "&finished=true&sortBy=endTime&sortOrder=desc&maxResults=" + window).retrieve().body(JsonNode.class);
    }

    @Override
    public JsonNode startedInstances(String username, int window) {
        return rest.get().uri("/history/process-instance?startedBy=" + username + "&sortBy=startTime&sortOrder=desc&maxResults=" + window).retrieve().body(JsonNode.class);
    }

    @Override
    public JsonNode task(String taskId) {
        try {
            return rest.get().uri("/task/" + taskId).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() != 404) throw e;
            JsonNode h = rest.get().uri("/history/task/" + taskId).retrieve().body(JsonNode.class);
            return h;
        }
    }

    /**
     * 7.24 实证：GET /history/variable-instance?processInstanceId= → [{name,value,type}]，办结后仍在。
     */
    @Override
    public JsonNode historyVariables(String processInstanceId) {
        return rest.get().uri("/history/variable-instance?processInstanceId=" + processInstanceId + "&maxResults=500").retrieve().body(JsonNode.class);
    }

    /** 7.24 实证（IRM 全链）：claim/delegate/assignee 的 body 字段是 userId（7.17 后 assignee 被静默忽略=引擎 API 漂移）；
     *  unclaim 是独立无 body 端点；resolve 自动归还 owner。 */
    /**
     * 7.24 实证：POST /task/create 返回 204 无 body；子任务 id 需按唯一 name 反查（name 必须调用方保证唯一）。
     */
    @Override
    public String createSubTask(String name, String assignee, String parentTaskId, String description) {
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("name", name);
        body.put("assignee", assignee);
        body.put("parentTaskId", parentTaskId);
        if (description != null) body.put("description", description);
        rest.post().uri("/task/create").contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toBodilessEntity();
        JsonNode found = rest.get().uri("/task?name=" + name + "&assignee=" + assignee + "&maxResults=5").retrieve().body(JsonNode.class);
        if (found != null && found.isArray() && !found.isEmpty()) {
            for (JsonNode n : found)
                if (parentTaskId.equals(n.path("parentTaskId").asText(null))) return n.path("id").asText();
            return found.get(0).path("id").asText();
        }
        throw new IllegalStateException("camunda 子任务创建后反查不到: " + name);
    }

    @Override
    public void deleteTask(String taskId) {
        post("/task/" + taskId + "/delete", Map.of());
    }

    @Override
    public void claim(String taskId, String username) {
        post("/task/" + taskId + "/claim", Map.of("userId", username));
    }

    @Override
    public void unclaim(String taskId) {
        post("/task/" + taskId + "/unclaim", Map.of());
    }

    @Override
    public void transfer(String taskId, String toUsername) {
        post("/task/" + taskId + "/assignee", Map.of("userId", toUsername));
    }

    @Override
    public void delegate(String taskId, String toUsername) {
        post("/task/" + taskId + "/delegate", Map.of("userId", toUsername));
    }

    /**
     * 7.24 实证：resolve body 是 CompleteTaskDto（可空），引擎自动把任务归还 owner。
     */
    @Override
    public void resolve(String taskId, String username) {
        post("/task/" + taskId + "/resolve", Map.of());
    }

    @Override
    public void complete(String taskId, String username, java.util.Map<String, Object> variables) {
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        if (variables != null && !variables.isEmpty()) {
            java.util.Map<String, Object> vars = new java.util.LinkedHashMap<>();
            variables.forEach((k, v) -> vars.put(k, Map.of("value", v, "type", guessType(v))));
            body.put("variables", vars);
        }
        post("/task/" + taskId + "/complete", body);
    }

    @Override
    public void comment(String taskId, String type, String message) {
        post("/task/" + taskId + "/comment/create", Map.of("type", type, "message", message)); // 7.24 实证：子资源单数 /comment + /create
    }

    /**
     * 7.24 port 实证（VariableResource.getVariables 返回 Map&lt;String,VariableValueDto&gt;）：
     * GET /process-instance/{id}/variables 是 {name:{type,value,valueInfo}} 映射壳——
     * 此处归一成 [{name,type,value}] 对齐 flowable data 数组形态（网关抽象的意义）。
     */
    @Override
    public JsonNode instanceVariables(String processInstanceId) {
        JsonNode raw = rest.get().uri("/process-instance/" + processInstanceId + "/variables").retrieve().body(JsonNode.class);
        if (raw != null && raw.isObject()) {
            var arr = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
            raw.fields().forEachRemaining(en -> {
                var o = arr.addObject();
                o.put("name", en.getKey());
                o.put("type", en.getValue().path("type").asText(null));
                o.set("value", en.getValue().path("value"));
            });
            return arr;
        }
        return raw;
    }

    @Override
    public JsonNode processComments(String processInstanceId) {
        return rest.get().uri("/process-instance/" + processInstanceId + "/comment").retrieve().body(JsonNode.class);
    }

    /**
     * 7.24 实证：POST /process-instance/{id}/modifiers
     * instructions=[{type:"cancel",activityId},{type:"startAfterActivity",activityId}]
     */
    @Override
    public void changeState(String processInstanceId, java.util.List<String> cancelActivityIds, String startActivityId) {
        java.util.List<Object> instructions = new java.util.ArrayList<>();
        for (String k : cancelActivityIds) instructions.add(Map.of("type", "cancel", "activityId", k));
        // 7.24 语义实证：startAfterActivity=跳过该活动直接出流；退回重办必须 startBeforeActivity
        instructions.add(Map.of("type", "startBeforeActivity", "activityId", startActivityId));
        post("/process-instance/" + processInstanceId + "/modification", Map.of("instructions", instructions)); // 7.24 实证：/modifiers 已 404，现路径 /modification
    }

    @Override
    public void terminateInstance(String processInstanceId, String reason) {
        // camunda REST delete 不收 deleteReason，撤销原因由 admin 侧评论/站内信留痕
        rest.delete().uri("/process-instance/" + processInstanceId + "?skipCustomListeners=true").retrieve().toBodilessEntity();
    }

    private void post(String path, java.util.Map<String, ?> body) {

        rest.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toBodilessEntity();
    }

    private static String guessType(Object v) {
        if (v instanceof Integer) return "Integer";
        if (v instanceof Long) return "Long";
        if (v instanceof Double || v instanceof Float || v instanceof java.math.BigDecimal) return "Double";
        if (v instanceof Boolean) return "Boolean";
        return "String";
    }
    // ================= M5 实例运维（camunda-engine-rest-core-jakarta 7.24 sources 实证） =================

    @Override
    public JsonNode instance(String processInstanceId) {
        try {
            return rest.get().uri("/process-instance/" + processInstanceId).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) return null;
            throw e;
        }
    }

    @Override
    public JsonNode runningInstances(int window) {
        return rest.get().uri("/process-instance?maxResults=" + window).retrieve().body(JsonNode.class);
    }

    @Override
    public JsonNode historicInstances(int window, String status) {
        String filter = "running".equalsIgnoreCase(status) ? "&unfinished=true"
                : ("finished".equalsIgnoreCase(status) ? "&finished=true" : "");
        return rest.get().uri("/history/process-instance?sortBy=startTime&sortOrder=desc&maxResults=" + window + filter)
                .retrieve().body(JsonNode.class);
    }

    @Override
    public JsonNode historicInstance(String processInstanceId) {
        try {
            return rest.get().uri("/history/process-instance/" + processInstanceId).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) return null;
            throw e;
        }
    }

    /**
     * 7.24 实证：GET /process-instance/count → {"count":N}（引擎侧总数，不受窗口截断）。
     */
    @Override
    public int countRunningInstances() {
        JsonNode c = rest.get().uri("/process-instance/count").retrieve().body(JsonNode.class);
        return c == null ? 0 : c.path("count").asInt(0);
    }

    /**
     * 7.24 sources 实证（VariableResource + PatchVariablesDto）：改语义端点是 POST /process-instance/{id}/variables，
     * DTO 字段为 modifications/deletions（不是文档老叫法 variables！传错会被 Jackson 静默忽略成 no-op）；
     * 官方老文档写 PATCH，jakarta 移植已归一为 POST——直连 PATCH 实测 405（e2e m5a 实证）。
     */
    @Override
    public void upsertInstanceVariables(String processInstanceId, Map<String, Object> vars) {
        Map<String, Object> v = new LinkedHashMap<>();
        vars.forEach((k, val) -> v.put(k, Map.of("value", val, "type", guessType(val))));
        rest.post().uri("/process-instance/" + processInstanceId + "/variables")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("modifications", v)).retrieve().toBodilessEntity();
    }

    @Override
    public void deleteInstanceVariable(String processInstanceId, String name) {
        rest.delete().uri("/process-instance/" + processInstanceId + "/variables/"
                + java.net.URLEncoder.encode(name, java.nio.charset.StandardCharsets.UTF_8)).retrieve().toBodilessEntity();
    }

    /**
     * 7.24 实证：GET /history/activity-instance?processInstanceId=（HistoricActivityInstanceQueryDto 单数 eq 参数）。
     */
    @Override
    public JsonNode activityTrace(String processInstanceId) {
        return rest.get().uri("/history/activity-instance?processInstanceId=" + processInstanceId + "&maxResults=500").retrieve().body(JsonNode.class);
    }

    /**
     * 7.24 sources 实证：MigrationPlanGenerationDto = {sourceProcessDefinitionId, targetProcessDefinitionId, updateEventTriggers, variables}
     * （注意：7.24 的 generate 是定义级，不是 7.17 老文档的 sourceProcessInstanceIds！）；
     * 响应 MigrationPlanDto.instructions = [{sourceActivityIds:[], targetActivityIds:[], updateEventTrigger}]。
     */
    @Override
    public JsonNode migrationGenerate(String sourceDefinitionId, String targetDefinitionId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sourceProcessDefinitionId", sourceDefinitionId);
        body.put("targetProcessDefinitionId", targetDefinitionId);
        body.put("updateEventTriggers", false);
        return rest.post().uri("/migration/generate").contentType(MediaType.APPLICATION_JSON)
                .body(body).retrieve().body(JsonNode.class);
    }

    /**
     * 7.24 实证：POST /migration/execute，MigrationExecutionDto = {migrationPlan, processInstanceIds, skipCustomListeners, skipIoMappings}，204 无响应体。
     */
    @Override
    public void migrateInstance(String processInstanceId, String sourceDefinitionId, String targetDefinitionId, List<Map<String, String>> mappings) {
        JsonNode generated = migrationGenerate(sourceDefinitionId, targetDefinitionId);
        var factory = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;
        List<Object> instructions = new java.util.ArrayList<>();
        Set<String> explicitFroms = new HashSet<>();
        if (mappings != null) mappings.forEach(m -> explicitFroms.add(m.get("from")));
        if (generated != null) {
            for (JsonNode ins : generated.path("instructions")) {
                String from = ins.path("sourceActivityIds").path(0).asText(null);
                com.fasterxml.jackson.databind.node.ObjectNode copy = ins.deepCopy();
                if (from != null && explicitFroms.contains(from)) {
                    String to = mappings.stream().filter(m -> from.equals(m.get("from")))
                            .findFirst().orElseThrow().get("to");
                    var arr = factory.arrayNode();
                    arr.add(to);
                    copy.set("targetActivityIds", arr);
                }
                instructions.add(copy);
            }
        }
        if (mappings != null) for (Map<String, String> m : mappings) {
            boolean covered = false;
            if (generated != null) {
                outer:
                for (JsonNode ins : generated.path("instructions")) {
                    for (JsonNode s : ins.path("sourceActivityIds")) {
                        if (s.asText().equals(m.get("from"))) {
                            covered = true;
                            break outer;
                        }
                    }
                }
            }
            if (covered) continue;
            var n = factory.objectNode();
            n.putArray("sourceActivityIds").add(m.get("from"));
            n.putArray("targetActivityIds").add(m.get("to"));
            n.put("updateEventTrigger", false);
            instructions.add(n);
        }
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("sourceProcessDefinitionId", sourceDefinitionId);
        plan.put("targetProcessDefinitionId", targetDefinitionId);
        plan.put("instructions", instructions);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("migrationPlan", plan);
        body.put("processInstanceIds", List.of(processInstanceId));
        body.put("skipCustomListeners", false);
        body.put("skipIoMappings", false);
        rest.post().uri("/migration/execute").contentType(MediaType.APPLICATION_JSON)
                .body(body).retrieve().toBodilessEntity();
    }
}