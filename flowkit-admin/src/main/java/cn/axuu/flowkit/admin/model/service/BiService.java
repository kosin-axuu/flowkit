package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.config.AdminProperties;
import cn.axuu.flowkit.admin.model.entity.BpmHookLog;
import cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog;
import cn.axuu.flowkit.admin.model.mapper.BpmHookLogMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmInstanceStartLogMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 流程 BI（M17）：双引擎 history REST 聚合 + admin 本地归因/留痕。
 * 演示库数据量小，全部拉取后内存聚合；结果 30s 缓存防页面连环请求打引擎。
 */
@Service
public class BiService {
    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx");

    private final AdminProperties props;
    private final BpmInstanceStartLogMapper startLogMapper;
    private final BpmHookLogMapper hookLogMapper;
    private final RestClient rest = RestClient.builder().build();

    private volatile long cacheAt;
    private volatile JsonNode flowProcHist = null, camProcHist = null, flowTaskHist = null, camTaskHist = null;

    public BiService(AdminProperties props, BpmInstanceStartLogMapper startLogMapper, BpmHookLogMapper hookLogMapper) {
        this.props = props; this.startLogMapper = startLogMapper; this.hookLogMapper = hookLogMapper;
    }

    private JsonNode data(JsonNode raw) {
        if (raw == null) return raw;
        return raw.isArray() ? raw : raw.path("data");
    }

    /** 拉双引擎近 N 天办结实例/任务（缓存 30s，days 变化时重拉）。 */
    private synchronized void refresh(int days) {
        long age = System.currentTimeMillis() - cacheAt;
        if (age < 30_000 && flowProcHist != null) return;
        String after = java.time.ZonedDateTime.now().minusDays(days).format(ISO);
        String fb = props.getEngines().getFlowableBaseUrl(), cb = props.getEngines().getCamundaBaseUrl();
        // 办结口径用 completedAfter（办结时间窗），不是 startedAfter——12-04 数据实证修正
        flowProcHist = tryGet(fb + "/history/historic-process-instances?finished=true&completedAfter=" + after + "&size=5000");
        camProcHist = tryGet(cb + "/history/process-instance?finished=true&completedAfter=" + after + "&maxResults=5000");
        flowTaskHist = tryGet(fb + "/history/historic-task-instances?finished=true&completedAfter=" + after + "&size=5000");
        camTaskHist = tryGet(cb + "/history/task?finished=true&completedAfter=" + after + "&maxResults=5000");
        cacheAt = System.currentTimeMillis();
    }

    private JsonNode tryGet(String url) {
        try { return rest.get().uri(url).retrieve().body(JsonNode.class); }
        catch (Exception e) { return null; }
    }

    public Map<String, Object> overview(int days) {
        refresh(days);
        List<JsonNode> finished = new ArrayList<>();
        if (flowProcHist != null) data(flowProcHist).forEach(finished::add);
        if (camProcHist != null) data(camProcHist).forEach(finished::add);
        long totalDur = 0;
        for (JsonNode n : finished) totalDur += n.path("durationInMillis").asLong(0);
        long started = startLogMapper.selectCount(new QueryWrapper<BpmInstanceStartLog>()
                .ge("created_at", LocalDateTime.now().minusDays(days)));
        long returns = hookLogMapper.selectCount(new QueryWrapper<BpmHookLog>()
                .eq("hook_type", "RETURN").ge("created_at", LocalDateTime.now().minusDays(days)));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("days", days);
        out.put("started", started);
        out.put("finished", finished.size());
        out.put("avgFinishMs", finished.isEmpty() ? 0 : totalDur / finished.size());
        out.put("returns", returns);
        out.put("returnRate", finished.isEmpty() ? 0 : Math.round(returns * 1000.0 / finished.size()) / 10.0);
        return out;
    }

