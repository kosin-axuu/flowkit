package cn.axuu.flowkit.camunda.tour.listener;

import cn.axuu.flowkit.camunda.common.InMemoryAudit;
import org.camunda.bpm.engine.delegate.ExecutionListener;
import org.springframework.stereotype.Component;

/**
 * 执行监听器：演示 start/end/take 三类事件挂接（t12-listeners）。
 */
@Component("tourExecutionListener")
public class TourExecutionListener implements ExecutionListener {
    @Override
    public void notify(org.camunda.bpm.engine.delegate.DelegateExecution execution) {
        InMemoryAudit.add("ExecutionListener", () -> "event=" + execution.getEventName()
                + " activityId=" + execution.getCurrentActivityName()
                + " processInstanceId=" + execution.getProcessInstanceId());
    }
}
