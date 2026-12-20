package cn.axuu.flowkit.camunda.tour;

import cn.axuu.flowkit.camunda.common.BizException;
import cn.axuu.flowkit.camunda.common.Constants;

import java.util.LinkedHashMap;
import java.util.Map;

import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.repository.ProcessDefinition;
import org.springframework.stereotype.Service;

/**
 * T16 流程实例迁移：同 key 的 v1/v2 定义间，把挂在既有节点上的实例平移到 v2。
 * Camunda 7.17+ 的 Process Instance Migration API（独门对照项：Flowable 侧用 flowable-tour/f16）。
 */
@Service
public class MigrationDemoService {

    private final RepositoryService repositoryService;
    private final RuntimeService runtimeService;

    public MigrationDemoService(RepositoryService rs, RuntimeService rt) {
        this.repositoryService = rs;
        this.runtimeService = rt;
    }

    public Map<String, Object> migrate(String processInstanceId, int fromVersion, int toVersion) {
        ProcessDefinition from = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(Constants.T16_MIGRATION).processDefinitionVersion(fromVersion).singleResult();
        ProcessDefinition to = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(Constants.T16_MIGRATION).processDefinitionVersion(toVersion).singleResult();
        if (from == null || to == null) throw new BizException("迁移版本定义不存在: " + fromVersion + "/" + toVersion);

        // Camunda 7 PIM：计划从 runtimeService.createMigrationPlan 构建，执行用 newMigration(plan)
        var plan = runtimeService.createMigrationPlan(from.getId(), to.getId())
                .mapEqualActivities()   // 同 activityId 的实例节点自动建立迁移指令
                .updateEventTriggers()
                .build();
        runtimeService.newMigration(plan)
                .processInstanceIds(processInstanceId)
                .skipCustomListeners()
                .execute();

        var migrated = runtimeService.createProcessInstanceQuery().processInstanceId(processInstanceId).singleResult();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("migratedToProcessDefinitionId", migrated == null ? "(实例已结束)" : migrated.getProcessDefinitionId());
        out.put("report", String.valueOf(plan));
        return out;
    }
}
