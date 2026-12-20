package cn.axuu.flowkit.camunda.tour.delegate;

import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.camunda.bpm.engine.delegate.BpmnError;
import org.springframework.stereotype.Component;

/**
 * 按变量 triggerError 抛 BPMN 错误，配合错误边界事件演示（t05）。
 */
@Component("errorThrowDelegate")
public class ErrorThrowDelegate implements JavaDelegate {
    @Override
    public void execute(DelegateExecution execution) {
        Object t = execution.getVariable("triggerError");
        if (Boolean.TRUE.equals(t)) {
            throw new BpmnError("ERR-INBOUND-FAIL", "模拟检验失败");
        }
        execution.setVariable("echo", "error-scope-passed");
    }
}
