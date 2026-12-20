package cn.axuu.flowkit.flowable.tour;

import cn.axuu.flowkit.flowable.common.InMemoryAudit;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.task.service.delegate.DelegateTask;
import org.flowable.engine.delegate.ExecutionListener;
import org.flowable.engine.delegate.TaskListener;
import org.springframework.stereotype.Component;

/**
 * Flowable tour 执行/任务监听器（与 Camunda 侧对照双写）。
 */
public final class Listeners {
    private Listeners() {
    }

    @Component("tourExecutionListener")
    public static class Exe implements ExecutionListener {
        @Override
        public void notify(DelegateExecution execution) {
            InMemoryAudit.add("ExecutionListener", () -> "event=" + execution.getEventName()
                    + " activity=" + execution.getCurrentActivityId()
                    + " pi=" + execution.getProcessInstanceId());
        }
    }

    @Component("tourTaskListener")
    public static class Tsk implements TaskListener {
        @Override
        public void notify(DelegateTask task) {
            InMemoryAudit.add("TaskListener", () -> "event=" + task.getEventName()
                    + " task=" + task.getName() + "(" + task.getId() + ")"
                    + " assignee=" + task.getAssignee());
        }
    }
}
