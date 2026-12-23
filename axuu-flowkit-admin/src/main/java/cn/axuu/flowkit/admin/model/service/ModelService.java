package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo;
import cn.axuu.flowkit.admin.model.entity.BpmForm;
import cn.axuu.flowkit.admin.model.entity.BpmModel;
import cn.axuu.flowkit.admin.model.mapper.BpmDefinitionInfoMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmFormMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmModelMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 流程模型全生命周期（M2，仅 Flowable；Camunda 接入在 M3，见 ROADMAP）。
 * 链路：建模->校验(XSD+方言)->策略翻译->REST 部署->快照->自动挂旧版。引擎全程零重启。
 */
@Service
public class ModelService {
    private static final Logger log = LoggerFactory.getLogger(ModelService.class);
    private static final Pattern KEY = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,63}$");

    private final BpmModelMapper modelMapper;
    private final BpmDefinitionInfoMapper defInfoMapper;
    private final BpmFormMapper formMapper;
    private final BpmnValidator validator;
    private final StrategyTranslator translator;
    private final BpmnLayoutService layout;
    private final java.util.Map<String, EngineGateway> gateways;
    private final ObjectMapper json = new ObjectMapper();

    public ModelService(BpmModelMapper modelMapper, BpmDefinitionInfoMapper defInfoMapper, BpmFormMapper formMapper,
                        BpmnValidator validator, StrategyTranslator translator, BpmnLayoutService layout, List<EngineGateway> gatewayList) {
        this.modelMapper = modelMapper; this.defInfoMapper = defInfoMapper; this.formMapper = formMapper;
        this.validator = validator; this.translator = translator; this.layout = layout;
        this.gateways = gatewayList.stream().collect(java.util.stream.Collectors.toMap(EngineGateway::engine, g -> g));
    }

    private EngineGateway gateway(String engine) {
        EngineGateway gw = gateways.get(engine);
        if (gw == null) throw new BizException("无该引擎网关: " + engine);
        return gw;
    }

    public Page<BpmModel> page(int page, int size, String keyword, String engine, String status, Long categoryId) {
        QueryWrapper<BpmModel> qw = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank())
            qw.and(w -> w.like("name", keyword).or().like("`key`", keyword));
        if (engine != null && !engine.isBlank())
            qw.eq("engine", engine);
        if (status != null && !status.isBlank())
            qw.eq("status", status);
        if (categoryId != null)
            qw.eq("category_id", categoryId);
        Page<BpmModel> p = modelMapper.selectPage(new Page<>(page, size), qw.orderByDesc("id"));
        p.getRecords().forEach(m -> m.setBpmnXml(null)); // 列表不带大字段
        return p;
    }

    public BpmModel get(Long id) {
        BpmModel m = modelMapper.selectById(id);
        if (m == null) throw new BizException("模型不存在: " + id);
        return m;
    }

    @Transactional
    public BpmModel create(BpmModel req) {
        if (req.getKey() == null || !KEY.matcher(req.getKey()).matches()) throw new BizException("流程标识(key)需以字母开头，仅字母数字_-，建后不可改");
        if (!Constants.ENGINE_FLOWABLE.equals(req.getEngine()) && !Constants.ENGINE_CAMUNDA.equals(req.getEngine())) {
            throw new BizException("engine 只能是 flowable / camunda");
        }
        String tid = req.getTenantId() == null ? "" : req.getTenantId().trim();
        if (tid.length() > 32) throw new BizException("tenantId 长度不能超过 32");
        req.setTenantId(tid);
        if (modelMapper.selectCount(new QueryWrapper<BpmModel>().eq("engine", req.getEngine()).eq("tenant_id", tid).eq("`key`", req.getKey())) > 0) {
            throw new BizException(tid.isEmpty() ? "同引擎下 key 已存在: " + req.getKey() : "同引擎租户[" + tid + "]下 key 已存在: " + req.getKey());
        }
        modelMapper.purgeDeletedByKey(req.getEngine(), tid, req.getKey());
        req.setId(null);
        req.setStatus(Constants.MODEL_DRAFT);
        if (req.getType() == null) req.setType("BPMN");
        if (req.getFormType() == null) req.setFormType(Constants.FORM_NORMAL);
        assertFormBinding(req.getFormType(), req.getFormId(), req.getFormAdapterCode());
        if (req.getVisible() == null) req.setVisible(1);
        if (req.getAllowCancelRunning() == null) req.setAllowCancelRunning(1);
        if (req.getAllowWithdraw() == null) req.setAllowWithdraw(0);
        modelMapper.insert(req);
        return req;
    }

    @Transactional
    public void updateMeta(Long id, BpmModel req) {
        BpmModel m = get(id);
        m.setName(req.getName()); m.setCategoryId(req.getCategoryId()); m.setFormId(req.getFormId());
        if (req.getFormType() != null) m.setFormType(req.getFormType());
        if (req.getFormAdapterCode() != null) m.setFormAdapterCode(req.getFormAdapterCode().isBlank() ? null : req.getFormAdapterCode());
        assertFormBinding(m.getFormType(), m.getFormId(), m.getFormAdapterCode());
        m.setRemark(req.getRemark()); m.setIcon(req.getIcon());
        if (req.getTenantId() != null) m.setTenantId(req.getTenantId().trim());
        if (req.getManagerUserIds() != null) m.setManagerUserIds(req.getManagerUserIds());
        if (req.getVisible() != null) m.setVisible(req.getVisible());
        if (req.getAllowCancelRunning() != null) m.setAllowCancelRunning(req.getAllowCancelRunning());
        if (req.getAllowWithdraw() != null) m.setAllowWithdraw(req.getAllowWithdraw());
        modelMapper.updateById(m);
    }

    private void assertFormBinding(String formType, Long formId, String adapterCode) {
        if (Constants.FORM_CUSTOM.equalsIgnoreCase(formType)) {
            if (adapterCode == null || adapterCode.isBlank()) {
                throw new BizException("CUSTOM 表单必须指定 formAdapterCode");
            }
        }
    }

    @Transactional
    public void saveXml(Long id, String xml) {
        BpmModel m = get(id);
        if (xml == null || xml.isBlank()) throw new BizException("XML 不能为空");
        m.setBpmnXml(layout.ensureDi(xml)); // M11 正解：保存即固化图形层（设计器/脚本产物统一带 DI）
        modelMapper.updateById(m);
    }

    /** 字段权限整体保存（设计器矩阵）：{activityId:{field:EDIT|READ|HIDDEN|REQUIRED}}。 */
    @Transactional
    public void saveFieldPerms(Long id, java.util.Map<String, java.util.Map<String, String>> perms) {
        FieldPermService.validate(perms);
        BpmModel m = get(id);
        try { m.setFieldPerms(perms == null ? null : json.writeValueAsString(perms)); }
        catch (Exception e) { throw new BizException("字段权限序列化失败"); }
        modelMapper.updateById(m);
    }

    @Transactional
    public void delete(Long id) {
        get(id);
        modelMapper.deleteById(id); // 快照保留（历史版本自洽，ADR-0013）
    }

    public BpmnValidator.Result validate(Long id) {
        BpmModel m = get(id);
        if (m.getBpmnXml() == null || m.getBpmnXml().isBlank()) throw new BizException("模型还没有 XML，先去设计器画");
        return validator.validate(m.getBpmnXml(), m.getKey(), m.getEngine());
    }

    @Transactional
    public Map<String, Object> deploy(Long id) {
        BpmModel m = get(id);
        BpmnValidator.Result r = validate(id);
        if (!r.ok()) throw new BizException("校验未通过: " + String.join(" | ", r.errors()));

        EngineGateway gw = gateway(m.getEngine());
        String laid = layout.ensureDi(m.getBpmnXml()); // 兜底：SQL 种子等历史模型部署前补 DI（随后随 m 落库）
        m.setBpmnXml(laid);
        StrategyTranslator.Outcome translated = translator.translate(laid, m.getEngine());
        EngineGateway.DeployResult result;
        try {
            result = gw.deploy(m.getName() + "@" + m.getKey(), m.getTenantId(), m.getKey() + ".bpmn20.xml", translated.xml());
        } catch (Exception e) {
            throw new BizException("引擎部署失败: " + rootMsg(e));
        }
        String deploymentId = result.deploymentId();
        String definitionId = result.definitionId();

        // 自动挂旧版：只拦新发起，在途实例继续（芋道 deployModel 同款语义）
        if (m.getLatestDefinitionId() != null && !m.getLatestDefinitionId().isBlank()) {
            try { gw.updateState(m.getLatestDefinitionId(), true); }
            catch (Exception e) { log.warn("挂起旧版本失败 {}: {}", m.getLatestDefinitionId(), rootMsg(e)); }
        }

        BpmDefinitionInfo snap = new BpmDefinitionInfo();
        snap.setEngine(m.getEngine());
        snap.setDefinitionId(definitionId);
        snap.setDeploymentId(deploymentId);
        snap.setModelId(m.getId());
        snap.setFlowKey(m.getKey());
        snap.setName(m.getName());
        snap.setVersion(result.version());
        snap.setFormId(m.getFormId());
        String formType = m.getFormType() == null ? Constants.FORM_NORMAL : m.getFormType();
        snap.setFormType(formType);
        snap.setFormAdapterCode(m.getFormAdapterCode());
        if (Constants.FORM_CUSTOM.equalsIgnoreCase(formType)) {
            if (m.getFormAdapterCode() == null || m.getFormAdapterCode().isBlank()) {
                throw new BizException("CUSTOM 模型部署前必须绑定 formAdapterCode");
            }
        } else if (m.getFormId() != null) {
            BpmForm f = formMapper.selectById(m.getFormId());
            if (f != null) { snap.setFormConf(f.getConf()); snap.setFormFields(f.getFields()); }
        }
        snap.setSimpleJson(m.getSimpleJson());
        snap.setModelXml(translated.xml());
        try { snap.setCandidateReport(json.writeValueAsString(translated.reports())); } catch (Exception e) { snap.setCandidateReport("[]"); }
        snap.setFieldPerms(m.getFieldPerms()); // M14：字段权限随版本自洽
        snap.setTenantId(m.getTenantId() == null ? "" : m.getTenantId());
        snap.setSuspended(0);
        defInfoMapper.insert(snap);

        m.setStatus(Constants.MODEL_DEPLOYED);
        m.setLatestDefinitionId(definitionId);
        m.setLatestDeploymentId(deploymentId);
        modelMapper.updateById(m);

        return Map.of("deploymentId", deploymentId, "definitionId", definitionId,
                "version", snap.getVersion(), "warnings", r.warnings(), "candidateReport", translated.reports());
    }

    public List<BpmDefinitionInfo> snapshots(Long modelId) {
        return defInfoMapper.selectList(new QueryWrapper<BpmDefinitionInfo>().eq("model_id", modelId).orderByDesc("version"));
    }

    public BpmDefinitionInfo snapshotOf(String definitionId) {
        return defInfoMapper.selectOne(new QueryWrapper<BpmDefinitionInfo>().eq("definition_id", definitionId));
    }

    public void setSuspended(String definitionId, boolean suspended) {
        BpmDefinitionInfo snap = snapshotOf(definitionId);
        if (snap == null) throw new BizException("该定义不是 admin 部署的快照（请先用 admin 部署）");
        gateway(snap.getEngine()).updateState(definitionId, suspended);
        snap.setSuspended(suspended ? 1 : 0);
        defInfoMapper.updateById(snap);
    }

    @Transactional
    public void deleteDeployment(String definitionId, boolean force) {
        BpmDefinitionInfo snap = snapshotOf(definitionId);
        if (snap == null) throw new BizException("非 admin 快照，拒绝删除");
        if (snap.getDeploymentId() == null) throw new BizException("快照缺 deploymentId");
        gateway(snap.getEngine()).deleteDeployment(snap.getDeploymentId(), force); // force=true 连历史级联删（演示复位用）
        defInfoMapper.deleteById(snap.getId());
        BpmModel m = modelMapper.selectById(snap.getModelId());
        if (m != null && definitionId.equals(m.getLatestDefinitionId())) {
            m.setStatus(Constants.MODEL_OFFLINE);
            m.setLatestDefinitionId(null);
            m.setLatestDeploymentId(null);
            modelMapper.updateById(m);
        }
    }

    /** 验收动作：发起实例证明部署生效（工作台归 M4）。 */
    public JsonNode startDemo(String definitionId, String businessKey, Map<String, Object> variables) {
        BpmDefinitionInfo snap = snapshotOf(definitionId);
        if (snap == null) throw new BizException("该定义不是 admin 部署的快照");
        return gateway(snap.getEngine()).startInstance(definitionId, businessKey, variables);
    }

    /** tasks 回读需要知道引擎：按实例 id 查不到归属时，M4 工作台会带 engine 参数；此处从快照集合找（M3 演示够用：调用方先经 startDemo）。 */
    public JsonNode demoTasks(String engine, String processInstanceId) { return gateway(engine).tasksOf(processInstanceId); }

    private static String rootMsg(Throwable t) {
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }
}