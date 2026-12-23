package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmModel;
import cn.axuu.flowkit.admin.model.mapper.BpmModelMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 流程文件导入/导出（M22，服务端 Java 实现——BPMN2.0 XML 是唯一标准交换格式，
 * .bpmn/.bpmn20.xml/.xml 同构收；导入自动识别引擎命名空间、可覆写 key，
 * 无图形层的文件复用 M11 布局器补 DI；批量导出 zip）。
 */
@Service
public class ModelTransferService {
    private static final Pattern KEY = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,63}$");
    /** 双引擎 1:1 等价的标准扩展属性（跨引擎导入指定目标引擎时自动转换命名空间前缀） */
    private static final Set<String> PORTABLE_ATTRS = Set.of(
            "assignee", "candidateUsers", "candidateGroups",
            "candidateStrategy", "candidateParam", "ccStrategy", "ccParam",
            "formKey", "dueDate", "priority", "initiator"
    );

    private final ModelService modelService;
    private final BpmModelMapper modelMapper;

    public ModelTransferService(ModelService modelService, BpmModelMapper modelMapper) {
        this.modelService = modelService; this.modelMapper = modelMapper;
    }

    /**
     * 导入 BPMN 文件为草稿模型。
     * @param engineOverride flowable|camunda，空则按命名空间自动识别（识别不出默认 flowable）
     * @param keyOverride    非空则改写 process id（同名冲突时用）
     */
    @Transactional
    public BpmModel importBpmn(byte[] bytes, String filename, String engineOverride, String keyOverride) {
        if (bytes == null || bytes.length == 0) throw new BizException("文件为空");
        if (bytes.length > 2 * 1024 * 1024) throw new BizException("流程文件超过 2MB 上限");
        String xml = new String(bytes, StandardCharsets.UTF_8).trim();
        if (xml.startsWith("\uFEFF")) xml = xml.substring(1);
        String key;
        String name;
        Document doc;
        Element proc;
        boolean domDirty = false;
        try {
            var dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            if (!"definitions".equals(doc.getDocumentElement().getLocalName()))
                throw new BizException("不是 BPMN 流程文件：根元素不是 definitions");
            NodeList ps = doc.getElementsByTagNameNS("*", "process");
            if (ps.getLength() == 0) throw new BizException("不是 BPMN 流程文件：找不到 process");
            proc = null;
            for (int i = 0; i < ps.getLength(); i++) {
                Element e = (Element) ps.item(i);
                if ("true".equals(e.getAttribute("isExecutable"))) { proc = e; break; }
            }
            if (proc == null) proc = (Element) ps.item(0);

            key = keyOverride != null && !keyOverride.isBlank() ? keyOverride.trim() : proc.getAttribute("id");
            if (!KEY.matcher(key).matches()) throw new BizException("流程标识不合规（字母开头，仅字母数字_-，2-64 位）：" + key);
            if (keyOverride != null && !keyOverride.isBlank() && !key.equals(proc.getAttribute("id"))) {
                proc.setAttribute("id", key); // 覆写标识：文件重命名后入库
                domDirty = true;
            }
            name = proc.getAttribute("name");
            if (name == null || name.isBlank()) name = filename == null || filename.isBlank() ? key : stripExt(filename);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("解析失败：文件不是合法 XML/BPMN（" + shortMsg(e) + "）");
        }

        String detectedEngine = detectEngine(xml);
        boolean explicitOverride = engineOverride != null && !engineOverride.isBlank();
        String engine = explicitOverride ? engineOverride.trim().toLowerCase() : detectedEngine;
        if (!Constants.ENGINE_FLOWABLE.equals(engine) && !Constants.ENGINE_CAMUNDA.equals(engine))
            throw new BizException("engine 只能是 flowable / camunda");
        if (explicitOverride && !engine.equals(detectedEngine)) {
            if (convertDialect(doc, proc, engine)) {
                domDirty = true;
            }
        }
        if (domDirty) {
            try {
                xml = serialize(doc);
            } catch (Exception e) {
                throw new BizException("BPMN 改写失败：" + shortMsg(e));
            }
        }
        if (modelMapper.selectCount(new QueryWrapper<BpmModel>().eq("engine", engine).eq("tenant_id", "").eq("`key`", key)) > 0)
            throw new BizException("同引擎下流程标识已存在：" + engine + "/" + key + "（可在导入时指定新标识）");

        BpmModel m = new BpmModel();
        m.setKey(key); m.setName(name); m.setEngine(engine);
        m = modelService.create(m);
        modelService.saveXml(m.getId(), xml); // 内含布局器自动补 DI（含子流程展开）
        return modelService.get(m.getId());
    }

    /** 导出单模型 XML 字节（.bpmn 附件由 controller 组头）。 */
    public byte[] exportOne(Long id) {
        BpmModel m = modelService.get(id);
        if (m.getBpmnXml() == null || m.getBpmnXml().isBlank()) throw new BizException("模型还没有流程内容，无可导出");
        return m.getBpmnXml().getBytes(StandardCharsets.UTF_8);
    }

    public String filenameOf(Long id) {
        return modelService.get(id).getKey() + ".bpmn";
    }

    /** 批量导出 zip：每个模型一个 <key>.bpmn。 */
    public byte[] exportZip(List<Long> ids) {
        if (ids == null || ids.isEmpty()) throw new BizException("未选择模型");
        try {
            var bos = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream((OutputStream) bos, StandardCharsets.UTF_8)) {
                for (Long id : ids) {
                    BpmModel m = modelService.get(id);
                    if (m.getBpmnXml() == null || m.getBpmnXml().isBlank()) continue;
                    zip.putNextEntry(new ZipEntry(m.getKey() + ".bpmn"));
                    zip.write(m.getBpmnXml().getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                }
            }
            if (bos.size() == 0) throw new BizException("所选模型均无流程内容");
            return bos.toByteArray();
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("zip 导出失败: " + shortMsg(e));
        }
    }

    /**
     * 跨引擎导入时的安全方言转换：仅迁移双引擎 1:1 等价的标准扩展属性（如 assignee / candidateGroups / candidateUsers 等），
     * 并补齐/清理 Camunda 7.24 的 historyTimeToLive；若包含引擎专属不兼容扩展则保留原样由 BpmnValidator 拦截。
     */
    private static boolean convertDialect(Document doc, Element proc, String targetEngine) {
        boolean toCamunda = Constants.ENGINE_CAMUNDA.equals(targetEngine);
        String srcNs = toCamunda ? BpmnValidator.FLOWABLE_NS : BpmnValidator.CAMUNDA_NS;
        String dstNs = toCamunda ? BpmnValidator.CAMUNDA_NS : BpmnValidator.FLOWABLE_NS;
        String srcPrefix = toCamunda ? "flowable" : "camunda";
        String dstPrefix = toCamunda ? "camunda" : "flowable";

        boolean changed = false;
        Element root = doc.getDocumentElement();
        if (!dstNs.equals(root.getAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, dstPrefix))) {
            root.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns:" + dstPrefix, dstNs);
            changed = true;
        }

        NodeList all = doc.getElementsByTagName("*");
        boolean hasRemainingSrcNs = false;
        for (int i = 0; i < all.getLength(); i++) {
            Element el = (Element) all.item(i);
            if (srcNs.equals(el.getNamespaceURI())) {
                hasRemainingSrcNs = true;
            }
            NamedNodeMap attrs = el.getAttributes();
            List<Attr> toMove = new ArrayList<>();
            List<Attr> toRemove = new ArrayList<>();
            for (int j = 0; j < attrs.getLength(); j++) {
                Node n = attrs.item(j);
                if (!(n instanceof Attr a)) continue;
                if (!srcNs.equals(a.getNamespaceURI())) continue;
                String local = a.getLocalName();
                if (PORTABLE_ATTRS.contains(local)) {
                    toMove.add(a);
                } else if (!toCamunda && "historyTimeToLive".equals(local)) {
                    toRemove.add(a);
                } else {
                    hasRemainingSrcNs = true;
                }
            }
            for (Attr a : toMove) {
                String local = a.getLocalName();
                String val = a.getValue();
                el.removeAttributeNode(a);
                el.setAttributeNS(dstNs, dstPrefix + ":" + local, val);
                changed = true;
            }
            for (Attr a : toRemove) {
                el.removeAttributeNode(a);
                changed = true;
            }
        }

        if (toCamunda && proc != null && proc.getAttributeNS(BpmnValidator.CAMUNDA_NS, "historyTimeToLive").isBlank()) {
            proc.setAttributeNS(BpmnValidator.CAMUNDA_NS, "camunda:historyTimeToLive", "P365D");
            changed = true;
        }

        if (!hasRemainingSrcNs && root.hasAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, srcPrefix)) {
            root.removeAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, srcPrefix);
            changed = true;
        }
        return changed;
    }

    private static String serialize(Document doc) throws Exception {
        var out = new ByteArrayOutputStream();
        var t = javax.xml.transform.TransformerFactory.newInstance().newTransformer();
        t.setOutputProperty(javax.xml.transform.OutputKeys.ENCODING, "UTF-8");
        t.transform(new javax.xml.transform.dom.DOMSource(doc), new javax.xml.transform.stream.StreamResult(out));
        return out.toString(StandardCharsets.UTF_8);
    }

    private static String detectEngine(String xml) {
        if (xml.contains("http://flowable.org/bpmn")) return Constants.ENGINE_FLOWABLE;
        if (xml.contains("http://camunda.org")) return Constants.ENGINE_CAMUNDA;
        return Constants.ENGINE_FLOWABLE; // BPMN 标准 XML 无引擎私有时，默认 Flowable（可改）
    }

    private static String stripExt(String f) {
        int dot = f.lastIndexOf('.');
        return dot > 0 ? f.substring(0, dot) : f;
    }

    private static String shortMsg(Exception e) {
        String m = e.getMessage();
        return m == null ? e.getClass().getSimpleName() : m.substring(0, Math.min(m.length(), 120));
    }
}