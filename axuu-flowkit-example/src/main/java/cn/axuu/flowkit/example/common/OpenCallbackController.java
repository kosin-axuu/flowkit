package cn.axuu.flowkit.example.common;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.example.grain.entity.GrainReceipt;
import cn.axuu.flowkit.example.grain.entity.RotationPlan;
import cn.axuu.flowkit.example.grain.mapper.GrainReceiptMapper;
import cn.axuu.flowkit.example.grain.mapper.RotationPlanMapper;
import cn.axuu.flowkit.example.initiation.entity.BudgetChange;
import cn.axuu.flowkit.example.initiation.entity.ProjInitiation;
import cn.axuu.flowkit.example.initiation.mapper.BudgetChangeMapper;
import cn.axuu.flowkit.example.initiation.mapper.ProjInitiationMapper;
import cn.axuu.flowkit.example.leave.entity.SampleLeave;
import cn.axuu.flowkit.example.leave.mapper.SampleLeaveMapper;
import cn.axuu.flowkit.open.client.workflow.AbstractWorkflowHandler;
import cn.axuu.flowkit.open.client.workflow.WorkflowCallbackDispatcher;
import cn.axuu.flowkit.open.client.workflow.WorkflowCallbackDispatcher.DispatchResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 接收引擎开放接入回调：优先通过 {@link WorkflowCallbackDispatcher} 按 {@code processKey} 自动分发至对应的
 * {@link AbstractWorkflowHandler}（含幂等判定）；未注册 Handler 的示例单据回落至下方兜底分支。
 */
@RestController
@RequestMapping("/api/biz/hooks")
public class OpenCallbackController {
    private static final Logger log = LoggerFactory.getLogger(OpenCallbackController.class);

    private final WorkflowCallbackDispatcher dispatcher;
    private final SampleLeaveMapper leaveMapper;
    private final ProjInitiationMapper initiationMapper;
    private final BudgetChangeMapper budgetChangeMapper;
    private final GrainReceiptMapper grainReceiptMapper;
    private final RotationPlanMapper rotationPlanMapper;

    public OpenCallbackController(List<AbstractWorkflowHandler<?>> handlers,
                                  SampleLeaveMapper leaveMapper,
                                  ProjInitiationMapper initiationMapper,
                                  BudgetChangeMapper budgetChangeMapper,
                                  GrainReceiptMapper grainReceiptMapper,
                                  RotationPlanMapper rotationPlanMapper) {
        this.dispatcher = new WorkflowCallbackDispatcher(handlers);
        this.leaveMapper = leaveMapper;
        this.initiationMapper = initiationMapper;
        this.budgetChangeMapper = budgetChangeMapper;
        this.grainReceiptMapper = grainReceiptMapper;
        this.rotationPlanMapper = rotationPlanMapper;
    }

    @PostMapping("/flowkit")
    public Map<String, Object> onFlowCompleted(@RequestBody Map<String, Object> body) {
        DispatchResult dispatched = dispatcher.dispatch(body);
        if (dispatched.matched()) {
            return dispatched.toMap();
        }
        String event = str(body.get("event"));
        String bk = str(body.get("businessKey"));
        String pid = str(body.get("processInstanceId"));
        if ("process.notify".equals(event)) {
            String notifyType = str(body.get("notifyType"));
            Object receivers = body.get("receivers");
            String title = str(body.get("title"));
            String content = str(body.get("content"));
            log.info("收到流程通知回调 notifyType={} bk={} pid={} receivers={} title={} content={}",
                    notifyType, bk, pid, receivers, title, content);
            return Map.of("ok", true, "event", event, "notifyType", notifyType == null ? "" : notifyType);
        }
        if (!"process.completed".equals(event) || (bk == null && pid == null)) {
            return Map.of("ok", true, "ignored", true);
        }
        Boolean approved = body.get("approved") instanceof Boolean b ? b : null;
        String finalStatus = approved == null ? "COMPLETED" : (approved ? "APPROVED" : "REJECTED");
        Integer approvedFlag = approved == null ? null : (approved ? 1 : 0);

        String matched = "none";
        if (updateInitiation(bk, pid, finalStatus, approvedFlag))
            matched = "initiation";
        else if (updateBudget(bk, pid, finalStatus, approvedFlag))
            matched = "budget";
        else if (updateReceipt(bk, pid, finalStatus, approvedFlag))
            matched = "grain_receipt";
        else if (updateRotation(bk, pid, finalStatus, approvedFlag))
            matched = "rotation_plan";
        else if (updateLeave(bk, pid, finalStatus, approvedFlag))
            matched = "leave";

        log.info("收到流程办结回调 event={} bk={} pid={} status={} matched={}", event, bk, pid, finalStatus, matched);
        return Map.of("ok", true, "matched", matched, "status", finalStatus);
    }

    private boolean updateInitiation(String bk, String pid, String status, Integer approved) {
        ProjInitiation r = bk != null ? initiationMapper.selectOne(new QueryWrapper<ProjInitiation>().eq("business_key", bk)) : null;
        if (r == null && pid != null)
            r = initiationMapper.selectOne(new QueryWrapper<ProjInitiation>().eq("process_instance_id", pid));
        if (r == null) return false;
        r.setStatus(status);
        r.setApproved(approved);
        initiationMapper.updateById(r);
        return true;
    }

    private boolean updateBudget(String bk, String pid, String status, Integer approved) {
        BudgetChange r = bk != null ? budgetChangeMapper.selectOne(new QueryWrapper<BudgetChange>().eq("business_key", bk)) : null;
        if (r == null && pid != null)
            r = budgetChangeMapper.selectOne(new QueryWrapper<BudgetChange>().eq("process_instance_id", pid));
        if (r == null) return false;
        r.setStatus(status);
        r.setApproved(approved);
        budgetChangeMapper.updateById(r);
        return true;
    }

    private boolean updateReceipt(String bk, String pid, String status, Integer approved) {
        GrainReceipt r = bk != null ? grainReceiptMapper.selectOne(new QueryWrapper<GrainReceipt>().eq("business_key", bk)) : null;
        if (r == null && pid != null)
            r = grainReceiptMapper.selectOne(new QueryWrapper<GrainReceipt>().eq("process_instance_id", pid));
        if (r == null) return false;
        r.setStatus(status);
        r.setApproved(approved);
        grainReceiptMapper.updateById(r);
        return true;
    }

    private boolean updateRotation(String bk, String pid, String status, Integer approved) {
        RotationPlan r = bk != null ? rotationPlanMapper.selectOne(new QueryWrapper<RotationPlan>().eq("business_key", bk)) : null;
        if (r == null && pid != null)
            r = rotationPlanMapper.selectOne(new QueryWrapper<RotationPlan>().eq("process_instance_id", pid));
        if (r == null) return false;
        r.setStatus(status);
        r.setApproved(approved);
        rotationPlanMapper.updateById(r);
        return true;
    }

    private boolean updateLeave(String bk, String pid, String status, Integer approved) {
        SampleLeave r = bk != null ? leaveMapper.selectOne(new QueryWrapper<SampleLeave>().eq("business_key", bk)) : null;
        if (r == null && pid != null)
            r = leaveMapper.selectOne(new QueryWrapper<SampleLeave>().eq("process_instance_id", pid));
        if (r == null) return false;
        r.setStatus(status);
        r.setApproved(approved);
        leaveMapper.updateById(r);
        return true;
    }

    private static String str(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }
}
