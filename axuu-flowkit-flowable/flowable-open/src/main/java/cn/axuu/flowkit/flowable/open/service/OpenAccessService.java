package cn.axuu.flowkit.flowable.open.service;

import cn.axuu.flowkit.flowable.open.engine.OpenEngineAdapter;
import cn.axuu.flowkit.flowable.open.org.OpenOrgRouter;
import cn.axuu.flowkit.flowable.open.security.OpenOrgMode;
import cn.axuu.flowkit.flowable.open.security.OpenScopes;
import cn.axuu.flowkit.flowable.open.store.OpenStore;

import cn.axuu.flowkit.flowable.common.BizException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 接入申请、审批结算、发码回调与授权码鉴权（独立运行于当前引擎）。 */
@Service
public class OpenAccessService {
    private static final Logger log = LoggerFactory.getLogger(OpenAccessService.class);

    private final OpenStore store;
    private final OpenEngineAdapter engine;
    private final OpenOrgRouter orgRouter;
    private final ObjectMapper json;
    private final RestClient http;
    private OpenAccessService self;

    @Value("${flowkit.open.strict-identity:false}")
    private boolean strictIdentity;

    @Value("${flowkit.open.access-process-key:}")
    private volatile String accessProcessKey;

    private volatile String accessProcessRemark;
    private volatile String accessProcessSource;
    private volatile LocalDateTime accessProcessUpdatedAt;

    public OpenAccessService(OpenStore store, OpenEngineAdapter engine, OpenOrgRouter orgRouter, ObjectMapper json) {
        this.store = store;
        this.engine = engine;
        this.orgRouter = orgRouter;
        this.json = json;
        this.http = buildHttp();
    }

    @Autowired
    public void setSelf(@Lazy OpenAccessService self) { this.self = self; }

