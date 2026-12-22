package cn.axuu.flowkit.example.grain;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.example.common.FlowkitOpenClient;
import cn.axuu.flowkit.example.grain.entity.GrainReceipt;
import cn.axuu.flowkit.example.grain.entity.RotationPlan;
import cn.axuu.flowkit.example.grain.entity.StorageHouse;
import cn.axuu.flowkit.example.grain.mapper.GrainReceiptMapper;
import cn.axuu.flowkit.example.grain.mapper.RotationPlanMapper;
import cn.axuu.flowkit.example.grain.mapper.StorageHouseMapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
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

/** 粮食轮转域独立业务接口：仓房台账、入库单、轮转计划，通过 admin /api/open/instances/start 发起审批。 */
@RestController
@RequestMapping("/api/biz/grain")
public class GrainBizController {
    private final StorageHouseMapper houseMapper;
    private final GrainReceiptMapper receiptMapper;
    private final RotationPlanMapper rotationMapper;
    private final FlowkitOpenClient openClient;

    public GrainBizController(StorageHouseMapper houseMapper,
                              GrainReceiptMapper receiptMapper,
                              RotationPlanMapper rotationMapper,
                              FlowkitOpenClient openClient) {
        this.houseMapper = houseMapper;
        this.receiptMapper = receiptMapper;
        this.rotationMapper = rotationMapper;
        this.openClient = openClient;
    }

    @GetMapping("/houses")
    public List<StorageHouse> houses() {
        return houseMapper.selectList(new QueryWrapper<StorageHouse>().orderByAsc("id"));
    }

    @GetMapping("/receipts")
    public List<GrainReceipt> receipts() {
        return receiptMapper.selectList(new QueryWrapper<GrainReceipt>().orderByDesc("id"));
    }

    @PostMapping("/receipts/submit")
    public Map<String, Object> submitReceipt(@RequestHeader(value = "X-FK-App", required = false) String authCode,
                                             @RequestHeader(value = "X-FK-Client", required = false) String client,
                                             @RequestHeader(value = "X-FK-Operator", required = false) String operator,
                                             @RequestBody Map<String, Object> body) {
        String plateNo = str(body.get("plateNo"), "");
        if (plateNo.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "plateNo 必填");
        BigDecimal gross = dec(body.get("grossWeight"), BigDecimal.ZERO);
        BigDecimal tare = dec(body.get("tareWeight"), BigDecimal.ZERO);
        BigDecimal net = gross.subtract(tare).max(BigDecimal.ZERO);
        BigDecimal moisture = dec(body.get("moisture"), BigDecimal.ZERO);
        BigDecimal impurity = dec(body.get("impurity"), BigDecimal.ZERO);
        String foodSafety = str(body.get("foodSafety"), "PASS");
        String judgement = GrainAdapterController.judge(moisture, impurity, foodSafety);

        String engine = str(body.get("engine"), "flowable");
        String processKey = str(body.get("processKey"), "biz_grain_receipt");
        String bk = str(body.get("businessKey"), "GRAIN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());

        GrainReceipt row = new GrainReceipt();
        row.setBusinessKey(bk);
        row.setPlateNo(plateNo);
        row.setVariety(str(body.get("variety"), "WHEAT"));
        row.setGrade(str(body.get("grade"), "1"));
        row.setCarrier(str(body.get("carrier"), ""));
        row.setHouseCode(str(body.get("houseCode"), "H1"));
        row.setGrossWeight(gross);
        row.setTareWeight(tare);
        row.setNetWeight(net);
        row.setMoisture(moisture);
        row.setImpurity(impurity);
        row.setFoodSafety(foodSafety);
        row.setJudgement(judgement);
        row.setApplicant(str(operator, "admin"));
        row.setStatus("IN_APPROVAL");
        row.setEngine(engine);
        receiptMapper.insert(row);

        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("receiptId", row.getId());
        vars.put("plateNo", plateNo);
        vars.put("variety", row.getVariety());
        vars.put("houseCode", row.getHouseCode());
        vars.put("netWeight", net.doubleValue());
        vars.put("judgement", judgement);
        JsonNode started = openClient.startProcess(authCode, client, row.getApplicant(), bk, engine, processKey, bk,
                str(body.get("callbackUrl"), null), vars);
        row.setProcessInstanceId(started.path("processInstanceId").asText(null));
        receiptMapper.updateById(row);
        return Map.of("order", row, "flow", started);
    }

    @GetMapping("/rotations")
    public List<RotationPlan> rotations() {
        return rotationMapper.selectList(new QueryWrapper<RotationPlan>().orderByDesc("id"));
    }

    @PostMapping("/rotations/submit")
    public Map<String, Object> submitRotation(@RequestHeader(value = "X-FK-App", required = false) String authCode,
                                              @RequestHeader(value = "X-FK-Client", required = false) String client,
                                              @RequestHeader(value = "X-FK-Operator", required = false) String operator,
                                              @RequestBody Map<String, Object> body) {
        String houseCode = str(body.get("houseCode"), "");
        if (houseCode.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "houseCode 必填");
        BigDecimal planOutTon = dec(body.get("planOutTon"), BigDecimal.ZERO);
        if (planOutTon.compareTo(BigDecimal.ZERO) <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "planOutTon 必须大于 0");

        String engine = str(body.get("engine"), "flowable");
        String processKey = str(body.get("processKey"), "biz_rotation_plan");
        String bk = str(body.get("businessKey"), "ROT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());

        RotationPlan row = new RotationPlan();
        row.setBusinessKey(bk);
        row.setHouseCode(houseCode);
        row.setVariety(str(body.get("variety"), "WHEAT"));
        row.setPlanOutTon(planOutTon);
        row.setBasis(str(body.get("basis"), "QUALITY"));
        row.setApplicant(str(operator, "admin"));
        row.setStatus("IN_APPROVAL");
        row.setEngine(engine);
        rotationMapper.insert(row);

        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("rotationId", row.getId());
        vars.put("houseCode", houseCode);
        vars.put("variety", row.getVariety());
        vars.put("planOutTon", planOutTon.doubleValue());
        vars.put("basis", row.getBasis());
        JsonNode started = openClient.startProcess(authCode, client, row.getApplicant(), bk, engine, processKey, bk,
                str(body.get("callbackUrl"), null), vars);
        row.setProcessInstanceId(started.path("processInstanceId").asText(null));
        rotationMapper.updateById(row);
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
}
