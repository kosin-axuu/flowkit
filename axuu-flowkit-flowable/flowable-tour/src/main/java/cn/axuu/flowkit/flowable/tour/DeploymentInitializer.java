package cn.axuu.flowkit.flowable.tour;

import java.util.List;

import org.flowable.cmmn.api.CmmnRepositoryService;
import org.flowable.dmn.api.DmnRepositoryService;
import org.flowable.engine.IdentityService;
import org.flowable.engine.RepositoryService;
import org.flowable.idm.api.Group;
import org.flowable.idm.api.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 技术巡展启动装配器（归属 {@code flowable-tour}；可通过 {@code flowkit.tour.init-enabled=false} 关闭，
 * 或在打包时传入 {@code -PincludeTour=false} 直接连同本模块移除）：
 * 程序化部署 tour(f01~f22) 技术巡展定义与演示身份种子（接入管理端后组织主数据以 admin 为权威源，见 ADR-0012）。
 */
@Component
@ConditionalOnProperty(prefix = "flowkit.tour", name = "init-enabled", havingValue = "true", matchIfMissing = true)
public class DeploymentInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DeploymentInitializer.class);

    private static final List<String> RESOURCES = List.of(
            "tour/f01-gateways.bpmn", "tour/f02-event-gateway.bpmn", "tour/f03-timer.bpmn",
            "tour/f04-signal.bpmn", "tour/f05-error-compensation.bpmn", "tour/f06-escalation.bpmn",
            "tour/f07-multi-instance.bpmn", "tour/f08-subprocess-call.bpmn", "tour/f09-async.bpmn",
            "tour/f10-script-dmn.bpmn", "tour/f11-usertask-form.bpmn", "tour/f12-listeners.bpmn",
            "tour/f14-f20.bpmn", "tour/f16-migration-v1.bpmn", "tour/f20-full-showcase.bpmn", "tour/f22.form");

    private static final List<String> DMN_RESOURCES = List.of("tour/f-amount-tier.dmn");

    private static final List<String> CMMN_RESOURCES = List.of("tour/f19-mini.cmmn.xml");

    private final RepositoryService repositoryService;
    private final IdentityService identityService;
    private final ObjectProvider<DmnRepositoryService> dmnRepo;
    private final ObjectProvider<CmmnRepositoryService> cmmnRepo;

    public DeploymentInitializer(RepositoryService rs, IdentityService is,
                                 ObjectProvider<DmnRepositoryService> dmnRepo,
                                 ObjectProvider<CmmnRepositoryService> cmmnRepo) {
        this.repositoryService = rs;
        this.identityService = is;
        this.dmnRepo = dmnRepo;
        this.cmmnRepo = cmmnRepo;
    }

    @Override
    public void run(ApplicationArguments args) {
        var dep = repositoryService.createDeployment().name("axuu-flowkit-flowable-all").enableDuplicateFiltering();
        RESOURCES.forEach(dep::addClasspathResource);
        dep.deploy();
        repositoryService.createDeployment()
                .name("axuu-flowkit-flowable-migration-v2").enableDuplicateFiltering()
                .addClasspathResource("tour/f16-migration-v2.bpmn")
                .deploy();
        dmnRepo.ifAvailable(s -> {
            var d = s.createDeployment().name("axuu-flowkit-flowable-dmn").enableDuplicateFiltering();
            DMN_RESOURCES.forEach(d::addClasspathResource);
            d.deploy();
            log.info("DMN 决策已部署 {} 个", DMN_RESOURCES.size());
        });
        cmmnRepo.ifAvailable(s -> {
            var c = s.createDeployment().name("axuu-flowkit-flowable-cmmn").enableDuplicateFiltering();
            CMMN_RESOURCES.forEach(c::addClasspathResource);
            c.deploy();
            log.info("CMMN 案例已部署 {} 个", CMMN_RESOURCES.size());
        });
        log.info("已部署 Flowable tour BPMN 定义 {} 个资源", RESOURCES.size());
        seedIdentity();
    }

    private void seedIdentity() {
        if (identityService.createUserQuery().userId("zhang").count() > 0) return;
        seedUser("zhang", "张工");
        seedUser("li", "李工");
        seedUser("wang", "王工");
        seedUser("boss", "赵经理");
        seedUser("keeper", "库管员老周");
        seedUser("reg1", "登记员小陈");
        seedUser("fin1", "吴财务");
        seedGroup("dept-review", "部门审批组", List.of("zhang", "li", "wang"));
        seedGroup("digital-center", "数字化中心组", List.of("wang", "boss"));
        seedGroup("finance", "财务组", List.of("fin1"));
        seedGroup("registrar", "登记组", List.of("reg1"));
    }

    private void seedUser(String id, String name) {
        User u = identityService.newUser(id);
        u.setFirstName(name);
        u.setLastName(id);
        u.setPassword("flowkit");
        u.setEmail(id + "@flowkit.local");
        identityService.saveUser(u);
    }

    private void seedGroup(String id, String name, List<String> members) {
        Group g = identityService.newGroup(id);
        g.setName(name);
        g.setType("WORKFLOW");
        identityService.saveGroup(g);
        members.forEach(m -> identityService.createMembership(m, id));
    }
}
