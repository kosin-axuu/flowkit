# 立项审批域（initiation）

独立业务线示例（包路径 `cn.axuu.flowkit.example.initiation`）：

- **业务表**：`biz_proj_initiation`、`biz_budget_change`（位于 `flowkit_biz_example` 库，随应用启动自动建表）
- **CUSTOM 表单适配器**：`http://localhost:8084/initiation`（`/initiation/ff-adapter/**`）
- **独立业务 API**：`/api/biz/initiation`、`/api/biz/initiation/submit`、`/api/biz/initiation/budget-changes/submit`
- **参考流程模板**：`../src/main/resources/bpmn/biz-initiation.bpmn`（可在管理台「流程设计」导入发布）
