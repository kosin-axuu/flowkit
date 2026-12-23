package cn.axuu.flowkit.flowable.open.security;

import java.util.Set;

/**
 * 外部业务系统可申请的运行动作（scope）、调用端与环境枚举。
 *
 * <ul>
 *   <li>{@code instance:start}：发起流程实例</li>
 *   <li>{@code instance:query}：按单号查实例、查轨迹、读变量</li>
 *   <li>{@code instance:withdraw}：撤回已办节点（后继未认领）</li>
 *   <li>{@code instance:variable}：写入/覆盖在途实例变量</li>
 *   <li>{@code task:query}：查待办/已办、查实例或单号当前任务、查可退回节点、查加签记录</li>
 *   <li>{@code task:claim}：认领/取消认领</li>
 *   <li>{@code task:complete}：办理（完成）任务</li>
 *   <li>{@code task:return}：退回上游节点</li>
 *   <li>{@code task:transfer}：转办</li>
 *   <li>{@code task:delegate}：委派/归还</li>
 *   <li>{@code task:sign}：前加签/后加签/减签</li>
 *   <li>{@code task:urge}：催办</li>
 *   <li>{@code task:cc}：手动抄送</li>
 * </ul>
 */
public final class OpenScopes {
    private OpenScopes() {}

    public static final String ORG_SYNC = "org:sync";
    public static final String ORG_QUERY = "org:query";

    /** 允许申请的全部 15 个动作权限标识。 */
    public static final Set<String> ALL = Set.of(
            "instance:start", "instance:query", "instance:withdraw", "instance:variable",
            "task:query", "task:claim", "task:complete", "task:return",
            "task:transfer", "task:delegate", "task:sign", "task:urge", "task:cc",
            ORG_SYNC, ORG_QUERY);

    /** 允许申请的调用端标识（{@code X-FK-Client}）。 */
    public static final Set<String> CLIENTS = Set.of("web", "app", "server");

    /** 允许申请的环境标识（与 {@code systemCode} 共同构成隔离边界）。 */
    public static final Set<String> ENVS = Set.of("dev", "test", "prod");
}
