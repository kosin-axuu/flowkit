package cn.axuu.flowkit.flowable.open;

import cn.axuu.flowkit.flowable.common.BizException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** BPMN XML 拓扑辅助：退回/撤回正向可达校验、反向 BFS 计算可退回上游 userTask。 */
public final class OpenBpmnHelper {
    private static final String BPMN_NS = "http://www.omg.org/spec/BPMN/20100524/MODEL";

    private OpenBpmnHelper() {}

    public static void assertReachable(String xml, String from, String to) {
        Document doc = parse(xml);
        Map<String, List<String>> edges = new LinkedHashMap<>();
        NodeList flows = doc.getElementsByTagNameNS(BPMN_NS, "sequenceFlow");
        for (int i = 0; i < flows.getLength(); i++) {
            Element f = (Element) flows.item(i);
            edges.computeIfAbsent(f.getAttribute("sourceRef"), k -> new ArrayList<>()).add(f.getAttribute("targetRef"));
        }
        Set<String> seen = new HashSet<>();
        List<String> stack = new ArrayList<>();
        stack.add(from);
        while (!stack.isEmpty()) {
            String cur = stack.remove(stack.size() - 1);
            if (cur.equals(to)) return;
            if (!seen.add(cur)) continue;
            stack.addAll(edges.getOrDefault(cur, List.of()));
        }
        throw new BizException("目标节点[" + from + "]沿顺序流不可达当前节点[" + to + "]，禁止跳转");
    }

    public static List<Map<String, String>> upstreamUserTasks(String xml, String currentKey) {
        Document doc = parse(xml);
        Map<String, String> userTasks = new LinkedHashMap<>();
        NodeList tasks = doc.getElementsByTagNameNS(BPMN_NS, "userTask");
        for (int i = 0; i < tasks.getLength(); i++) {
            Element el = (Element) tasks.item(i);
            String id = el.getAttribute("id");
            if (id == null || id.isBlank()) continue;
            String name = el.getAttribute("name");
            userTasks.put(id, (name == null || name.isBlank()) ? id : name);
        }
        Map<String, List<String>> rev = new LinkedHashMap<>();
        NodeList flows = doc.getElementsByTagNameNS(BPMN_NS, "sequenceFlow");
        for (int i = 0; i < flows.getLength(); i++) {
            Element f = (Element) flows.item(i);
            rev.computeIfAbsent(f.getAttribute("targetRef"), k -> new ArrayList<>()).add(f.getAttribute("sourceRef"));
        }
        Set<String> seen = new HashSet<>();
        List<String> queue = new ArrayList<>();
        seen.add(currentKey);
        queue.add(currentKey);
        for (int i = 0; i < queue.size(); i++) {
            for (String prev : rev.getOrDefault(queue.get(i), List.of())) {
                if (seen.add(prev)) queue.add(prev);
            }
        }
        seen.remove(currentKey);
        List<Map<String, String>> out = new ArrayList<>();
        for (Map.Entry<String, String> e : userTasks.entrySet()) {
            if (!seen.contains(e.getKey())) continue;
            Map<String, String> row = new LinkedHashMap<>();
            row.put("key", e.getKey());
            row.put("name", e.getValue());
            out.add(row);
        }
        return out;
    }

    private static Document parse(String xml) {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            return dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new BizException("BPMN XML 解析失败: " + e.getMessage());
        }
    }
}
