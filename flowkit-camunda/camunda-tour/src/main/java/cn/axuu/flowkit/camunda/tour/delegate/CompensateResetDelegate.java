package cn.axuu.flowkit.camunda.tour.delegate;

import cn.axuu.flowkit.camunda.common.InMemoryAudit;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;

/**
 * 补偿处理器：业务回滚动作的记录点（t05，错误+补偿链路）。
 */
@Component("compensateResetDelegate")
public class CompensateResetDelegate implements JavaDelegate {
    @Override
    public void execute(DelegateExecution execution) {
        InMemoryAudit.add("Compensation", () -> "补偿执行: activity=" + execution.getCurrentActivityId());
        execution.setVariable("compensated", true);
    }
}
