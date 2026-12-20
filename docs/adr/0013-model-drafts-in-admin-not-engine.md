# 模型草稿态存 admin 侧，不用 Flowable 原生模型表

上下文：Flowable 7 的官方 REST 自带 `/repository/models` CRUD（草稿存引擎 `ACT_RE_MODEL`，XML 进 `ACT_GE_BYTEARRAY`，元信息塞 `META_INFO_` JSON 列），Flowable 侧管理端理论上可以零建表白嫖；但 Camunda 7 没有模型概念，没有对应物。决定：`axuu-flowkit-admin` 自建"流程模型表 + 流程定义快照表"两张核心表承载草稿与设计物，两引擎共用同一套存储语义；部署时把表单配置、设计器 JSON 冗余快照进定义表，保证历史版本自洽、老单据可重放（手法参考芋道 `bpm_process_definition_info`）。

## Considered Options
- Flowable 侧复用 `ACT_RE_MODEL`（零建表）——拒绝：两引擎存储路径不对称，违背 ADR-0003 同构对照的仓库立意；且扩展信息挤在 JSON 单列里无法按条件查询。

## Consequences
- Flowable 原生模型 API 被刻意绕开，读引擎的 `ACT_RE_MODEL` 不是合法路径；模型只有 admin 一个编辑入口。
- 引擎应用宕机不影响"画流程、存草稿"，只影响"部署"这一步。
- 定义快照表成为"业务扩展字段唯一归宿"（引擎 ProcessDefinition 不给加列），后续表单绑定、发起权限、模型管理员等都进这张表。