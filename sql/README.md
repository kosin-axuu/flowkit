# sql/ — 数据库初始化脚本

空库按需执行以下幂等脚本即可，无需历史增量补丁：

| 脚本 | 作用 |
|---|---|
| `00_create_schemas.sql` | 创建 5 个数据库：`flowkit_camunda` / `flowkit_flowable` / `flowkit_admin` / `flowkit_example` / `flowkit_oa_mock` |
| `03_biz_admin.sql` | 创建管理平台全量表结构并写入菜单、角色、演示账号与 CUSTOM 表单适配器种子 |
| `01_oa_mock.sql` | 可选的 MySQL 版公共人事 OA 表结构（默认 H2 文件库不需要执行） |

```bash
mysql -uroot -p < sql/00_create_schemas.sql
mysql -uroot -p < sql/03_biz_admin.sql
```

说明：

- 双引擎（`axuu-flowkit-camunda` / `axuu-flowkit-flowable`）完全独立、可按需单独部署：引擎原生 `ACT_*` 表在首次启动时由 `schema-update` 自动创建；开放接入 12 张轻量表（7 张核心运行表：`open_access_apply`、`open_app_grant`、`open_api_audit`、`open_idempotency`、`open_biz_instance`、`open_sign_task`、`open_cc_record` + 5 张可选引擎自治组织权限表：`open_org_dept`、`open_org_user`、`open_org_role`、`open_org_user_role`、`open_org_role_dept`；原 `open_flow_binding` 已改为配置 `flowkit.open.access-process-key`，原 `open_notify_record` 已改为 `process.notify` Webhook 回调）在 `flowkit.open.database.schema-update=true`（默认）时由 `OpenSchemaInitializer` 模仿 Camunda 机制自动识别数据库方言并加载 `classpath:sql/open-schema-{type}.sql`（支持 `mysql` / `postgres` / `oracle` / `sqlserver` / `h2`）建表；若生产环境设为 `false`，可直接复制对应方言脚本手工执行：
  - Camunda：`axuu-flowkit-camunda/camunda-open/src/main/resources/sql/open-schema-{mysql|postgres|oracle|sqlserver|h2}.sql`
  - Flowable：`axuu-flowkit-flowable/flowable-open/src/main/resources/sql/open-schema-{mysql|postgres|oracle|sqlserver|h2}.sql`
- 业务案例表（请假 / 立项审批 / 粮食轮转）由 `axuu-flowkit-example` 启动时按 `schema.sql` 自动在 `flowkit_example` 库建表并初始化演示仓房数据。
- 脚本均使用 `IF NOT EXISTS` / `INSERT IGNORE`，可安全重复执行；已有生产库切勿直接覆盖重建。
- 默认种子账号：`admin / admin123`，演示用户密码为 `flowkit`（首次登录请及时修改）。

- 公共人事 OA 模拟工程 `axuu-flowkit-oa-mock` 默认使用文件型 H2（`axuu-flowkit-oa-mock/data/`），无需建库；切换 MySQL 时执行 `01_oa_mock.sql` 并设置 `OA_DB_URL / OA_DB_DRIVER / OA_DB_USERNAME / OA_DB_PASSWORD`。
