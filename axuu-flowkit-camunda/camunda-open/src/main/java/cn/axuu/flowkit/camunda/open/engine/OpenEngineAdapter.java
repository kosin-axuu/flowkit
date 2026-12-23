package cn.axuu.flowkit.camunda.open.engine;

import cn.axuu.flowkit.camunda.common.BizException;
import org.camunda.bpm.engine.HistoryService;
import org.camunda.bpm.engine.IdentityService;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.history.HistoricActivityInstance;
import org.camunda.bpm.engine.history.HistoricTaskInstance;
import org.camunda.bpm.engine.history.HistoricVariableInstance;
import org.camunda.bpm.engine.identity.Group;
import org.camunda.bpm.engine.repository.Deployment;
import org.camunda.bpm.engine.repository.DeploymentBuilder;
import org.camunda.bpm.engine.repository.ProcessDefinition;
import org.camunda.bpm.engine.repository.ProcessDefinitionQuery;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.camunda.bpm.engine.runtime.ProcessInstanceModificationBuilder;
import org.camunda.bpm.engine.task.Comment;
import org.camunda.bpm.engine.task.IdentityLink;
import org.camunda.bpm.engine.task.Task;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Camunda 7.24 原生 Java API 适配器（进程内直调，无 HTTP 转发）。
 */
@Component
public class OpenEngineAdapter {
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    public record DefInfo(String id, String key, String name, int version) {
    }

    public record StartedInfo(String processInstanceId, String definitionId, String processName) {
    }

    public record DeployInfo(String deploymentId, String definitionId, int version) {
    }

    private final RepositoryService repositoryService;
    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final HistoryService historyService;
    private final IdentityService identityService;

    public OpenEngineAdapter(RepositoryService repositoryService, RuntimeService runtimeService,
                             TaskService taskService, HistoryService historyService, IdentityService identityService) {
        this.repositoryService = repositoryService;
        this.runtimeService = runtimeService;
        this.taskService = taskService;
        this.historyService = historyService;
        this.identityService = identityService;
    }

    public String engineName() {
        return "camunda";
    }

    public DefInfo latestActiveDef(String processKey) {
        return latestActiveDef(processKey, null);
    }

    public DefInfo latestActiveDef(String processKey, String tenantId) {
        ProcessDefinitionQuery q = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(processKey).active().latestVersion();
        if (tenantId == null || tenantId.isBlank()) q.withoutTenantId();
        else q.tenantIdIn(tenantId.trim());
        ProcessDefinition d = q.singleResult();
        if (d == null) return null;
        return new DefInfo(d.getId(), d.getKey(), d.getName() == null ? d.getKey() : d.getName(), d.getVersion());
    }

    /**
     * 原生 Java API 部署（绕过 Camunda 7.24 REST multipart 不支持 tenantId 的缺陷）。
     */
    public DeployInfo deploy(String name, String tenantId, String resourceName, String xml) {
        String res = (resourceName == null || resourceName.isBlank()) ? "process.bpmn20.xml" : resourceName.trim();
        DeploymentBuilder b = repositoryService.createDeployment()
                .name((name == null || name.isBlank()) ? res : name.trim())
                .addString(res, xml);
        if (tenantId != null && !tenantId.isBlank()) b.tenantId(tenantId.trim());
        Deployment dep = b.deploy();
        List<ProcessDefinition> defs = repositoryService.createProcessDefinitionQuery()
                .deploymentId(dep.getId()).list();
        if (defs.isEmpty()) throw new BizException("部署成功但未解析到流程定义");
        ProcessDefinition d = defs.get(0);
        return new DeployInfo(dep.getId(), d.getId(), d.getVersion());
    }

    public String modelXml(String definitionId) {
        try (InputStream in = repositoryService.getProcessModel(definitionId)) {
            if (in == null) throw new BizException("找不到流程定义 XML: " + definitionId);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("读取流程定义 XML 失败: " + e.getMessage());
        }
    }

    public StartedInfo startProcess(String definitionId, String businessKey, Map<String, Object> variables) {
        ProcessInstance pi = runtimeService.startProcessInstanceById(definitionId, businessKey, variables == null ? Map.of() : variables);
        ProcessDefinition d = repositoryService.getProcessDefinition(definitionId);
        return new StartedInfo(pi.getId(), definitionId, d != null && d.getName() != null ? d.getName() : (d != null ? d.getKey() : definitionId));
    }

    public boolean isInstanceRunning(String pid) {
        return runtimeService.createProcessInstanceQuery().processInstanceId(pid).count() > 0;
    }

    public void deleteInstance(String pid, String reason) {
        runtimeService.deleteProcessInstance(pid, reason == null ? "" : reason);
    }

    public Map<String, Object> runtimeVariables(String pid) {
        Map<String, Object> m = runtimeService.getVariables(pid);
        return m == null ? new LinkedHashMap<>() : new LinkedHashMap<>(m);
    }

