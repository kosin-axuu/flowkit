package cn.axuu.flowkit.open.client;

/**
 * 外部接入应用的组织架构与人员数据源模式。
 * <ul>
 *   <li>{@link #PUBLIC_OA}（默认）：复用公司公共人事 OA 系统，不在引擎内建表维护组织人员。</li>
 *   <li>{@link #SELF_MANAGED}：在引擎内建 {@code open_org_*} 表自维护独立组织人员，并强制绑定 {@code tenantId = systemCode}。</li>
 * </ul>
 */
public enum OpenOrgMode {
    PUBLIC_OA,
    SELF_MANAGED
}
