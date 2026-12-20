package cn.axuu.flowkit.camunda.tour.listener;

import cn.axuu.flowkit.camunda.common.InMemoryAudit;
import org.camunda.bpm.engine.delegate.DelegateTask;
import org.camunda.bpm.engine.delegate.TaskListener;
import org.springframework.stereotype.Component;

/**
 * 任务监听器：create/assignment/complete/delete（t12-listeners）。
 */
@Component("tourTaskListener")
public class TourTaskListener implements TaskListener {
    @Override
    public void notify(DelegateTask task) {
        InMemoryAudit.add("TaskListener", () -> "event=" + task.getEventName()
                + " task=" + task.getName() + "(" + task.getId() + ")"
                + " assignee=" + task.getAssignee());
    }
}
