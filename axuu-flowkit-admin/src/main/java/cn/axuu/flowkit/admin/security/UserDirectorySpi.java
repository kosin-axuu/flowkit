package cn.axuu.flowkit.admin.security;

import java.util.List;

/**
 * 管理台只读用户目录 SPI（可插拔点）。
 * <p>
 * 管理台自身仅维护「角色 / 菜单 / 账号授权」等 RBAC 数据，不作为公司人员主数据源。
 * <ul>
 *   <li>开源/本地演示默认由 {@link LocalUserDirectorySpi} 兜底（读取本地 {@code sys_user} 种子表）；</li>
 *   <li>公司内网部署时，只需注册自定义 {@code @Component} 实现本接口对接公司现成的用户中心 / SSO / 企微接口即可自动接管，
 *       无需外部系统配合改造。</li>
 * </ul>
 */
public interface UserDirectorySpi {

    /** 只读用户摘要（账号为全局统一标识，与公司 SSO 及流程引擎 assignee 对齐）。 */
    record UserProfile(String username, String nickname, String deptCode, String email, boolean enabled) {
    }

    /** 按账号查询用户展示信息；未查到返回 {@code null}。 */
    UserProfile findByUsername(String username);

    /** 按关键词检索可用用户（供角色成员授权、任务改派/加签下拉选人，最多返回 {@code limit} 条）。 */
    List<UserProfile> search(String keyword, int limit);
}
