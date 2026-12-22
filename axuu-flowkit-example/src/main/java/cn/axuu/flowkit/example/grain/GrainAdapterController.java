package cn.axuu.flowkit.example.grain;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.axuu.flowkit.example.common.AdapterAuth;
import cn.axuu.flowkit.example.grain.entity.GrainReceipt;
import cn.axuu.flowkit.example.grain.mapper.GrainReceiptMapper;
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
 * 粮食轮转域（入库单）CUSTOM 表单适配器（ADR-0018）：
 * 在 admin 登记 code=grain、base_url=http://localhost:10084/grain 即可挂工作台。
 */
@RestController
@RequestMapping("/grain/ff-adapter")
public class GrainAdapterController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final GrainReceiptMapper mapper;
    private final AdapterAuth auth;

    public GrainAdapterController(GrainReceiptMapper mapper, AdapterAuth auth) {
        this.mapper = mapper;
        this.auth = auth;
    }

    @GetMapping("/start-form")
    public Map<String, Object> startForm(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                         @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                         @RequestHeader(value = "X-FK-User", required = false) String user) {
        auth.verify(ts, sig, "");
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("plateNo", "豫A88888");
        defaults.put("variety", "WHEAT");
        defaults.put("grade", "1");
        defaults.put("houseCode", "H1");
        defaults.put("grossWeight", 45.0);
        defaults.put("tareWeight", 15.0);
        defaults.put("moisture", 12.2);
        defaults.put("impurity", 0.8);
        defaults.put("foodSafety", "PASS");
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
        String plateNo = str(form.get("plateNo"), "");
        if (plateNo.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "plateNo required");
        BigDecimal gross = dec(form.get("grossWeight"), BigDecimal.ZERO);
        BigDecimal tare = dec(form.get("tareWeight"), BigDecimal.ZERO);
        BigDecimal net = gross.subtract(tare).max(BigDecimal.ZERO);
        BigDecimal moisture = dec(form.get("moisture"), BigDecimal.ZERO);
        BigDecimal impurity = dec(form.get("impurity"), BigDecimal.ZERO);
        String foodSafety = str(form.get("foodSafety"), "PASS");
        String judgement = judge(moisture, impurity, foodSafety);

        String bk = str(body.get("businessKey"), null);
        if (bk == null) bk = "GRAIN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        GrainReceipt row = new GrainReceipt();
        row.setBusinessKey(bk);
        row.setPlateNo(plateNo);
        row.setVariety(str(form.get("variety"), "WHEAT"));
        row.setGrade(str(form.get("grade"), "1"));
        row.setCarrier(str(form.get("carrier"), ""));
        row.setHouseCode(str(form.get("houseCode"), "H1"));
        row.setGrossWeight(gross);
        row.setTareWeight(tare);
        row.setNetWeight(net);
        row.setMoisture(moisture);
        row.setImpurity(impurity);
        row.setFoodSafety(foodSafety);
        row.setJudgement(judgement);
        row.setApplicant(user == null ? "unknown" : user);
        row.setStatus("SUBMITTED");
        row.setEngine(str(body.get("engine"), null));
        mapper.insert(row);

        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("receiptId", row.getId());
        vars.put("plateNo", plateNo);
        vars.put("variety", row.getVariety());
        vars.put("houseCode", row.getHouseCode());
        vars.put("netWeight", net.doubleValue());
        vars.put("moisture", moisture.doubleValue());
        vars.put("judgement", judgement);
        vars.put("applicant", row.getApplicant());

        return Map.of("businessKey", bk, "variables", vars);
    }

    @PostMapping("/after-start")
    public Map<String, Object> afterStart(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                          @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                          @RequestBody Map<String, Object> body) {
        auth.verify(ts, sig, toJson(body));
        GrainReceipt row = find(str(body.get("businessKey"), null), null);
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
        GrainReceipt row = find(businessKey, processInstanceId);
        Map<String, Object> values = new LinkedHashMap<>();
        if (row != null) {
            values.put("applicant", row.getApplicant());
            values.put("plateNo", row.getPlateNo());
            values.put("variety", row.getVariety());
            values.put("grade", row.getGrade());
            values.put("houseCode", row.getHouseCode());
            values.put("grossWeight", row.getGrossWeight());
            values.put("tareWeight", row.getTareWeight());
            values.put("netWeight", row.getNetWeight());
            values.put("moisture", row.getMoisture());
            values.put("impurity", row.getImpurity());
            values.put("foodSafety", row.getFoodSafety());
            values.put("judgement", row.getJudgement());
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
        GrainReceipt row = find(str(body.get("businessKey"), null), str(body.get("processInstanceId"), null));
        if (row != null) {
            boolean ok = !Boolean.FALSE.equals(vars.get("approved"));
            row.setApproved(ok ? 1 : 0);
            row.setStatus(ok ? "APPROVING" : "REJECTING");
            mapper.updateById(row);
            vars.put("receiptId", row.getId());
            vars.put("judgement", row.getJudgement());
        }
        vars.put("_adapter_handler", user);
        return Map.of("variables", vars);
    }

    @PostMapping("/after-complete")
    public Map<String, Object> afterComplete(@RequestHeader(value = "X-FK-Timestamp", required = false) String ts,
                                             @RequestHeader(value = "X-FK-Signature", required = false) String sig,
                                             @RequestBody Map<String, Object> body) {
        auth.verify(ts, sig, toJson(body));
        GrainReceipt row = find(str(body.get("businessKey"), null), str(body.get("processInstanceId"), null));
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

    static String judge(BigDecimal moisture, BigDecimal impurity, String foodSafety) {
        if ("FAIL".equalsIgnoreCase(foodSafety)) return "REJECT";
        if (moisture.compareTo(new BigDecimal("15.0")) > 0 || impurity.compareTo(new BigDecimal("3.0")) > 0) return "REJECT";
        if (moisture.compareTo(new BigDecimal("12.5")) > 0 || impurity.compareTo(new BigDecimal("1.0")) > 0) return "DEDUCT";
        return "PASS";
    }

    private GrainReceipt find(String bk, String pid) {
        if (bk != null && !bk.isBlank()) {
            GrainReceipt r = mapper.selectOne(new QueryWrapper<GrainReceipt>().eq("business_key", bk));
            if (r != null) return r;
        }
        if (pid != null && !pid.isBlank()) {
            return mapper.selectOne(new QueryWrapper<GrainReceipt>().eq("process_instance_id", pid));
        }
        return null;
    }

    private static List<Map<String, Object>> startFields() {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(field("plateNo", "车牌号", "string", null));
        list.add(field("variety", "粮食品种", "select", List.of("WHEAT", "RICE", "MAIZE")));
        list.add(field("grade", "等级", "select", List.of("1", "2", "3")));
        list.add(field("houseCode", "目标仓号", "select", List.of("H1", "H2", "H3")));
        list.add(field("grossWeight", "毛重(吨)", "number", null));
        list.add(field("tareWeight", "皮重(吨)", "number", null));
        list.add(field("moisture", "水分(%)", "number", null));
        list.add(field("impurity", "杂质(%)", "number", null));
        list.add(field("foodSafety", "食安快检", "select", List.of("PASS", "FAIL")));
        return list;
    }

    private static List<Map<String, Object>> taskFields() {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(field("applicant", "登记员", "string", null));
        list.addAll(startFields());
        list.add(field("netWeight", "净重(吨)", "number", null));
        list.add(field("judgement", "质检判定", "string", null));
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

    private static String toJson(Map<String, Object> body) {
        try { return JSON.writeValueAsString(body == null ? Map.of() : body); } catch (Exception e) { return "{}"; }
    }
}
