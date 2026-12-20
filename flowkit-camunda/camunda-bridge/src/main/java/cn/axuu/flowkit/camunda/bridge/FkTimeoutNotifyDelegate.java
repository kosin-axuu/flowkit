package cn.axuu.flowkit.camunda.bridge;

import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 能力注册表第 1 项：超时通知出口 Delegate（camunda 侧）。
 * 用法：userTask 挂非中断边界定时器（timeCycle 如 R2/PT20S）-> 本 serviceTask。
 * admin 收到 /hooks/timeout 后对实例在办任务办理人发催办（动作策略在 admin 侧演化，引擎零知识）。
 */
@Component("fkTimeoutNotifyDelegate")
public class FkTimeoutNotifyDelegate implements JavaDelegate {
    private final FkHookClient client;

    public FkTimeoutNotifyDelegate(FkHookClient client) { this.client = client; }

    @Override
    public void execute(DelegateExecution execution) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("engine", "camunda");
        body.put("processInstanceId", execution.getProcessInstanceId());
        body.put("processDefinitionId", execution.getProcessDefinitionId());
        body.put("activityId", execution.getCurrentActivityId());
        client.post("/api/admin/hooks/timeout", body);
    }
}