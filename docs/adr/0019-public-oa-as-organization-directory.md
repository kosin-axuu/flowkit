# 公共组织由独立人事 OA 作为权威目录

上下文：接入申请通过 `orgMode` 在 `PUBLIC_OA` 与 `SELF_MANAGED` 间选择。若公共模式把组织数据同步进引擎 `open_org_*`，会重新制造多份副本并混淆两种权威源；若要求每个业务系统自行查询人事系统并传完整快照，待办候选组、数据范围、转办与兜底校验又无法统一工作。

决定：`SELF_MANAGED` 继续由接入应用在引擎 `open_org_*` 中维护并强制 `tenantId=systemCode`；`PUBLIC_OA` 的组织权威源是独立子项目 `axuu-flowkit-oa-mock`，对外提供只读组织目录 HTTP API。引擎侧抽象 `OrgDirectoryProvider`，由 `OpenOrgRouter` 按 `OpenContext.orgMode`（异步任务按 `_flowkit_org_mode`）路由到 `LocalDbOrgProvider` 或 `ExternalOaOrgProvider`，统一解析人员、部门负责人、角色/部门/岗位候选组、数据范围与批量有效性，不把公共 OA 全量灌入引擎表；`identity.mode=managed` 仍是总校验开关。目录 API 使用可选 HMAC-SHA256；`ExternalOaOrgProvider` 按短 TTL 缓存、故障 fail-closed 消费。

## Considered Options

- 公共 OA 全量同步进每个引擎的 `open_org_*`：重复存储、时效漂移，且与 `SELF_MANAGED` 争用同一组表。
- 业务方各查各传完整组织入参：发起阶段可行，但运行期查询待办、动态派单、加签与数据权限缺少统一来源。
- 独立公共目录 API + 提供者路由（本 ADR）：公共 OA 保持唯一权威源，引擎获得稳定查询边界。

## Consequences

- 公共目录不可达时，缓存未命中或过期必须阻断校验，不能静默放行为“无组织”。
- 引擎历史只保存账号/编码，展示姓名、部门与负责人时仍依赖目录解析或业务快照。
- 公共 OA 不需要复制接入应用的流程租户；`PUBLIC_OA` 不授予 `org:sync`。
- 管理台自身的 `sys_user/sys_dept/sys_role` 与公共人事 OA 是两个边界，需要时通过 HTTP 对接而非直连数据库。
