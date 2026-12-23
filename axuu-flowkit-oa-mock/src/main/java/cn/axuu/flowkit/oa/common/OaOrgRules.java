package cn.axuu.flowkit.oa.common;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class OaOrgRules {
    private OaOrgRules() {}

    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{1,63}$");
    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,63}$");
    public static final Set<String> DATA_SCOPES = Set.of("ALL", "DEPT_AND_CHILD", "DEPT_ONLY", "CUSTOM_DEPT", "SELF");

    public static String code(String raw, String label) {
        String v = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!CODE.matcher(v).matches()) throw new BizException(label + "仅支持字母数字_-，长度 2-64: " + raw);
        return v;
    }

    public static String username(String raw) {
        String v = raw == null ? "" : raw.trim();
        if (!USERNAME.matcher(v).matches()) throw new BizException("username 须以字母开头，仅含字母数字_-，长度 2-64");
        return v;
    }

    /** 接受引擎侧常用别名：DEPT -> DEPT_ONLY，CUSTOM -> CUSTOM_DEPT。 */
    public static String dataScope(String raw) {
        String v = raw == null || raw.isBlank() ? "SELF" : raw.trim().toUpperCase(Locale.ROOT);
        if ("DEPT".equals(v)) v = "DEPT_ONLY";
        if ("CUSTOM".equals(v)) v = "CUSTOM_DEPT";
        if (!DATA_SCOPES.contains(v)) {
            throw new BizException("dataScope 仅支持 ALL / DEPT_AND_CHILD / DEPT_ONLY(DEPT) / CUSTOM_DEPT(CUSTOM) / SELF");
        }
        return v;
    }

    public static int status(Integer raw) {
        return raw != null && raw == 0 ? 0 : 1;
    }

    public static String text(String raw) {
        return raw == null || raw.isBlank() ? null : raw.trim();
    }
}
