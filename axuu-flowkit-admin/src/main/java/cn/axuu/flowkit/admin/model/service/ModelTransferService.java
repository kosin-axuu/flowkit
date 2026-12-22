package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmModel;
import cn.axuu.flowkit.admin.model.mapper.BpmModelMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
        try {
            var dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            if (!"definitions".equals(doc.getDocumentElement().getLocalName()))
                throw new BizException("不是 BPMN 流程文件：根元素不是 definitions");
            NodeList ps = doc.getElementsByTagNameNS("*", "process");
            if (ps.getLength() == 0) throw new BizException("不是 BPMN 流程文件：找不到 process");
            Element proc = null;
            for (int i = 0; i < ps.getLength(); i++) {
                Element e = (Element) ps.item(i);
                if ("true".equals(e.getAttribute("isExecutable"))) { proc = e; break; }
            }
            if (proc == null) proc = (Element) ps.item(0);

            key = keyOverride != null && !keyOverride.isBlank() ? keyOverride.trim() : proc.getAttribute("id");
            if (!KEY.matcher(key).matches()) throw new BizException("流程标识不合规（字母开头，仅字母数字_-，2-64 位）：" + key);
            if (keyOverride != null && !keyOverride.isBlank() && !key.equals(proc.getAttribute("id"))) {
                proc.setAttribute("id", key); // 覆写标识：文件重命名后入库
                var out = new ByteArrayOutputStream();
                var t = javax.xml.transform.TransformerFactory.newInstance().newTransformer();
                t.setOutputProperty(javax.xml.transform.OutputKeys.ENCODING, "UTF-8");
                t.transform(new javax.xml.transform.dom.DOMSource(doc), new javax.xml.transform.stream.StreamResult(out));
                xml = out.toString(StandardCharsets.UTF_8);
            }
            name = proc.getAttribute("name");
            if (name == null || name.isBlank()) name = filename == null || filename.isBlank() ? key : stripExt(filename);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("解析失败：文件不是合法 XML/BPMN（" + shortMsg(e) + "）");
        }

        String engine = engineOverride != null && !engineOverride.isBlank() ? engineOverride : detectEngine(xml);
        if (!Constants.ENGINE_FLOWABLE.equals(engine) && !Constants.ENGINE_CAMUNDA.equals(engine))
            throw new BizException("engine 只能是 flowable / camunda");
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