    static RestClient buildHttp() {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(5));
        rf.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(rf).build();
    }

    @Transactional
    public Map<String, Object> submit(Map<String, Object> body) {
        String systemCode = req(body, "systemCode");
        String systemName = req(body, "systemName");
        String reason = req(body, "reason");
        String owner = req(body, "owner");
        String env = req(body, "env");
        String clients = joinList(body.get("clients"), OpenScopes.CLIENTS, "端");
        String actions = joinList(body.get("actions"), OpenScopes.ALL, "动作");
        String callback = str(body.get("callbackUrl"));
        String tenantId = str(body.get("tenantId"));
        OpenOrgMode orgMode = OpenOrgMode.parseStrict(body.get("orgMode"));
        if (orgMode.isSelfManaged()) {
            if (systemCode.length() > 32) {
                throw new BizException("自维护组织（orgMode=SELF_MANAGED）时 systemCode 将作为租户 ID，长度不能超过 32");
            }
            if (tenantId != null && !tenantId.equals(systemCode)) {
                throw new BizException("自维护组织（orgMode=SELF_MANAGED）时必须绑定 tenantId=systemCode（" + systemCode + "），不可指定其他租户");
            }
            tenantId = systemCode;
            actions = ensureActions(actions, OpenScopes.ORG_SYNC, OpenScopes.ORG_QUERY);
        } else {
            if (hasScope(actions, OpenScopes.ORG_SYNC)) {
                throw new BizException("使用公司公共人事 OA（orgMode=PUBLIC_OA）时不允许申请 org:sync 写权限；如需自维护请指定 orgMode=SELF_MANAGED");
            }
            if (tenantId != null && tenantId.length() > 32) {
                throw new BizException("tenantId 长度不能超过 32");
            }
        }
        if (callback != null && !(callback.startsWith("http://") || callback.startsWith("https://"))) {
            throw new BizException("callbackUrl 只能是 http 或 https");
        }
        if (!OpenScopes.ENVS.contains(env)) throw new BizException("env 只能是 dev/test/prod");
        if (strictIdentity) validateApplicationOwner(owner, tenantId, orgMode);
        if (store.countPendingApply(systemCode, env) > 0) {
            throw new BizException("该系统在此环境已有审批中的申请");
        }
        String processKey = str(this.accessProcessKey);
        if (processKey == null) {
            throw new BizException("尚未配置接入审批流程，请配置 flowkit.open.access-process-key 或在管理端绑定");
        }
        OpenEngineAdapter.DefInfo def = engine.latestActiveDef(processKey);
        if (def == null) throw new BizException("接入审批流程未发布或已挂起: " + processKey);

        String applyNo = "ACCESS-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        long applyId = store.insertApply(applyNo, systemCode, systemName, clients, actions, reason, owner, callback, env, tenantId, orgMode.name(), def.id());

        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("applyNo", applyNo);
        vars.put("systemCode", systemCode);
        vars.put("systemName", systemName);
        vars.put("clients", clients);
        vars.put("actions", actions);
        vars.put("reason", reason);
        vars.put("owner", owner);
        vars.put("env", env);
        vars.put("tenantId", tenantId == null ? "" : tenantId);
        vars.put("orgMode", orgMode.name());
        vars.put("callbackUrl", callback == null ? "" : callback);
        vars.put("_flowkit_start_by", owner);
        OpenEngineAdapter.StartedInfo started = engine.startProcess(def.id(), applyNo, vars);
        store.updateApplyPid(applyId, started.processInstanceId());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("applyNo", applyNo);
        out.put("status", "PENDING");
        out.put("orgMode", orgMode.name());
        out.put("tenantId", tenantId == null ? "" : tenantId);
        out.put("processInstanceId", started.processInstanceId());
        return out;
    }

    public Map<String, Object> statusOf(String applyNo) {
        Map<String, Object> a = store.findApplyByNo(applyNo);
        if (a == null) throw new BizException("申请不存在");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("applyNo", a.get("applyNo"));
        out.put("status", a.get("status"));
        out.put("systemCode", a.get("systemCode"));
        out.put("env", a.get("env"));
        out.put("tenantId", a.get("tenantId"));
        out.put("orgMode", OpenOrgMode.fromStored(a.get("orgMode")).name());
        out.put("decidedAt", a.get("decidedAt"));
        return out;
    }

    public Map<String, Object> binding() {
        String pk = str(this.accessProcessKey);
        if (pk == null) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("processKey", pk);
        out.put("remark", this.accessProcessRemark);
        out.put("source", this.accessProcessSource == null ? "config" : this.accessProcessSource);
        out.put("updatedAt", this.accessProcessUpdatedAt == null ? null : this.accessProcessUpdatedAt.toString());
        return out;
    }

    public Map<String, Object> saveBinding(String processKey, String remark) {
        if (processKey == null || processKey.isBlank()) throw new BizException("流程标识必填");
        String pk = processKey.trim();
        if (engine.latestActiveDef(pk) == null) throw new BizException("该流程尚未发布或已挂起: " + pk);
        this.accessProcessKey = pk;
        this.accessProcessRemark = str(remark);
        this.accessProcessSource = "runtime";
        this.accessProcessUpdatedAt = LocalDateTime.now();
        return binding();
    }

    public Map<String, Object> page(int page, int size, String status, String systemCode, String env, String tenantId) {
        return store.pageApplies(page, size, status, systemCode, env, tenantId);
    }

    @Transactional
    public void revoke(long applyId) {
        Map<String, Object> a = store.findApplyById(applyId);
        if (a == null || a.get("grantId") == null) throw new BizException("没有可吊销的授权");
        store.revokeGrant(((Number) a.get("grantId")).longValue());
    }

    @Transactional
    public void markDelivered(long applyId) {
        Map<String, Object> a = store.findApplyById(applyId);
        if (a == null || a.get("grantId") == null) throw new BizException("申请不存在");
        store.clearGrantPlain(((Number) a.get("grantId")).longValue());
    }

    public void retryCallback(long applyId) {
        Map<String, Object> a = store.findApplyById(applyId);
        if (a == null) throw new BizException("申请不存在");
        if ("PENDING".equals(a.get("status"))) throw new BizException("审批尚未结束，暂无需回调");
        if (str(a.get("callbackUrl")) == null) throw new BizException("该申请未配置回调地址");
        deliver(a);
    }

    public Map<String, Object> authorize(String code, String client, String operator, String action) {
        if (code == null || !code.startsWith("fk_") || code.split("_").length < 3) {
            throw new BizException("授权码无效");
        }
        String prefix = code.split("_")[1];
        Map<String, Object> g = store.findGrantByPrefix(prefix);
        if (g == null || ((Number) g.get("status")).intValue() != 1) throw new BizException("授权码无效或已吊销");
        String expStr = str(g.get("expiresAt"));
        if (expStr != null && LocalDateTime.parse(expStr).isBefore(LocalDateTime.now())) throw new BizException("授权码已过期");
        if (!sha256(code).equals(g.get("codeHash"))) throw new BizException("授权码无效");
        if (client == null || !containsCsv(str(g.get("clients")), client) || !OpenScopes.CLIENTS.contains(client)) {
            throw new BizException("该授权码不包含端 " + client);
        }
        if (action == null || !containsCsv(str(g.get("actions")), action)) {
            throw new BizException("该授权码不包含动作 " + action);
        }
        if (operator == null || operator.isBlank()) throw new BizException("缺少操作人");
        if (strictIdentity) {
            String tenantId = str(g.get("tenantId"));
            OpenOrgMode orgMode = OpenOrgMode.fromStored(g.get("orgMode"));
            validateIdentity(operator.trim(), tenantId, orgMode, "开放调用操作人校验");
        }
        return g;
    }

    /** 申请提交时 SELF_MANAGED 组织尚未同步，负责人仍按引擎既有账号校验；PUBLIC_OA 则直接查公共 OA。 */
    private void validateApplicationOwner(String owner, String tenantId, OpenOrgMode orgMode) {
        if (orgMode.isPublicOa() && orgRouter.isManaged()) {
            orgRouter.resolve(tenantId, orgMode).assertUserValid(tenantId, owner, "接入申请负责人校验");
        } else if (!engine.userExists(owner)) {
            throw new BizException("负责人不存在: " + owner);
        }
    }

    private void validateIdentity(String username, String tenantId, OpenOrgMode orgMode, String scene) {
        if (orgRouter.isManaged()) {
            orgRouter.resolve(tenantId, orgMode).assertUserValid(tenantId, username, scene);
        } else if (!engine.userExists(username)) {
            throw new BizException(scene + "：用户不存在 [" + username + "]");
        }
    }

    public void settlePending() {
        for (Map<String, Object> row : store.listPendingApplies(30)) {
            try {
                self.settleOne(((Number) row.get("id")).longValue());
            } catch (Exception e) {
                log.warn("接入申请结算跳过 {}: {}", row.get("applyNo"), e.getMessage());
            }
        }
        for (Map<String, Object> row : store.listRetryableApplies(20)) {
            deliver(row);
        }
    }

    @Transactional
    public void settleOne(long id) {
        Map<String, Object> a = store.findApplyById(id);
        if (a == null || !"PENDING".equals(a.get("status"))) return;
        String pid = str(a.get("processInstanceId"));
        if (pid == null) return;
        String created = str(a.get("createdAt"));
        if (created != null && LocalDateTime.parse(created).isAfter(LocalDateTime.now().minusSeconds(20))) return;
        if (engine.isInstanceRunning(pid)) return;

        Boolean pass = extractApproved(engine.historyVariables(pid));
        Long grantId = null;
        String status;
        if (Boolean.TRUE.equals(pass)) {
            String prefix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            String secret = UUID.randomUUID().toString().replace("-", "");
            String code = "fk_" + prefix + "_" + secret;
            grantId = store.insertGrant(id, str(a.get("systemCode")), str(a.get("env")), str(a.get("tenantId")),
                    OpenOrgMode.fromStored(a.get("orgMode")).name(),
                    str(a.get("clients")), str(a.get("actions")), str(a.get("callbackUrl")),
                    prefix, sha256(code), code, LocalDateTime.now().plusDays(365));
            status = "APPROVED";
        } else {
            status = "REJECTED";
        }
        String cbStatus = str(a.get("callbackUrl")) == null ? "NONE" : null;
        store.settleApply(id, status, grantId, cbStatus);
    }

    private void deliver(Map<String, Object> a) {
        long id = ((Number) a.get("id")).longValue();
        String url = str(a.get("callbackUrl"));
        int retries = a.get("callbackRetries") == null ? 0 : ((Number) a.get("callbackRetries")).intValue();
        if (url == null) {
            store.updateApplyCallback(id, "NONE", retries, null);
            return;
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("applyNo", a.get("applyNo"));
            body.put("status", a.get("status"));
            body.put("systemCode", a.get("systemCode"));
            body.put("env", a.get("env"));
            if (a.get("tenantId") != null) body.put("tenantId", a.get("tenantId"));
            body.put("orgMode", OpenOrgMode.fromStored(a.get("orgMode")).name());
            if ("APPROVED".equals(a.get("status")) && str(a.get("plainCode")) != null) {
                body.put("authCode", a.get("plainCode"));
            }
            http.post().uri(url).contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(body)).retrieve().toBodilessEntity();
            store.updateApplyCallback(id, "OK", retries, null);
            if (a.get("grantId") != null) store.clearGrantPlain(((Number) a.get("grantId")).longValue());
        } catch (Exception e) {
            String msg = e.getMessage() == null ? "callback failed" : e.getMessage();
            store.updateApplyCallback(id, "FAIL", retries + 1, OpenStore.trunc(msg, 250));
            log.warn("接入回调失败 {}: {}", a.get("applyNo"), msg);
        }
    }

    private static boolean hasScope(String csv, String scope) {
        if (csv == null || scope == null) return false;
        for (String s : csv.split(",")) {
            if (scope.equals(s.trim())) return true;
        }
        return false;
    }

    private static String ensureActions(String csv, String... required) {
        Set<String> set = new LinkedHashSet<>();
        if (csv != null) {
            for (String s : csv.split(",")) {
                if (!s.isBlank()) set.add(s.trim());
            }
        }
        for (String r : required) set.add(r);
        return String.join(",", set);
    }

    static Boolean extractApproved(Map<String, Object> vars) {
        if (vars == null || !vars.containsKey("approved")) return null;
        Object v = vars.get("approved");
        if (v == null) return false;
        if (v instanceof Boolean b) return b;
        String raw = String.valueOf(v).trim();
        String s = raw.toLowerCase();
        return "true".equals(s) || "1".equals(s) || "yes".equals(s) || "通过".equals(raw);
    }

    static boolean containsCsv(String csv, String item) {
        if (csv == null || item == null) return false;
        return Arrays.stream(csv.split(",")).map(String::trim).anyMatch(item::equals);
    }

    static String sha256(String raw) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { throw new BizException("摘要失败"); }
    }

    private static String joinList(Object raw, Set<String> allow, String label) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) throw new BizException(label + "不能为空");
        Set<String> out = new LinkedHashSet<>();
        for (Object o : list) {
            String s = String.valueOf(o).trim();
            if (!allow.contains(s)) throw new BizException(label + "不支持: " + s);
            out.add(s);
        }
        return String.join(",", out);
    }

    private static String req(Map<String, Object> body, String key) {
        String v = str(body == null ? null : body.get(key));
        if (v == null) throw new BizException(key + " 必填");
        return v;
    }

    private static String str(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }
}
