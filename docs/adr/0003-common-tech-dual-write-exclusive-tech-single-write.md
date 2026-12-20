# 共性技术双写、独门技术单写的覆盖策略

目标“流程引擎技术全用上”。决定：两引擎都具备的共性技术（BPMN 全元素、网关、事件、子流程/调用活动、多实例、监听器、异步延续、脚本、用户任务、表单、DMN、CMMN、多租户、历史、作业、迁移）在 Camunda 与 Flowable 上**各实现一遍**以便对照；各自独门技术只在其引擎实现——Camunda：External Task、细粒度 Authorization；Flowable：动态 flow（changeActivityState 任意跳转）、历史清理。代价是工程量翻倍，收益是 README 的“技术 × 引擎”矩阵每一行都有可运行证据。
