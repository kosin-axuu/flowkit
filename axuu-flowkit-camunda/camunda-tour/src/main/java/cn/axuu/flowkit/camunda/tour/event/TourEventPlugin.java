package cn.axuu.flowkit.camunda.tour.event;

import cn.axuu.flowkit.camunda.common.InMemoryAudit;

import java.util.List;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.cfg.ProcessEnginePlugin;
import org.springframework.stereotype.Component;

/**
 * Camunda 引擎插件：camunda-bpm-spring-boot-starter 会自动收集 Spring 容器里的 ProcessEnginePlugin Bean，
 * 在引擎构建的 preInit / postInit / postProcessEngineBuild 三个时机介入配置。
 * <p>
 * 这里演示两件事：
 * 1) preInit —— 注册自定义 HistoryEventHandler（Camunda 7.24 CE 可用的“全局事件”旁路）；
 * 2) postProcessEngineBuild —— 拿到构建完成的 ProcessEngine 实例做启动自检与审计打点。
 * <p>
 * 注意 ProcessEnginePlugin 的三个方法名是 preInit / postInit / postProcessEngineBuild（不是 configure）。
 */
@Component
public class TourEventPlugin implements ProcessEnginePlugin {

    @Override
    public void preInit(ProcessEngineConfigurationImpl configuration) {
        // 必须交给引擎“可修改”的列表：starter 的 EventPublisherPlugin 也会往这个列表里追加它的 Spring 历史事件处理器，\n        // 塞 List.of(...) 会因插件顺序不定而抛 UnsupportedOperationException（引擎构建失败）。custom 处理器只在默认落库之外追加，ACT_HI_* 照写。
        configuration.setCustomHistoryEventHandlers(new java.util.ArrayList<>(List.of(new TourEngineEventListener())));
    }

    @Override
    public void postInit(ProcessEngineConfigurationImpl configuration) {
        // 预留：此处配置已初始化完毕（如作业执行器线程、历史级别），本项目放在 application.yml 里声明式配置
    }

    @Override
    public void postProcessEngineBuild(ProcessEngine processEngine) {
        InMemoryAudit.add("EngineBoot", () -> "processEngine=" + processEngine.getName()
                + " services=" + processEngine.getRuntimeService() + "/" + processEngine.getCaseService());
    }
}