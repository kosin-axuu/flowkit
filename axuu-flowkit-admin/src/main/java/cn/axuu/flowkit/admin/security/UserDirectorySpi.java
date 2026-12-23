package cn.axuu.flowkit.admin.security;

import java.util.List;

/**
 * 管理台只读用户目录 SPI（可插拔点）。
 * <p>
 * 管理台自身不维护任何员工档案表（无 {@code sys_user} / {@code sys_dept} / {@code sys_post}），
 * 仅维护本后台的「角色 / 菜单 / 账号授权」。
 * <ul>
 *   <li>默认由 {@link LocalUserDirectorySpi} 提供配置中的本地应急超管账号；</li>
 *   <li>公司内网部署时，注册自定义 {@code @Component} 实现本接口对接公司现成用户中心 / SSO / 企微接口即可自动接管。</li>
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

    /** 可选：解析某用户的部门负责人账号（供 START_USER_DEPT_LEADER 派单策略使用，默认返回 null）。 */
    default String findDeptLeader(String username) {
        return null;
    }
}
