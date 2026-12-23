# camunda-boot

Camunda 7.24 CE 独立可运行引擎应用（默认端口 **`:10081`**），负责装配 `camunda-tour`、`camunda-open`、`camunda-bridge` 与官方 `/engine-rest` REST 端点，可完全脱离 `axuu-flowkit-flowable` 与 `axuu-flowkit-admin` 独立部署。

---

## 1. 职责边界

- **仅作装配与启动入口**：严格限定只扫描 `cn.axuu.flowkit.camunda` 包，与 Flowable 零耦合（[ADR-0005](../../docs/adr/0005-two-isolated-engine-apps-in-one-agg-repo.md)）；
- **不含业务域代码**：请假、立项审批、粮食轮转等业务流程与业务表全部位于外部工程 `axuu-flowkit-example`；
- **无内置官方 Webapp**：按 [ADR-0004](../../docs/adr/0004-rest-only-no-frontend.md) 默认不打包 Camunda Cockpit/Tasklist（但配置已预留 `/camunda` 与 `index-redirect-enabled: false`）。

---

## 2. 包结构与类职责说明

源码位于 `cn.axuu.flowkit.camunda.boot`：

| 包 / 类名 | 职责与作用 |
|---|---|
| `FlowKitCamundaApplication` | Spring Boot 启动主类（`@SpringBootApplication(scanBasePackages = "cn.axuu.flowkit.camunda")`），独立启动 Camunda 引擎服务。 |
| `IdentityResourceIdConfig` | Camunda `ProcessEnginePlugin` 配置插件：放宽默认 `generalResourceWhitelistPattern`，允许同步带连字符/下划线的用户 ID 与组 ID（如 `dept-review`、`FIN_STAFF`）。 |

> 注：技术巡展启动装配器 `DeploymentInitializer` 与 `ExternalTaskDemoController` 已彻底归位至 [`camunda-tour`](../camunda-tour/README.md)，本模块保持纯净无演示代码。

---

## 3. 核心配置说明（`src/main/resources/application.yml`）

| 配置项 | 环境变量 | 默认值 | 说明 |
|---|---|---|---|
| `server.port` | — | `10081` | 服务端口 |
| `spring.datasource.*` | `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_USER` / `MYSQL_PASSWORD` | `localhost:3306/flowkit_camunda` | 强制 `hikari.transaction-isolation: TRANSACTION_READ_COMMITTED`（Camunda 引擎硬性要求，防止 `ENGINE-12019`） |
| `camunda.bpm.database.schema-update` | — | `true` | Camunda 原生 `ACT_*` 表自动建表开关 |
| `camunda.bpm.auto-deployment-enabled` | — | `false` | 关闭 classpath 自动扫描部署，统一由代码或管理端显式控制 |
| `camunda.bpm.history-level` | — | `full` | 历史记录级别（含变量变更明细） |
| `flowkit.open.access-process-key` | `FLOWKIT_OPEN_ACCESS_PROCESS_KEY` | 空 | 接入申请审批流程定义 key（替代原 `open_flow_binding` 表） |
| `flowkit.open.database.*` | `FLOWKIT_OPEN_DATABASE_*` | `schema-update=true` 等 | 12 张 `open_*` 表（7 张核心表 + 5 张引擎自治组织表）建表策略、方言、前缀、Schema 与批处理配置（详见 [`camunda-open/README.md`](../camunda-open/README.md)） |
| `flowkit.open.org-directory.*` | `FLOWKIT_OA_BASE_URL` / `FLOWKIT_OA_AUTH_SECRET` 等 | `http://localhost:10085` / TTL `30s` | `PUBLIC_OA` 调用的公共人事 OA 地址、HMAC 密钥、短 TTL 缓存与超时（详见 `*-open/README.md`） |
| `flowkit.tour.init-enabled` | `FLOWKIT_TOUR_INIT_ENABLED` | `true` | 是否启动装配 `tour` 巡展定义与演示身份种子（**生产推荐 `false`**） |
| `flowkit.bridge.*` | `FF_ADMIN_URL` / `HOOK_SECRET` | `http://localhost:10083` | 引擎桥接回调管理端地址与 HMAC 密钥 |

> 根目录本地覆盖文件 `application-local.yml` 通过 `spring.config.import` 自动按需加载，已加入 `.gitignore` 不会打入 JAR。

---

## 4. 生产精简定制打包（移除 `camunda-tour`）

构建时传入 `-PincludeTour=false`，Gradle 将直接移除对 `camunda-tour` 的依赖（`BOOT-INF/lib/` 中不再包含 `camunda-tour-*.jar`），所有巡展资源、`DeploymentInitializer` 与 `/api/tour/**` 控制器随模块整体剥离：

```bash
./gradlew :axuu-flowkit-camunda:camunda-boot:bootJar -PincludeTour=false
# Windows: .\gradlew.bat :axuu-flowkit-camunda:camunda-boot:bootJar -PincludeTour=false
```
