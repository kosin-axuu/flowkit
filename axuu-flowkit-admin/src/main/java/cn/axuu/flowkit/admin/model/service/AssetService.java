package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmCategory;
import cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo;
import cn.axuu.flowkit.admin.model.entity.BpmForm;
import cn.axuu.flowkit.admin.model.entity.BpmTemplate;
import cn.axuu.flowkit.admin.model.mapper.BpmCategoryMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmDefinitionInfoMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmFormMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmTemplateMapper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 流程资产薄 CRUD（M8）：分类/表单/定义快照查询/模板。写操作全部落 admin 库，引擎零依赖。
 */
@Service
public class AssetService {
    private final BpmCategoryMapper categoryMapper;
    private final BpmFormMapper formMapper;
    private final BpmDefinitionInfoMapper defMapper;
    private final BpmTemplateMapper templateMapper;

    public AssetService(BpmCategoryMapper categoryMapper, BpmFormMapper formMapper,
                        BpmDefinitionInfoMapper defMapper, BpmTemplateMapper templateMapper) {
        this.categoryMapper = categoryMapper;
        this.formMapper = formMapper;
        this.defMapper = defMapper;
        this.templateMapper = templateMapper;
    }

    // ---- 分类 ----
    /** status=null 全量（管理页）；非空按启停过滤（下拉常用 1）。 */
    public List<BpmCategory> categories(Integer status) {
        QueryWrapper<BpmCategory> qw = new QueryWrapper<>();
        if (status != null) qw.eq("status", status);
        return categoryMapper.selectList(qw.orderByAsc("sort", "id"));
    }

    public List<BpmCategory> categories() {
        return categories(Constants.STATUS_ENABLED);
    }

    public BpmCategory categoryCreate(Map<String, Object> req) {
        BpmCategory c = new BpmCategory();
        c.setName(str(req.get("name")));
        if (c.getName() == null || c.getName().isBlank()) throw new BizException("分类名必填");
        c.setSort(intv(req.get("sort"), 0));
        c.setStatus(intOr(req.get("status"), Constants.STATUS_ENABLED));
        categoryMapper.insert(c);
        return c;
    }

    public void categoryUpdate(Long id, Map<String, Object> req) {
        BpmCategory c = categoryMapper.selectById(id);
        if (c == null) throw new BizException("分类不存在");
        if (req.get("name") != null) c.setName(str(req.get("name")));
        if (req.get("sort") != null) c.setSort(intv(req.get("sort"), c.getSort()));
        if (req.get("status") != null) c.setStatus(intOr(req.get("status"), c.getStatus()));
        categoryMapper.updateById(c);
    }

    public void categoryDelete(Long id) {
        if (categoryMapper.deleteById(id) == 0) throw new BizException("分类不存在");
    }

