# 一期任务工作台只承载设计器流程（后续由 ADR-0018 扩展 CUSTOM）

上下文：任务工作台（M4）的表单有两种来源——设计器新画流程的动态表单（JSON → 流程变量），与外部业务系统的业务表单。决定：一期工作台只承载**设计器流程（NORMAL）**；业务单据不硬编码进 admin。

**后续（ADR-0018）**：以远程 HTTP 适配器启用 `form_type=CUSTOM`，业务案例统一落在 `axuu-flowkit-biz-example`，admin 只认适配器契约。本 ADR 的「不做硬编码业务表单」仍然成立。

## Considered Options
- 一期就打通业务表单模式——拒绝：要吞下具体业务线契约，工期翻倍，且把 admin 重新耦合回业务域，违背 ADR-0011 的旁观者定位。

## Consequences
- 一期：NORMAL 设计器流程走工作台全量能力；业务单据不内嵌。
- 术语：设计器流程（NORMAL） / 适配器业务表单（CUSTOM，见 ADR-0018）。