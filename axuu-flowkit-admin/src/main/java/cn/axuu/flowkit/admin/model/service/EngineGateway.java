package cn.axuu.flowkit.admin.model.service;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/** 引擎网关（ADR-0003 双引擎同构抽象；7.24/7.1 实证端点归一化）。 */
public interface EngineGateway {

    String engine();

    record DeployResult(String deploymentId, String definitionId, int version) {}

    DeployResult deploy(String name, String tenantId, String resourceName, String xml);

    JsonNode definition(String definitionId);

    void updateState(String definitionId, boolean suspended);

    void deleteDeployment(String deploymentId, boolean cascade);

    JsonNode startInstance(String definitionId, String businessKey, Map<String, Object> variables);

    JsonNode tasksOf(String processInstanceId);

    // ---- M4 任务域（响应统一解包为数组节点；动作语义两边对齐） ----

    /** 可认领候选（本人 user + 所属组，按 id 去重由 TaskService 负责）。 */
    JsonNode candidateTasks(String username, List<String> groupIds, int window);

    /** 已指派给本人的在办任务。 */
    JsonNode assignedTasks(String username, int window);

    /** 全量在办任务（超管/ALL 视图专用）。 */
    JsonNode allActiveTasks(int window);

    /** 查询指定在办任务的候选人/候选组关联（identity-links）。 */
    JsonNode taskIdentityLinks(String taskId);

    /** 我办结过的历史任务（endTime 倒序，取最近 window 条）。 */
    JsonNode doneTasks(String username, int window);

    /** 我发起的历史实例（startTime 倒序，取最近 window 条）。 */
    JsonNode startedInstances(String username, int window);

    JsonNode task(String taskId);

    void claim(String taskId, String username);

    void unclaim(String taskId);

    void complete(String taskId, String username, Map<String, Object> variables);

    void transfer(String taskId, String toUsername);

    void delegate(String taskId, String toUsername);

    void resolve(String taskId, String username);

    void comment(String taskId, String type, String message);

    /** 加签子任务（引擎实证）：flowable create 直接回 id；camunda create 返回 204 需按 name 反查。 */
    String createSubTask(String name, String assignee, String parentTaskId, String description);

    /** 减签：删除引擎任务（flowable 父任务 complete 会级联删子任务，故后加签必须 admin 拦父）。 */
    void deleteTask(String taskId);

    /** 跳转（退回/撤回共用）：取消当前活动 + 重启目标活动（flowable change-state / camunda modification，7.x 实证形态）。 */
    void changeState(String processInstanceId, java.util.List<String> cancelActivityIds, String startActivityId);

    /** 运行时终止实例（撤销场景）；引擎历史保留。 */
    void terminateInstance(String processInstanceId, String reason);
    /** 实例运行变量（表单回显）；已办结实例由调用方降级 history。 */
    JsonNode instanceVariables(String processInstanceId);

    /** 历史变量（办结后 runtime 已清，打印/归档侧读取）；形态统一数组 [{name,value,type}]。 */
    JsonNode historyVariables(String processInstanceId);

    /** 实例维度的意见/评论列表（任务办结后仍可读）。 */
    JsonNode processComments(String processInstanceId);
    // ---- M5 实例运维域（实证：flowable-rest 7.1 sources / camunda-engine-rest-core-jakarta 7.24 sources） ----

    /** 运行中实例详情；404 返回 null（由 admin 决定降级历史）。 */
    JsonNode instance(String processInstanceId);

    /** 运行中实例列表（取最近 window 条；引擎不排序，admin 侧统一倒序归一）。 */
    JsonNode runningInstances(int window);

    /** 历史/全量实例列表（含运行中与已完结，startTime 倒序，取最近 window 条；status: all / running / finished）。 */
    JsonNode historicInstances(int window, String status);

    /** 单个历史实例详情（含运行中与已完结）；404 返回 null。 */
    JsonNode historicInstance(String processInstanceId);

    /** 运行中实例总数（引擎侧 count，不受窗口截断；Camunda /process-instance/count，Flowable 列表信封 total）。 */
    int countRunningInstances();

    /** 流程级变量批量 upsert：flowable PUT /runtime/process-instances/{id}/variables（RestVariable 数组）；
     *  camunda PATCH /process-instance/{id}/variables（PatchVariablesDto）。 */
    void upsertInstanceVariables(String processInstanceId, Map<String, Object> vars);

    /** 删除单个流程级变量（两家形态一致：DELETE .../variables/{name}）。 */
    void deleteInstanceVariable(String processInstanceId, String name);

    /** 历史活动实例轨迹（两边字段同名 activityId/activityName/activityType/assignee/startTime/endTime/durationInMillis/taskId）。 */
    JsonNode activityTrace(String processInstanceId);

    /** 迁移计划：camunda POST /migration/generate（7.24 为定义级 DTO）；flowable 无 generate REST → 返回 null，服务层本地 BPMN diff 替代。 */
    JsonNode migrationGenerate(String sourceDefinitionId, String targetDefinitionId);

    /** 单实例迁移：camunda = generate→覆写用户映射→POST /migration/execute；flowable = 组 migrationDocument→POST /migrate。 */
    void migrateInstance(String processInstanceId, String sourceDefinitionId, String targetDefinitionId, List<Map<String, String>> mappings);
}