    public List<Map<String, Object>> trend(int days) {
        refresh(days);
        Map<String, long[]> byDate = new LinkedHashMap<>();
        LocalDate today = LocalDate.now();
        for (int i = days - 1; i >= 0; i--) byDate.put(today.minusDays(i).toString(), new long[]{0, 0});
        for (BpmInstanceStartLog sl : startLogMapper.selectList(new QueryWrapper<BpmInstanceStartLog>()
                .ge("created_at", LocalDateTime.now().minusDays(days)))) {
            long[] v = byDate.get(sl.getCreatedAt().toLocalDate().toString());
            if (v != null) v[0]++;
        }
        for (JsonNode n : concat(flowProcHist, camProcHist)) {
            String end = n.path("endTime").asText(n.path("end").asText(""));
            if (end.length() >= 10) {
                long[] v = byDate.get(end.substring(0, 10));
                if (v != null) v[1]++;
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        byDate.forEach((d, v) -> { Map<String, Object> m = new LinkedHashMap<>(); m.put("date", d); m.put("started", v[0]); m.put("finished", v[1]); out.add(m); });
        return out;
    }

    public List<Map<String, Object>> nodeStats(int days, int top) {
        refresh(days);
        Map<String, long[]> agg = new LinkedHashMap<>(); // key -> [count, sum, max]
        Map<String, String> names = new LinkedHashMap<>();
        for (JsonNode n : concat(flowTaskHist, camTaskHist)) {
            String defId = n.path("processDefinitionId").asText("");
            String procKey = defId.contains(":") ? defId.substring(0, defId.indexOf(':')) : defId;
            String act = n.path("taskDefinitionKey").asText("");
            if (procKey.isBlank() || act.isBlank()) continue;
            String k = procKey + "|" + act;
            long dur = n.path("durationInMillis").asLong(0);
            long[] v = agg.computeIfAbsent(k, x -> new long[3]);
            v[0]++; v[1] += dur; v[2] = Math.max(v[2], dur);
            names.putIfAbsent(k, n.path("name").asText(act));
        }
        List<Map<String, Object>> out = new ArrayList<>();
        agg.forEach((k, v) -> {
            String[] pk = k.split("\\|");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("processKey", pk[0]); m.put("activityId", pk[1]); m.put("name", names.get(k));
            m.put("count", v[0]); m.put("avgMs", v[0] == 0 ? 0 : v[1] / v[0]); m.put("maxMs", v[2]);
            out.add(m);
        });
        out.sort(Comparator.comparingLong((Map<String, Object> m) -> (Long) m.get("avgMs")).reversed());
        return out.size() > top ? out.subList(0, top) : out;
    }

    public List<Map<String, Object>> pendingTop(int n) {
        List<Map<String, Object>> out = new ArrayList<>();
        String fb = props.getEngines().getFlowableBaseUrl(), cb = props.getEngines().getCamundaBaseUrl();
        // 实证：camunda /task 无 createTime 排序、flowable sort 参数语义不同——拉 200 条内存排序
        JsonNode f = tryGet(fb + "/runtime/tasks?size=200");
        JsonNode c = tryGet(cb + "/task?maxResults=200");
        if (f != null) data(f).forEach(t -> out.add(pendingRow(Constants.ENGINE_FLOWABLE, t)));
        if (c != null) data(c).forEach(t -> out.add(pendingRow(Constants.ENGINE_CAMUNDA, t)));
        out.sort(Comparator.comparingLong(m -> -(Long) m.get("waitingMs")));
        return out.size() > n ? out.subList(0, n) : out;
    }

    private Map<String, Object> pendingRow(String engine, JsonNode t) {
        Map<String, Object> m = new LinkedHashMap<>();
        String created = t.path("createTime").asText(t.path("created").asText(""));
        long waiting = 0;
        try { if (created.length() >= 19) waiting = java.time.Duration.between(
                LocalDateTime.parse(created.substring(0, 19)), LocalDateTime.now()).toMillis(); } catch (Exception ignore) { }
        m.put("engine", engine); m.put("taskId", t.path("id").asText()); m.put("name", t.path("name").asText(""));
        m.put("assignee", t.path("assignee").asText("")); m.put("processInstanceId", t.path("processInstanceId").asText());
        m.put("createTime", created); m.put("waitingMs", Math.max(waiting, 0));
        return m;
    }

    /** 退回记录分页（DB 侧真分页，MyBatis-Plus 分页插件）：信封 records/total。 */
    public Map<String, Object> returnsPage(int page, int size) {
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<BpmHookLog> pg = hookLogMapper.selectPage(
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(page, size),
                new QueryWrapper<BpmHookLog>().eq("hook_type", "RETURN"));
        List<Map<String, Object>> records = new ArrayList<>();
        for (BpmHookLog h : pg.getRecords()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("engine", h.getEngine()); m.put("processInstanceId", h.getProcessInstanceId());
            m.put("fromActivity", h.getActivityId()); m.put("result", h.getResult());
            m.put("payload", h.getPayload()); m.put("createdAt", h.getCreatedAt());
            records.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("records", records);
        out.put("total", pg.getTotal());
        return out;
    }

    private List<JsonNode> concat(JsonNode a, JsonNode b) {
        List<JsonNode> list = new ArrayList<>();
        if (a != null) data(a).forEach(list::add);
        if (b != null) data(b).forEach(list::add);
        return list;
    }
}