# camunda-tour

Camunda 7 原生核心技术巡展模块（`/api/tour/**`），遵循 [ADR-0003](../../docs/adr/0003-common-tech-dual-write-exclusive-tech-single-write.md)「共性双写、独门单写」原则，用最小化 BPMN / DMN / CMMN 模型集中展示 Camunda 高频原生能力与方言特征。

---

## 1. 职责边界

- **仅用于学习、对照与能力演示**：不包含任何业务域代码；
- **非生产必选**：生产环境可通过 `flowkit.tour.init-enabled=false` 关闭定义与账号装配，或在打包时传入 `-PincludeTour=false`（`./gradlew :axuu-flowkit-camunda:camunda-boot:bootJar -PincludeTour=false`）直接从最终可执行 JAR 中移除 `camunda-tour` 依赖。

---

## 2. 包结构与类职责说明

源码位于 `cn.axuu.flowkit.camunda.tour`：

### 控制器层（`controller`）

| 类名 | 职责与作用 |
|---|---|
| `TourProcessController` | 流程实例类巡展端点（`/api/tour/process/**`）：通用发起、变量读写、挂起/激活、消息关联、信号外部广播（`/signal`）、`ReceiveTask` 唤醒（`/receive/{executionId}/trigger`）、运行时 Modification 任意节点跳转（`/{id}/modify`）、DMN 决策评估等。 |
| `TourShowcaseController` | **T20 全景综合实战巡展端点（`/api/tour/showcase/**`）**：以「企业重大采购与应急熔断审批」单流程串联 14+ 项引擎核心原生技术，提供一键发起、状态全景查询、任务办理、打款回执唤醒（`ReceiveTask`）、应急撤单消息、合规抽查信号与 Camunda 条件边界风控熔断演示。 |
| `TourTaskController` | 用户任务类巡展端点（`/api/tour/task/**`）：待办/候选列表查询、认领/取消认领、办理、委派/归还、嵌入表单字段读取。 |
| `TourCaseController` | CMMN 案例管理巡展端点（`/api/tour/case/**`）：演示 Camunda `CaseService` 发起案例、查询/触发案例执行节点。 |
| `TourAdminController` | 引擎管理运维巡展端点（`/api/tour/admin/**`）：定义列表、按需带 `tenantId` 部署（`tenant-demo.bpmn`）、作业查看与失败重试、身份/Authorization 授权查询、full 历史明细、实例迁移触发与内存审计日志查询。 |
| `ExternalTaskDemoController` | External Task 协议手工演示 REST 接口（`/api/tour/ext-task/**`）：演示 `fetchAndLock` → `complete` / `handleFailure` 标准拉任务闭环（跨语言独立进程 Worker 见 [`camunda-external-worker-python/`](../camunda-external-worker-python/README.md)）。 |

### 服务任务委托与监听器（`delegate` / `listener` / `event`）

| 类名 | 职责与作用 |
|---|---|
| `delegate/EchoDelegate` | 通用回声服务任务委托（`t01`–`t10` 等复用），将 `note` 写回流程变量 `echo`。 |
| `delegate/ErrorThrowDelegate` | 按变量 `triggerError` 抛出 `BpmnError`，配合错误边界事件演示异常流转（`t05`）。 |
| `delegate/CompensateResetDelegate` | 补偿处理器委托，记录补偿回滚动作（`t05` 错误+补偿链路）。 |
| `delegate/FailOnceDelegate` | 首次执行抛异常、重试成功的委托，配合异步延续与 `failedJobRetries` 演示作业重试（`t15`）。 |
| `listener/TourExecutionListener` | 执行监听器示例，记录 `start` / `end` / `take` 事件到 `InMemoryAudit`（`t12`）。 |
| `listener/TourTaskListener` | 任务监听器示例，记录 `create` / `assignment` / `complete` / `delete` 事件到 `InMemoryAudit`（`t12`）。 |
| `event/TourEngineEventListener` | Camunda 全局历史事件处理器（`HistoryEventHandler`），适配 Camunda 7.24 移除旧 `delegate.event` 包后的全局事件监听机制。 |
| `event/TourEventPlugin` | Camunda `ProcessEnginePlugin` 实现，自动被 Starter 发现并在引擎构建时注册 `TourEngineEventListener`。 |

### 迁移演示与 DTO（根包 / `dto`）

| 类名 | 职责与作用 |
|---|---|
| `DeploymentInitializer` | 技术巡展启动装配器（`ApplicationRunner`，受 `flowkit.tour.init-enabled` 控制，默认 `true`）：启动时幂等部署 `tour/*` BPMN/DMN/CMMN 演示定义与演示用户/组；生产环境可设 `false` 关闭，或通过 `-PincludeTour=false` 整体移除。 |
| `MigrationDemoService` | `t16` 流程实例版本迁移演示服务：利用 Camunda `ProcessInstanceMigration` API 将运行在 `v1` 节点上的实例无损迁移至 `v2`。 |
| `dto/StartProcessReq` | 巡展发起流程请求体（流程 key、业务 key、变量、可选 `tenantId`）。 |
| `dto/TaskActionReq` | 巡展任务办理/驳回请求体（`outcome`、`rejectTo`、`variables`）。 |

