# ADR-0010：流程定义一律按“引擎自带 XSD + 引擎方言常量”书写，并把校验固化成工具

日期：2026-11-19
状态：Accepted（由 Camunda 7.24 / Flowable 7.1 真实启动 + 真实调用实证驱动）

## 背景

第一轮把 Java 侧签名全部改对之后，两个应用仍然起不来 / 跑不通。原因全部在流程定义与部署方式上，
而这些错误**编译期完全看不出来**，而且两个引擎的“方言”并不一致。逐条实测结论：

| # | 现象 | 引擎事实（jar / schema / 常量实证） |
|---|---|---|
| 1 | Flowable 报 `cvc-complex-type.2.4.a ... endEvent` | BPMN XSD 的 `tProcess` 序列是 `flowElement*` 之后再 `artifact*`；association 不能夹在流程元素中间 |
| 2 | Flowable 报 `'s1' is already used as an ID` | 一个 .bpmn 里多个 process 共用 s1/f1/e1 时 ID 必须全局唯一（改名时要避开 process 自身的 key 与 calledElement） |
| 3 | Camunda 报 `ENGINE-12018 History Time To Live (TTL) cannot be null` | Camunda 7.17+ 默认 `enforceHistoryTimeToLive`，process / decision / case **三类**都要 `historyTimeToLive` |
| 4 | Camunda 忽略 `camunda:delegateExpression`、TTL 不生效 | 扩展命名空间常量是 `http://camunda.org/schema/1.0/bpmn`（**http + 小写**），`https://…/BPMN` 会被当陌生人忽略；CMMN 是 `…/1.0/cmmn`，DMN 是 `…/1.0/dmn` |
| 5 | Camunda `ENGINE-04001 Unable to parse model` | Camunda 的 CMMN 资源后缀白名单只认 `.cmmn`（`.cmmn.xml` 直接当普通资源不解析），且它用 CMMN **1.0** schema 校验 |
| 6 | Flowable DMN 部署报 `cvc-elt.1.a 'definitions'` | DMN 根命名空间必须是 `https://www.omg.org/spec/DMN/20191111/MODEL/`；`…/20151101/dmn.xsd` 是 schemaLocation，不是命名空间 |
| 7 | Flowable DMN 报 `StAXSource … not in START_DOCUMENT state` | Flowable 的 DMN StAX 解析不接受根元素之前的 XML 注释，说明文字只能写在元素内部或 README |
| 8 | Flowable DMN 把 `[0,500000)` 拼成 `#{amount == [0,500000)}` 后语法错 | Flowable DMN 不认区间一元测试；改成单目比较 + `hitPolicy="FIRST"`。Camunda 的 FEEL 认区间，但要写 `[0..500000)`（双点），不是 `[0,500000)` |
| 9 | Flowable 里 businessRuleTask 触发 `ClassNotFoundException: org.kie.api…AgendaFilter` | Flowable 7 的 `businessRuleTask` 仍是 Drools 规则任务（可选依赖）；走 DMN 必须写 `serviceTask flowable:type="dmn"` + `flowable:field name="decisionTableReferenceKey"` |
| 10 | Flowable `No decision found for key fAmountTier` | 把 .dmn/.cmmn 混进流程引擎的 createDeployment 不会路由到 DMN/CMMN 引擎，必须用 `DmnRepositoryService`/`CmmnRepositoryService` 各自部署 |
| 11 | Camunda `ENGINE-22002 … only contains values for one output name` | Camunda 7.24 只有 4 个结果映射器：`singleEntry/singleResult/collectEntries/resultList`；不写 `resultVariable` 时默认按 collectEntries 走，只允许**一个输出列**。多输出决策表必须 `collectEntries + resultVariable` |
| 12 | CMMN 条件 sentry 抛 `Unknown property used in expression` | JUEL 对未定义变量直接抛异常，案例变量必须在建案例时先落默认值；另外 CMMN 1.1 严格方言：`sentryRef`（不是 sentRef）、`planItemOnPart/standardEvent/ifPart`、`manualActivationRule` 要包在 `itemControl` 里、`definitions` 不许有 `namespace` 属性（要 `targetNamespace`）、`case` 没有 `isExecutable`、监听器要放 `extensionElements` |
| 13 | 同一次部署两个同 key 流程定义 | Flowable 直接拒绝（`same key ... not allowed`），迁移演示的 v2 必须独立一次部署；配合 `enableDuplicateFiltering()` 才不会每次重启都涨版本号 |

## 决策

1. **固化校验工具**：新增 `tools/validate-engine-xml.ps1`，直接从两个引擎 jar 里解出官方 XSD
   （Flowable 的 BPMN20/CMMN11/DMN13、Camunda 的 BPMN20/CMMN10），按“引擎 × 文件类型”选择正确的 schema 与
   命名空间做严格校验；不合规就 exit 1。`tools/check-flow-resources.ps1` 继续负责资源/Bean/部署清单一致性。
2. **方言以引擎 jar 里的常量为准**，不靠文档记忆：需要时用 `javap -constants` / 源码 jar 查
   `BpmnModelConstants`、`CmmnModelConstants`、`CmmnXmlConstants`、`DmnModelConstants` 与 mapper 类名。
3. **CMMN 不再演示独立定时器计划项**：OMG CMMN schema 里没有 `timerEventDefinition`/`timerEvent` 这种
   planItemDefinition，两引擎的 `timerEventListener` 子元素又不统一，定时器改由 BPMN 侧充分演示
   （定时启动、边界定时器、中间定时器、催办非中断定时器、时限提醒）；CMMN 侧专注
   planItem / humanTask / task / milestone / entry+exit criterion / manualActivationRule / caseExecutionListener。
4. **Flowable 动态表单的边界说清楚**：7.1 的 spring-boot starter 家族不含 FormEngine（无 form-engine jar），
   因此 `.form` 只作为部署资源样例保留，可运行的表单技术走 BPMN 内嵌 `formProperty` + `FormService`。
5. 部署顺序固定为：BPMN(+form) 走 `RepositoryService`、DMN 走 `DmnRepositoryService`、CMMN 走
   `CmmnRepositoryService`，都带 `enableDuplicateFiltering()`；迁移第二版单独一次部署。

## 后果

- 正面：45 个流程资源在两引擎官方 schema 下 0 违规；两个应用冷启动 + 主链路（立项审批到 APPROVED、
  粮食入库、DMN 评估、CMMN 案例）实测跑通；同类方言错误以后在提交前就会被工具拦住。
- 负面：README 的技术矩阵必须区分“Camunda 方言”和“Flowable 方言”，不能再用一套写法糊过去。
- 待观察：Flowable 的 `timerEventListener`、FormEngine 相关能力如需要，得另加官方扩展模块，不在本项目范围。