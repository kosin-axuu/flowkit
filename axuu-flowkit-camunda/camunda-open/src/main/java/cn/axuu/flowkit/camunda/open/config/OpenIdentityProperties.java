package cn.axuu.flowkit.camunda.open.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 引擎自治组织/人员/角色/数据权限配置属性（{@code flowkit.open.identity.*}）。
 * <p>
 * 默认 {@code mode=external}，不强制校验组织，业务方可由调用方自行决定节点处理人；
 * 设为 {@code mode=managed} 时启用处理人校验、数据权限过滤与组织解析，并按接入申请的 {@code orgMode}
 * 路由到本地 {@code open_org_*}（SELF_MANAGED）或公共人事 OA（PUBLIC_OA）。
 */
@Component
@ConfigurationProperties(prefix = "flowkit.open.identity")
public class OpenIdentityProperties {
    public static final String MODE_EXTERNAL = "external";
    public static final String MODE_MANAGED = "managed";

    public static final String POLICY_REJECT = "REJECT";
    public static final String POLICY_LEADER = "LEADER";
    public static final String POLICY_UNASSIGNED = "UNASSIGNED";

    /** 总校验开关：{@code external}（不校验，默认）或 {@code managed}（按 orgMode 路由组织目录并校验）。 */
    private String mode = MODE_EXTERNAL;

    /**
     * {@code managed} 模式下发起流程时是否预校验传入处理人（{@code nodeAssignees} 与 BPMN 变量）。
     */
    private boolean validateOnStart = true;

    /**
     * {@code managed} 模式下任务创建时是否二次校验处理人有效性（覆盖动态下一节点及中途停用）。
     */
    private boolean validateOnTask = true;

    /**
     * 运行期任务到达时若处理人无效/停用的兜底策略：{@code REJECT} / {@code LEADER} / {@code UNASSIGNED}。
     */
    private String invalidAssigneePolicy = POLICY_REJECT;

    /**
     * 同步/保存组织数据时是否自动单向投影至本引擎原生 {@code ACT_ID_*} 表。
     */
    private boolean syncNativeIdentity = true;

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        if (mode == null || mode.isBlank()) {
            this.mode = MODE_EXTERNAL;
            return;
        }
        String norm = mode.trim().toLowerCase(Locale.ROOT);
        if (!MODE_EXTERNAL.equals(norm) && !MODE_MANAGED.equals(norm)) {
            throw new IllegalArgumentException("flowkit.open.identity.mode 仅支持 external 或 managed，当前值: " + mode);
        }
        this.mode = norm;
    }

    public boolean isManaged() {
        return MODE_MANAGED.equals(this.mode);
    }

    public boolean isValidateOnStart() {
        return validateOnStart;
    }

    public void setValidateOnStart(boolean validateOnStart) {
        this.validateOnStart = validateOnStart;
    }

    public boolean isValidateOnTask() {
        return validateOnTask;
    }

    public void setValidateOnTask(boolean validateOnTask) {
        this.validateOnTask = validateOnTask;
    }

    public String getInvalidAssigneePolicy() {
        return invalidAssigneePolicy;
    }

    public void setInvalidAssigneePolicy(String invalidAssigneePolicy) {
        if (invalidAssigneePolicy == null || invalidAssigneePolicy.isBlank()) {
            this.invalidAssigneePolicy = POLICY_REJECT;
            return;
        }
        String norm = invalidAssigneePolicy.trim().toUpperCase(Locale.ROOT);
        if (!POLICY_REJECT.equals(norm) && !POLICY_LEADER.equals(norm) && !POLICY_UNASSIGNED.equals(norm)) {
            throw new IllegalArgumentException(
                    "flowkit.open.identity.invalid-assignee-policy 仅支持 REJECT/LEADER/UNASSIGNED，当前值: " + invalidAssigneePolicy);
        }
        this.invalidAssigneePolicy = norm;
    }

    public boolean isSyncNativeIdentity() {
        return syncNativeIdentity;
    }

    public void setSyncNativeIdentity(boolean syncNativeIdentity) {
        this.syncNativeIdentity = syncNativeIdentity;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", mode);
        m.put("managed", isManaged());
        m.put("validateOnStart", validateOnStart);
        m.put("validateOnTask", validateOnTask);
        m.put("invalidAssigneePolicy", invalidAssigneePolicy);
        m.put("syncNativeIdentity", syncNativeIdentity);
        return m;
    }
}
