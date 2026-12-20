# 两条业务主线的驳回机制故意不对称

立项审批（Camunda）驳回用显式建模：每个节点后的路由网关按变量 rejectTo 走预画回边——因为 Camunda 7 没有运行时任意跳转 API。粮食轮转（Flowable）驳回用 `createChangeActivityStateBuilder()` 动态跳转任意节点——这是 Flowable 独门技术。共性技术的“双写”在 tour 包各自完整实现（Flowable tour 也画了显式回退、Camunda tour 用迁移/补偿演示对等能力），业务主线则保留两种机制的对照，README 技术矩阵中该行标注“机制差异”。
