# 双引擎同 JVM 共存，按 schema 分库

Status: superseded by ADR-0005

（已被取代。）曾计划单个 Spring Boot 应用内嵌 Camunda 与 Flowable 两套引擎、各绑独立 schema。后续用户明确要求两引擎各管各的业务域、互不调用，故放弃同 JVM 共存形态，改由 ADR-0005 描述的双独立应用结构承接。本文件保留仅作决策轨迹。

## Considered Options（历史）
- 两个独立微服务：贴近生产，但演示不到共存工程，运维复杂度也高。
- 同 schema 混表：物理上不可行。
