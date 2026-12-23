package cn.axuu.flowkit.flowable.open.security;

import cn.axuu.flowkit.flowable.common.BizException;

/**
 * 一次开放调用的授权上下文。
 */
public final class OpenContext {
    private static final ThreadLocal<OpenContext> CUR = new ThreadLocal<>();

    public final long grantId;
    public final String systemCode;
    public final String env;
    public final String tenantId;
    public final OpenOrgMode orgMode;
    public final String callbackUrl;
    public final String client;
    public final String operator;
    public final String action;
    public String businessKey;
    public String errorMsg;

    private OpenContext(long grantId, String systemCode, String env, String tenantId, OpenOrgMode orgMode,
                        String callbackUrl, String client, String operator, String action) {
        this.grantId = grantId;
        this.systemCode = systemCode;
        this.env = env;
        this.tenantId = (tenantId == null || tenantId.isBlank()) ? null : tenantId.trim();
        this.orgMode = orgMode == null ? OpenOrgMode.PUBLIC_OA : orgMode;
        this.callbackUrl = callbackUrl;
        this.client = client;
        this.operator = operator;
        this.action = action;
    }

    public boolean isSelfManagedOrg() {
        return orgMode.isSelfManaged();
    }

    public static void set(long grantId, String systemCode, String env, String tenantId, OpenOrgMode orgMode,
                           String callbackUrl, String client, String operator, String action) {
        CUR.set(new OpenContext(grantId, systemCode, env, tenantId, orgMode, callbackUrl, client, operator, action));
    }

    public static void set(long grantId, String systemCode, String env, String tenantId, String callbackUrl,
                           String client, String operator, String action) {
        set(grantId, systemCode, env, tenantId, OpenOrgMode.PUBLIC_OA, callbackUrl, client, operator, action);
    }

    public static OpenContext get() {
        OpenContext c = CUR.get();
        if (c == null) throw new BizException("缺少开放调用上下文");
        return c;
    }

    public static OpenContext peek() {
        return CUR.get();
    }

    public static void markBusinessKey(String bk) {
        OpenContext c = CUR.get();
        if (c != null && bk != null && !bk.isBlank()) c.businessKey = bk;
    }

    public static void markError(String err) {
        OpenContext c = CUR.get();
        if (c != null && err != null && !err.isBlank()) c.errorMsg = err;
    }

    public static void clear() {
        CUR.remove();
    }
}
