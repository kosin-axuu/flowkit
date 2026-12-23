package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.system.entity.SysNotifyMessage;
import cn.axuu.flowkit.admin.system.entity.SysNotifyTemplate;
import cn.axuu.flowkit.admin.system.mapper.SysNotifyMessageMapper;
import cn.axuu.flowkit.admin.system.mapper.SysNotifyTemplateMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 站内信（按全局统一 username 收件，不依赖本地 sys_user 表）。
 */
@Service
public class NotifyService {
    private static final Pattern PH = Pattern.compile("\\{(\\w+)\\}");

    private final SysNotifyMessageMapper messageMapper;
    private final SysNotifyTemplateMapper templateMapper;
    private final cn.axuu.flowkit.admin.system.mapper.SysRoleMapper roleMapper;
    private final cn.axuu.flowkit.admin.system.mapper.SysUserRoleMapper userRoleMapper;

    public NotifyService(SysNotifyMessageMapper messageMapper, SysNotifyTemplateMapper templateMapper,
                         cn.axuu.flowkit.admin.system.mapper.SysRoleMapper roleMapper,
                         cn.axuu.flowkit.admin.system.mapper.SysUserRoleMapper userRoleMapper) {
        this.messageMapper = messageMapper;
        this.templateMapper = templateMapper;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
    }

    /** 直接发送。 */
    public void send(String username, String templateCode, String title, String content) {
        if (username == null || username.isBlank()) return;
        SysNotifyMessage m = new SysNotifyMessage();
        m.setUsername(username.trim());
        m.setTemplateCode(templateCode);
        m.setType("SITE");
        m.setTitle(title);
        m.setContent(content);
        m.setReadFlag(0);
        messageMapper.insert(m);
    }

    /** 模板渲染发送。 */
    public void sendByTemplate(String username, String templateCode, String bizKey, java.util.Map<String, String> params) {
        if (username == null || username.isBlank()) return;
        SysNotifyTemplate tpl = templateMapper.selectOne(new QueryWrapper<SysNotifyTemplate>().eq("code", templateCode));
        String body = tpl == null ? templateCode : render(tpl.getTemplate(), params);
        String title = tpl == null ? templateCode : tpl.getName();
        SysNotifyMessage m = new SysNotifyMessage();
        m.setUsername(username.trim());
        m.setTemplateCode(templateCode);
        m.setType("SITE");
        m.setTitle(title);
        m.setContent(body);
        m.setBizKey(bizKey);
        m.setReadFlag(0);
        messageMapper.insert(m);
    }

    /** 从部署快照的 candidate_report 解析某节点的应收信人（ROLE->组成员，USER->名单）。 */
    public java.util.List<String> activityTargets(cn.axuu.flowkit.admin.model.entity.BpmDefinitionInfo snap, String activityId) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (snap == null || snap.getCandidateReport() == null) return out;
        try {
            com.fasterxml.jackson.databind.JsonNode arr = tJson.readTree(snap.getCandidateReport());
            for (com.fasterxml.jackson.databind.JsonNode n : arr) {
                if (!activityId.equals(n.path("activityId").asText())) continue;
                String st = n.path("strategy").asText("");
                String param = n.path("param").asText("");
                switch (st) {
                    case "ROLE" -> out.addAll(groupMembers(param));
                    case "USER" -> { for (String u : param.split(",")) if (!u.isBlank()) out.add(u.trim()); }
                    default -> { }
                }
            }
        } catch (Exception ignore) { }
        return out;
    }

    private final com.fasterxml.jackson.databind.ObjectMapper tJson = new com.fasterxml.jackson.databind.ObjectMapper();

    /** 角色码 -> admin 绑定账号名单。 */
    public java.util.List<String> groupMembers(String groupId) {
        java.util.List<String> names = new java.util.ArrayList<>();
        if (groupId == null || groupId.isBlank()) return names;
        cn.axuu.flowkit.admin.system.entity.SysRole role = roleMapper.selectOne(
                new QueryWrapper<cn.axuu.flowkit.admin.system.entity.SysRole>().eq("code", groupId));
        if (role != null) {
            for (cn.axuu.flowkit.admin.system.entity.SysUserRole ur : userRoleMapper.selectList(
                    new QueryWrapper<cn.axuu.flowkit.admin.system.entity.SysUserRole>().eq("role_id", role.getId()))) {
                if (ur.getUsername() != null && !ur.getUsername().isBlank()) names.add(ur.getUsername());
            }
        }
        return names;
    }

    public Page<SysNotifyMessage> mine(String username, int page, int size, Boolean unread) {
        QueryWrapper<SysNotifyMessage> qw = new QueryWrapper<SysNotifyMessage>().eq("username", username);
        if (Boolean.TRUE.equals(unread)) qw.eq("read_flag", 0);
        return messageMapper.selectPage(new Page<>(page, size), qw.orderByDesc("id"));
    }

    public long unreadCount(String username) {
        return messageMapper.selectCount(new QueryWrapper<SysNotifyMessage>().eq("username", username).eq("read_flag", 0));
    }

    public void markRead(Long messageId, String username) {
        SysNotifyMessage m = messageMapper.selectById(messageId);
        if (m == null || !username.equals(m.getUsername())) throw new BizException("消息不存在");
        m.setReadFlag(1);
        m.setReadTime(LocalDateTime.now());
        messageMapper.updateById(m);
    }

    public void markAllRead(String username) {
        SysNotifyMessage set = new SysNotifyMessage();
        set.setReadFlag(1);
        set.setReadTime(LocalDateTime.now());
        messageMapper.update(set, new QueryWrapper<SysNotifyMessage>().eq("username", username).eq("read_flag", 0));
    }

    static String render(String template, java.util.Map<String, String> params) {
        if (template == null || params == null) return template;
        Matcher mt = PH.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (mt.find()) {
            String rep = params.getOrDefault(mt.group(1), mt.group(0));
            mt.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        mt.appendTail(sb);
        return sb.toString();
    }
}
