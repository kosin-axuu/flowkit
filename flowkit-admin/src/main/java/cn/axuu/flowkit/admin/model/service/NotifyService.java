package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.system.entity.SysNotifyMessage;
import cn.axuu.flowkit.admin.system.entity.SysNotifyTemplate;
import cn.axuu.flowkit.admin.system.entity.SysUser;
import cn.axuu.flowkit.admin.system.mapper.SysNotifyMessageMapper;
import cn.axuu.flowkit.admin.system.mapper.SysNotifyTemplateMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 站内信（M4b 通知通道落地；邮件通道 M5 挂同一 send 抽象）。
 * 模板占位符 {param} 用正则替换，未提供的占位符原样保留（演示容错）。
 */
@Service
public class NotifyService {
    private static final Pattern PH = Pattern.compile("\\{(\\w+)\\}");

    private final SysNotifyMessageMapper messageMapper;
    private final SysNotifyTemplateMapper templateMapper;
    private final SysUserMapper userMapper;
    private final cn.axuu.flowkit.admin.system.mapper.SysRoleMapper roleMapper;
    private final cn.axuu.flowkit.admin.system.mapper.SysUserRoleMapper userRoleMapper;

    public NotifyService(SysNotifyMessageMapper messageMapper, SysNotifyTemplateMapper templateMapper, SysUserMapper userMapper,
                         cn.axuu.flowkit.admin.system.mapper.SysRoleMapper roleMapper,
                         cn.axuu.flowkit.admin.system.mapper.SysUserRoleMapper userRoleMapper) {
        this.messageMapper = messageMapper; this.templateMapper = templateMapper; this.userMapper = userMapper;
        this.roleMapper = roleMapper; this.userRoleMapper = userRoleMapper;
    }

    /** 直接发送（渲染已由调用方完成或用模板）。 */
    public void send(String username, String templateCode, String title, String content) {
        SysUser u = userMapper.selectOne(new QueryWrapper<SysUser>().eq("username", username));
        if (u == null) return; // 无此账号：静默跳过（演示库可能缺人）
        SysNotifyMessage m = new SysNotifyMessage();
        m.setUserId(u.getId());
        m.setTemplateCode(templateCode);
        m.setType("SITE");
        m.setTitle(title);
        m.setContent(content);
        messageMapper.insert(m);
    }

    /** 模板渲染发送。 */
    public void sendByTemplate(String username, String templateCode, String bizKey, java.util.Map<String, String> params) {
        SysNotifyTemplate tpl = templateMapper.selectOne(new QueryWrapper<SysNotifyTemplate>().eq("code", templateCode));
        String body = tpl == null ? templateCode : render(tpl.getTemplate(), params);
        String title = tpl == null ? templateCode : tpl.getName();
        SysNotifyMessage m = new SysNotifyMessage();
        SysUser u = userMapper.selectOne(new QueryWrapper<SysUser>().eq("username", username));
        if (u == null) return;
        m.setUserId(u.getId()); m.setTemplateCode(templateCode); m.setType("SITE");
        m.setTitle(title); m.setContent(body); m.setBizKey(bizKey); m.setReadFlag(0);
        messageMapper.insert(m);
    }

    /** 从部署快照的 candidate_report 解析某节点的应收信人（ROLE/DEPT->组成员，USER->名单）。 */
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
                    case "DEPT" -> out.addAll(groupMembers(cn.axuu.flowkit.admin.common.Constants.GROUP_DEPT_PREFIX + param));
                    case "USER" -> { for (String u : param.split(",")) if (!u.isBlank()) out.add(u.trim()); }
                    default -> { }
                }
            }
        } catch (Exception ignore) { }
        return out;
    }

    private final com.fasterxml.jackson.databind.ObjectMapper tJson = new com.fasterxml.jackson.databind.ObjectMapper();

    /** 引擎候选组 id -> admin 用户名单（角色码/部门组 dept-N 两种）。 */
    public java.util.List<String> groupMembers(String groupId) {
        java.util.List<String> names = new java.util.ArrayList<>();
        if (groupId == null || groupId.isBlank()) return names;
        if (groupId.startsWith(cn.axuu.flowkit.admin.common.Constants.GROUP_DEPT_PREFIX)) {
            Long deptId = Long.valueOf(groupId.substring(cn.axuu.flowkit.admin.common.Constants.GROUP_DEPT_PREFIX.length()));
            userMapper.selectList(new QueryWrapper<SysUser>().eq("dept_id", deptId).eq("status", Constants.STATUS_ENABLED))
                    .forEach(u -> names.add(u.getUsername()));
        } else {
            cn.axuu.flowkit.admin.system.entity.SysRole role = roleMapper.selectOne(new QueryWrapper<cn.axuu.flowkit.admin.system.entity.SysRole>().eq("code", groupId));
            if (role != null) {
                for (cn.axuu.flowkit.admin.system.entity.SysUserRole ur : userRoleMapper.selectList(
                        new QueryWrapper<cn.axuu.flowkit.admin.system.entity.SysUserRole>().eq("role_id", role.getId()))) {
                    SysUser u = userMapper.selectById(ur.getUserId());
                    if (u != null && Constants.STATUS_ENABLED.equals(u.getStatus())) names.add(u.getUsername());
                }
            }
        }
        return names;
    }

    public Page<SysNotifyMessage> mine(Long userId, int page, int size, Boolean unread) {
        QueryWrapper<SysNotifyMessage> qw = new QueryWrapper<SysNotifyMessage>().eq("user_id", userId);
        if (Boolean.TRUE.equals(unread)) qw.eq("read_flag", 0);
        return messageMapper.selectPage(new Page<>(page, size), qw.orderByDesc("id"));
    }

    public long unreadCount(Long userId) {
        return messageMapper.selectCount(new QueryWrapper<SysNotifyMessage>().eq("user_id", userId).eq("read_flag", 0));
    }

    public void markRead(Long messageId, Long userId) {
        SysNotifyMessage m = messageMapper.selectById(messageId);
        if (m == null || !m.getUserId().equals(userId)) throw new BizException("消息不存在");
        m.setReadFlag(1);
        m.setReadTime(LocalDateTime.now());
        messageMapper.updateById(m);
    }

    public void markAllRead(Long userId) {
        SysNotifyMessage set = new SysNotifyMessage();
        set.setReadFlag(1);
        set.setReadTime(LocalDateTime.now());
        messageMapper.update(set, new QueryWrapper<SysNotifyMessage>().eq("user_id", userId).eq("read_flag", 0));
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