    // ---- 表单 ----
    public Page<BpmForm> forms(int page, int size, String keyword) {
        QueryWrapper<BpmForm> qw = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) qw.like("name", keyword);
        qw.orderByDesc("id");
        return formMapper.selectPage(new Page<>(page, size), qw);
    }

    public List<BpmForm> formAll() {
        return formMapper.selectList(new QueryWrapper<BpmForm>()
                .eq("status", Constants.STATUS_ENABLED).orderByDesc("id"));
    }

    public BpmForm formCreate(Map<String, Object> req) {
        BpmForm f = new BpmForm();
        f.setName(str(req.get("name")));
        if (f.getName() == null || f.getName().isBlank()) throw new BizException("表单名必填");
        f.setRemark(str(req.get("remark")));
        f.setConf(str(req.getOrDefault("conf", "{}")));
        f.setFields(str(req.getOrDefault("fields", "[]")));
        assertJson(f.getConf(), "conf");
        assertJson(f.getFields(), "fields");
        f.setStatus(intOr(req.get("status"), Constants.STATUS_ENABLED));
        formMapper.insert(f);
        return f;
    }

    public void formUpdate(Long id, Map<String, Object> req) {
        BpmForm f = formMapper.selectById(id);
        if (f == null) throw new BizException("表单不存在");
        if (req.get("name") != null) f.setName(str(req.get("name")));
        if (req.get("remark") != null) f.setRemark(str(req.get("remark")));
        if (req.get("conf") != null) {
            assertJson(str(req.get("conf")), "conf");
            f.setConf(str(req.get("conf")));
        }
        if (req.get("fields") != null) {
            assertJson(str(req.get("fields")), "fields");
            f.setFields(str(req.get("fields")));
        }
        if (req.get("status") != null) f.setStatus(intOr(req.get("status"), f.getStatus()));
        formMapper.updateById(f);
    }

    public void formDelete(Long id) {
        if (formMapper.deleteById(id) == 0) throw new BizException("表单不存在");
    }

    // ---- 定义快照 ----
    public Page<BpmDefinitionInfo> definitions(int page, int size, String engine, String keyword, Integer suspended) {
        return definitions(page, size, engine, keyword, suspended, true);
    }

    public Page<BpmDefinitionInfo> definitions(int page, int size, String engine, String keyword, Integer suspended, boolean latestOnly) {
        QueryWrapper<BpmDefinitionInfo> qw = new QueryWrapper<>();
        if (latestOnly) {
            qw.apply("NOT EXISTS (SELECT 1 FROM bpm_process_definition_info newer " +
                    "WHERE newer.engine = bpm_process_definition_info.engine " +
                    "AND newer.tenant_id = bpm_process_definition_info.tenant_id " +
                    "AND newer.flow_key = bpm_process_definition_info.flow_key " +
                    "AND (newer.version > bpm_process_definition_info.version " +
                    "OR (newer.version = bpm_process_definition_info.version AND newer.id > bpm_process_definition_info.id)))");
        }
        if (engine != null && !engine.isBlank()) qw.eq("engine", engine);
        if (keyword != null && !keyword.isBlank()) qw.and(w -> w.like("flow_key", keyword).or().like("name", keyword));
        if (suspended != null) qw.eq("suspended", suspended);
        qw.orderByDesc("id");
        return defMapper.selectPage(new Page<>(page, size), qw);
    }

    /**
     * 定义详情：设计器回显/轨迹叠加/发起表单的唯一数据源（modelXml 为部署快照，不受后续模型编辑影响）。
     */
    public BpmDefinitionInfo definition(String definitionId) {
        return defMapper.selectOne(new QueryWrapper<BpmDefinitionInfo>().eq("definition_id", definitionId));
    }

    // ---- 模板 ----
    public Page<BpmTemplate> templates(int page, int size, String keyword, Long categoryId, Integer status) {
        QueryWrapper<BpmTemplate> qw = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) qw.like("name", keyword);
        if (categoryId != null) qw.eq("category_id", categoryId);
        if (status != null) qw.eq("status", status);
        qw.orderByAsc("sort", "id");
        return templateMapper.selectPage(new Page<>(page, size), qw);
    }

    public List<BpmTemplate> templateEnabled() {
        return templateMapper.selectList(new QueryWrapper<BpmTemplate>()
                .eq("status", Constants.STATUS_ENABLED).orderByAsc("sort", "id"));
    }

    public BpmTemplate templateCreate(Map<String, Object> req) {
        BpmTemplate t = new BpmTemplate();
        fillTemplate(t, req, true);
        templateMapper.insert(t);
        return t;
    }

    public void templateUpdate(Long id, Map<String, Object> req) {
        BpmTemplate t = templateMapper.selectById(id);
        if (t == null) throw new BizException("模板不存在");
        fillTemplate(t, req, false);
        templateMapper.updateById(t);
    }

    public void templateDelete(Long id) {
        if (templateMapper.deleteById(id) == 0) throw new BizException("模板不存在");
    }

    private void fillTemplate(BpmTemplate t, Map<String, Object> req, boolean create) {
        if (create || req.get("name") != null) {
            String n = str(req.get("name"));
            if (n == null || n.isBlank()) throw new BizException("模板名必填");
            t.setName(n);
        }
        if (create || req.get("definitionId") != null) {
            String defId = str(req.get("definitionId"));
            if (defId == null || defId.isBlank()) throw new BizException("必须绑定已部署的流程定义");
            BpmDefinitionInfo snap = defMapper.selectOne(new QueryWrapper<BpmDefinitionInfo>().eq("definition_id", defId));
            if (snap == null) throw new BizException("绑定的定义不是 admin 部署快照: " + defId);
            t.setDefinitionId(snap.getDefinitionId());
            t.setEngine(snap.getEngine());
            t.setFlowKey(snap.getFlowKey());
            t.setProcessName(snap.getName());
            if (t.getFormId() == null) t.setFormId(snap.getFormId());
        }
        if (req.get("icon") != null) t.setIcon(str(req.get("icon")));
        if (req.get("description") != null) t.setDescription(str(req.get("description")));
        if (req.containsKey("categoryId"))
            t.setCategoryId(req.get("categoryId") == null ? null : Long.valueOf(String.valueOf(req.get("categoryId"))));
        if (req.containsKey("formId"))
            t.setFormId(req.get("formId") == null ? null : Long.valueOf(String.valueOf(req.get("formId"))));
        if (req.get("status") != null) t.setStatus(intOr(req.get("status"), t.getStatus()));
        if (req.get("sort") != null) t.setSort(intv(req.get("sort"), t.getSort()));
    }

    private static void assertJson(String s, String what) {
        if (s == null) return;
        try {
            new ObjectMapper().readTree(s);
        } catch (Exception e) {
            throw new BizException(what + " 不是合法 JSON: " + e.getMessage());
        }
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    /**
     * 状态数字约定（M11）：1=启用 0=停用；容错历史字符串 ENABLED/DISABLED（e2e/接口灰度期）。
     */
    private static Integer intOr(Object v, Integer def) {
        if (v == null) return def;
        if (v instanceof Number n) return n.intValue();
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) return def;
        if ("ENABLED".equalsIgnoreCase(s)) return Constants.STATUS_ENABLED;
        if ("DISABLED".equalsIgnoreCase(s)) return Constants.STATUS_DISABLED;
        try {
            return Integer.valueOf(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static Integer intv(Object o, Integer def) {
        if (o == null) return def;
        try {
            return Integer.valueOf(String.valueOf(o));
        } catch (NumberFormatException e) {
            return def;
        }
    }
}