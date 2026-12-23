package cn.axuu.flowkit.flowable.open.org;

import cn.axuu.flowkit.flowable.open.config.OpenIdentityProperties;
import cn.axuu.flowkit.flowable.open.security.OpenContext;
import cn.axuu.flowkit.flowable.open.security.OpenOrgMode;
import org.springframework.stereotype.Component;

/** 按接入授权的 orgMode 动态路由组织目录；identity.mode=managed 仍是总校验开关。 */
@Component
public class OpenOrgRouter {
    private final OpenIdentityProperties identityProperties;
    private final LocalDbOrgProvider localProvider;
    private final ExternalOaOrgProvider externalProvider;

    public OpenOrgRouter(OpenIdentityProperties identityProperties, LocalDbOrgProvider localProvider,
                         ExternalOaOrgProvider externalProvider) {
        this.identityProperties = identityProperties;
        this.localProvider = localProvider;
        this.externalProvider = externalProvider;
    }

    public OrgDirectoryProvider resolve(String tenantId, OpenOrgMode mode) {
        return mode == null || mode.isPublicOa() ? externalProvider : localProvider;
    }

    public OrgDirectoryProvider resolve(OpenContext ctx) {
        return resolve(ctx == null ? null : ctx.tenantId, ctx == null ? OpenOrgMode.PUBLIC_OA : ctx.orgMode);
    }

    public boolean isManaged() { return identityProperties.isManaged(); }
    public boolean shouldValidateOnStart() { return isManaged() && identityProperties.isValidateOnStart(); }
    public boolean shouldValidateOnTask() { return isManaged() && identityProperties.isValidateOnTask(); }
    public String invalidAssigneePolicy() { return identityProperties.getInvalidAssigneePolicy(); }
}
