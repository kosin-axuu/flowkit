package cn.axuu.flowkit.admin.common;

/**
 * admin 侧常量唯一出处（对齐引擎应用的 Constants 惯例；REST 基址在 AdminProperties，不写死）。
 */
public final class Constants {
    private Constants() {
    }

    public static final String ENGINE_CAMUNDA = "camunda";
    public static final String ENGINE_FLOWABLE = "flowable";

    public static final String MODEL_DRAFT = "DRAFT";
    public static final String MODEL_DEPLOYED = "DEPLOYED";
    public static final String MODEL_OFFLINE = "OFFLINE";

    /**
     * 表单类型：NORMAL=平台动态表单；CUSTOM=远程业务适配器（ADR-0018）
     */
    public static final String FORM_NORMAL = "NORMAL";
    public static final String FORM_CUSTOM = "CUSTOM";

    public static final Integer STATUS_ENABLED = 1;
    public static final Integer STATUS_DISABLED = 0;

    /**
     * 引擎侧部门候选组 id 前缀：dept-<deptCode>
     */
    public static final String GROUP_DEPT_PREFIX = "dept-";

    /**
     * 超管角色码：授予通配权限 *:*:*
     */
    public static final String ROLE_SUPER_ADMIN = "super_admin";
    public static final String PERM_WILDCARD = "*:*:*";
}