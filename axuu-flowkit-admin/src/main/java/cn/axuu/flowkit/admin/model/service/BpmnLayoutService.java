package cn.axuu.flowkit.admin.model.service;

import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BPMN DI 图形层服务端生成（支持默认命名空间与 {@code bpmn:} 前缀、递归展开子流程、多边界事件水平分散与可变行列间距）。
 * 凡经 admin 保存/导入/部署的 XML 缺 BPMNPlane 时自动注入确定性图形层，使 bpmn-js 原生完整渲染。
 */
@Service
public class BpmnLayoutService {

    private static final Pattern CLOSE_DEF = Pattern.compile("</(?:[A-Za-z0-9_-]+:)?definitions\\s*>");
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
            "laneSet", "property", "properties", "dataObjectReference", "dataStoreReference", "textAnnotation", "group");

    private static class FNode {
        String id, tag, attached;
        int w, h, depth, row;
        LayoutResult subLayout;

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

    private record Pos(int x, int y, int w, int h, boolean expanded) {
    }

    private record LayoutResult(Map<String, Pos> shapes, List<Flow> flows, int width, int height) {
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

        LayoutResult root = layoutContainer(proc, 120, 120);
        if (root.shapes().isEmpty()) throw new IllegalStateException("no shapes");

        StringBuilder shapes = new StringBuilder();
        StringBuilder edges = new StringBuilder();
        for (Map.Entry<String, Pos> e : root.shapes().entrySet()) {
            Pos p = e.getValue();
            shapes.append("<bpmndi:BPMNShape id=\"Auto_").append(esc(e.getKey())).append("_di\" bpmnElement=\"").append(esc(e.getKey())).append("\"");
            if (p.expanded()) shapes.append(" isExpanded=\"true\"");
            shapes.append("><dc:Bounds x=\"").append(p.x()).append("\" y=\"").append(p.y())
                    .append("\" width=\"").append(p.w()).append("\" height=\"").append(p.h()).append("\" /></bpmndi:BPMNShape>");
        }
        for (Flow f : root.flows()) {
            Pos s = root.shapes().get(f.from()), t = root.shapes().get(f.to());
            if (s == null || t == null) continue;
            List<int[]> pts = routeEdge(s, t);
            edges.append("<bpmndi:BPMNEdge id=\"Auto_").append(esc(f.id())).append("_di\" bpmnElement=\"").append(esc(f.id())).append("\">");
            for (int[] p : pts)
                edges.append("<di:waypoint x=\"").append(p[0]).append("\" y=\"").append(p[1]).append("\" />");
            edges.append("</bpmndi:BPMNEdge>");
        }
        String di = "<bpmndi:BPMNDiagram xmlns:bpmndi=\"http://www.omg.org/spec/BPMN/20100524/DI\" xmlns:dc=\"http://www.omg.org/spec/DD/20100524/DC\" xmlns:di=\"http://www.omg.org/spec/DD/20100524/DI\" id=\"AutoDiagram_1\"><bpmndi:BPMNPlane id=\"AutoPlane_1\" bpmnElement=\""
                + esc(proc.getAttribute("id")) + "\">" + shapes + edges + "</bpmndi:BPMNPlane></bpmndi:BPMNDiagram>";

        Matcher m = CLOSE_DEF.matcher(xml);
        int idx = -1;
        while (m.find()) idx = m.start();
        if (idx < 0) throw new IllegalStateException("bad definitions close tag");
        return xml.substring(0, idx) + di + xml.substring(idx);
    }

    private LayoutResult layoutContainer(Element container, int originX, int originY) {
        Map<String, FNode> nodes = new LinkedHashMap<>();
        List<String> order = new ArrayList<>();
        List<Flow> flows = new ArrayList<>();
        for (Node c = container.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (!(c instanceof Element el)) continue;
            String tag = el.getLocalName() == null ? "" : el.getLocalName();
            if (SKIP_TAGS.contains(tag)) continue;
            if ("sequenceFlow".equals(tag) || "association".equals(tag)) {
                String id = el.getAttribute("id");
                if (!id.isEmpty()) flows.add(new Flow(id, el.getAttribute("sourceRef"), el.getAttribute("targetRef")));
                continue;
            }
            int[] size = sizeOf(tag);
            if (size == null) continue;
            String id = el.getAttribute("id");
            if (id.isEmpty() || nodes.containsKey(id)) continue;
            String att = el.getAttribute("attachedToRef");
            FNode node = new FNode(id, tag, size[0], size[1], att.isEmpty() ? null : att);
            if ("subProcess".equals(tag) || "transaction".equals(tag)) {
                LayoutResult sub = layoutContainer(el, 32, 42);
                if (!sub.shapes().isEmpty()) {
                    node.subLayout = sub;
                    node.w = Math.max(size[0], sub.width() + 32);
                    node.h = Math.max(size[1], sub.height() + 32);
                }
            }
            nodes.put(id, node);
            order.add(id);
        }
        if (nodes.isEmpty()) return new LayoutResult(Map.of(), List.of(), 0, 0);

        // 主链 rank + 最长路径分层
        Map<String, List<String>> adj = new HashMap<>();
        for (Flow f : flows) {
            FNode s = nodes.get(f.from()), t = nodes.get(f.to());
            if (s == null || t == null || s.boundary() || t.boundary()) continue;
            adj.computeIfAbsent(f.from(), k -> new ArrayList<>()).add(f.to());
        }
        Set<String> mainSet = new HashSet<>();
        Map<String, Integer> rank = new HashMap<>();
        List<String> queue = new ArrayList<>();
        for (FNode n : nodes.values()) {
            if ("startEvent".equals(n.tag)) {
                queue.add(n.id);
                rank.put(n.id, 0);
                mainSet.add(n.id);
            }
        }
        while (!queue.isEmpty()) {
            List<String> next = new ArrayList<>();
            for (String id : queue) {
                for (String t : adj.getOrDefault(id, List.of())) {
                    if (mainSet.add(t)) {
                        rank.put(t, rank.getOrDefault(id, 0) + 1);
                        next.add(t);
                    }
                }
            }
            queue = next;
        }
        if (mainSet.isEmpty()) {
            for (FNode n : nodes.values()) {
                if (!n.boundary()) {
                    mainSet.add(n.id);
                    rank.put(n.id, 0);
                }
            }
        }
        for (FNode n : nodes.values()) n.depth = rank.getOrDefault(n.id, 0);
        List<FNode> mainSorted = new ArrayList<>();
        for (FNode n : nodes.values()) if (mainSet.contains(n.id)) mainSorted.add(n);
        mainSorted.sort(Comparator.comparingInt(a -> rank.getOrDefault(a.id, 0)));
        for (FNode n : mainSorted) {
            for (Flow f : flows) {
                if (!f.to().equals(n.id)) continue;
                FNode s = nodes.get(f.from());
                if (s == null || s.boundary() || n.boundary() || !mainSet.contains(f.from())
                        || rank.getOrDefault(f.from(), 0) >= rank.getOrDefault(n.id, 0)) continue;
                if (n.depth < s.depth + 1) n.depth = s.depth + 1;
            }
        }

        // 边界事件支路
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
                    if (!claimed.contains(f.from()) || !nodes.containsKey(f.to()) || claimed.contains(f.to())) continue;
                    FNode s = nodes.get(f.from()), t = nodes.get(f.to());
                    if (t.boundary() || s.row != sideRow) continue;
                    t.row = sideRow;
                    t.depth = s.depth + 1;
                    claimed.add(t.id);
                    moved = true;
                }
            }
        }
        // 孤立节点（如事件子流程、补偿处理器）放到最下行避免与主链重叠
        int orphanRow = sideRow + 1;
        int orphanCol = 0;
        for (String id : order) {
            if (!claimed.contains(id)) {
                FNode n = nodes.get(id);
                n.row = orphanRow;
                n.depth = orphanCol++;
                claimed.add(id);
            }
        }

        // 按实际尺寸计算可变列宽与可变行高，保证展开的子流程不与相邻节点重叠
        List<FNode> grid = new ArrayList<>();
        for (FNode n : nodes.values()) if (!n.boundary()) grid.add(n);
        grid.sort((a, b) -> a.row != b.row ? a.row - b.row
                : (a.depth != b.depth ? a.depth - b.depth : order.indexOf(a.id) - order.indexOf(b.id)));

        Map<Integer, Integer> colW = new HashMap<>();
        Map<String, List<FNode>> cells = new LinkedHashMap<>();
        for (FNode n : grid) {
            colW.merge(n.depth, Math.max(100, n.w), Math::max);
            cells.computeIfAbsent(n.depth + ":" + n.row, k -> new ArrayList<>()).add(n);
        }
        Map<Integer, Integer> rowH = new HashMap<>();
        for (List<FNode> cellNodes : cells.values()) {
            int sumH = 0;
            int r = cellNodes.get(0).row;
            for (int i = 0; i < cellNodes.size(); i++) {
                if (i > 0) sumH += 30;
                sumH += cellNodes.get(i).h;
            }
            rowH.merge(r, Math.max(100, sumH), Math::max);
        }

        int maxCol = colW.keySet().stream().mapToInt(Integer::intValue).max().orElse(0);
        int maxRow = rowH.keySet().stream().mapToInt(Integer::intValue).max().orElse(0);
        Map<Integer, Integer> colX = new HashMap<>();
        int cx = originX;
        for (int c = 0; c <= maxCol; c++) {
            colX.put(c, cx);
            cx += colW.getOrDefault(c, 100) + 70;
        }
        Map<Integer, Integer> rowY = new HashMap<>();
        int cy = originY;
        for (int r = 0; r <= maxRow; r++) {
            rowY.put(r, cy);
            cy += rowH.getOrDefault(r, 100) + 70;
        }

        Map<String, Pos> directPos = new LinkedHashMap<>();
        for (List<FNode> cellNodes : cells.values()) {
            int col = cellNodes.get(0).depth;
            int row = cellNodes.get(0).row;
            int cw = colW.getOrDefault(col, 100);
            int totalH = 0;
            for (int i = 0; i < cellNodes.size(); i++) totalH += cellNodes.get(i).h + (i > 0 ? 30 : 0);
            int curY = rowY.get(row) + Math.max(0, (rowH.get(row) - totalH) / 2);
            for (FNode n : cellNodes) {
                int nx = colX.get(col) + (cw - n.w) / 2;
                directPos.put(n.id, new Pos(nx, curY, n.w, n.h, n.subLayout != null));
                curY += n.h + 30;
            }
        }

        // 多边界事件按宿主底边均匀分布
        Map<String, List<FNode>> byHost = new LinkedHashMap<>();
        for (FNode b : nodes.values()) {
            if (b.boundary()) byHost.computeIfAbsent(b.attached == null ? "" : b.attached, k -> new ArrayList<>()).add(b);
        }
        for (Map.Entry<String, List<FNode>> entry : byHost.entrySet()) {
            Pos host = directPos.get(entry.getKey());
            List<FNode> list = entry.getValue();
            for (int i = 0; i < list.size(); i++) {
                FNode b = list.get(i);
                if (host != null) {
                    int bx = host.x() + (int) Math.round((i + 1.0) * host.w() / (list.size() + 1.0)) - b.w / 2;
                    int by = host.y() + host.h() - b.h / 2;
                    directPos.put(b.id, new Pos(bx, by, b.w, b.h, false));
                } else {
                    directPos.put(b.id, new Pos(colX.getOrDefault(b.depth, originX), rowY.getOrDefault(b.row, originY), b.w, b.h, false));
                }
            }
        }

        // 合并当前层与所有展开子流程的绝对坐标图形与连线
        Map<String, Pos> allShapes = new LinkedHashMap<>();
        List<Flow> allFlows = new ArrayList<>(flows);
        int maxX = originX, maxY = originY;
        for (FNode n : nodes.values()) {
            Pos p = directPos.get(n.id);
            if (p == null) continue;
            allShapes.put(n.id, p);
            maxX = Math.max(maxX, p.x() + p.w());
            maxY = Math.max(maxY, p.y() + p.h());
            if (n.subLayout != null) {
                for (Map.Entry<String, Pos> subE : n.subLayout.shapes().entrySet()) {
                    Pos sp = subE.getValue();
                    allShapes.put(subE.getKey(), new Pos(p.x() + sp.x(), p.y() + sp.y(), sp.w(), sp.h(), sp.expanded()));
                }
                allFlows.addAll(n.subLayout.flows());
            }
        }
        return new LayoutResult(allShapes, allFlows, maxX, maxY);
    }

    private static List<int[]> routeEdge(Pos s, Pos t) {
        List<int[]> pts = new ArrayList<>();
        if (t.x() >= s.x() + s.w() - 2) {
            pts.add(new int[]{s.x() + s.w(), s.y() + s.h() / 2});
            pts.add(new int[]{t.x(), t.y() + t.h() / 2});
        } else if (t.y() >= s.y() + s.h() - 2) {
            pts.add(new int[]{s.x() + s.w() / 2, s.y() + s.h()});
            pts.add(new int[]{s.x() + s.w() / 2, t.y() + t.h() / 2});
            pts.add(new int[]{t.x(), t.y() + t.h() / 2});
        } else {
            int midY = Math.max(s.y() + s.h(), t.y() + t.h()) + 30;
            pts.add(new int[]{s.x() + s.w() / 2, s.y() + s.h()});
            pts.add(new int[]{s.x() + s.w() / 2, midY});
            pts.add(new int[]{t.x() + t.w() / 2, midY});
            pts.add(new int[]{t.x() + t.w() / 2, t.y() + t.h()});
        }
        return pts;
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
