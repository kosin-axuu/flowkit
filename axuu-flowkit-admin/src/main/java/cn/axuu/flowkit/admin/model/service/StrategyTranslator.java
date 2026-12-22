package cn.axuu.flowkit.admin.model.service;

import cn.axuu.flowkit.admin.common.Constants;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 候选人策略分层翻译（ADR-0017），M3 起引擎参数化：
 * 静态层 ROLE/DEPT/USER 展开为"本引擎命名空间"的 candidateGroups/candidateUsers；
 * 其余策略 DEFERRED 到 M5 派单监听器（FORM_USER 走 M11 延后派单队列）；
 * Camunda 侧自动补 camunda:historyTimeToLive（7.24 部署强制，取值与仓库既有 BPMN 一致 P365D）。
 */
@Component
public class StrategyTranslator {
    private static final String BPMN_NS = BpmnValidator.BPMN_NS;

    public record NodeReport(String activityId, String name, String strategy, String param, String action, String detail) {}
    public record Outcome(String xml, List<NodeReport> reports) {}

    public Outcome translate(String xml, String engine) {
        String ns = BpmnValidator.nsOf(engine);
        List<NodeReport> reports = new ArrayList<>();
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            NodeList processes = doc.getElementsByTagNameNS(BPMN_NS, "process");
            if (Constants.ENGINE_CAMUNDA.equals(engine) && processes.getLength() > 0) {
                Element process = (Element) processes.item(0);
                if (!process.hasAttributeNS(ns, "historyTimeToLive")) {
                    process.setAttributeNS(ns, "camunda:historyTimeToLive", "P365D");
                    reports.add(new NodeReport(process.getAttribute("id"), process.getAttribute("name"), "TTL", "P365D",
                            "TTL_INJECTED", "Camunda 7.24 强制 historyTimeToLive，已按仓库惯例注入"));
                }
            }
            NodeList users = doc.getElementsByTagNameNS(BPMN_NS, "userTask");
            for (int i = 0; i < users.getLength(); i++) {
                Element ut = (Element) users.item(i);
                String strategy = attr(ut, ns, "candidateStrategy");
                if (strategy == null || strategy.isBlank()) {
                    reports.add(new NodeReport(ut.getAttribute("id"), ut.getAttribute("name"), null, null, "NATIVE", "已用原生属性，不翻译"));
                    continue;
                }
                String param = attr(ut, ns, "candidateParam");
                String prefix = Constants.ENGINE_CAMUNDA.equals(engine) ? "camunda:" : "flowable:";
                switch (strategy) {
                    case "ROLE" -> {
                        appendCsv(ut, ns, prefix + "candidateGroups", param);
                        reports.add(new NodeReport(ut.getAttribute("id"), ut.getAttribute("name"), strategy, param, "EXPANDED", "角色组=目标引擎角色编码（由引擎自治组织解析）"));
                    }
                    case "DEPT" -> {
                        appendCsv(ut, ns, prefix + "candidateGroups", Constants.GROUP_DEPT_PREFIX + param);
                        reports.add(new NodeReport(ut.getAttribute("id"), ut.getAttribute("name"), strategy, param, "EXPANDED", "部门组 dept-<部门编码>（由引擎自治组织解析）"));
                    }
                    case "USER" -> {
                        appendCsv(ut, ns, prefix + "candidateUsers", param);
                        reports.add(new NodeReport(ut.getAttribute("id"), ut.getAttribute("name"), strategy, param, "EXPANDED", "指定账号"));
                    }
                    default -> {
                        reports.add(new NodeReport(ut.getAttribute("id"), ut.getAttribute("name"), strategy, param, "DEFERRED",
                                "运行时策略：部署期自动挂 ${fkAssignListener}，监听器接管该节点派单（FORM_USER 入延后队列）"));
                        injectAssignListener(ut, ns, prefix);
                    }
                }
            }
            var tf = TransformerFactory.newInstance();
            var t = tf.newTransformer();
            t.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            var sw = new java.io.StringWriter();
            t.transform(new DOMSource(doc), new StreamResult(sw));
            return new Outcome(sw.toString(), reports);
        } catch (Exception e) {
            throw new IllegalStateException("策略翻译失败: " + e.getMessage(), e);
        }
    }

    /** M11 正解：运行时策略(DEFERRED)节点部署期自动挂 create 监听器（与 e2e-m5b 手写模板同形态），
     *  设计器产出的模型自此无需手工塞监听器；已存在同监听器则跳过（重复部署幂等）。 */
    private static void injectAssignListener(Element ut, String ns, String prefix) {
        org.w3c.dom.Document owner = ut.getOwnerDocument();
        Element ext = null;
        for (Node n = ut.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element el && "extensionElements".equals(el.getLocalName())) { ext = el; break; }
        }
        if (ext != null) {
            for (Node n = ext.getFirstChild(); n != null; n = n.getNextSibling()) {
                if (n instanceof Element el && "taskListener".equals(el.getLocalName())
                        && "create".equals(el.getAttribute("event"))
                        && "${fkAssignListener}".equals(el.getAttribute("delegateExpression"))) return;
            }
        } else {
            ext = owner.createElementNS(BPMN_NS, "extensionElements");
            ut.insertBefore(ext, ut.getFirstChild());
        }
        Element l = owner.createElementNS(ns, prefix + "taskListener");
        l.setAttribute("event", "create");
        l.setAttribute("delegateExpression", "${fkAssignListener}");
        ext.appendChild(l);
    }

    private static String attr(Element el, String ns, String name) {
        return el.hasAttributeNS(ns, name) ? el.getAttributeNS(ns, name) : null;
    }

    private static void appendCsv(Element el, String ns, String qualified, String add) {
        if (add == null || add.isBlank()) return;
        String local = qualified.substring(qualified.indexOf(':') + 1);
        String cur = el.hasAttributeNS(ns, local) ? el.getAttributeNS(ns, local) : "";
        List<String> parts = new ArrayList<>(List.of(cur.split(",")));
        parts.removeIf(String::isBlank);
        for (String p : add.split(",")) if (!p.isBlank() && !parts.contains(p.trim())) parts.add(p.trim());
        el.setAttributeNS(ns, qualified, String.join(",", parts));
    }
}