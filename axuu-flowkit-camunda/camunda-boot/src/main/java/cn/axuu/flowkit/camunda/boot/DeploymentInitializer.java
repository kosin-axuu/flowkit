package cn.axuu.flowkit.camunda.boot;

import java.util.List;

import org.camunda.bpm.engine.IdentityService;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.identity.Group;
import org.camunda.bpm.engine.identity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 启动装配（可通过 {@code flowkit.tour.init-enabled=false} 关闭，生产环境推荐关闭）：
 * 1) 程序化部署 tour 全部技术巡展定义（含 DMN/CMMN）；业务流程已迁出，由管理端按需导入发布。
 * tenant-demo.bpmn 不自动部署，由 /api/tour/admin/deploy-tenant 做租户部署演示。
 * 2) 身份种子：引擎内置演示用户/组（接入管理端后组织主数据以 admin 为权威源，见 ADR-0012）。
 */
@Component
@ConditionalOnProperty(prefix = "flowkit.tour", name = "init-enabled", havingValue = "true", matchIfMissing = true)
public class DeploymentInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DeploymentInitializer.class);

    /**
     * 需要程序化部署的 tour/biz BPMN、DMN、CMMN 资源。
     * tenant-demo.bpmn 不在此列，留给 /api/tour/admin/deploy-tenant 做租户部署演示。
     */
    private static final List<String> RESOURCES = List.of(
            "tour/t01-gateways.bpmn", "tour/t02-event-gateway.bpmn", "tour/t03-timer.bpmn",
            "tour/t04-signal.bpmn", "tour/t05-error-compensation.bpmn", "tour/t06-escalation.bpmn",
            "tour/t07-multi-instance.bpmn", "tour/t08-subprocess-call.bpmn", "tour/t09-async.bpmn",
            "tour/t10-script-dmn.bpmn", "tour/t11-usertask-form.bpmn", "tour/t12-listeners.bpmn",
            "tour/t14-t15-t17.bpmn", "tour/t16-migration-v1.bpmn",
            "tour/amount-tier.dmn", "tour/c-tour-mini.cmmn");

    private final RepositoryService repositoryService;
    private final IdentityService identityService;

    public DeploymentInitializer(RepositoryService rs, IdentityService is) {
        this.repositoryService = rs;
        this.identityService = is;
    }

    /**
     * 启动时部署全部流程定义并写入演示用的用户与组。
     */
    @Override
    public void run(ApplicationArguments args) {
        var dep = repositoryService.createDeployment().name("axuu-flowkit-camunda-all").enableDuplicateFiltering();
        RESOURCES.forEach(dep::addClasspathResource);
        dep.deploy();
        // 迁移演示的第二版定义必须单独一次部署：同一次部署里不允许出现相同 key 的两个流程定义
        // （Flowable 会直接抛 “same key ... this is not allowed”，Camunda 也更适合按版本另起部署）。
        // enableDuplicateFiltering 让重复启动不再把版本号一路涨上去。
        repositoryService.createDeployment()
                .name("axuu-flowkit-camunda-migration-v2").enableDuplicateFiltering()
                .addClasspathResource("tour/t16-migration-v2.bpmn")
                .deploy();
        log.info("已部署 Camunda tour BPMN/DMN/CMMN 定义 {} 个资源", RESOURCES.size());
        seedIdentity();
    }

    /**
     * 幂等写入演示用户与候选组：zhang/li/wang、boss、vp1/vp2/vp3、fin1，
     * 以及 dept-review、digital-center、finance、resource-admin。
     */
    private void seedIdentity() {
        seedUser("zhang", "张工", "研发部");
        seedUser("li", "李工", "研发部");
        seedUser("wang", "王工", "研发部");
        seedUser("boss", "赵经理", "经理层");
        seedUser("vp1", "钱副总", "集团");
        seedUser("vp2", "孙副总", "集团");
        seedUser("vp3", "周副总", "集团");
        seedUser("fin1", "吴财务", "财务");
        seedGroup("dept-review", "部门审批组", List.of("zhang", "li", "wang"));
        seedGroup("digital-center", "数字化中心组", List.of("wang", "boss"));
        seedGroup("finance", "财务组", List.of("fin1"));
        seedGroup("resource-admin", "资源管理员组", List.of("boss"));
    }

    /**
     * 若用户尚不存在则创建，默认密码 flowkit。部门归属用组表达，User 本身没有 department 字段。
     */
    private void seedUser(String id, String first, String dept) {
        if (identityService.createUserQuery().userId(id).count() > 0) return;
        User u = identityService.newUser(id);
        u.setFirstName(first);
        u.setLastName(id);
        u.setEmail(id + "@flowkit.local");
        u.setPassword("flowkit");
        // Camunda 内置身份模型的 User 没有 department 字段：部门归属用 Group 表达（见上面的 seedGroup）
        identityService.saveUser(u);
    }

    /**
     * 若组尚不存在则创建 WORKFLOW 类型组，并为成员建立 membership。
     */
    private void seedGroup(String id, String name, List<String> members) {
        if (identityService.createGroupQuery().groupId(id).count() > 0) return;
        Group g = identityService.newGroup(id);
        g.setName(name);
        g.setType("WORKFLOW");
        identityService.saveGroup(g);
        members.forEach(m -> identityService.createMembership(m, id));
    }
}
