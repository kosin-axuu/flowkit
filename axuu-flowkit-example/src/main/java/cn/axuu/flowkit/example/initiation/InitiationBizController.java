package cn.axuu.flowkit.example.initiation;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.example.common.FlowkitOpenClient;
import cn.axuu.flowkit.example.initiation.entity.BudgetChange;
import cn.axuu.flowkit.example.initiation.entity.ProjInitiation;
import cn.axuu.flowkit.example.initiation.mapper.BudgetChangeMapper;
import cn.axuu.flowkit.example.initiation.mapper.ProjInitiationMapper;
import cn.axuu.flowkit.open.client.workflow.WorkflowExecutionResult;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 立项审批域独立业务接口：演示外部系统保存业务单并通过 admin /api/open/instances/start 发起审批。 */
@RestController
@RequestMapping("/api/biz/initiation")
public class InitiationBizController {
    private final ProjInitiationMapper initiationMapper;
    private final BudgetChangeMapper budgetChangeMapper;
    private final FlowkitOpenClient openClient;
    private final InitiationWorkflowHandler initiationWorkflowHandler;

    public InitiationBizController(ProjInitiationMapper initiationMapper,
                                   BudgetChangeMapper budgetChangeMapper,
                                   FlowkitOpenClient openClient,
                                   InitiationWorkflowHandler initiationWorkflowHandler) {
        this.initiationMapper = initiationMapper;
        this.budgetChangeMapper = budgetChangeMapper;
        this.openClient = openClient;
        this.initiationWorkflowHandler = initiationWorkflowHandler;
    }

    @GetMapping
    public List<ProjInitiation> list() {
        return initiationMapper.selectList(new QueryWrapper<ProjInitiation>().orderByDesc("id"));
    }

    @GetMapping("/{id}")
    public ProjInitiation detail(@PathVariable Long id) {
        ProjInitiation r = initiationMapper.selectById(id);
        if (r == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "立项单不存在");
        return r;
    }

    @PostMapping("/submit")
    public Map<String, Object> submit(@RequestHeader(value = "X-FK-App", required = false) String authCode,
                                      @RequestHeader(value = "X-FK-Client", required = false) String client,
                                      @RequestHeader(value = "X-FK-Operator", required = false) String operator,
                                      @RequestBody Map<String, Object> body) {
        String name = str(body.get("projectName"), "");
        if (name.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "projectName 必填");
        BigDecimal amount = dec(body.get("amount"), BigDecimal.ZERO);
        if (amount.compareTo(BigDecimal.ZERO) <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amount 必须大于 0");
        String engine = str(body.get("engine"), "camunda");
        String processKey = str(body.get("processKey"), "biz_initiation");
        String bk = str(body.get("businessKey"), "INIT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());

        ProjInitiation row = new ProjInitiation();
        row.setBusinessKey(bk);
        row.setProjectName(name);
        row.setProjectType(str(body.get("projectType"), "NORMAL"));
        row.setAmount(amount);
        row.setDepartment(str(body.get("department"), "研发部"));
        row.setApplicant(str(operator, "admin"));
        row.setPacked(bool(body.get("packed")) ? 1 : 0);
        row.setHoursPlan(dec(body.get("hoursPlan"), BigDecimal.ZERO));
        row.setBudgetTotal(dec(body.get("budgetTotal"), BigDecimal.ZERO));
        row.setEngine(engine);

        if (initiationWorkflowHandler.processKey().equals(processKey)) {
            WorkflowExecutionResult flow = initiationWorkflowHandler.submitWithAuth(
                    row, engine, authCode, client, row.getApplicant(), str(body.get("callbackUrl"), null));
            return Map.of("order", row, "flow", flow.raw() != null ? flow.raw() : flow);
        }

        row.setStatus("IN_APPROVAL");
        initiationMapper.insert(row);
        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("initiationId", row.getId());
        vars.put("projectName", row.getProjectName());
        vars.put("projectType", row.getProjectType());
        vars.put("amount", row.getAmount().doubleValue());
        vars.put("packed", row.getPacked() == 1);
        JsonNode started = openClient.startProcess(authCode, client, row.getApplicant(), bk, engine, processKey, bk,
                str(body.get("callbackUrl"), null), vars);
        row.setProcessInstanceId(started.path("processInstanceId").asText(null));
        initiationMapper.updateById(row);
        return Map.of("order", row, "flow", started);
    }

    @GetMapping("/budget-changes")
    public List<BudgetChange> budgetChanges() {
        return budgetChangeMapper.selectList(new QueryWrapper<BudgetChange>().orderByDesc("id"));
    }

    @PostMapping("/budget-changes/submit")
    public Map<String, Object> submitBudgetChange(@RequestHeader(value = "X-FK-App", required = false) String authCode,
                                                  @RequestHeader(value = "X-FK-Client", required = false) String client,
                                                  @RequestHeader(value = "X-FK-Operator", required = false) String operator,
                                                  @RequestBody Map<String, Object> body) {
        Long initId = body.get("initiationId") instanceof Number n ? n.longValue() : null;
        if (initId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "initiationId 必填");
        BigDecimal changeAmount = dec(body.get("changeAmount"), BigDecimal.ZERO);
        String engine = str(body.get("engine"), "camunda");
        String processKey = str(body.get("processKey"), "biz_budget_change");
        String bk = str(body.get("businessKey"), "BUDGET-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());

        BudgetChange row = new BudgetChange();
        row.setBusinessKey(bk);
        row.setInitiationId(initId);
        row.setChangeAmount(changeAmount);
        row.setReason(str(body.get("reason"), ""));
        row.setApplicant(str(operator, "admin"));
        row.setStatus("PENDING");
        row.setEngine(engine);
        budgetChangeMapper.insert(row);

        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("budgetChangeId", row.getId());
        vars.put("initiationId", initId);
        vars.put("changeAmount", changeAmount.doubleValue());
        vars.put("reason", row.getReason());
        JsonNode started = openClient.startProcess(authCode, client, row.getApplicant(), bk, engine, processKey, bk,
                str(body.get("callbackUrl"), null), vars);
        row.setProcessInstanceId(started.path("processInstanceId").asText(null));
        budgetChangeMapper.updateById(row);
        return Map.of("order", row, "flow", started);
    }

    private static String str(Object o, String def) {
        if (o == null) return def;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? def : s;
    }

    private static BigDecimal dec(Object o, BigDecimal def) {
        if (o == null) return def;
        try { return new BigDecimal(String.valueOf(o)); } catch (Exception e) { return def; }
    }

    private static boolean bool(Object o) {
        if (o instanceof Boolean b) return b;
        return "true".equalsIgnoreCase(String.valueOf(o)) || "1".equals(String.valueOf(o));
    }
}
