package cn.axuu.flowkit.admin.model.service;

import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * BPMN DI 图形层服务端生成（M11 技术债正解）：凡经 admin 保存/部署的 XML 缺 BPMNPlane 时，
 * 在落库与部署前注入确定性自动布局（算法与前端 utils/ensureDiagram.ts v2 同构，
 * 离线验证用例见 tools/diagram-node-test）。引擎内定义从此自带图形层，bpmn-js 原生渲染，
 * 前端 ensureDiagram 退化为"外部导入图"的显示兜底。
 */
@Service
public class BpmnLayoutService {

    private static final Map<String, int[]> SHAPE_SIZES = new HashMap<>();

    static {
        for (String t : new String[]{"startEvent", "endEvent", "boundaryEvent", "intermediateCatchEvent", "intermediateThrowEvent"})
            SHAPE_SIZES.put(t, new int[]{36, 36});
        for (String t : new String[]{"exclusiveGateway", "parallelGateway", "inclusiveGateway", "eventBasedGateway"})
            SHAPE_SIZES.put(t, new int[]{50, 50});
        for (String t : new String[]{"userTask", "serviceTask", "scriptTask", "sendTask", "receiveTask", "manualTask", "businessRuleTask", "analyzeTask", "task"})
            SHAPE_SIZES.put(t, new int[]{100, 80});
        for (String t : new String[]{"subProcess", "transaction", "callActivity"})
            SHAPE_SIZES.put(t, new int[]{140, 100});
    }

    private static final Set<String> SKIP_TAGS = Set.of("extensionElements", "documentation", "incoming", "outgoing",
            "laneSet", "property", "properties", "dataObjectReference", "dataStoreReference", "textAnnotation", "association", "group");

    private static class FNode {
        String id, tag, attached;
        int w, h, depth, row;

        FNode(String id, String tag, int w, int h, String attached) {
            this.id = id;
            this.tag = tag;
            this.w = w;
            this.h = h;
            this.attached = attached;
        }

        boolean boundary() {
            return "boundaryEvent".equals(tag);
        }
    }

    private record Flow(String id, String from, String to) {
    }

    private record Pos(int x, int y, int w, int h) {
    }

    /**
     * 原 XML 已有图形层则原样返回；解析失败静默返回原文（部署不被布局器拖死）。
     */
    public String ensureDi(String xml) {
        if (xml == null || xml.isBlank() || xml.contains("BPMNPlane")) return xml;
        try {
            return autoLayout(xml);
        } catch (Exception e) {
            return xml;
        }
    }

