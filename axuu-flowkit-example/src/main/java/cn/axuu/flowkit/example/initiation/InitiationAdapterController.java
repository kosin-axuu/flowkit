package cn.axuu.flowkit.example.initiation;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.axuu.flowkit.example.common.AdapterAuth;
import cn.axuu.flowkit.example.initiation.entity.ProjInitiation;
import cn.axuu.flowkit.example.initiation.mapper.ProjInitiationMapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 立项审批域 CUSTOM 表单适配器（ADR-0018）：
 * 在 admin 登记 code=initiation、base_url=http://localhost:10084/initiation 即可挂工作台。
 */
@RestController
@RequestMapping("/initiation/ff-adapter")
public class InitiationAdapterController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final ProjInitiationMapper mapper;
    private final AdapterAuth auth;

    public InitiationAdapterController(ProjInitiationMapper mapper, AdapterAuth auth) {
        this.mapper = mapper;
        this.auth = auth;
    }

    @GetMapping("/start-form")
    public Map<String, Object> startForm(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                         @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                         @RequestHeader(value = "X-FK-User", required = false) String user) {
        auth.verify(ts, sig, "");
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("projectName", "");
        defaults.put("projectType", "NORMAL");
        defaults.put("amount", 100000);
        defaults.put("department", "研发部");
        defaults.put("packed", false);
        defaults.put("hoursPlan", 200);
        defaults.put("budgetTotal", 50000);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("fields", startFields());
        resp.put("defaults", defaults);
        resp.put("applicant", user);
        return resp;
    }

    @PostMapping("/prepare-start")
    public Map<String, Object> prepareStart(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                            @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                            @RequestHeader(value = "X-FK-User", required = false) String user,
                                            @RequestBody(required = false) Map<String, Object> body) {
        auth.verify(ts, sig, toJson(body));
        if (body == null) body = Map.of();
        @SuppressWarnings("unchecked")
        Map<String, Object> form = body.get("form") instanceof Map ? (Map<String, Object>) body.get("form") : body;
        String name = str(form.get("projectName"), "");
        if (name.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "projectName required");
        BigDecimal amount = dec(form.get("amount"), BigDecimal.ZERO);
        if (amount.compareTo(BigDecimal.ZERO) <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amount must be > 0");
        String type = str(form.get("projectType"), "NORMAL");
        String dept = str(form.get("department"), "研发部");
        boolean packed = bool(form.get("packed"));
        BigDecimal hoursPlan = dec(form.get("hoursPlan"), BigDecimal.ZERO);
        BigDecimal budgetTotal = dec(form.get("budgetTotal"), BigDecimal.ZERO);

        String bk = str(body.get("businessKey"), null);
        if (bk == null) bk = "INIT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        ProjInitiation row = new ProjInitiation();
        row.setBusinessKey(bk);
        row.setProjectName(name);
        row.setProjectType(type);
        row.setAmount(amount);
        row.setDepartment(dept);
        row.setApplicant(user == null ? "unknown" : user);
        row.setPacked(packed ? 1 : 0);
        row.setHoursPlan(hoursPlan);
        row.setBudgetTotal(budgetTotal);
        row.setStatus("SUBMITTED");
        row.setEngine(str(body.get("engine"), null));
        mapper.insert(row);

        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("initiationId", row.getId());
        vars.put("projectName", name);
        vars.put("projectType", type);
        vars.put("amount", amount.doubleValue());
        vars.put("department", dept);
        vars.put("packed", packed);
        vars.put("applicant", row.getApplicant());

        return Map.of("businessKey", bk, "variables", vars);
    }

    @PostMapping("/after-start")
    public Map<String, Object> afterStart(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                          @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                          @RequestBody Map<String, Object> body) {
        auth.verify(ts, sig, toJson(body));
        ProjInitiation row = find(str(body.get("businessKey"), null), null);
        if (row != null) {
            row.setProcessInstanceId(str(body.get("processInstanceId"), null));
            row.setEngine(str(body.get("engine"), null));
            row.setStatus("IN_APPROVAL");
            mapper.updateById(row);
        }
        return Map.of("ok", true);
    }

    @GetMapping("/task-form")
    public Map<String, Object> taskForm(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                        @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                        @RequestParam(required = false) String businessKey,
                                        @RequestParam(required = false) String processInstanceId) {
        auth.verify(ts, sig, "");
        ProjInitiation row = find(businessKey, processInstanceId);
        Map<String, Object> values = new LinkedHashMap<>();
        if (row != null) {
            values.put("applicant", row.getApplicant());
            values.put("projectName", row.getProjectName());
            values.put("projectType", row.getProjectType());
            values.put("amount", row.getAmount());
            values.put("department", row.getDepartment());
            values.put("packed", row.getPacked() != null && row.getPacked() == 1);
            values.put("hoursPlan", row.getHoursPlan());
            values.put("budgetTotal", row.getBudgetTotal());
            values.put("status", row.getStatus());
        }
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("fields", taskFields());
        resp.put("values", values);
        resp.put("readonly", true);
        return resp;
    }

    @PostMapping("/before-complete")
    public Map<String, Object> beforeComplete(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                              @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                              @RequestHeader(value = "X-FK-User", required = false) String user,
                                              @RequestBody Map<String, Object> body) {
        auth.verify(ts, sig, toJson(body));
        @SuppressWarnings("unchecked")
        Map<String, Object> vars = body.get("variables") instanceof Map
                ? new LinkedHashMap<>((Map<String, Object>) body.get("variables"))
                : new LinkedHashMap<>();
        if (vars.get("approved") == null) vars.put("approved", true);
        ProjInitiation row = find(str(body.get("businessKey"), null), str(body.get("processInstanceId"), null));
        if (row != null) {
            boolean ok = !Boolean.FALSE.equals(vars.get("approved"));
            row.setApproved(ok ? 1 : 0);
            row.setStatus(ok ? "APPROVING" : "REJECTING");
            mapper.updateById(row);
            vars.put("initiationId", row.getId());
        }
        vars.put("_adapter_handler", user);
        return Map.of("variables", vars);
    }

    @PostMapping("/after-complete")
    public Map<String, Object> afterComplete(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                             @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                             @RequestBody Map<String, Object> body) {
        auth.verify(ts, sig, toJson(body));
        ProjInitiation row = find(str(body.get("businessKey"), null), str(body.get("processInstanceId"), null));
        if (row != null) {
            @SuppressWarnings("unchecked")
            Map<String, Object> vars = body.get("variables") instanceof Map ? (Map<String, Object>) body.get("variables") : Map.of();
            boolean ok = !Boolean.FALSE.equals(vars.get("approved"));
            row.setApproved(ok ? 1 : 0);
            row.setStatus(ok ? "APPROVED" : "REJECTED");
            mapper.updateById(row);
        }
        return Map.of("ok", true);
    }

    private ProjInitiation find(String bk, String pid) {
        if (bk != null && !bk.isBlank()) {
            ProjInitiation r = mapper.selectOne(new QueryWrapper<ProjInitiation>().eq("business_key", bk));
            if (r != null) return r;
        }
        if (pid != null && !pid.isBlank()) {
            return mapper.selectOne(new QueryWrapper<ProjInitiation>().eq("process_instance_id", pid));
        }
        return null;
    }

    private static List<Map<String, Object>> startFields() {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(field("projectName", "项目名称", "string", null));
        list.add(field("projectType", "项目类型", "select", List.of("NORMAL", "ROTATION_REFORM", "DATA_PLATFORM")));
        list.add(field("amount", "立项金额(元)", "number", null));
        list.add(field("department", "申请部门", "string", null));
        list.add(field("packed", "是否打包(含工时/人员预算)", "boolean", null));
        list.add(field("hoursPlan", "计划工时(小时)", "number", null));
        list.add(field("budgetTotal", "人员预算(元)", "number", null));
        return list;
    }

    private static List<Map<String, Object>> taskFields() {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(field("applicant", "申请人", "string", null));
        list.addAll(startFields());
        list.add(field("status", "单据状态", "string", null));
        return list;
    }

    private static Map<String, Object> field(String name, String label, String type, List<String> options) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("field", name);
        f.put("label", label);
        f.put("type", type);
        if (options != null) f.put("options", options);
        return f;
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

    private static String toJson(Map<String, Object> body) {
        try { return JSON.writeValueAsString(body == null ? Map.of() : body); } catch (Exception e) { return "{}"; }
    }
}
