package cn.axuu.flowkit.admin.capability;

/**
 * 单项能力。group=分组（assign/cc/fieldperm/formtype/engine/notify/hook）；
 * mode=生效时机（DEPLOY 部署期展开 | RUNTIME 运行时派单 | UI 前端渲染 | PROBE 在线探测）；
 * paramKind=参数编辑器形态（ROLE_CODE|DEPT_ID|USER_CSV|VARIABLE|FIELD_TYPE|LEVEL|NONE）——前端按它选控件。
 */
public record Capability(String group, String code, String label, String mode, String paramKind,
                         boolean enabled, String description) {

    public static Capability of(String group, String code, String label, String mode, String paramKind, String desc) {
        return new Capability(group, code, label, mode, paramKind, true, desc);
    }

    public static Capability off(String group, String code, String label, String mode, String paramKind, String desc) {
        return new Capability(group, code, label, mode, paramKind, false, desc);
    }
}