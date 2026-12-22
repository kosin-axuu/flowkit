# flowable-tour

Flowable 7 原生核心技术巡展模块（`/api/tour/**`），遵循 [ADR-0003](../../docs/adr/0003-common-tech-dual-write-exclusive-tech-single-write.md)「共性双写、独门单写」原则，与 `camunda-tour` 同构对照，并额外展示 Flowable 独有能力（运行时任意跳转、历史数据清理、外部信号广播、CMMN 人工激活规则等）。

---

## 1. 职责边界

- **仅用于学习、对照与能力演示**：不包含任何业务域代码；
- **非生产必选**：生产环境可通过 `flowkit.tour.init-enabled=false` 关闭定义与账号装配，或在打包时传入 `-PincludeTour=false`（`./gradlew :axuu-flowkit-flowable:flowable-boot:bootJar -PincludeTour=false`）直接从最终可执行 JAR 中移除 `flowable-tour` 依赖。

---

## 2. 包结构与类职责说明

源码位于 `cn.axuu.flowkit.flowable.tour`：

### 控制器层（`controller`）

| 类名 | 职责与作用 |
|---|---|
| `TourProcessController` | 流程实例类巡展端点（`/api/tour/process/**`）：通用发起、变量操作、挂起/激活、消息/信号广播、`ReceiveTask` 唤醒（`/receive/{executionId}/trigger`）、DMN 规则评估，以及 Flowable 独有的运行时任意节点跳转（`f20`，`changeActivityState`）与历史数据清理。 |
| `TourShowcaseController` | **F20 全景综合实战巡展端点（`/api/tour/showcase/**`）**：与 Camunda `t20-full-showcase` 对照，以「企业重大采购与应急熔断审批」串联 13+ 项原生技术，支持一键发起、状态全景查询、任务办理、打款回执唤醒（`ReceiveTask`）、紧急撤单消息与合规抽查信号广播。 |
| `TourTaskController` | 用户任务类巡展端点（`/api/tour/task/**`）：待办/候选查询、认领/取消认领、办理、委派/归还以及 `.form` 动态表单资源读取（`f11` / `f22`）。 |
| `TourCaseController` | CMMN 案例管理巡展端点（`/api/tour/case/**`）：通过 Flowable `CmmnEngine` 演示 `f19-mini.cmmn.xml` 案例启动、人工激活任务与完成操作。 |
| `TourAdminController` | 引擎管理运维巡展端点（`/api/tour/admin/**`）：部署与多租户部署、定义列表、作业三视图（timer / async / deadletter）与重投、历史与身份查询、版本迁移与内存审计日志查询。 |

### 委托、监听器、全局事件与 DTO（根包 / `event` / `dto`）

| 类名 | 职责与作用 |
|---|---|
| `DeploymentInitializer` | 技术巡展启动装配器（`ApplicationRunner`，受 `flowkit.tour.init-enabled` 控制，默认 `true`）：启动时幂等部署 `tour/*` BPMN/DMN/CMMN/`.form` 演示定义与演示用户/组；生产环境可设 `false` 关闭，或通过 `-PincludeTour=false` 整体移除。 |
| `Delegates` | 服务任务委托 Bean 合集（单文件多 Bean 降低样板）：`echoDelegate`（通用回声）、`failOnceDelegate`（首跳失败重试演示）、`errorThrowDelegate`（抛 BPMN 错误）、`compensateResetDelegate`（补偿回滚记录）。 |
| `Listeners` | 巡展执行监听器与任务监听器 Bean 合集，向 `InMemoryAudit` 写入事件轨迹（`f12`）。 |
| `event/GlobalAuditListener` | Flowable 全局事件监听器（实现 `FlowableEventListener`），监听流程启动、任务指派、作业失败等引擎事件并记录至 `InMemoryAudit`。 |
| `event/FlowableConfig` | Flowable Starter 引擎配置定制器（`EngineConfigurationConfigurer`），负责将 `GlobalAuditListener` 注册进引擎事件分发器。 |
| `dto/Reqs` | 巡展接口请求体 record 合集（发起、办理、跳转、信号、迁移等）。 |

