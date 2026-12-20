package cn.axuu.flowkit.admin.model.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.config.AdminProperties;
import cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo;
import cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog;
import cn.axuu.flowkit.admin.model.mapper.BpmInstanceStartLogMapper;
import cn.axuu.flowkit.admin.security.LoginPrincipal;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * M15 打印导出：审批单 = 服务端拼自包含 HTML（表格布局 + @page A4），PDF 由本机 Chrome headless
 * --print-to-pdf 渲染（=浏览器打印预览所见即所得；中文零坑；不新增 Java 依赖——当初挂起就卡在离线仓库没有 OpenPDF）。
 * 数据源：trace（含 dataScope 校验）+ 定义快照表单字段 + 变量（runtime 优先、办结降级 history）+ 发起归因。
 */
@Service
public class PrintService {

    private final InstanceService instanceService;
    private final ModelService modelService;
    private final BpmInstanceStartLogMapper startLogMapper;
    private final Map<String, EngineGateway> gateways;
    private final AdminProperties props;
    private final ObjectMapper om = new ObjectMapper();

    public PrintService(InstanceService instanceService, ModelService modelService,
                        BpmInstanceStartLogMapper startLogMapper, List<EngineGateway> gatewayList, AdminProperties props) {
        this.instanceService = instanceService;
        this.modelService = modelService;
        this.startLogMapper = startLogMapper;
        this.gateways = gatewayList.stream().collect(java.util.stream.Collectors.toMap(EngineGateway::engine, g -> g));
        this.props = props;
    }

