package cn.axuu.flowkit.camunda.tour.delegate;

import cn.axuu.flowkit.camunda.common.InMemoryAudit;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;

/**
 * 首次执行抛异常、重试后成功的委托 —— 配合 async + failedJobRetries 演示
 * “作业失败 → 引擎按退避策略重试 → 第二跳成功”（t15）。
 */
@Component("failOnceDelegate")
public class FailOnceDelegate implements JavaDelegate {
    @Override
    public void execute(DelegateExecution execution) {
        Object tries = execution.getVariable("tries");
        int n = tries == null ? 0 : ((Number) tries).intValue();
        execution.setVariable("tries", n + 1);
        if (n == 0) {
            InMemoryAudit.add("FailOnce", () -> "第 1 跳故意失败, 等作业重试");
            throw new RuntimeException("模拟磅秤/系统故障(可重试)");
        }
        execution.setVariable("echo", "failOnce-recovered-after-" + (n + 1) + "-tries");
    }
}
