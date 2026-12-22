package cn.axuu.flowkit.admin.model.service;

import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXParseException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 引擎感知的 BPMN 严格校验（ADR-0010 手法进后端，M3 双引擎参数化）：
 * 官方 XSD（两家 jar 各解一套内嵌资源）+ 仓库踩坑清单结构规则。
 * 关键方言检查：跨引擎命名空间混用直接拦（引擎会静默忽略对方前缀导致节点没人可办）。
 */
@Component
public class BpmnValidator {
    public static final String BPMN_NS = "http://www.omg.org/spec/BPMN/20100524/MODEL";
    public static final String FLOWABLE_NS = "http://flowable.org/bpmn";
    public static final String CAMUNDA_NS = "http://camunda.org/schema/1.0/bpmn";
    private static final List<String> XSDS = List.of("BPMN20.xsd", "Semantic.xsd", "BPMNDI.xsd", "DI.xsd", "DC.xsd");

    private final Map<String, Path> xsdDirs = new ConcurrentHashMap<>();

    public record Result(List<String> errors, List<String> warnings) {
        public boolean ok() { return errors.isEmpty(); }
    }

    public static String nsOf(String engine) {
        return Constants.ENGINE_CAMUNDA.equals(engine) ? CAMUNDA_NS : FLOWABLE_NS;
    }

    public Result validate(String xml, String expectedKey, String engine) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        String ns = nsOf(engine);
        String other = Constants.ENGINE_CAMUNDA.equals(engine) ? FLOWABLE_NS : CAMUNDA_NS;
        String otherPrefix = Constants.ENGINE_CAMUNDA.equals(engine) ? "flowable:" : "camunda:";
        Document doc;
        try {
            doc = parse(xml);
        } catch (Exception e) {
            errors.add("XML 解析失败: " + e.getMessage());
            return new Result(errors, warnings);
        }
        try {
            SchemaFactory sf = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            List<StreamSource> sources = new ArrayList<>();
            Path dir = xsdDir(engine);
            for (String x : XSDS) sources.add(new StreamSource(dir.resolve(x).toFile()));
            if (Files.exists(dir.resolve("flowable-bpmn-extensions.xsd"))) {
                sources.add(new StreamSource(dir.resolve("flowable-bpmn-extensions.xsd").toFile()));
            }
            Schema schema = sf.newSchema(sources.toArray(new StreamSource[0]));
            List<String> schemaErrors = new ArrayList<>();
            var validator = schema.newValidator();
            validator.setErrorHandler(new org.xml.sax.ErrorHandler() {
                public void warning(SAXParseException e) { }
                public void error(SAXParseException e) { schemaErrors.add("行" + e.getLineNumber() + ": " + e.getMessage()); }
                public void fatalError(SAXParseException e) { schemaErrors.add("行" + e.getLineNumber() + ": " + e.getMessage()); }
            });
            validator.validate(new javax.xml.transform.dom.DOMSource(doc));
            errors.addAll(schemaErrors);
            if (!schemaErrors.isEmpty()) return new Result(errors, warnings);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            errors.add("schema 校验异常: " + e.getMessage());
            return new Result(errors, warnings);
        }
        Element definitions = doc.getDocumentElement();
        if (!"definitions".equals(definitions.getLocalName()) || !BPMN_NS.equals(definitions.getNamespaceURI())) {
            errors.add("根元素必须是 BPMN 命名空间的 definitions");
            return new Result(errors, warnings);
        }
        NodeList processes = doc.getElementsByTagNameNS(BPMN_NS, "process");
        if (processes.getLength() != 1) errors.add("必须且只能有 1 个 process 元素，实际 " + processes.getLength());
        Element process = (Element) processes.item(0);
        String pid = process.getAttribute("id");
        if (pid.isEmpty()) errors.add("process 缺少 id");
        else if (!pid.equals(expectedKey)) errors.add("process id(" + pid + ") 必须等于模型 key(" + expectedKey + ")");
        if (!"true".equalsIgnoreCase(process.getAttribute("isExecutable"))) {
            errors.add("process 必须 isExecutable=\"true\"");
        }
        if (starts(process).getLength() == 0) errors.add("缺少 startEvent");
        NodeList users = process.getElementsByTagNameNS(BPMN_NS, "userTask");
        for (int i = 0; i < users.getLength(); i++) {
            Element ut = (Element) users.item(i);
            String nid = ut.getAttribute("id");
            if (ut.getAttribute("name").isBlank()) errors.add("userTask " + nid + " 缺少 name");
            boolean hasNative = ut.hasAttributeNS(ns, "assignee") || ut.hasAttributeNS(ns, "candidateUsers") || ut.hasAttributeNS(ns, "candidateGroups");
            boolean hasStrategy = ut.hasAttributeNS(ns, "candidateStrategy");
            if (!hasNative && !hasStrategy) {
                errors.add("userTask " + nid + " 在本引擎命名空间下没有任何办理人来源，部署后必卡死");
            }
            if (ut.hasAttributeNS(other, "candidateStrategy") || ut.hasAttributeNS(other, "candidateGroups") || ut.hasAttributeNS(other, "assignee")) {
                errors.add("userTask " + nid + " 混用了对端引擎前缀 " + otherPrefix + "，本引擎会静默忽略（ADR-0010 方言互斥）");
            }
        }
        if (Constants.ENGINE_CAMUNDA.equals(engine)
                && process.getAttributeNS(CAMUNDA_NS, "historyTimeToLive").isBlank()) {
            warnings.add("Camunda 7.24 强制 historyTimeToLive：当前未配置，部署时翻译层将自动注入 P365D");
        }
        return new Result(errors, warnings);
    }

    private NodeList starts(Element process) { return process.getElementsByTagNameNS(BPMN_NS, "startEvent"); }

    private Document parse(String xml) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private Path xsdDir(String engine) {
        return xsdDirs.computeIfAbsent(engine, eng -> {
            String folder = Constants.ENGINE_CAMUNDA.equals(eng) ? "schema/camunda" : "schema/flowable";
            try {
                Path tmp = Path.of(System.getProperty("java.io.tmpdir"), "axuu-flowkit-admin-xsd-" + eng);
                Files.createDirectories(tmp);
                for (String x : XSDS) {
                    try (InputStream in = new ClassPathResource(folder + "/" + x).getInputStream()) {
                        Files.copy(in, tmp.resolve(x), StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                try (InputStream in = new ClassPathResource(folder + "/flowable-bpmn-extensions.xsd").getInputStream()) {
                    Files.copy(in, tmp.resolve("flowable-bpmn-extensions.xsd"), StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ignore) { /* camunda 侧没有该文件 */ }
                return tmp;
            } catch (Exception e) {
                throw new BizException("内嵌 XSD 资源不可用(" + eng + "): " + e.getMessage());
            }
        });
    }
}