    /** 打印文档：format=html 供预览页（含打印/下载工具条），format=pdf 走 Chrome。 */
    public String buildHtml(String engine, String processInstanceId, LoginPrincipal p, String apiBase) {
        Map<String, Object> trace = instanceService.trace(engine, processInstanceId, p); // 内部已做数据范围校验
        BpmInstanceStartLog log = startLogMapper.selectOne(new QueryWrapper<BpmInstanceStartLog>()
                .eq("engine", engine).eq("process_instance_id", processInstanceId));
        String defId = str(trace.get("definitionId"));
        BpmDefinitionInfo snap = defId == null ? null : modelService.snapshotOf(defId);
        List<Map<String, Object>> fields = parseFields(snap == null ? null : snap.getFormFields());
        Map<String, JsonNode> vars = varsOf(gateways.get(engine), processInstanceId);
        boolean running = Boolean.TRUE.equals(trace.get("running"));

        StringBuilder h = new StringBuilder();
        h.append("<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\"><title>")
         .append(esc(titleOf(trace, log))).append("</title><style>")
         .append(CSS)
         .append("</style></head><body>");
        h.append("<div class=\"toolbar no-print\">")
         .append("<button onclick=\"window.print()\">打印</button>")
         .append("<button onclick=\"dl()\">下载 PDF</button>")
         .append("<button onclick=\"window.close()\">关闭</button></div>");

        h.append("<h1>审 批 单</h1><div class=\"sub\">FlowKit 运行时流程管理</div>");

        h.append("<table class=\"meta\"><tbody>");
        metaRow(h, "流程名称", titleOf(trace, log));
        metaRow(h, "流程标识", snap != null ? snap.getFlowKey() : (log == null ? null : log.getFlowKey()));
        metaRow(h, "引擎 / 实例", engine + " / " + nz(processInstanceId));
        metaRow(h, "业务单号", log == null ? null : log.getBusinessKey());
        metaRow(h, "发起人", str(trace.get("startUser")));
        metaRow(h, "发起时间", log != null && log.getCreatedAt() != null ? log.getCreatedAt().format(FT) : firstStart(trace));
        h.append("<tr><th>当前状态</th><td><span class=\"badge\">").append(running ? "运行中" : "已办结").append("</span></td></tr>");
        h.append("</tbody></table>");

        h.append("<div class=\"sec\">申请信息</div><table><tbody>");
        Set<String> shown = new HashSet<>();
        int rows = 0;
        for (Map<String, Object> fd : fields) {
            String field = str(fd.get("field"));
            if (field == null || field.isBlank()) continue;
            shown.add(field);
            String label = str(fd.get("label"));
            row2(h, label == null || label.isBlank() ? field : label, display(vars.get(field)));
            rows++;
        }
        for (Map.Entry<String, JsonNode> e : vars.entrySet()) {
            String k = e.getKey();
            if (shown.contains(k) || k.startsWith("flowkit") || k.startsWith("_flowkit") || "approved".equals(k) || "outcome".equals(k)) continue; // 内部归因/流程控制变量不进审批单
            row2(h, e.getKey(), display(e.getValue()));
            rows++;
        }
        if (rows == 0) h.append("<tr><td colspan=\"2\" style=\"color:#6b7280\">（无表单字段与流程变量）</td></tr>");
        h.append("</tbody></table>");

        h.append("<div class=\"sec\">审批轨迹</div><table><thead><tr>")
         .append("<th>节点</th><th>类型</th><th>办理人</th><th>开始</th><th>结束</th><th>耗时</th><th>状态</th></tr></thead><tbody>");
        List<Map<String, Object>> acts = castList(trace.get("activities"));
        if (acts.isEmpty()) h.append("<tr><td colspan=\"7\" style=\"color:#6b7280\">（暂无活动）</td></tr>");
        for (Map<String, Object> a : acts) {
            String type = str(a.get("activityType"));
            if ("sequenceFlow".equals(type) || "exclusivegateway".equals(type) || "parallelgateway".equals(type) || "inclusivegateway".equals(type)) continue;
            Object dur = a.get("durationInMillis");
            boolean open = str(a.get("endTime")) == null;
            h.append("<tr><td>").append(esc(nz(str(a.get("activityName"))) + "（" + nz(str(a.get("activityId"))) + "）"))
             .append("</td><td>").append(esc(type == null ? "-" : type))
             .append("</td><td>").append(esc(nz(str(a.get("assignee")))))
             .append("</td><td>").append(esc(fmt(str(a.get("startTime")))))
             .append("</td><td>").append(esc(fmt(str(a.get("endTime")))))
             .append("</td><td>").append(dur instanceof Number n ? humanDur(n.longValue()) : "-")
             .append("</td><td>").append(open ? "在办" : "办结").append("</td></tr>");
        }
        h.append("</tbody></table>");

        h.append("<div class=\"sec\">审批意见</div><table><thead><tr><th style=\"width:150px\">时间</th><th style=\"width:110px\">办理人</th><th>意见</th></tr></thead><tbody>");
        List<Map<String, Object>> cms = castList(trace.get("comments"));
        if (cms.isEmpty()) h.append("<tr><td colspan=\"3\" style=\"color:#6b7280\">（暂无意见留痕）</td></tr>");
        cms.sort(Comparator.comparing(m -> String.valueOf(m.get("time"))));
        for (Map<String, Object> c : cms) {
            h.append("<tr><td>").append(esc(fmt(str(c.get("time")))))
             .append("</td><td>").append(esc(nz(str(c.get("user")))))
             .append("</td><td>").append(esc(nz(str(c.get("message")))).replace("\n", "<br>")).append("</td></tr>");
        }
        h.append("</tbody></table>");

        h.append("<div class=\"foot\"><span>生成时间：").append(LocalDateTime.now().format(FT)).append("</span>")
         .append("<span>实例：").append(esc(nz(processInstanceId))).append("</span></div>");

        h.append("<script>var API=").append(jsLit(apiBase))
         .append(",ENGINE=").append(jsLit(engine))
         .append(",PID=").append(jsLit(processInstanceId))
         .append(",FN=").append(jsLit(fileName(titleOf(trace, log), processInstanceId)))
         .append(";" + DL_JS + "</script></body></html>");
        return h.toString();
    }

