# 业务表单以远程适配器多态接入公共管理端

上下文：axuu-flowkit-admin / admin-ui 是共用平台，不内嵌任何业务域语义。工作台已有 `NORMAL` 动态表单；业务单据需挂发起/办理时，不能把具体业务线写进管理端。决定：启用 `bpm_model.form_type=CUSTOM`，通过登记表 `bpm_form_adapter`（code + baseUrl）以 HTTP 契约多态调用外部业务系统；引擎生命周期仍由 admin 统一发起/办结（认领/加签/退回等平台能力不变）。

目标态**业务案例**统一放在独立工程 `axuu-flowkit-biz-example`（请假适配器演示、立项审批域、粮食轮转域等），彼此平级、互不融合，也不进入 admin。

## Considered Options

- 管理端硬编码立项/粮食表单——拒绝：破坏共用平台边界。
- iframe URL 插槽——隔离强但与工作台动作协同弱；本期不做。
- 远程 HTTP 适配器（本 ADR）——平台只认契约；业务线各自实现。

## Consequences

- CUSTOM 模型必须绑定已启用的 `form_adapter_code`；部署快照冗余 formType/adapterCode（版本自洽）。
- 适配器契约：`/ff-adapter/start-form|prepare-start|after-start|task-form|before-complete|after-complete`；可选 HMAC；失败策略：prepare/before 阻断，after* 旁路 WARN。
- 修订 ADR-0015：一期「不做硬编码业务表单」仍成立；允许经适配器接入，而非平台内嵌。
