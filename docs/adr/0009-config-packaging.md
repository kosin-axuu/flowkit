# ADR-0009：application.yml 只放各 boot 模块的资源根，配置键名一律以 starter 的 spring-configuration-metadata 为准

日期：2026-11-18
状态：Accepted（由 boot jar 解包 + 配置元数据实证驱动）

## 背景

首轮 `gradle build` 虽然全绿，但解包 `camunda-boot-1.0.0.jar` / `flowable-boot-1.0.0.jar` 发现
`BOOT-INF/classes/` 里**没有 application.yml**：两份配置当初被写在
`src/main/java/com/kosin/flowkit/<engine>/resources/application.yml`，
那不是资源根，Gradle 的 `processResources` 根本不会复制 `.java` 目录下的 yml。
后果不是编译失败，而是应用以“零配置”启动：数据源、历史级别、作业执行器全部回落默认值。

进一步核对 starter jar 里的 `META-INF/spring-configuration-metadata.json`，又发现三处“写得下去但读不到”的键：

- Camunda 的前缀是 `camunda.bpm.`，作业执行器是 `camunda.bpm.job-execution.*`（不是 `job-executor.*`），
  建表开关是 `camunda.bpm.database.schema-update`（不是 `camunda.database-schema-update`）；
- Flowable 有 `flowable.history-level`，**没有** `flowable.process.history-level`；
- MyBatis-Plus 的下划线转驼峰属于 `mybatis-plus.configuration.*`，不在 `global-config.db-config.*` 下。

## 决策

1. 每个 boot 模块的配置文件固定放在 `<module>/src/main/resources/application.yml`（类路径根），
   流程资源固定放在同一资源根的 `tour/`、`biz/` 子目录，供 `addClasspathResource("tour/xxx.bpmn")` 直接命中。
2. 配置键名以 **starter jar 内的 spring-configuration-metadata.json** 为准，不凭文档记忆或另一引擎的写法类推；
   校验方式（无需 IDE）：解 starter jar 读 `META-INF/spring-configuration-metadata.json` 的 `properties[].name`。
3. 交付前把“解包 boot jar 确认 `BOOT-INF/classes/application.yml` 存在”列为固定检查动作，
   README §8 记录本轮发现与修复。
4. 数据库账密继续用环境变量占位（`${MYSQL_USER:root}` / `${MYSQL_PASSWORD:CHANGE_ME}`），不写死。

## 后果

- 正面：配置真正生效（历史级别 full/audit 的对照演示、作业执行器线程、schema 自动建表），
  启动即可复现 README 的演示剧本。
- 负面：无。仅要求后续新增配置项时先查元数据。
- 边界：MySQL 8 需自建两个 schema（`sql/00_create_schemas.sql`），引擎 `ACT_*` 表由首启自动建。