    public void setVariables(String pid, Map<String, Object> variables) {
        if (variables != null && !variables.isEmpty()) runtimeService.setVariables(pid, variables);
    }

    public Map<String, Object> historyVariables(String pid) {
        List<HistoricVariableInstance> list = historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(pid).list();
        Map<String, Object> out = new LinkedHashMap<>();
        for (HistoricVariableInstance v : list) out.put(v.getName(), v.getValue());
        return out;
    }

    public List<Map<String, Object>> tasksOfInstance(String pid) {
        return taskService.createTaskQuery().processInstanceId(pid).orderByTaskCreateTime().asc().list()
                .stream().map(OpenEngineAdapter::toTaskMap).toList();
    }

    public Map<String, Object> task(String taskId) {
        Task t = taskService.createTaskQuery().taskId(taskId).singleResult();
        return t == null ? null : toTaskMap(t);
    }

    public List<Map<String, Object>> todoTasks(String operator, List<String> groups) {
        Map<String, Map<String, Object>> byId = new LinkedHashMap<>();
        for (Task t : taskService.createTaskQuery().taskAssignee(operator).list()) byId.put(t.getId(), toTaskMap(t));
        for (Task t : taskService.createTaskQuery().taskCandidateUser(operator).list())
            byId.putIfAbsent(t.getId(), toTaskMap(t));
        if (groups != null && !groups.isEmpty()) {
            for (Task t : taskService.createTaskQuery().taskCandidateGroupIn(groups).list())
                byId.putIfAbsent(t.getId(), toTaskMap(t));
        }
        List<Map<String, Object>> out = new ArrayList<>(byId.values());
        out.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.getOrDefault("createTime", ""))).reversed());
        return out;
    }

    public List<Map<String, Object>> doneTasks(String operator, int limit) {
        List<HistoricTaskInstance> list = historyService.createHistoricTaskInstanceQuery()
                .taskAssignee(operator).finished().orderByHistoricTaskInstanceEndTime().desc().listPage(0, limit);
        List<Map<String, Object>> out = new ArrayList<>();
        for (HistoricTaskInstance t : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("taskId", t.getId());
            m.put("name", t.getName());
            m.put("taskDefinitionKey", t.getTaskDefinitionKey());
            m.put("assignee", t.getAssignee());
            m.put("processInstanceId", t.getProcessInstanceId());
            m.put("startTime", fmt(t.getStartTime()));
            m.put("endTime", fmt(t.getEndTime()));
            out.add(m);
        }
        return out;
    }

    public void claim(String taskId, String user) {
        taskService.claim(taskId, user);
    }

    public void unclaim(String taskId) {
        taskService.setAssignee(taskId, null);
    }

    public void setAssignee(String taskId, String user) {
        taskService.setAssignee(taskId, user);
    }

    public void delegate(String taskId, String toUser) {
        taskService.delegateTask(taskId, toUser);
    }

    public void resolve(String taskId) {
        taskService.resolveTask(taskId);
    }

    public void complete(String taskId, String operator, Map<String, Object> variables) {
        identityService.setAuthenticatedUserId(operator);
        try {
            if (variables == null || variables.isEmpty()) taskService.complete(taskId);
            else taskService.complete(taskId, variables);
        } finally {
            identityService.clearAuthentication();
        }
    }

    public void addComment(String taskId, String pid, String type, String message, String operator) {
        if (message == null || message.isBlank()) return;
        identityService.setAuthenticatedUserId(operator);
        try {
            taskService.createComment(taskId, pid, (type == null ? "" : "[" + type + "] ") + message);
        } finally {
            identityService.clearAuthentication();
        }
    }

    public String createSubTask(String name, String assignee, String parentTaskId, String description) {
        Task sub = taskService.newTask();
        sub.setName(name);
        sub.setAssignee(assignee);
        sub.setParentTaskId(parentTaskId);
        sub.setDescription(description);
        taskService.saveTask(sub);
        return sub.getId();
    }

    public void deleteTask(String taskId) {
        taskService.deleteTask(taskId, true);
    }

    public void moveActivityState(String pid, List<String> cancelActivityIds, String targetActivityId) {
        ProcessInstanceModificationBuilder b = runtimeService.createProcessInstanceModification(pid);
        for (String k : cancelActivityIds) b.cancelAllForActivity(k);
        b.startBeforeActivity(targetActivityId).execute();
    }

    public List<Map<String, Object>> activityTrace(String pid) {
        List<HistoricActivityInstance> list = historyService.createHistoricActivityInstanceQuery()
                .processInstanceId(pid).orderByHistoricActivityInstanceStartTime().asc().list();
        List<Map<String, Object>> out = new ArrayList<>();
        for (HistoricActivityInstance a : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("activityId", a.getActivityId());
            m.put("activityName", a.getActivityName());
            m.put("activityType", a.getActivityType());
            m.put("assignee", a.getAssignee());
            m.put("startTime", fmt(a.getStartTime()));
            m.put("endTime", fmt(a.getEndTime()));
            m.put("durationInMillis", a.getDurationInMillis() == null ? 0L : a.getDurationInMillis());
            m.put("taskId", a.getTaskId());
            out.add(m);
        }
        return out;
    }

    public List<Map<String, Object>> comments(String pid) {
        List<Comment> list = taskService.getProcessInstanceComments(pid);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Comment c : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", "comment");
            m.put("message", c.getFullMessage());
            m.put("user", c.getUserId());
            m.put("time", fmt(c.getTime()));
            out.add(m);
        }
        return out;
    }

    public boolean userExists(String username) {
        return identityService.createUserQuery().userId(username).count() > 0;
    }

    public List<String> userGroups(String username) {
        return identityService.createGroupQuery().groupMember(username).list().stream().map(Group::getId).toList();
    }

    public List<String> taskCandidateUsers(String taskId) {
        Set<String> users = new LinkedHashSet<>();
        for (IdentityLink l : taskService.getIdentityLinksForTask(taskId)) {
            if (l.getUserId() != null) users.add(l.getUserId());
            if (l.getGroupId() != null) {
                identityService.createUserQuery().memberOfGroup(l.getGroupId()).list()
                        .forEach(u -> users.add(u.getId()));
            }
        }
        return new ArrayList<>(users);
    }

    /**
     * 统计用户当前名下未办结任务数（用于全量同步停用告警）。
     */
    public long countOpenTasksOfUser(String username) {
        if (username == null || username.isBlank()) return 0L;
        return taskService.createTaskQuery().taskAssignee(username).count();
    }

    /**
     * 判断用户是否参与过该流程实例（在办指派/候选，或历史办理过任一任务）。
     */
    public boolean isUserParticipant(String pid, String username, List<String> groups) {
        if (pid == null || username == null || username.isBlank()) return false;
        if (taskService.createTaskQuery().processInstanceId(pid).taskAssignee(username).count() > 0) return true;
        if (taskService.createTaskQuery().processInstanceId(pid).taskCandidateUser(username).count() > 0) return true;
        if (groups != null && !groups.isEmpty()
                && taskService.createTaskQuery().processInstanceId(pid).taskCandidateGroupIn(groups).count() > 0) {
            return true;
        }
        return historyService.createHistoricTaskInstanceQuery().processInstanceId(pid).taskAssignee(username).count() > 0;
    }

    /**
     * 单向投影人员至 Camunda 原生 {@code ACT_ID_USER}。
     */
    public void syncNativeUser(String username, String nickname, String email) {
        String targetName = nickname == null ? username : nickname;
        org.camunda.bpm.engine.identity.User u = identityService.createUserQuery().userId(username).singleResult();
        if (u != null) {
            boolean sameName = targetName.equals(u.getFirstName());
            boolean sameEmail = (email == null) || email.equals(u.getEmail());
            if (sameName && sameEmail) return;
        } else {
            u = identityService.newUser(username);
        }
        u.setFirstName(targetName);
        u.setLastName("");
        if (email != null) u.setEmail(email);
        identityService.saveUser(u);
    }

    /**
     * 单向投影角色至 Camunda 原生 {@code ACT_ID_GROUP}。
     */
    public void syncNativeGroup(String groupId, String name) {
        String targetName = name == null ? groupId : name;
        Group g = identityService.createGroupQuery().groupId(groupId).singleResult();
        if (g != null && targetName.equals(g.getName())) return;
        if (g == null) g = identityService.newGroup(groupId);
        g.setName(targetName);
        g.setType("WORKFLOW");
        identityService.saveGroup(g);
    }

    /**
     * 对齐用户在 Camunda 原生 {@code ACT_ID_MEMBERSHIP} 中的角色组关系。
     */
    public void syncNativeUserMemberships(String username, List<String> targetGroups) {
        Set<String> target = new LinkedHashSet<>(targetGroups == null ? List.of() : targetGroups);
        List<String> current = userGroups(username);
        for (String cur : current) {
            if (!target.contains(cur)) {
                try {
                    identityService.deleteMembership(username, cur);
                } catch (Exception ignored) {
                }
            }
        }
        for (String g : target) {
            if (!current.contains(g)) {
                try {
                    identityService.createMembership(username, g);
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static Map<String, Object> toTaskMap(Task t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("taskId", t.getId());
        m.put("name", t.getName());
        m.put("taskDefinitionKey", t.getTaskDefinitionKey());
        m.put("assignee", t.getAssignee());
        m.put("processInstanceId", t.getProcessInstanceId());
        m.put("processDefinitionId", t.getProcessDefinitionId());
        m.put("parentTaskId", t.getParentTaskId());
        m.put("createTime", fmt(t.getCreateTime()));
        return m;
    }

    private static String fmt(Date d) {
        return d == null ? null : ISO.format(d.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime());
    }
}
