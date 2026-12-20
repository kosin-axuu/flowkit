# ADR-0008：以“jar 内真实签名为准”，并记录两引擎 API 的版本漂移

日期：2026-11-18
状态：Accepted（由首轮真实 `gradle build` 的编译错误实证驱动）

## 背景

ADR-0003 决定共性技术两边各写一遍，代码是按“Camunda 7 / Flowable 7 大致等价”的直觉书写的。
第一轮真实编译（Gradle 8.10.2 + JDK 17 + 实拉 Maven Central 依赖）报了 60+ 个符号错误，
根因不是笔误，而是两件事：

1. **把 A 引擎的方法名写到了 B 引擎**（Flowable 的 `createProcessInstanceBuilder()`/`correlateMessage()`、
   Camunda 的 `correlateMessage()` 互串）；
2. **版本漂移**：Camunda 7.24 CE 已经把 7.17 起废弃的“全局事件监听 API”
   （`org.camunda.bpm.engine.delegate.event` 包、`TypedEventListener`、`EventType`）从 camunda-engine.jar 中删除；
   Flowable 7.1 的 CMMN API 也从 `completePlanItemInstance/manualStartPlanItemInstance`
   改成 `triggerPlanItemInstance/startPlanItemInstance`，历史清理入口变成
   `ProcessEngineConfiguration#getHistoryCleaningManager()`。

## 决策

1. **一切以 jar 里的字节码签名为准**：不确定就 `javap -cp <jar> <fqcn>`，不靠记忆、不靠旧文档抄。
2. Camunda 侧“引擎全局事件”改用仍然公开的插拔点：
   `ProcessEnginePlugin#preInit` + `ProcessEngineConfigurationImpl#setCustomHistoryEventHandlers(HistoryEventHandler)`，
   插件第三个回调是 `postProcessEngineBuild(ProcessEngine)`。
3. Flowable 侧消息联动统一用 `startProcessInstanceByMessage(name[, vars])`（消息启动事件语义），
   需要投递给已在等待的执行时用 `messageEventReceived(name, executionId[, payload])`；
   不再假装 Flowable 有 Camunda 的 `correlateMessage`。
4. CMMN 人工任务的完成走 `CmmnTaskService.complete(taskId, vars)`，
   条件 sentry 需要的变量先用 `CmmnRuntimeService#setVariables(caseInstanceId, vars)` 写成案例变量；
   自动/里程碑型计划项用 `triggerPlanItemInstance(id)`，手动激活用 `startPlanItemInstance(id)`。
5. README §8 保留“曾经的错误写法 → 真实 API”对照表，作为两引擎差异的教学材料，不删除。
6. 新增 `tools/check-flow-resources.ps1`：编译只能证明 Java 侧签名对，
   流程资源里 `${bean}` / `messageRef` / 部署清单属于运行期才炸的错，因此用静态一致性自检兜住
   （首轮就抓出 `<![CDATA(` 畸形写法会让 Camunda DMN 解析失败）。

## 后果

- 正面：项目在“没有本机 MySQL”的环境下也做到了 compileJava/build 全绿 + 资源静态自洽；
  README 的技术矩阵每一条都有可复核依据。
- 负面： Camunda 侧不再有 `TypedEventListener` 那种类型化事件监听演示，只能用历史事件旁路；
  这一限制已在技术矩阵中标注为“版本漂移实证”。
- 仍需真机验证：应用启动、流程实例运行、作业执行器与定时边界（需要 MySQL 8 实例）。