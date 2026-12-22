package cn.axuu.flowkit.camunda.open.engine;

import cn.axuu.flowkit.camunda.common.BizException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BPMN XML 拓扑辅助：退回/撤回正向可达校验、反向 BFS 计算可退回上游 userTask、提取处理人变量表达式。
 */
public final class OpenBpmnHelper {
    private static final String BPMN_NS = "http://www.omg.org/spec/BPMN/20100524/MODEL";
    private static final Pattern EL_VAR = Pattern.compile("\\$\\{\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*}");

    private OpenBpmnHelper() {
    }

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

    /**
     * 提取 BPMN 中所有 {@code <userTask>} 的 {@code assignee / candidateUsers / candidateGroups}
     * 以及多实例 {@code collection} 属性上引用的简单 EL 变量名（如 {@code ${approver1}} -> {@code approver1}）。
     */
    public static Set<String> extractAssigneeVarNames(String xml) {
        Set<String> vars = new LinkedHashSet<>();
        if (xml == null || xml.isBlank()) return vars;
        Document doc = parse(xml);
        NodeList tasks = doc.getElementsByTagNameNS(BPMN_NS, "userTask");
        for (int i = 0; i < tasks.getLength(); i++) {
            Element el = (Element) tasks.item(i);
            collectAttrElVars(el, vars);
            NodeList loops = el.getElementsByTagNameNS(BPMN_NS, "multiInstanceLoopCharacteristics");
            for (int j = 0; j < loops.getLength(); j++) {
                collectAttrElVars((Element) loops.item(j), vars);
            }
        }
        return vars;
    }

    private static void collectAttrElVars(Element el, Set<String> vars) {
        var attrs = el.getAttributes();
        for (int i = 0; i < attrs.getLength(); i++) {
            String name = attrs.item(i).getLocalName();
            if (name == null) name = attrs.item(i).getNodeName();
            if ("assignee".equals(name) || "candidateUsers".equals(name)
                    || "candidateGroups".equals(name) || "collection".equals(name)) {
                String val = attrs.item(i).getNodeValue();
                if (val == null) continue;
                Matcher m = EL_VAR.matcher(val);
                while (m.find()) {
                    String varName = m.group(1);
                    if (!"nodeAssignees".equals(varName)) vars.add(varName);
                }
            }
        }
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
