# 每应用一个 schema、一个 DataSource

原计划（第一轮 Q7）是单应用多 DataSource + 3 schema。ADR-0005 把双引擎拆成两个独立应用后，多 DataSource 隔离的意义消失。决定：`flowkit_camunda` 与 `flowkit_flowable` 各自存放本引擎 ACT_* 表 + 本域业务表（表名天然不冲突），引擎表 `database-schema-update` 自动建，业务表用 sql/ 脚本初始化。README 已说明这是对 Q7 的“被撤销的复杂化”，不是遗漏。
