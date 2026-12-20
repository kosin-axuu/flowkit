package cn.axuu.flowkit.admin.security;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.system.entity.SysUser;
import cn.axuu.flowkit.admin.system.mapper.SysUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 种子口令 bcrypt 全量迁移（M21）：启动时把 {noop}xxx 重编码为 {bcrypt}，幂等（已迁移自动跳过）。
 * 开关 flowkit.security.migrate-noop=false 可关（默认开）。
 */
@Component
public class NoopPasswordMigrator implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(NoopPasswordMigrator.class);

    private final SysUserMapper userMapper;
    private final PasswordEncoder encoder;
    private final cn.axuu.flowkit.admin.config.AdminProperties props;

    public NoopPasswordMigrator(SysUserMapper userMapper, PasswordEncoder encoder, cn.axuu.flowkit.admin.config.AdminProperties props) {
        this.userMapper = userMapper; this.encoder = encoder; this.props = props;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!props.getSecurity().isMigrateNoop()) { log.info("M21 noop 迁移开关关闭"); return; }
        int n = 0;
        for (SysUser u : userMapper.selectList(new QueryWrapper<SysUser>().likeRight("password", "{noop}"))) {
            String plain = u.getPassword().substring("{noop}".length());
            u.setPassword(encoder.encode(plain)); // Delegating -> {bcrypt}
            userMapper.updateById(u);
            n++;
        }
        log.info("M21 种子口令迁移完成：{} 个 {noop} 账号已转 bcrypt（幂等，重启不重复）", n);
    }
}