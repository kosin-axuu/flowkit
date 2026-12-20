package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmCCRecord;
import cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo;
import cn.axuu.flowkit.admin.model.mapper.BpmCCRecordMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 抄送（M13，对齐芋道"办结时抄送"）。节点 userTask 上的 flowable:/camunda: 前缀
 * ccStrategy(ROLE|DEPT|USER)+ccParam 由设计器写入、随快照 modelXml 存档；
 * 办结后展开到人 -> bpm_cc_record 一人一行 + 站内信。全程旁路化：任何异常只 WARN，不拖垮办结主链（M5b 铁律）。
 */
@Service
public class CcService {
    private static final Logger log = LoggerFactory.getLogger(CcService.class);

    private final BpmCCRecordMapper ccMapper;
    private final ModelService modelService;
    private final NotifyService notify;

    public CcService(BpmCCRecordMapper ccMapper, ModelService modelService, NotifyService notify) {
        this.ccMapper = ccMapper; this.modelService = modelService; this.notify = notify;
    }

    /** 办结触发（TaskService.complete 调用）。defId 定位快照，activityId 定位节点 cc 配置。 */
    public void onTaskCompleted(String engine, String pid, String defId, String activityId, String nodeName, String fromUser) {
        try {
            BpmDefinitionInfo snap = modelService.snapshotOf(defId);
            if (snap == null || snap.getModelXml() == null) return;
            String[] cc = readCcConfig(snap.getModelXml(), snap.getEngine(), activityId);
            if (cc == null) return;
            Set<String> targets = expand(cc[0], cc[1]);
            targets.remove(fromUser);
            if (targets.isEmpty()) return;
            String procName = snap.getName() == null ? snap.getFlowKey() : snap.getName();
            for (String u : targets) {
                BpmCCRecord row = new BpmCCRecord();
                row.setEngine(engine); row.setProcessInstanceId(pid); row.setDefinitionId(defId);
                row.setActivityId(activityId); row.setNodeName(nodeName); row.setProcessName(procName);
                row.setUserName(u); row.setFromUser(fromUser);
                row.setReadFlag(0); row.setCreatedAt(LocalDateTime.now());
                ccMapper.insert(row);
                notify.send(u, "bpm_cc", "流程抄送",
                        "「" + procName + "」节点「" + (nodeName == null || nodeName.isBlank() ? activityId : nodeName) + "」由 " + fromUser + " 办结，抄送给你");
            }
            log.info("抄送完成 {}#{} -> {}", pid, activityId, targets);
        } catch (Exception e) {
            log.warn("抄送旁路异常（不影响办结）: {}", e.getMessage());
        }
    }

    /** 从快照 XML 读取指定 userTask 的 ccStrategy/ccParam（引擎前缀按快照引擎）。 */
    private static String[] readCcConfig(String xml, String engine, String activityId) throws Exception {
        String ns = BpmnValidator.nsOf(engine);
        var dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        var list = doc.getElementsByTagNameNS("http://www.omg.org/spec/BPMN/20100524/MODEL", "userTask");
        for (int i = 0; i < list.getLength(); i++) {
            Node n = list.item(i);
            if (!(n instanceof Element ut)) continue;
            if (!activityId.equals(ut.getAttribute("id"))) continue;
            String st = ut.hasAttributeNS(ns, "ccStrategy") ? ut.getAttributeNS(ns, "ccStrategy") : null;
            String param = ut.hasAttributeNS(ns, "ccParam") ? ut.getAttributeNS(ns, "ccParam") : null;
            if (st == null || st.isBlank() || param == null || param.isBlank()) return null;
            return new String[]{st, param};
        }
        return null;
    }

    /** ROLE/DEPT/USER 展开为账号集（复用 NotifyService.groupMembers，与候选组展开同源）。 */
    private Set<String> expand(String strategy, String param) {
        Set<String> out = new LinkedHashSet<>();
        switch (strategy) {
            case "ROLE" -> out.addAll(notify.groupMembers(param));
            case "DEPT" -> out.addAll(notify.groupMembers(Constants.GROUP_DEPT_PREFIX + param));
            case "USER" -> { for (String u : param.split(",")) if (!u.isBlank()) out.add(u.trim()); }
            default -> log.warn("抄送策略[{}]暂不支持", strategy);
        }
        return out;
    }

    public Page<BpmCCRecord> page(String username, Integer readFlag, int page, int size) {
        QueryWrapper<BpmCCRecord> qw = new QueryWrapper<BpmCCRecord>().eq("user_name", username);
        if (readFlag != null) qw.eq("read_flag", readFlag);
        return ccMapper.selectPage(new Page<>(page, size), qw.orderByDesc("id"));
    }

    public long unread(String username) {
        return ccMapper.selectCount(new QueryWrapper<BpmCCRecord>().eq("user_name", username).eq("read_flag", 0));
    }

    public void markRead(Long id, String username) {
        BpmCCRecord r = ccMapper.selectById(id);
        if (r == null || !username.equals(r.getUserName())) throw new BizException("抄送记录不存在");
        if (r.getReadFlag() != null && r.getReadFlag() == 1) return;
        r.setReadFlag(1); r.setReadAt(LocalDateTime.now());
        ccMapper.updateById(r);
    }

    public void markAllRead(String username) {
        BpmCCRecord set = new BpmCCRecord();
        set.setReadFlag(1); set.setReadAt(LocalDateTime.now());
        ccMapper.update(set, new QueryWrapper<BpmCCRecord>().eq("user_name", username).eq("read_flag", 0));
    }

    /** 仅本人可删（演示/测试清残留用）。 */
    public void deleteOwn(Long id, String username) {
        BpmCCRecord r = ccMapper.selectById(id);
        if (r == null || !username.equals(r.getUserName())) throw new BizException("抄送记录不存在");
        ccMapper.deleteById(id);
    }
}