---

## 3. 巡展模型资源清单（`src/main/resources/tour/`）

| 资源文件 | 演示主题 |
|---|---|
| `t01-gateways.bpmn`、`t02-event-gateway.bpmn` | 排他 / 并行 / 包容网关、事件网关 |
| `t03-timer.bpmn`、`t04-signal.bpmn`、`t05-error-compensation.bpmn`、`t06-escalation.bpmn` | 定时、信号、错误+补偿、升级事件 |
| `t07-multi-instance.bpmn`、`t08-subprocess-call.bpmn`、`t09-async.bpmn` | 多实例会签、嵌入/事件子流程与调用活动、异步延续 |
| `t10-script-dmn.bpmn`、`amount-tier.dmn` | Groovy 脚本任务 + FEEL 区间语法 DMN 决策表 |
| `t11-usertask-form.bpmn`、`t12-listeners.bpmn` | 候选人/组与嵌入表单、执行/任务/全局监听器 |
| `t14-t15-t17.bpmn` | `history-level=full` 历史明细、作业失败重试、External Task |
| `t16-migration-v1.bpmn`、`t16-migration-v2.bpmn` | 运行实例跨版本迁移 |
| `t20-full-showcase.bpmn` | **全景综合实战场景（重大采购与应急熔断审批）**：一条流程串联 Groovy 脚本、DMN 自动定级、排他/并行网关、嵌入子流程、并行多实例会签、候选组与非中断定时催办、终止结束事件、中断消息撤单、Camunda 条件边界熔断、非中断信号事件子流程、`ReceiveTask` 与错误+补偿回滚 |
| `c-tour-mini.cmmn` | CMMN 迷你案例演示 |
| `tenant-demo.bpmn` | 多租户隔离演示（不随启动自动部署，由 `/api/tour/admin/deploy-tenant` 按需部署） |

---

## 4. 全景综合实战场景：企业重大采购与应急熔断审批（`t20-full-showcase`）

为解决单个演示模型过于零散的问题，`t20-full-showcase.bpmn` 用**一条完整的企业重大采购审批流**将 Camunda 的 **14 项核心原生技术** 有机串联，并收口为 **10 个可交互阶段/演示点**（配套控制器 [`TourShowcaseController`](src/main/java/cn/axuu/flowkit/camunda/tour/controller/TourShowcaseController.java)）。

### 4.1 流程图全景

```mermaid
flowchart TD
    S["1. StartEvent + ExecutionListener<br/>启动审计"] --> SC["2. ScriptTask (Groovy)<br/>计算含税总价 totalAmount"]
    SC --> DMN["3. BusinessRuleTask (DMN)<br/>amountTier 定级 SMALL/MEDIUM/LARGE"]
    DMN --> GW{"4. ExclusiveGateway<br/>金额分流"}

    GW -- "SMALL / MEDIUM (<50万)" --> FAST["4a. 快速通道 UserTask<br/>fastApprove"]
    GW -- "LARGE (>=50万)" --> SUB["5~7. 重大采购评审子流程<br/>Embedded SubProcess"]

    subgraph SUB_INNER["Embedded SubProcess (majorReviewSub)"]
        direction TB
        P1["Parallel Split"] --> MI["5. 并行多实例会签<br/>techReview (collection=reviewers)<br/>+ TaskListener"]
        P1 --> LEG["6. 候选组法务复核<br/>legalReview (candidateGroups=finance)<br/>+ 非中断定时边界催办"]
        MI --> P2["Parallel Join"]
        LEG --> P2
        P2 --> DEC{"是否通过?"}
        DEC -- "approved=false" --> TERM["7. TerminateEndEvent<br/>一票否决立刻终止"]
        DEC -- "approved=true" --> SUB_OK["子流程正常出站"]
    end

    SUB -. "7a. 中断消息边界<br/>msg-showcase-cancel" .-> CANCEL["紧急撤单归档"]
    SUB -. "7b. Camunda 独有条件边界<br/>riskAlert == true" .-> RISK["风控自动熔断"]

    FAST --> PAY["9. ReceiveTask (waitPayment)<br/>等待外部财务/ERP 打款回调唤醒"]
    SUB_OK --> PAY
    PAY --> ARCH["10. 台账入账 + 错误检查<br/>ErrorThrowDelegate"]
    ARCH -. "triggerError=true<br/>ErrorBoundary -> Compensate" .-> COMP["CompensateResetDelegate<br/>自动冲销台账补偿回滚"]
    ARCH -- "正常" --> END["归档结束"]

    SIG["8. 非中断信号事件子流程<br/>sig-showcase-audit"] -. "独立并发，不打断主干" .-> AUDIT["合规抽查记录"]
```

