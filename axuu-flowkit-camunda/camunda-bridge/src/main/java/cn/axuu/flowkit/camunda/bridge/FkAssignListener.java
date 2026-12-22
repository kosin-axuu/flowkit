package cn.axuu.flowkit.camunda.bridge;

import com.fasterxml.jackson.databind.JsonNode;
import org.camunda.bpm.engine.delegate.DelegateTask;
import org.camunda.bpm.engine.delegate.TaskListener;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 能力注册表第 2 项：运行时策略派单监听器（camunda 侧）。
 * 用法：userTask extensionElements <camunda:taskListener event="create" delegateExpression="${fkAssignListener}"/>。
 * 任务创建时把 (definitionId, taskDefinitionKey) 交给 admin：admin 查部署快照 candidate_report 的 DEFERRED 行
 * （ADR-0017 运行时策略层），解析出办理人回填 assignee；非 DEFERRED/解析失败则不动作（保持候选语义）。
 */
@Component("fkAssignListener")
public class FkAssignListener implements TaskListener {
    private final FkHookClient client;

    public FkAssignListener(FkHookClient client) { this.client = client; }

    @Override
    public void notify(DelegateTask task) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("engine", "camunda");
        body.put("processInstanceId", task.getProcessInstanceId());
        body.put("processDefinitionId", task.getProcessDefinitionId());
        body.put("taskDefinitionKey", task.getTaskDefinitionKey());
        // 关键时序：create 监听器跑在 start 命令事务内，admin 归因表尚未落库——
        // 把引擎变量 _flowkit_start_by 一并上报作权威兜底（VariableScope 同事务可读，javap 实证）
        Object sb = task.getVariable("_flowkit_start_by");
        if (sb != null)
            body.put("startBy", String.valueOf(sb));
        JsonNode resp = client.post("/api/admin/hooks/resolve-assignee", body);
        if (resp != null && resp.path("data").path("assignee").isTextual()) {
            task.setAssignee(resp.path("data").path("assignee").asText());
        }
    }
}