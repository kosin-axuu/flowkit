package cn.axuu.flowkit.example.leave;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.example.common.AdapterAuth;
import cn.axuu.flowkit.example.leave.entity.SampleLeave;
import cn.axuu.flowkit.example.leave.mapper.SampleLeaveMapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 请假假业务线适配器：字段形态对齐 admin FormRender（field/label/type/options）。
 */
@RestController
@RequestMapping("/leave/ff-adapter")
public class LeaveAdapterController {
    private final SampleLeaveMapper leaveMapper;
    private final AdapterAuth auth;

    public LeaveAdapterController(SampleLeaveMapper leaveMapper, AdapterAuth auth) {
        this.leaveMapper = leaveMapper;
        this.auth = auth;
    }

    @GetMapping("/start-form")
    public Map<String, Object> startForm(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                         @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                         @RequestHeader(value = "X-FK-User", required = false) String user) {
        auth.verify(ts, sig, "");
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("fields", startFields());
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("leaveType", "annual");
        defaults.put("days", 1);
        defaults.put("reason", "");
        resp.put("defaults", defaults);
        resp.put("applicant", user);
        return resp;
    }

    @PostMapping("/prepare-start")
    public Map<String, Object> prepareStart(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                            @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                            @RequestHeader(value = "X-FK-User", required = false) String user,
                                            @RequestBody(required = false) Map<String, Object> body) {
        String raw = body == null ? "{}" : body.toString(); // 验签用原始需与客户端一致；HMAC 由 filter 更佳，此处宽松：仅校验头存在时 secret 模式
        auth.verify(ts, sig, body == null ? "" : toJsonLoose(body));
        if (body == null) body = Map.of();
        @SuppressWarnings("unchecked")
        Map<String, Object> form = body.get("form") instanceof Map ? (Map<String, Object>) body.get("form") : body;
        String leaveType = str(form.get("leaveType"), "annual");
        int days = intVal(form.get("days"), 1);
        String reason = str(form.get("reason"), "");
        if (days < 1 || days > 30) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days must be 1..30");
        if (reason.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reason required");

        String bk = str(body.get("businessKey"), null);
        if (bk == null || bk.isBlank()) bk = "LEAVE-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        SampleLeave row = new SampleLeave();
        row.setBusinessKey(bk);
        row.setApplicant(user == null ? "unknown" : user);
        row.setLeaveType(leaveType);
        row.setDays(days);
        row.setReason(reason);
        row.setStatus("SUBMITTED");
        row.setEngine(str(body.get("engine"), null));
        leaveMapper.insert(row);

        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("leaveType", leaveType);
        vars.put("days", days);
        vars.put("reason", reason);
        vars.put("applicant", row.getApplicant());
        vars.put("leaveId", row.getId());

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("businessKey", bk);
        resp.put("variables", vars);
        return resp;
    }

    @PostMapping("/after-start")
    public Map<String, Object> afterStart(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                          @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                          @RequestBody Map<String, Object> body) {
        auth.verify(ts, sig, toJsonLoose(body));
        String bk = str(body.get("businessKey"), null);
        String pid = str(body.get("processInstanceId"), null);
        String engine = str(body.get("engine"), null);
        if (bk != null) {
            SampleLeave row = leaveMapper.selectOne(new QueryWrapper<SampleLeave>().eq("business_key", bk));
            if (row != null) {
                row.setProcessInstanceId(pid);
                row.setEngine(engine);
                row.setStatus("RUNNING");
                leaveMapper.updateById(row);
            }
        }
        return Map.of("ok", true);
    }

    @GetMapping("/task-form")
    public Map<String, Object> taskForm(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                        @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                        @RequestParam(required = false) String businessKey,
                                        @RequestParam(required = false) String processInstanceId) {
        auth.verify(ts, sig, "");
        SampleLeave row = find(businessKey, processInstanceId);
        Map<String, Object> values = new LinkedHashMap<>();
        if (row != null) {
            values.put("leaveType", leaveTypeLabel(row.getLeaveType()));
            values.put("days", row.getDays());
            values.put("reason", row.getReason());
            values.put("applicant", row.getApplicant());
            values.put("status", statusLabel(row.getStatus()));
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
        auth.verify(ts, sig, toJsonLoose(body));
        @SuppressWarnings("unchecked")
        Map<String, Object> variables = body.get("variables") instanceof Map
                ? new LinkedHashMap<>((Map<String, Object>) body.get("variables"))
                : new LinkedHashMap<>();
        Object approved = variables.get("approved");
        if (approved == null) variables.put("approved", true);
        SampleLeave row = find(str(body.get("businessKey"), null), str(body.get("processInstanceId"), null));
        if (row != null) {
            boolean ok = !Boolean.FALSE.equals(variables.get("approved"));
            row.setApproved(ok ? 1 : 0);
            row.setStatus(ok ? "APPROVING" : "REJECTING");
            leaveMapper.updateById(row);
            variables.put("leaveId", row.getId());
            variables.put("applicant", row.getApplicant());
        }
        variables.put("_adapter_handler", user);
        return Map.of("variables", variables);
    }

    @PostMapping("/after-complete")
    public Map<String, Object> afterComplete(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                             @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                             @RequestBody Map<String, Object> body) {
        auth.verify(ts, sig, toJsonLoose(body));
        SampleLeave row = find(str(body.get("businessKey"), null), str(body.get("processInstanceId"), null));
        if (row != null) {
            @SuppressWarnings("unchecked")
            Map<String, Object> vars = body.get("variables") instanceof Map ? (Map<String, Object>) body.get("variables") : Map.of();
            boolean ok = !Boolean.FALSE.equals(vars.get("approved"));
            row.setApproved(ok ? 1 : 0);
            row.setStatus(ok ? "APPROVED" : "REJECTED");
            leaveMapper.updateById(row);
        }
        return Map.of("ok", true);
    }

    private SampleLeave find(String bk, String pid) {
        if (bk != null && !bk.isBlank()) {
            SampleLeave r = leaveMapper.selectOne(new QueryWrapper<SampleLeave>().eq("business_key", bk));
            if (r != null) return r;
        }
        if (pid != null && !pid.isBlank()) {
            return leaveMapper.selectOne(new QueryWrapper<SampleLeave>().eq("process_instance_id", pid));
        }
        return null;
    }

    private static final List<Map<String, String>> LEAVE_TYPE_OPTIONS = List.of(
            Map.of("label", "年假", "value", "annual"),
            Map.of("label", "病假", "value", "sick"),
            Map.of("label", "事假", "value", "personal"),
            Map.of("label", "调休", "value", "comp"),
            Map.of("label", "婚假", "value", "marriage"),
            Map.of("label", "产假/陪产假", "value", "maternity"),
            Map.of("label", "丧假", "value", "bereavement")
    );

    private static String leaveTypeLabel(String code) {
        if (code == null) return "";
        for (Map<String, String> opt : LEAVE_TYPE_OPTIONS) {
            if (code.equals(opt.get("value"))) return opt.get("label");
        }
        return code;
    }

    private static String statusLabel(String status) {
        if (status == null) return "";
        return switch (status) {
            case "DRAFT" -> "草稿";
            case "SUBMITTED" -> "已提交";
            case "RUNNING", "APPROVING" -> "审批中";
            case "APPROVED" -> "已通过";
            case "REJECTED", "REJECTING" -> "已驳回";
            default -> status;
        };
    }

    private static List<Map<String, Object>> startFields() {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(field("leaveType", "请假类型", "select", LEAVE_TYPE_OPTIONS));
        list.add(field("days", "天数", "number", null));
        list.add(field("reason", "事由", "textarea", null));
        return list;
    }

    private static List<Map<String, Object>> taskFields() {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(field("applicant", "申请人", "string", null));
        list.add(field("leaveType", "请假类型", "string", null));
        list.add(field("days", "天数", "number", null));
        list.add(field("reason", "事由", "textarea", null));
        list.add(field("status", "单据状态", "string", null));
        return list;
    }

    private static Map<String, Object> field(String name, String label, String type, List<?> options) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("field", name);
        f.put("label", label);
        f.put("type", type);
        if (options != null) f.put("options", options);
        return f;
    }

    private static String str(Object o, String def) {
        if (o == null) return def;
        String s = String.valueOf(o);
        return s.isBlank() ? def : s;
    }

    private static int intVal(Object o, int def) {
        if (o == null) return def;
        if (o instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(o));
        } catch (Exception e) {
            return def;
        }
    }

    /**
     * 与 admin 客户端 Jackson 序列化对齐的宽松 JSON（验签）；无 secret 时不参与。
     */
    private static String toJsonLoose(Map<String, Object> body) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(body == null ? Map.of() : body);
        } catch (Exception e) {
            return "{}";
        }
    }
}
