package cn.axuu.flowkit.admin.model.service;

import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo;
import cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog;
import cn.axuu.flowkit.admin.model.mapper.BpmInstanceStartLogMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** CUSTOM 表单编排：适配器负责业务单，admin 负责引擎实例（ADR-0018）。 */
@Service
public class CustomFormService {
    public static final String FORM_CUSTOM = "CUSTOM";
    public static final String FORM_NORMAL = "NORMAL";

    private final BizFormAdapterClient client;
    private final BpmInstanceStartLogMapper startLogMapper;

    public CustomFormService(BizFormAdapterClient client, BpmInstanceStartLogMapper startLogMapper) {
        this.client = client;
        this.startLogMapper = startLogMapper;
    }

    public boolean isCustom(BpmDefinitionInfo snap) {
        return snap != null && FORM_CUSTOM.equalsIgnoreCase(snap.getFormType());
    }

    public Map<String, Object> startForm(BpmDefinitionInfo snap, String username) {
        assertCustom(snap);
        JsonNode node = client.get(snap.getFormAdapterCode(), "/ff-adapter/start-form", username, Map.of(
                "processKey", nullToEmpty(snap.getFlowKey()),
                "definitionId", nullToEmpty(snap.getDefinitionId()),
                "engine", nullToEmpty(snap.getEngine())
        ));
        return formPayload(node);
    }

    /** prepare-start → {businessKey, variables}；阻断失败抛 BizException。 */
    public PreparedStart prepareStart(BpmDefinitionInfo snap, String username, String businessKey, Map<String, Object> form) {
        assertCustom(snap);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("engine", snap.getEngine());
        body.put("definitionId", snap.getDefinitionId());
        body.put("processKey", snap.getFlowKey());
        if (businessKey != null && !businessKey.isBlank()) body.put("businessKey", businessKey);
        body.put("form", form == null ? Map.of() : form);
        JsonNode node = client.post(snap.getFormAdapterCode(), "/ff-adapter/prepare-start", username, body);
        if (node == null) throw new BizException("适配器 prepare-start 无响应");
        String bk = node.path("businessKey").asText(null);
        Map<String, Object> vars = nodeToMap(node.get("variables"));
        return new PreparedStart(bk, vars);
    }

    public void afterStart(BpmDefinitionInfo snap, String username, String businessKey, String processInstanceId) {
        if (!isCustom(snap)) return;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("engine", snap.getEngine());
        body.put("definitionId", snap.getDefinitionId());
        body.put("businessKey", businessKey);
        body.put("processInstanceId", processInstanceId);
        client.postQuiet(snap.getFormAdapterCode(), "/ff-adapter/after-start", username, body);
    }

    public Map<String, Object> taskForm(BpmDefinitionInfo snap, String username, String processInstanceId, String businessKey,
                                        String activityId) {
        assertCustom(snap);
        Map<String, String> q = new LinkedHashMap<>();
        q.put("engine", nullToEmpty(snap.getEngine()));
        q.put("definitionId", nullToEmpty(snap.getDefinitionId()));
        q.put("processInstanceId", nullToEmpty(processInstanceId));
        q.put("businessKey", nullToEmpty(businessKey));
        q.put("activityId", nullToEmpty(activityId));
        JsonNode node = client.get(snap.getFormAdapterCode(), "/ff-adapter/task-form", username, q);
        return formPayload(node);
    }

    public Map<String, Object> beforeComplete(BpmDefinitionInfo snap, String username, String processInstanceId,
                                              String businessKey, String activityId, Map<String, Object> variables) {
        assertCustom(snap);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("engine", snap.getEngine());
        body.put("processInstanceId", processInstanceId);
        body.put("businessKey", businessKey);
        body.put("activityId", activityId);
        body.put("variables", variables == null ? Map.of() : variables);
        JsonNode node = client.post(snap.getFormAdapterCode(), "/ff-adapter/before-complete", username, body);
        if (node != null && node.has("variables") && node.get("variables").isObject()) {
            return nodeToMap(node.get("variables"));
        }
        return variables == null ? Map.of() : variables;
    }

    public void afterComplete(BpmDefinitionInfo snap, String username, String processInstanceId, String businessKey,
                              String activityId, Map<String, Object> variables) {
        if (!isCustom(snap)) return;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("engine", snap.getEngine());
        body.put("processInstanceId", processInstanceId);
        body.put("businessKey", businessKey);
        body.put("activityId", activityId);
        body.put("variables", variables == null ? Map.of() : variables);
        client.postQuiet(snap.getFormAdapterCode(), "/ff-adapter/after-complete", username, body);
    }

    public String resolveBusinessKey(String engine, String processInstanceId) {
        BpmInstanceStartLog log = startLogMapper.selectOne(new QueryWrapper<BpmInstanceStartLog>()
                .eq("engine", engine).eq("process_instance_id", processInstanceId));
        return log == null ? null : log.getBusinessKey();
    }

    private void assertCustom(BpmDefinitionInfo snap) {
        if (!isCustom(snap)) throw new BizException("非 CUSTOM 定义");
        if (snap.getFormAdapterCode() == null || snap.getFormAdapterCode().isBlank()) {
            throw new BizException("CUSTOM 快照缺少 formAdapterCode");
        }
    }

    private static Map<String, Object> formPayload(JsonNode node) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (node == null) {
            m.put("fields", List.of());
            m.put("defaults", Map.of());
            m.put("values", Map.of());
            return m;
        }
        m.put("fields", nodeToList(node.get("fields")));
        m.put("defaults", nodeToMap(node.get("defaults")));
        m.put("values", nodeToMap(node.get("values")));
        if (node.has("readonly")) m.put("readonly", node.path("readonly").asBoolean(false));
        return m;
    }

    private static Map<String, Object> nodeToMap(JsonNode n) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (n == null || !n.isObject()) return m;
        n.fields().forEachRemaining(e -> m.put(e.getKey(), jsonValue(e.getValue())));
        return m;
    }

    private static List<Object> nodeToList(JsonNode n) {
        List<Object> list = new ArrayList<>();
        if (n == null || !n.isArray()) return list;
        n.forEach(item -> list.add(jsonValue(item)));
        return list;
    }

    private static Object jsonValue(JsonNode n) {
        if (n == null || n.isNull()) return null;
        if (n.isBoolean()) return n.asBoolean();
        if (n.isInt()) return n.asInt();
        if (n.isLong()) return n.asLong();
        if (n.isNumber()) return n.numberValue();
        if (n.isTextual()) return n.asText();
        if (n.isArray()) return nodeToList(n);
        if (n.isObject()) return nodeToMap(n);
        return n.asText();
    }

    private static String nullToEmpty(String s) { return s == null ? "" : s; }

    public record PreparedStart(String businessKey, Map<String, Object> variables) {}
}
