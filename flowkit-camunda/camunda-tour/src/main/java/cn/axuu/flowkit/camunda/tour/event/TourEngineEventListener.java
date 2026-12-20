package cn.axuu.flowkit.camunda.tour.event;

import cn.axuu.flowkit.camunda.common.InMemoryAudit;

import java.util.List;

import org.camunda.bpm.engine.impl.history.event.HistoryEvent;
import org.camunda.bpm.engine.impl.history.handler.HistoryEventHandler;

/**
 * Camunda 侧的“引擎全局事件”监听实现。
 * <p>
 * 关键事实（编译期实证）：Camunda 7.24 CE 的 camunda-engine 里已经没有
 * org.camunda.bpm.engine.delegate.event（TypedEventListener / base.Event / EventType）这一套全局事件 API，
 * 官方在 7.17 起废弃、后续版本移除，推荐用应用事件插件或历史事件旁路。
 * 因此这里改用引擎仍然公开的可插拔点：ProcessEngineConfigurationImpl#setCustomHistoryEventHandlers(...)，
 * 它会在每条历史事件落库前额外回调我们的 handler —— 等价于“全局流程事件流”（含活动/任务/变量/事件）。
 */
public class TourEngineEventListener implements HistoryEventHandler {

    @Override
    public void handleEvent(HistoryEvent event) {
        InMemoryAudit.add("HistoryEvent", () ->
                "type=" + event.getEventType() + " proc=" + event.getProcessDefinitionKey()
                        + " inst=" + event.getProcessInstanceId() + " exec=" + event.getExecutionId());
    }

    @Override
    public void handleEvents(List<HistoryEvent> events) {
        for (HistoryEvent e : events) {
            handleEvent(e);
        }
    }
}