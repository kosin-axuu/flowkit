# 粮食轮转域（grain）

独立业务线示例（包路径 `cn.axuu.flowkit.example.grain`）：

- **业务表**：`biz_storage_house`（启动自动初始化 3 个演示仓房）、`biz_grain_receipt`、`biz_rotation_plan`（位于 `flowkit_biz_example` 库）
- **CUSTOM 表单适配器**：`http://localhost:8084/grain`（`/grain/ff-adapter/**`）
- **独立业务 API**：`/api/biz/grain/houses`、`/api/biz/grain/receipts/submit`、`/api/biz/grain/rotations/submit`
- **参考流程模板**：`../src/main/resources/bpmn/biz-grain-receipt.bpmn`、`../src/main/resources/bpmn/biz-rotation-plan.bpmn`