    private String autoLayout(String xml) throws Exception {
        var dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        List<Element> procs = new ArrayList<>();
        var pl = doc.getElementsByTagNameNS("*", "process");
        for (int i = 0; i < pl.getLength(); i++) procs.add((Element) pl.item(i));
        Element proc = procs.stream().filter(p -> "true".equals(p.getAttribute("isExecutable"))).findFirst()
                .orElse(procs.isEmpty() ? null : procs.get(0));
        if (proc == null) throw new IllegalStateException("no process");

        Map<String, FNode> nodes = new LinkedHashMap<>();
        List<String> order = new ArrayList<>();
        List<Flow> flows = new ArrayList<>();
        for (Node c = proc.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (!(c instanceof Element el)) continue;
            String tag = el.getLocalName() == null ? "" : el.getLocalName();
            if (SKIP_TAGS.contains(tag)) continue;
            if ("sequenceFlow".equals(tag)) {
                String id = el.getAttribute("id");
                if (!id.isEmpty()) flows.add(new Flow(id, el.getAttribute("sourceRef"), el.getAttribute("targetRef")));
                continue;
            }
            int[] size = sizeOf(tag);
            if (size == null) continue;
            String id = el.getAttribute("id");
            if (id.isEmpty() || nodes.containsKey(id)) continue;
            String att = el.getAttribute("attachedToRef");
            nodes.put(id, new FNode(id, tag, size[0], size[1], att.isEmpty() ? null : att));
            order.add(id);
        }
        if (nodes.isEmpty()) throw new IllegalStateException("no shapes");

        // —— 主链 rank（start BFS，两端非边界）+ 正向边最长路径分层（退回环不参与） ——
        Map<String, List<String>> adj = new HashMap<>();
        for (Flow f : flows) {
            FNode s = nodes.get(f.from()), t = nodes.get(f.to());
            if (s == null || t == null || s.boundary() || t.boundary()) continue;
            adj.computeIfAbsent(f.from, k -> new ArrayList<>()).add(f.to);
        }
        Set<String> mainSet = new HashSet<>();
        Map<String, Integer> rank = new HashMap<>();
        List<String> queue = new ArrayList<>();
        for (FNode n : nodes.values())
            if ("startEvent".equals(n.tag)) {
                queue.add(n.id);
                rank.put(n.id, 0);
                mainSet.add(n.id);
            }
        while (!queue.isEmpty()) {
            List<String> next = new ArrayList<>();
            for (String id : queue)
                for (String t : adj.getOrDefault(id, List.of()))
                    if (mainSet.add(t)) {
                        rank.put(t, rank.getOrDefault(id, 0) + 1);
                        next.add(t);
                    }
            queue = next;
        }
        if (mainSet.isEmpty()) for (FNode n : nodes.values())
            if (!n.boundary()) {
                mainSet.add(n.id);
                rank.put(n.id, 0);
            }
        for (FNode n : nodes.values()) n.depth = rank.getOrDefault(n.id, 0);
        List<FNode> mainSorted = new ArrayList<>();
        for (FNode n : nodes.values()) if (mainSet.contains(n.id)) mainSorted.add(n);
        mainSorted.sort(Comparator.comparingInt(a -> rank.getOrDefault(a.id, 0)));
        for (FNode n : mainSorted) {
            for (Flow f : flows) {
                if (!f.to.equals(n.id)) continue;
                FNode s = nodes.get(f.from);
                if (s == null || s.boundary() || n.boundary() || !mainSet.contains(f.from) || rank.getOrDefault(f.from, 0) >= rank.getOrDefault(n.id, 0))
                    continue;
                if (n.depth < s.depth + 1) n.depth = s.depth + 1;
            }
        }

        // —— 边界事件支路各占一行，下游顺延；未认领孤立节点排主链尾 ——
        Set<String> claimed = new HashSet<>(mainSet);
        int sideRow = 0;
        for (FNode b : nodes.values()) {
            if (!b.boundary()) continue;
            sideRow++;
            FNode host = b.attached == null ? null : nodes.get(b.attached);
            b.row = sideRow;
            b.depth = host == null ? 0 : host.depth + 1;
            claimed.add(b.id);
            boolean moved = true;
            while (moved) {
                moved = false;
                for (Flow f : flows) {
                    if (!claimed.contains(f.from) || !nodes.containsKey(f.to) || claimed.contains(f.to)) continue;
                    FNode s = nodes.get(f.from), t = nodes.get(f.to);
                    if (t.boundary() || s.row != sideRow) continue;
                    t.row = sideRow;
                    t.depth = s.depth + 1;
                    claimed.add(t.id);
                    moved = true;
                }
            }
        }
        int maxMain = 0;
        for (FNode n : nodes.values()) if (n.row == 0) maxMain = Math.max(maxMain, n.depth);
        int nxt = maxMain + 1;
        for (String id : order)
            if (!claimed.contains(id)) {
                FNode n = nodes.get(id);
                n.row = 0;
                n.depth = nxt++;
                claimed.add(id);
            }

        // —— 坐标（常量与 JS 版一致：COL180/BASE170/ROWGAP190/MARGINX150/BAND100/STACK110） ——
        Map<String, Pos> pos = new LinkedHashMap<>();
        Map<String, Integer> cell = new HashMap<>();
        List<FNode> grid = new ArrayList<>();
        for (FNode n : nodes.values()) if (!n.boundary()) grid.add(n);
        grid.sort((a, b) -> a.row != b.row ? a.row - b.row : (a.depth != b.depth ? a.depth - b.depth : order.indexOf(a.id) - order.indexOf(b.id)));
        for (FNode n : grid) {
            String key = n.depth + ":" + n.row;
            int idx = cell.getOrDefault(key, 0);
            cell.put(key, idx + 1);
            int x = 150 + n.depth * 180 + (100 - n.w) / 2;
            int y = 170 + n.row * 190 + (100 - n.h) / 2 + idx * 110;
            pos.put(n.id, new Pos(x, y, n.w, n.h));
        }
        for (FNode b : nodes.values()) {
            if (!b.boundary()) continue;
            Pos host = b.attached == null ? null : pos.get(b.attached);
            pos.put(b.id, host == null ? new Pos(150 + b.depth * 180, 170 + b.row * 190, b.w, b.h)
                    : new Pos(host.x + host.w / 2 - b.w / 2, host.y + host.h - 18, b.w, b.h));
        }

        // —— DI 片段：正向边直连、回退/同列底绕 ——
        StringBuilder shapes = new StringBuilder(), edges = new StringBuilder();
        for (Map.Entry<String, Pos> e : pos.entrySet()) {
            Pos p = e.getValue();
            shapes.append("<bpmndi:BPMNShape id=\"Auto_").append(esc(e.getKey())).append("_di\" bpmnElement=\"").append(esc(e.getKey()))
                    .append("\"><dc:Bounds x=\"").append(p.x).append("\" y=\"").append(p.y).append("\" width=\"").append(p.w).append("\" height=\"").append(p.h).append("\" /></bpmndi:BPMNShape>");
        }
        for (Flow f : flows) {
            Pos s = pos.get(f.from), t = pos.get(f.to);
            if (s == null || t == null) continue;
            List<int[]> pts = new ArrayList<>();
            if (t.x >= s.x + s.w - 2) {
                pts.add(new int[]{s.x + s.w, s.y + s.h / 2});
                pts.add(new int[]{t.x, t.y + t.h / 2});
            } else {
                int midY = Math.max(s.y + s.h, t.y + t.h) + 34;
                pts.add(new int[]{s.x + s.w / 2, s.y + s.h});
                pts.add(new int[]{s.x + s.w / 2, midY});
                pts.add(new int[]{t.x + t.w / 2, midY});
                pts.add(new int[]{t.x + t.w / 2, t.y + t.h});
            }
            edges.append("<bpmndi:BPMNEdge id=\"Auto_").append(esc(f.id)).append("_di\" bpmnElement=\"").append(esc(f.id)).append("\">");
            for (int[] p : pts)
                edges.append("<di:waypoint x=\"").append(p[0]).append("\" y=\"").append(p[1]).append("\" />");
            edges.append("</bpmndi:BPMNEdge>");
        }
        String di = "<bpmndi:BPMNDiagram xmlns:bpmndi=\"http://www.omg.org/spec/BPMN/20100524/DI\" xmlns:dc=\"http://www.omg.org/spec/DD/20100524/DC\" xmlns:di=\"http://www.omg.org/spec/DD/20100524/DI\" id=\"AutoDiagram_1\"><bpmndi:BPMNPlane id=\"AutoPlane_1\" bpmnElement=\""
                + esc(proc.getAttribute("id")) + "\">" + shapes + edges + "</bpmndi:BPMNPlane></bpmndi:BPMNDiagram>";
        int idx = xml.lastIndexOf("</definitions>");
        if (idx < 0) throw new IllegalStateException("bad definitions close tag");
        return xml.substring(0, idx) + di + xml.substring(idx);
    }

    private static int[] sizeOf(String tag) {
        int[] s = SHAPE_SIZES.get(tag);
        if (s != null) return s;
        if (tag.endsWith("Gateway")) return new int[]{50, 50};
        if (tag.endsWith("Event")) return new int[]{36, 36};
        if (tag.endsWith("Task")) return new int[]{100, 80};
        return null;
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}