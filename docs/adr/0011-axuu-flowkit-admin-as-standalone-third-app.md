# 运行时流程管理由独立第三应用 axuu-flowkit-admin 承担

上下文：流程定义目前由两个 boot 应用的 DeploymentInitializer 在启动时从 classpath 程序化部署，改流程必须重启；需要运行时的流程定义全生命周期管理（建模→校验→部署→版本/挂起/删除）以及配套的组织、权限管理。决定：新增第三个独立 Spring Boot 应用 `axuu-flowkit-admin`（前后端分离，Vue3 + bpmn-js），作为唯一的管理界面与编排层，仅通过两个引擎应用已引入的官方引擎 REST 与之交互；引擎应用自身仍然无前端，也不集成 Camunda webapps / Flowable UI（ADR-0004 对官方 UI 的否决继续有效，且 Camunda 7 CE 的 Cockpit 本就只读、CE 已 EOL）。产品蓝图为流程模型→部署→版本全生命周期闭环（参考 dromara 芋道 yudao-module-bpm 的设计思想，MIT，不搬其平台代码）。

## Consequences
- ADR-0004 的"无前端"收窄为"引擎应用内无前端"；`axuu-flowkit-admin` 另计。
- ADR-0005 隔离原则保持：admin 对引擎只有 HTTP 依赖，admin 宕机不影响流程运行；两引擎应用依旧互不引用。
- admin 需要自己的 MySQL schema（`flowkit_admin`）：流程模型（草稿态 XML）、组织主数据、审计与登录。
- 官方 REST 覆盖不到的能力已按"子任务树 + 活动状态变更"路线消解（ADR-0014），不设通用桥接端点模块；引擎应用内唯一允许新增的代码是通用能力 Delegate（如超时通知出口，经用户确认），其中不得含任何管理端业务逻辑；候选人策略的计算位置尚未敲定，定稿后另记 ADR。
- 管理通道自带认证（Spring Security + JWT），引擎 REST 不对外网暴露；这同时补上"运行时改流程"的安全缺口。