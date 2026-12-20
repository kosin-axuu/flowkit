package cn.axuu.flowkit.flowable.tour.event;

import java.util.List;

import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.flowable.spring.boot.EngineConfigurationConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 把全局事件监听器注册进 Flowable 引擎配置（starter 的标准扩展点）。
 */
@Configuration
public class FlowableConfig {
    /**
     * 向流程引擎注册全局审计监听器。
     */
    @Bean
    public EngineConfigurationConfigurer<SpringProcessEngineConfiguration> globalAuditConfigurer(GlobalAuditListener listener) {
        return cfg -> cfg.setTypedEventListeners(java.util.Map.of(
                FlowableEngineEventType.PROCESS_STARTED.name(), List.of(listener),
                FlowableEngineEventType.TASK_ASSIGNED.name(), List.of(listener),
                FlowableEngineEventType.JOB_EXECUTION_SUCCESS.name(), List.of(listener)));
    }
}
