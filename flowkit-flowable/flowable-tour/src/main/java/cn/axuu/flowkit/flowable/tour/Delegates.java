package cn.axuu.flowkit.flowable.tour;

import cn.axuu.flowkit.flowable.common.InMemoryAudit;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.flowable.engine.delegate.BpmnError;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;

/**
 * Flowable tour 服务任务委托合集（与 Camunda 侧 t10 文件同理，一文件多 Bean，降低样板）。
 * - echoDelegate：通用回声
 * - failOnceDelegate：首跳失败演示作业重试
 * - errorThrowDelegate：抛 BPMN 错误
 * - compensateResetDelegate：补偿处理器
 * - auditDelegate：写审计变量
 */
public final class Delegates {
    private Delegates() {
    }

    @Component("echoDelegate")
    public static class Echo implements JavaDelegate {
        @Override
        public void execute(DelegateExecution execution) {
            Object note = execution.getVariable("note");
            String v = "echo:" + (note == null ? execution.getCurrentActivityId() : note);
            execution.setVariable("echo", v);
            InMemoryAudit.add("JavaDelegate", () -> v);
        }
    }

    @Component("failOnceDelegate")
    public static class FailOnce implements JavaDelegate {
        private static final ConcurrentHashMap<String, AtomicInteger> COUNT = new ConcurrentHashMap<>();

        @Override
        public void execute(DelegateExecution execution) {
            AtomicInteger c = COUNT.computeIfAbsent(execution.getProcessInstanceId(), k -> new AtomicInteger());
            if (c.getAndIncrement() == 0) {
                InMemoryAudit.add("FailOnce", () -> "第 1 跳故意失败, 等待作业重试");
                throw new RuntimeException("模拟设备故障(可重试)");
            }
            execution.setVariable("echo", "failOnce-recovered-after-" + c.get() + "-tries");
        }
    }

    @Component("errorThrowDelegate")
    public static class ErrorThrow extends FailOnceLike {
        @Override
        public void execute(DelegateExecution execution) {
            if (Boolean.TRUE.equals(execution.getVariable("triggerError"))) {
                throw new BpmnError("ERR-INBOUND-FAIL", "模拟检验失败");
            }
            execution.setVariable("echo", "error-scope-passed");
        }
    }

    /**
     * 中间父类占位（保持一文件多类的简单继承结构）。
     */
    public abstract static class FailOnceLike implements JavaDelegate {
    }

    @Component("compensateResetDelegate")
    public static class Compensate implements JavaDelegate {
        @Override
        public void execute(DelegateExecution execution) {
            InMemoryAudit.add("Compensation", () -> "补偿执行: activity=" + execution.getCurrentActivityId());
            execution.setVariable("compensated", true);
        }
    }
}
