package cn.axuu.flowkit.camunda.tour.delegate;

import cn.axuu.flowkit.camunda.common.InMemoryAudit;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;

/**
 * 通用服务任务委托：把 note 写回变量 echo（大量 tour 流程复用）。
 */
@Component("echoDelegate")
public class EchoDelegate implements JavaDelegate {
    @Override
    public void execute(DelegateExecution execution) {
        Object note = execution.getVariable("note");
        String v = "echo:" + (note == null ? execution.getCurrentActivityId() : note);
        execution.setVariable("echo", v);
        InMemoryAudit.add("JavaDelegate", () -> v);
    }
}