---

## 3. 巡展模型资源清单（`src/main/resources/tour/`）

| 资源文件 | 演示主题 |
|---|---|
| `f01-gateways.bpmn`、`f02-event-gateway.bpmn` | 排他 / 并行 / 包容网关、事件网关 |
| `f03-timer.bpmn`、`f04-signal.bpmn`、`f05-error-compensation.bpmn`、`f06-escalation.bpmn` | 定时、信号（含外部广播）、错误+补偿（`isForCompensation + association`）、升级事件 |
| `f07-multi-instance.bpmn`、`f08-subprocess-call.bpmn`、`f09-async.bpmn` | 多实例会签、嵌入/事件子流程与调用活动、异步延续 |
| `f10-script-dmn.bpmn`、`f-amount-tier.dmn` | Groovy 脚本任务 + UEL 单目比较 `FIRST` 命中策略 DMN 决策表 |
| `f11-usertask-form.bpmn`、`f22.form`、`f12-listeners.bpmn` | 候选人/组、动态表单资源样例、执行/任务/全局监听器 |
| `f14-f20.bpmn` | `history-level=audit` 历史查询、作业三视图、运行时任意节点跳转（`changeActivityState`） |
| `f16-migration-v1.bpmn`、`f16-migration-v2.bpmn` | 运行实例跨版本迁移 |
| `f20-full-showcase.bpmn` | **全景综合实战场景（重大采购与应急熔断审批）**：一条流程串联 Groovy 脚本、DMN 自动定级、排他/并行网关、嵌入子流程、并行多实例会签、候选组与非中断定时催办、终止结束事件、中断消息撤单、非中断信号事件子流程、`ReceiveTask(trigger)` 与错误+补偿回滚 |
| `f19-mini.cmmn.xml` | CMMN 迷你案例（含 `manualActivationRule`） |

---

## 4. 全景综合实战场景：企业重大采购与应急熔断审批（`f20-full-showcase`）

`f20-full-showcase.bpmn` 与 Camunda 侧的 `t20-full-showcase.bpmn` 完全业务同构，用**一条完整的企业重大采购审批流**将 Flowable 的核心原生技术收口为 **10 个可交互阶段/演示点**（配套控制器 [`TourShowcaseController`](src/main/java/cn/axuu/flowkit/flowable/tour/controller/TourShowcaseController.java)），便于直观对比两套引擎的方言差异。

### 4.1 流程图全景

```mermaid
flowchart TD
    S["1. StartEvent + ExecutionListener<br/>启动审计"] --> SC["2. ScriptTask (Groovy)<br/>计算含税总价 totalAmount"]
    SC --> DMN["3. ServiceTask (type=dmn)<br/>fAmountTier 定级 SMALL/MEDIUM/LARGE"]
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

    FAST --> PAY["9. ReceiveTask (waitPayment)<br/>等待外部财务/ERP trigger 唤醒"]
    SUB_OK --> PAY
    PAY --> ARCH["10. 台账入账 + 错误检查<br/>errorThrowDelegate"]
    ARCH -. "triggerError=true<br/>ErrorBoundary -> Compensate" .-> COMP["compensateResetDelegate<br/>自动冲销台账补偿回滚"]
    ARCH -- "正常" --> END["归档结束"]

    SIG["8. 非中断信号事件子流程<br/>sig-showcase-audit"] -. "独立并发，不打断主干" .-> AUDIT["合规抽查记录"]
```

### 4.2 单流程串联的引擎技术对照（10 个核心演示点）