    /** Chrome headless 渲染 PDF：临时目录隔离 user-data-dir（避免与桌面 Chrome 抢默认 profile 锁）。 */
    public byte[] toPdf(String html) {
        String chrome = props.getPrint().getChromePath();
        if (chrome == null || !Files.isReadable(Path.of(chrome)))
            throw new BizException("未找到 Chrome：" + chrome + "（可配置 flowkit.print.chrome-path 指向 Chromium）");
        Path dir = null;
        try {
            dir = Files.createTempDirectory("ff-print-");
            Path in = dir.resolve("doc.html");
            Path out = dir.resolve("doc.pdf");
            Files.writeString(in, html, StandardCharsets.UTF_8);
            List<String> cmd = List.of(chrome, "--headless=new", "--disable-gpu", "--no-first-run",
                    "--user-data-dir=" + dir.resolve("profile"),
                    "--no-pdf-header-footer", "--virtual-time-budget=5000",
                    "--print-to-pdf=" + out, in.toUri().toString());
            Process proc = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            if (!proc.waitFor(props.getPrint().getTimeoutSeconds(), TimeUnit.SECONDS)) {
                proc.destroyForcibly();
                throw new BizException("Chrome 渲染 PDF 超时（" + props.getPrint().getTimeoutSeconds() + "s），请重试或缩小打印内容");
            }
            String logOut = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!Files.exists(out)) throw new BizException("Chrome 未产出 PDF（exit=" + proc.exitValue() + "）：" + tail(logOut, 200));
            byte[] pdf = Files.readAllBytes(out);
            if (pdf.length < 200) throw new BizException("PDF 内容异常（过小），请重试");
            return pdf;
        } catch (IOException e) {
            throw new BizException("打印临时文件失败：" + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException("打印被中断");
        } finally {
            if (dir != null) deleteQuietly(dir);
        }
    }

    public String fileName(String processName, String pid) {
        String base = processName == null || processName.isBlank() ? "审批单" : processName.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
        return base + "-" + (pid == null ? "" : pid.substring(0, Math.min(8, pid.length()))) + ".pdf";
    }

    // ---------------- 数据/渲染小件 ----------------

    private Map<String, JsonNode> varsOf(EngineGateway gw, String pid) {
        JsonNode n = null;
        try { n = gw.instanceVariables(pid); } catch (Exception ignore) { } // 办结实例 flowable 404
        List<JsonNode> list = unwrapArr(n);
        if (list.isEmpty()) {
            try { list = unwrapArr(gw.historyVariables(pid)); } catch (Exception ignore) { }
        }
        Map<String, JsonNode> out = new LinkedHashMap<>();
        for (JsonNode x : list) {
            String name = x.path("name").asText(null);
            if (name != null) out.putIfAbsent(name, x.get("value"));
        }
        return out;
    }

    private List<JsonNode> unwrapArr(JsonNode node) {
        List<JsonNode> list = new ArrayList<>();
        if (node == null) return list;
        JsonNode arr = node.isArray() ? node : node.path("data");
        if (arr.isArray()) arr.forEach(list::add);
        return list;
    }

    private List<Map<String, Object>> parseFields(String json) {
        if (json == null || json.isBlank()) return List.of();
        try { return om.readValue(json, new TypeReference<List<Map<String, Object>>>() { }); } catch (Exception e) { return List.of(); }
    }

    private static String display(JsonNode v) {
        if (v == null || v.isNull() || v.isMissingNode()) return "";
        if (v.isBoolean()) return v.asBoolean() ? "是" : "否";
        if (v.isNumber() || v.isTextual()) return v.asText();
        return v.toString();
    }

    private static String titleOf(Map<String, Object> trace, BpmInstanceStartLog log) {
        String t = str(trace.get("processName"));
        if (t != null && !t.isBlank()) return t;
        return log == null || log.getProcessName() == null ? "流程实例" : log.getProcessName();
    }

    private static String firstStart(Map<String, Object> trace) {
        List<Map<String, Object>> acts = castList(trace.get("activities"));
        return acts.isEmpty() ? "-" : fmt(str(acts.get(0).get("startTime")));
    }

    private static void metaRow(StringBuilder h, String k, String v) {
        h.append("<tr><th>").append(esc(k)).append("</th><td>").append(esc(nz(v))).append("</td></tr>");
    }

    private static void row2(StringBuilder h, String k, String v) {
        h.append("<tr><th>").append(esc(nz(k))).append("</th><td>")
         .append(esc(v == null || v.isEmpty() ? "-" : v)).append("</td></tr>");
    }

    private static String humanDur(long ms) {
        if (ms <= 0) return "-";
        if (ms > 86400000) return Math.round(ms / 8640000.0) / 10.0 + " 天";
        if (ms > 3600000) return Math.round(ms / 360000.0) / 10.0 + " 小时";
        if (ms > 60000) return Math.round(ms / 6000.0) / 10.0 + " 分";
        return Math.round(ms / 1000.0) + " 秒";
    }

