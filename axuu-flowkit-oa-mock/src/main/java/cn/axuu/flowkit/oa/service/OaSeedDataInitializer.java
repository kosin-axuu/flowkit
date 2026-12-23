package cn.axuu.flowkit.oa.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** 空库首次启动自动写入演示数据，可通过 flowkit.oa.seed-enabled=false 关闭。 */
@Component
public class OaSeedDataInitializer implements ApplicationRunner {
    private final OaAdminService adminService;
    private final boolean enabled;

    public OaSeedDataInitializer(OaAdminService adminService,
                                 @Value("${flowkit.oa.seed-enabled:true}") boolean enabled) {
        this.adminService = adminService;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (enabled) adminService.seedDefaults();
    }
}
