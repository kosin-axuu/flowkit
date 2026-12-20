# 任务人工操作统一走"子任务树 + 活动状态变更"两条机制

上下文：任务工作台需要加签/减签/撤回/退回。业界两条路线：多实例动态增减 API，或子任务树；Flowable 的 `addMultiInstanceExecution` 是 Java-only（REST 不可达），Camunda 7 的 modification 不能改多实例基数——走前一条路线必然在 Flowable 侧开桥接端点、Camunda 侧无解。决定：加签/减签一律用子任务树（`newTask` + `parentTaskId` 挂子任务，父任务维护 等待/审批中 状态机；两引擎均可纯 REST 表达，与芋道生产验证的做法同构）；撤回/退回/结束一律用引擎的活动状态变更（Flowable `changeActivityState`、Camunda modification 的 DELETE+ADD token）。不为此新增任何桥接端点，也不引入第三种机制。

## Consequences
- 加签状态机的正确性由 admin 承担：前加签/后加签不可混用、子任务并发删除防护（依赖引擎乐观锁异常整体回滚）、父任务递归恢复。
- Flowable 6.8.1~7.1 的 `moveActivityIdsToSingleActivityId` 在多实例节点回退存在已知缺陷（flowable-engine#3944），升级 Flowable 版本时必须回归验证；代码注释里保留 issue 链接。
- 转办/委派不属本决策：直接用引擎原生任务字段（owner/assignee/delegationState），REST 现成。