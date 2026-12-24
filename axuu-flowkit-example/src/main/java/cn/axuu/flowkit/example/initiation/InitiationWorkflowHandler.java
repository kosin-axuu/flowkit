package cn.axuu.flowkit.example.initiation;

import cn.axuu.flowkit.example.common.FlowkitOpenClient;
import cn.axuu.flowkit.example.initiation.entity.ProjInitiation;
import cn.axuu.flowkit.example.initiation.mapper.ProjInitiationMapper;
import cn.axuu.flowkit.open.client.FlowkitOpenException;
import cn.axuu.flowkit.open.client.workflow.AbstractWorkflowHandler;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.CallbackEvent;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.GuardDecision;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.NotifyEvent;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.StartContext;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.TaskEvent;
import cn.axuu.flowkit.open.client.workflow.WorkflowContexts.TaskGuardEvent;
import cn.axuu.flowkit.open.client.workflow.WorkflowExecutionResult;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 立项审批流程处理器示例：演示继承 {@link AbstractWorkflowHandler} 统一收口
 * 「前置入库 → 发起引擎实例 → 回写实例 ID → 失败补偿 → 办结回调幂等回写」全生命周期。
 */
@Component
public class InitiationWorkflowHandler extends AbstractWorkflowHandler<ProjInitiation> {
    private static final Logger log = LoggerFactory.getLogger(InitiationWorkflowHandler.class);
    private static final Set<String> TERMINAL_STATUSES = Set.of("APPROVED", "REJECTED", "COMPLETED");

    private final ProjInitiationMapper initiationMapper;
    private final FlowkitOpenClient openClientAdapter;
    private final ThreadLocal<cn.axuu.flowkit.open.client.FlowkitOpenClient> requestClient = new ThreadLocal<>();

    public InitiationWorkflowHandler(ProjInitiationMapper initiationMapper, FlowkitOpenClient openClientAdapter) {
        super(openClientAdapter.defaultSdk());
        this.initiationMapper = initiationMapper;
        this.openClientAdapter = openClientAdapter;
    }

    @Override
    protected cn.axuu.flowkit.open.client.FlowkitOpenClient client() {
        cn.axuu.flowkit.open.client.FlowkitOpenClient override = requestClient.get();
        return override != null ? override : super.client();
    }

    /**
     * 按本次请求的引擎与授权码发起立项流程（复用 {@link AbstractWorkflowHandler#start(StartContext)} 模板骨架）。
     */
    public WorkflowExecutionResult submitWithAuth(ProjInitiation row, String engine, String authCode,
                                                  String client, String operator, String callbackUrl) {
        requestClient.set(openClientAdapter.resolveSdk(engine, authCode, client));
        try {
            return start(StartContext.of(row, operator, callbackUrl, row.getBusinessKey()));
        } catch (FlowkitOpenException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "调用引擎开放接口失败: " + e.getMessage(), e);
        } finally {
            requestClient.remove();
        }
    }

    @Override
    public String processKey() {
        return "biz_initiation";
    }

    @Override
    protected String businessKeyOf(ProjInitiation biz) {
        return biz.getBusinessKey();
    }

    @Override
    protected String defaultCallbackUrl(ProjInitiation biz, StartContext<ProjInitiation> ctx) {
        return openClientAdapter.defaultCallbackUrl();
    }

    @Override
    protected void beforeStart(ProjInitiation biz, StartContext<ProjInitiation> ctx) {
        biz.setStatus("IN_APPROVAL");
        initiationMapper.insert(biz);
    }

    @Override
    protected Map<String, Object> buildStartVariables(ProjInitiation biz, StartContext<ProjInitiation> ctx) {
        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("initiationId", biz.getId());
        vars.put("projectName", biz.getProjectName());
        vars.put("projectType", biz.getProjectType());
        vars.put("amount", biz.getAmount().doubleValue());
        vars.put("packed", biz.getPacked() != null && biz.getPacked() == 1);
        return vars;
    }

    @Override
    protected void afterStart(ProjInitiation biz, WorkflowExecutionResult result, StartContext<ProjInitiation> ctx) {
        biz.setProcessInstanceId(result.processInstanceId());
        initiationMapper.updateById(biz);
    }

    @Override
    protected void onStartError(ProjInitiation biz, StartContext<ProjInitiation> ctx, RuntimeException ex) {
        if (biz.getId() != null) {
            biz.setStatus("START_FAILED");
            initiationMapper.updateById(biz);
        }
        log.warn("立项流程发起失败，已标记 START_FAILED bk={} err={}", biz.getBusinessKey(), ex.getMessage());
    }

    @Override
    protected boolean isCallbackProcessed(CallbackEvent event) {
        ProjInitiation row = findOrder(event);
        return row != null && row.getStatus() != null && TERMINAL_STATUSES.contains(row.getStatus());
    }

    @Override
    protected void onCompleted(CallbackEvent event) {
        ProjInitiation row = findOrder(event);
        if (row == null) return;
        row.setStatus(event.finalStatus());
        row.setApproved(event.approved() == null ? null : (event.approved() ? 1 : 0));
        initiationMapper.updateById(row);
        log.info("立项办结回调已回写 bk={} pid={} status={}", event.businessKey(), event.processInstanceId(), event.finalStatus());
    }

    @Override
    protected void onNotify(NotifyEvent event) {
        log.info("收到立项流程通知 notifyType={} bk={} receivers={} title={}",
                event.notifyType(), event.businessKey(), event.receivers(), event.title());
    }

    @Override
    protected void onNodeEntered(TaskEvent event) {
        log.info("立项流程到达节点 nodeKey={} nodeName={} bk={} taskId={} assignee={}",
                event.nodeKey(), event.nodeName(), event.businessKey(), event.taskId(), event.assignee());
    }

    @Override
    protected GuardDecision checkNodeBeforeComplete(TaskGuardEvent event) {
        // 示例：当指定节点点击同意时，可在此调用其他业务系统校验前置事项是否完成；
        // 返回 GuardDecision.deny("原因") 即可阻断流程继续往下走（同时对 SDK 与 Admin 后台生效）。
        if (event.isApproved() && "finance_audit".equals(event.nodeKey())) {
            ProjInitiation order = findOrder(event.businessKey(), event.processInstanceId());
            if (order != null && (order.getBudgetTotal() == null || order.getBudgetTotal().signum() <= 0)) {
                return GuardDecision.deny("立项预算尚未核定（budgetTotal <= 0），财务审核节点暂不能审批通过");
            }
        }
        return GuardDecision.allow();
    }

    private ProjInitiation findOrder(CallbackEvent event) {
        return findOrder(event.businessKey(), event.processInstanceId());
    }

    private ProjInitiation findOrder(String businessKey, String processInstanceId) {
        ProjInitiation r = businessKey != null
                ? initiationMapper.selectOne(new QueryWrapper<ProjInitiation>().eq("business_key", businessKey))
                : null;
        if (r == null && processInstanceId != null) {
            r = initiationMapper.selectOne(new QueryWrapper<ProjInitiation>().eq("process_instance_id", processInstanceId));
        }
        return r;
    }
}
