# flowable-boot

Flowable 7.1.0 独立可运行引擎应用（默认端口 **`:10082`**），装配 `flowable-tour`、`flowable-open`、`flowable-bridge` 及 Flowable 聚合官方 REST（`/process-api`、`/cmmn-api`、`/dmn-api`、`/idm-api`），可完全脱离 `axuu-flowkit-camunda` 与 `axuu-flowkit-admin` 独立部署。

---

## 1. 职责边界

- **仅作装配与启动入口**：严格限定只扫描 `cn.axuu.flowkit.flowable` 包，与 Camunda 零耦合（[ADR-0005](../../docs/adr/0005-two-isolated-engine-apps-in-one-agg-repo.md)）；
- **不含业务域代码**：业务流程模板与业务表已全部迁入 `axuu-flowkit-example`；
- **纯 REST 无前端**：Flowable 7 开源版不再内置官方 UI，统一配合 `axuu-flowkit-admin` 或直接调用 `/api/open/**` 使用。

---

## 2. 包结构与类职责说明

源码位于 `cn.axuu.flowkit.flowable.boot`：

| 类名 | 职责与作用 |
|---|---|
| `FlowKitFlowableApplication` | Spring Boot 启动主类（`@SpringBootApplication(scanBasePackages = "cn.axuu.flowkit.flowable")`），独立启动 Flowable 聚合引擎服务。 |

> 注：技术巡展启动装配器 `DeploymentInitializer` 已彻底归位至 [`flowable-tour`](../flowable-tour/README.md)，本模块保持纯净无演示代码。

---

## 3. 核心配置说明（`src/main/resources/application.yml`）

| 配置项 | 环境变量 | 默认值 | 说明 |
|---|---|---|---|
| `server.port` | — | `10082` | 服务端口 |
| `spring.datasource.*` | `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_USER` / `MYSQL_PASSWORD` | `localhost:3306/flowkit_flowable` | 数据源连接配置（含 `TRANSACTION_READ_COMMITTED` 隔离级别） |
| `flowable.database-schema-update` | — | `true` | Flowable 原生 `ACT_*` / `FLW_*` 表自动建表开关 |
| `flowable.history-level` | — | `audit` | 历史记录级别（对照 Camunda `full`） |
| `flowable.async-executor-activate` | — | `true` | 开启异步作业执行器（定时事件、异步任务依赖它） |
| `flowkit.open.access-process-key` | `FLOWKIT_OPEN_ACCESS_PROCESS_KEY` | 空 | 接入申请审批流程定义 key（替代原 `open_flow_binding` 表） |
| `flowkit.open.database.*` | `FLOWKIT_OPEN_DATABASE_*` | `schema-update=true` 等 | 12 张 `open_*` 表（7 张核心表 + 5 张引擎自治组织表）建表策略、方言、前缀、Schema 与批处理配置（详见 [`flowable-open/README.md`](../flowable-open/README.md)） |
| `flowkit.open.org-directory.*` | `FLOWKIT_OA_BASE_URL` / `FLOWKIT_OA_AUTH_SECRET` 等 | `http://localhost:10085` / TTL `30s` | `PUBLIC_OA` 调用的公共人事 OA 地址、HMAC 密钥、短 TTL 缓存与超时（详见 `*-open/README.md`） |
| `flowkit.tour.init-enabled` | `FLOWKIT_TOUR_INIT_ENABLED` | `true` | 是否启动装配 `tour` 巡展定义与演示身份种子（**生产推荐 `false`**） |
| `flowkit.bridge.*` | `FF_ADMIN_URL` / `HOOK_SECRET` | `http://localhost:10083` | 引擎桥接回调管理端地址与 HMAC 密钥 |

> 根目录本地覆盖文件 `application-local.yml` 通过 `spring.config.import` 自动按需加载，已加入 `.gitignore` 不会打入 JAR。

---

## 4. 生产精简定制打包（移除 `flowable-tour`）

构建时传入 `-PincludeTour=false`，Gradle 将直接移除对 `flowable-tour` 的依赖（`BOOT-INF/lib/` 中不再包含 `flowable-tour-*.jar`），所有巡展资源、`DeploymentInitializer` 与 `/api/tour/**` 控制器随模块整体剥离：

```bash
./gradlew :axuu-flowkit-flowable:flowable-boot:bootJar -PincludeTour=false
# Windows: .\gradlew.bat :axuu-flowkit-flowable:flowable-boot:bootJar -PincludeTour=false
```
