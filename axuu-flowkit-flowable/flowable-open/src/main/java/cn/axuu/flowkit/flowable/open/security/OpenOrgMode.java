package cn.axuu.flowkit.flowable.open.security;

import cn.axuu.flowkit.flowable.common.BizException;

import java.util.Locale;

/**
 * 外部接入应用的组织架构与人员数据源模式。
 * <ul>
 *   <li>{@link #PUBLIC_OA}（默认）：复用公司公共人事 OA 系统，不在引擎内建 {@code open_org_*} 表中维护该应用人员，
 *       禁止申请 {@code org:sync}。</li>
 *   <li>{@link #SELF_MANAGED}：接入系统在引擎内建 {@code open_org_*} 表中独立维护组织、人员、角色与数据权限，
 *       接入时强制绑定 {@code tenantId = systemCode} 并自动开通 {@code org:sync}/{@code org:query}。</li>
 * </ul>
 */
public enum OpenOrgMode {
    PUBLIC_OA,
    SELF_MANAGED;

    public boolean isSelfManaged() {
        return this == SELF_MANAGED;
    }

    public boolean isPublicOa() {
        return this == PUBLIC_OA;
    }

    /** 用于数据库字段或流程变量回读（空值或未知值默认回退 {@link #PUBLIC_OA}）。 */
    public static OpenOrgMode fromStored(Object raw) {
        if (raw == null) return PUBLIC_OA;
        if (raw instanceof OpenOrgMode m) return m;
        String s = String.valueOf(raw).trim().toUpperCase(Locale.ROOT);
        if ("SELF_MANAGED".equals(s)) return SELF_MANAGED;
        return PUBLIC_OA;
    }

    /** 用于对外 HTTP 入参严格校验（空值默认 {@link #PUBLIC_OA}，非法值抛出业务异常）。 */
    public static OpenOrgMode parseStrict(Object raw) {
        if (raw == null) return PUBLIC_OA;
        if (raw instanceof OpenOrgMode m) return m;
        String s = String.valueOf(raw).trim().toUpperCase(Locale.ROOT);
        if (s.isEmpty()) return PUBLIC_OA;
        try {
            return OpenOrgMode.valueOf(s);
        } catch (IllegalArgumentException e) {
            throw new BizException("orgMode 仅支持 PUBLIC_OA / SELF_MANAGED，当前值: " + raw);
        }
    }
}
