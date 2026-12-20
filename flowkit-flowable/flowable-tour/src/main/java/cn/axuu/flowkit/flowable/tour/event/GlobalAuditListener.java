package cn.axuu.flowkit.flowable.tour.event;

import cn.axuu.flowkit.flowable.common.InMemoryAudit;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEntityEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEventListener;
import org.springframework.stereotype.Component;

/**
 * Flowable 全局事件监听（对应 Camunda 侧 TourEventPlugin 的对照实现）。
 * 通过 FlowableConfig 注册为 PROCESS_STARTED / TASK_ASSIGNED / JOB_EXECUTION_SUCCESS 的监听器。
 */
@Component
public class GlobalAuditListener implements FlowableEventListener {
    /**
     * 接收流程启动、任务分配、作业成功等事件并写入内存审计。
     */
    @Override
    public void onEvent(FlowableEvent event) {
        if (event instanceof FlowableEngineEntityEvent e) {
            InMemoryAudit.add("EngineEvent", () -> "type=" + e.getType() + " entity=" + e.getEntity());
        } else {
            InMemoryAudit.add("EngineEvent", () -> "type=" + event.getType());
        }
    }

    /**
     * 监听失败时不中断引擎，返回 false。
     */
    @Override
    public boolean isFailOnException() {
        return false;
    }

    /**
     * 不挂在事务生命周期上，返回 false。
     */
    @Override
    public boolean isFireOnTransactionLifecycleEvent() {
        return false;
    }

    /**
     * 不绑定事务阶段，返回 null。
     */
    @Override
    public String getOnTransaction() {
        return null;
    }
}