| 演示点 | 业务环节 | 对应 Flowable 原生技术 | 与 Camunda `t20` 方言差异说明 |
|---|---|---|---|
| **1. 启动与全局审计** | 采购单发起落痕 | **ExecutionListener** + 全局 `GlobalAuditListener` | Flowable 直接实现 `FlowableEventListener` 注册至事件分发器 |
| **2. 金额预处理脚本** | 自动计算含税总价与默认值 | **ScriptTask（Groovy）** | 共性一致，注意 Flowable 需开启 `flowable:autoStoreVariables="true"` |
| **3. 规则表自动定级** | 按金额区间自动评定等级 | **DMN ServiceTask（`flowable:type="dmn"` + UEL）** | Flowable 用 `<serviceTask flowable:type="dmn">` + `field(decisionTableReferenceKey)` |
| **4. 金额网关分流** | `<50万` 走快审，`>=50万` 进重大评审 | **ExclusiveGateway（UEL 条件路由）** | 共性一致 |
| **5. 重大采购并行会签** | 技术/业务多评委并行会签 | **Embedded SubProcess** + **ParallelGateway** + **Parallel Multi-Instance** + **TaskListener** | 命名空间前缀为 `flowable:*` |
| **6. 候选组与超时催办** | 法务组认领，超时不中断催办 | **CandidateGroup** + **Non-interrupting Timer Boundary** | 共性一致 |
| **7. 一票否决与紧急撤单** | 否决秒停、外部消息撤单 | **TerminateEndEvent** + **Interrupting Message Boundary** | **差异点**：Flowable 7 不支持 BPMN 条件边界事件（`conditionalEventDefinition`），故无 Camunda 的 `riskAlert` 条件熔断分支 |
| **8. 非中断合规抽查** | 途中随时广播信号抽查，不打断主干 | **Non-interrupting Signal Event SubProcess** | 共性一致，经 `runtimeService.signalEventReceived` 广播 |
| **9. 外部财务打款回执** | 挂起等待 ERP/银企直连打款回调 | **ReceiveTask（`runtimeService.trigger`）** | Flowable 用 `runtimeService.trigger(executionId, vars)` 唤醒 |
| **10. 失败补偿与自由跳转** | 入账异常自动补偿；运维自由跳转 | **Error Boundary + Compensation**（`isForCompensation + association`）+ **`changeActivityState`** | Flowable 补偿任务必须配 `<association>`；运行时跳转用 `createChangeActivityStateBuilder` |

### 4.3 四条核心路径一键联调命令

```bash
# 0. 查看场景说明与全部接口路由
curl http://localhost:10082/api/tour/showcase/overview

# 路径 A：重大采购主干 + 非中断合规抽查 + ReceiveTask(trigger) 打款唤醒
curl -X POST http://localhost:10082/api/tour/showcase/start \
  -H "Content-Type: application/json" -d '{"amount":800000,"reviewers":["zhang","li"]}'
curl -X POST http://localhost:10082/api/tour/showcase/{pid}/audit-signal
curl -X POST http://localhost:10082/api/tour/showcase/{pid}/complete-task \
  -H "Content-Type: application/json" -d '{"approved":true}'
curl -X POST http://localhost:10082/api/tour/showcase/{pid}/payment-callback \
  -H "Content-Type: application/json" -d '{"triggerError":false}'

# 路径 B：小额快速通道 + 入账错误自动补偿回滚
curl -X POST http://localhost:10082/api/tour/showcase/start \
  -H "Content-Type: application/json" -d '{"amount":80000}'
curl -X POST http://localhost:10082/api/tour/showcase/{pid}/complete-task \
  -H "Content-Type: application/json" -d '{"approved":true}'
curl -X POST http://localhost:10082/api/tour/showcase/{pid}/payment-callback \
  -H "Content-Type: application/json" -d '{"triggerError":true}'

# 路径 C：重大采购中途外部消息紧急撤单
curl -X POST http://localhost:10082/api/tour/showcase/{pid}/cancel-message

# 路径 D：一票否决（任一审批传 approved=false 触发 TerminateEndEvent）
curl -X POST http://localhost:10082/api/tour/showcase/{pid}/complete-task \
  -H "Content-Type: application/json" -d '{"approved":false}'

# 运行时自由跳转（Flowable changeActivityState）
curl -X POST http://localhost:10082/api/tour/process/{pid}/jump \
  -H "Content-Type: application/json" -d '{"fromActivityId":"waitPayment","toActivityId":"fastApprove"}'
```