    /** ISO 引擎时间串 -> yyyy-MM-dd HH:mm:ss（宽容：截掉毫秒/时区尾巴）。 */
    static String fmt(String iso) {
        if (iso == null || iso.isBlank() || "null".equals(iso)) return "-";
        String s = iso.replace('T', ' ');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '.' || c == '+' || c == 'Z') { s = s.substring(0, i); break; }
        }
        return s.length() > 19 ? s.substring(0, 19) : s;
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder o = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&': o.append("&amp;"); break;
                case '<': o.append("&lt;"); break;
                case '>': o.append("&gt;"); break;
                case '"': o.append("&quot;"); break;
                case '\'': o.append("&#39;"); break;
                default: o.append(c);
            }
        }
        return o.toString();
    }

    private String jsLit(String s) {
        try { return om.writeValueAsString(s == null ? "" : s); } catch (Exception e) { return "\"\""; }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> castList(Object o) {
        return o instanceof List ? (List<Map<String, Object>>) o : List.of();
    }

    private static String str(Object o) { return o == null ? null : String.valueOf(o); }
    private static String nz(String s) { return s == null || s.isBlank() || "null".equals(s) ? "-" : s; }
    private static String tail(String s, int n) { if (s == null) return ""; s = s.trim(); return s.length() <= n ? s : s.substring(s.length() - n); }

    private static void deleteQuietly(Path dir) {
        for (int attempt = 0; attempt < 3; attempt++) {
            boolean ok = true;
            try (var walk = Files.walk(dir)) {
                List<Path> paths = new ArrayList<>();
                walk.forEach(paths::add);
                java.util.Collections.reverse(paths);
                for (Path p : paths) {
                    try { Files.deleteIfExists(p); } catch (Exception e) { ok = false; }
                }
            } catch (Exception e) { ok = false; }
            if (ok) return;
            try { Thread.sleep(250); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
        }
    }

    private static final DateTimeFormatter FT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String CSS = """
 @page { size: A4; margin: 14mm 12mm; }
 * { box-sizing: border-box; }
 body { font: 13px/1.65 "Microsoft YaHei", "PingFang SC", "Noto Sans CJK SC", sans-serif; color: #1f2937; margin: 0; padding: 18px 22px; }
 h1 { font-size: 22px; text-align: center; margin: 0 0 2px; letter-spacing: 6px; }
 .sub { text-align: center; color: #6b7280; font-size: 12px; margin-bottom: 18px; }
 .sec { font-size: 14px; font-weight: 700; margin: 18px 0 6px; padding-left: 8px; border-left: 4px solid #2f4f6f; }
 table { width: 100%; border-collapse: collapse; table-layout: fixed; }
 th, td { border: 1px solid #9ca3af; padding: 6px 10px; font-size: 12px; text-align: left; word-wrap: break-word; }
 th { background: #eef1f5; font-weight: 600; width: 130px; }
 .meta th { width: 110px; }
 .badge { display: inline-block; padding: 0 10px; border: 1px solid #2f4f6f; border-radius: 10px; font-size: 12px; color: #2f4f6f; }
 .foot { display: flex; justify-content: space-between; margin-top: 26px; font-size: 11px; color: #6b7280; }
 .toolbar { position: fixed; right: 14px; top: 12px; z-index: 9; }
 .toolbar button { font: 12px/1 "Microsoft YaHei", sans-serif; padding: 7px 14px; margin-left: 6px; cursor: pointer; border: 1px solid #2f4f6f; background: #fff; color: #2f4f6f; border-radius: 4px; }
 .toolbar button:hover { background: #2f4f6f; color: #fff; }
 @media print { .no-print { display: none !important; } body { padding: 0; } }
""";

    private static final String DL_JS = """
async function dl() {
  try {
    const t = localStorage.getItem('ff-token');
    const r = await fetch(API + '/bpm/instances/' + encodeURIComponent(ENGINE) + '/' + encodeURIComponent(PID) + '/print?format=pdf', { headers: { Authorization: 'Bearer ' + t } });
    if (!r.ok) { alert('PDF 生成失败 HTTP ' + r.status); return; }
    const b = await r.blob();
    const u = URL.createObjectURL(b);
    const a = document.createElement('a'); a.href = u; a.download = FN;
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(u), 4000);
  } catch (e) { alert(String(e)); }
}
""";
}
