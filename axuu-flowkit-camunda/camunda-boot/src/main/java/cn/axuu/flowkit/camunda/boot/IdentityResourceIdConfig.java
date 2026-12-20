package cn.axuu.flowkit.camunda.boot;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.cfg.ProcessEnginePlugin;
import org.springframework.stereotype.Component;

/**
 * 引擎配置插件：放宽 Camunda 对“组 ID”的白名单校验。
 * <p>
 * Camunda 默认 generalResourceWhitelistPattern 为 [a-zA-Z0-9]+|camunda-admin，只接受纯字母数字。
 * 而本项目的组 ID 带连字符（dept-review、digital-center、resource-admin）：它们与 Flowable 侧同名，
 * 并且被 BPMN 的 camunda:candidateGroups 直接引用，不能随意改名。
 * <p>
 * 不放宽时 DeploymentInitializer.seedIdentity() 在 saveGroup 处抛
 * “Group has an invalid id: 'dept-review' is not a valid resource identifier.”，
 * 流程定义虽然部署成功，应用仍在启动最后一步退出。
 * <p>
 * 只放宽 Group：种子用户（zhang/li/wang/boss/vp1/fin1）本来就满足默认正则，不做无必要的放宽。
 */
@Component
public class IdentityResourceIdConfig implements ProcessEnginePlugin {

    /** 在默认允许的字母数字之外，再允许下划线与连字符。 */
    private static final String GROUP_ID_PATTERN = "[a-zA-Z0-9_-]+";

    @Override
    public void preInit(ProcessEngineConfigurationImpl configuration) {
        configuration.setGroupResourceWhitelistPattern(GROUP_ID_PATTERN);
    }

    @Override
    public void postInit(ProcessEngineConfigurationImpl configuration) {
        // 无需介入：白名单已在 preInit 生效，配置此时已初始化完毕
    }

    @Override
    public void postProcessEngineBuild(org.camunda.bpm.engine.ProcessEngine processEngine) {
        // 无需介入
    }
}