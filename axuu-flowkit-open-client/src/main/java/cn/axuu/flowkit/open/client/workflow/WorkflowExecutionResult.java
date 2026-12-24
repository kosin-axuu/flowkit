package cn.axuu.flowkit.open.client.workflow;

import cn.axuu.flowkit.open.client.OpenModels.StartResult;

/**
 * 流程发起执行结果（包装引擎返回的 {@link StartResult}，便于业务回调与落库回写）。
 */
public record WorkflowExecutionResult(
        String engine,
        String tenantId,
        String processKey,
        String businessKey,
        String processInstanceId,
        String definitionId,
        StartResult raw) {

    public static WorkflowExecutionResult from(StartResult result) {
        if (result == null) {
            return new WorkflowExecutionResult(null, null, null, null, null, null, null);
        }
        return new WorkflowExecutionResult(
                result.engine(),
                result.tenantId(),
                result.processKey(),
                result.businessKey(),
                result.processInstanceId(),
                result.definitionId(),
                result
        );
    }
}
