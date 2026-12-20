package cn.axuu.flowkit.admin.model.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 表单字段级权限（M14）：快照 fieldPerms = {activityId:{field: EDIT|READ|HIDDEN|REQUIRED}}。
 * 提交裁剪在 admin 服务端做死（前端渲染只是体验，防绕过看这里）：
 *  READ/HIDDEN 字段提交值丢弃；REQUIRED 字段缺失即 400；未配置字段默认 EDIT 直通。
 */
@Service
public class FieldPermService {
    private final ModelService modelService;
    private final ObjectMapper json = new ObjectMapper();

    public FieldPermService(ModelService modelService) { this.modelService = modelService; }

    /** 返回按权限裁剪/校验后的变量集（无权限配置原样返回）。 */
    public Map<String, Object> applyToSubmit(String definitionId, String activityId, Map<String, Object> variables) {
        if (definitionId == null || activityId == null) return variables;
        BpmDefinitionInfo snap = modelService.snapshotOf(definitionId);
        Map<String, String> perms = permsOf(snap == null ? null : snap.getFieldPerms(), activityId);
        if (perms.isEmpty()) return variables;
        Map<String, Object> in = variables == null ? Map.of() : variables;
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : in.entrySet()) out.put(e.getKey(), e.getValue());
        for (Map.Entry<String, String> p : perms.entrySet()) {
            String field = p.getKey();
            String level = p.getValue();
            if ("READ".equals(level) || "HIDDEN".equals(level)) out.remove(field);
            if ("REQUIRED".equals(level)) {
                Object v = in.get(field);
                if (v == null || (v instanceof String s && s.isBlank()))
                    throw new BizException("必填字段[" + field + "]未填写");
            }
        }
        return out;
    }

    /** 供前端/详情读取某节点权限表（无配置返回空 map）。 */
    public Map<String, String> permsOf(String permsJson, String activityId) {
        Map<String, String> out = new LinkedHashMap<>();
        if (permsJson == null || permsJson.isBlank()) return out;
        try {
            JsonNode act = json.readTree(permsJson).path(activityId);
            act.fields().forEachRemaining(en -> {
                String lv = en.getValue().asText("EDIT");
                if (!"EDIT".equals(lv)) out.put(en.getKey(), lv);
                else out.put(en.getKey(), "EDIT");
            });
        } catch (Exception ignore) { }
        return out;
    }

    /** 保存前校验 level 枚举。 */
    public static void validate(Map<String, Map<String, String>> all) {
        if (all == null) return;
        for (Map<String, String> m : all.values()) {
            if (m == null) continue;
            for (String lv : m.values()) {
                if (lv != null && !"EDIT".equals(lv) && !"READ".equals(lv) && !"HIDDEN".equals(lv) && !"REQUIRED".equals(lv))
                    throw new BizException("非法字段权限级别: " + lv);
            }
        }
    }
}