### 4.2 单流程串联的 14 项引擎技术（10 个核心演示点）

| 演示点 | 业务环节 | 对应 Camunda 原生技术（共 14 项） | 关键节点 / 入口 |
|---|---|---|---|
| **1. 启动与全局审计** | 采购单发起落痕 | ① **ExecutionListener**（流程启动审计） | `start` + `tourExecutionListener` |
| **2. 金额预处理脚本** | 自动计算含税总价与默认值 | ② **ScriptTask（Groovy JSR-223）** | `calcTaxScript` |
| **3. 规则表自动定级** | 按金额区间自动评定采购等级 | ③ **DMN BusinessRuleTask（FEEL 决策表）** | `tierDmn` → `amountTier` |
| **4. 金额网关分流** | `<50万` 走小额快审，`>=50万` 进重大评审 | ④ **ExclusiveGateway（条件路由）** | `tierGw` → `fastApprove` / `majorReviewSub` |
| **5. 重大采购并行会签** | 技术/业务多评委并行会签并记轨迹 | ⑤ **Embedded SubProcess** + ⑥ **ParallelGateway** + ⑦ **Parallel Multi-Instance UserTask** + ⑧ **TaskListener** | `majorReviewSub` / `techReview` |
| **6. 候选组与超时催办** | 法务组抢单复核，超时不中断自动催办 | ⑨ **CandidateGroup** + **Non-interrupting Timer Boundary Event** | `legalReview` + `timerLegalUrge` |
| **7. 一票否决 / 撤单 / 熔断** | 审批驳回秒停、外部撤单、风控变量自动熔断 | ⑩ **TerminateEndEvent** + ⑪ **Interrupting Message Boundary** + ⑫ **Camunda 条件边界事件（Conditional Boundary）** | `msgCancelBoundary` / `condRiskBoundary` |
| **8. 非中断合规抽查** | 审批途中随时触发审计抽查，不打断主干审批 | ⑬ **Non-interrupting Signal Event SubProcess** | `auditEventSub`（`sig-showcase-audit`） |
| **9. 外部财务打款回执** | 审毕后挂起等待 ERP/银企直连打款回调 | ⑭ **ReceiveTask（消息/执行唤醒）** | `waitPayment` |
| **10. 失败回滚与运维干预** | 入账异常自动触发台账补偿；支持运维任意节点跳转 | **Error Boundary + Compensation（补偿处理器）** + **Runtime ProcessInstanceModification** | `errBoundary` / `POST /api/tour/process/{id}/modify` |

### 4.3 五条核心路径一键联调命令

```bash
# 0. 查看场景说明与全部接口路由
curl http://localhost:10081/api/tour/showcase/overview

# 路径 A：重大采购主干 + 非中断合规抽查 + ReceiveTask 打款唤醒
curl -X POST http://localhost:10081/api/tour/showcase/start \
  -H "Content-Type: application/json" -d '{"amount":800000,"reviewers":["zhang","li"]}'
# 触发非中断合规抽查信号（主干待办不受影响）
curl -X POST http://localhost:10081/api/tour/showcase/{pid}/audit-signal
# 逐个办理会签与法务任务（传入 approved=true）
curl -X POST http://localhost:10081/api/tour/showcase/{pid}/complete-task \
  -H "Content-Type: application/json" -d '{"approved":true}'
# 外部 ERP 打款回调唤醒 ReceiveTask（传 triggerError=false 正常归档）
curl -X POST http://localhost:10081/api/tour/showcase/{pid}/payment-callback \
  -H "Content-Type: application/json" -d '{"triggerError":false}'

# 路径 B：小额快速通道 + 入账错误自动补偿回滚（amount=80000，回调传 triggerError=true）
curl -X POST http://localhost:10081/api/tour/showcase/start \
  -H "Content-Type: application/json" -d '{"amount":80000}'
curl -X POST http://localhost:10081/api/tour/showcase/{pid}/complete-task \
  -H "Content-Type: application/json" -d '{"approved":true}'
curl -X POST http://localhost:10081/api/tour/showcase/{pid}/payment-callback \
  -H "Content-Type: application/json" -d '{"triggerError":true}'

# 路径 C：重大采购中途外部消息紧急撤单
curl -X POST http://localhost:10081/api/tour/showcase/{pid}/cancel-message

# 路径 D：Camunda 独有条件边界风控熔断（写入 riskAlert=true 立即中断子流程）
curl -X POST http://localhost:10081/api/tour/showcase/{pid}/risk-alert

# 路径 E：一票否决（办理任一审批任务传 approved=false，触发 TerminateEndEvent 立刻终止）
curl -X POST http://localhost:10081/api/tour/showcase/{pid}/complete-task \
  -H "Content-Type: application/json" -d '{"approved":false}'
```
