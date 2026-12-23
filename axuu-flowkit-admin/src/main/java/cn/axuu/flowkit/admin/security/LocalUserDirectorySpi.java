package cn.axuu.flowkit.admin.security;

import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.system.entity.SysUser;
import cn.axuu.flowkit.admin.system.mapper.SysUserMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 默认本地用户目录实现（仅当宿主未提供自定义 {@link UserDirectorySpi} Bean 时生效，保证开箱即用）。
 */
@Component
@ConditionalOnMissingBean(UserDirectorySpi.class)
public class LocalUserDirectorySpi implements UserDirectorySpi {
    private final SysUserMapper userMapper;

    public LocalUserDirectorySpi(SysUserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @Override
    public UserProfile findByUsername(String username) {
        if (username == null || username.isBlank()) return null;
        SysUser u = userMapper.selectOne(new QueryWrapper<SysUser>().eq("username", username.trim()));
        return u == null ? null : toProfile(u);
    }

    @Override
    public List<UserProfile> search(String keyword, int limit) {
        int max = Math.max(1, Math.min(200, limit));
        QueryWrapper<SysUser> qw = new QueryWrapper<SysUser>()
                .eq("status", Constants.STATUS_ENABLED)
                .orderByAsc("id");
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            qw.and(w -> w.like("username", kw).or().like("nickname", kw));
        }
        return userMapper.selectPage(new Page<>(1, max), qw).getRecords().stream()
                .map(LocalUserDirectorySpi::toProfile)
                .toList();
    }

    private static UserProfile toProfile(SysUser u) {
        return new UserProfile(
                u.getUsername(),
                u.getNickname() == null || u.getNickname().isBlank() ? u.getUsername() : u.getNickname(),
                u.getDeptId() == null ? null : String.valueOf(u.getDeptId()),
                u.getEmail(),
                Constants.STATUS_ENABLED.equals(u.getStatus())
        );
    }
}
