package cn.axuu.flowkit.flowable.open.org;

import cn.axuu.flowkit.flowable.open.config.OpenIdentityProperties;
import cn.axuu.flowkit.flowable.open.security.OpenOrgMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class OpenOrgRouterTest {
    @Test
    void routesByOrgModeAndKeepsManagedAsMasterSwitch() {
        OpenIdentityProperties props = new OpenIdentityProperties();
        props.setMode("managed");
        LocalDbOrgProvider local = mock(LocalDbOrgProvider.class);
        ExternalOaOrgProvider external = mock(ExternalOaOrgProvider.class);
        OpenOrgRouter router = new OpenOrgRouter(props, local, external);

        assertSame(external, router.resolve("crm", OpenOrgMode.PUBLIC_OA));
        assertSame(local, router.resolve("crm", OpenOrgMode.SELF_MANAGED));
        assertTrue(router.isManaged());
        assertTrue(router.shouldValidateOnStart());
        assertTrue(router.shouldValidateOnTask());

        props.setMode("external");
        assertFalse(router.isManaged());
        assertFalse(router.shouldValidateOnStart());
        assertFalse(router.shouldValidateOnTask());
    }
}
