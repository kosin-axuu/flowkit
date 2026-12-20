# sql/ — 数据库初始化脚本

空库按顺序执行以下两份幂等脚本即可，无需历史增量补丁：

| 脚本 | 作用 |
|---|---|
| `00_create_schemas.sql` | 创建 4 个数据库：`flowkit_camunda` / `flowkit_flowable` / `flowkit_admin` / `flowkit_biz_example` |
| `03_biz_admin.sql` | 创建管理平台全量表结构并写入菜单、角色、演示账号与 CUSTOM 表单适配器种子 |

```bash
mysql -uroot -p < sql/00_create_schemas.sql
mysql -uroot -p < sql/03_biz_admin.sql
```

说明：

- 双引擎（`axuu-flowkit-camunda` / `axuu-flowkit-flowable`）完全独立、可按需单独部署：引擎原生 `ACT_*` 表在首次启动时由 `schema-update` 自动创建；开放接入 9 张表（`open_flow_binding`、`open_access_apply`、`open_app_grant`、`open_api_audit`、`open_idempotency`、`open_biz_instance`、`open_sign_task`、`open_cc_record`、`open_notify_record`）由 `*-open` 模块的 `OpenSchemaInitializer` 在启动时自动幂等创建。
- 业务案例表（请假 / 立项审批 / 粮食轮转）由 `axuu-flowkit-biz-example` 启动时按 `schema.sql` 自动在 `flowkit_biz_example` 库建表并初始化演示仓房数据。
- 脚本均使用 `IF NOT EXISTS` / `INSERT IGNORE`，可安全重复执行；已有生产库切勿直接覆盖重建。
- 默认种子账号：`admin / admin123`，演示用户密码为 `flowkit`（首次登录请及时修改）。
