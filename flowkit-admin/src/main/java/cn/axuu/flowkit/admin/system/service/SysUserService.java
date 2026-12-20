package cn.axuu.flowkit.admin.system.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.engine.OrgSyncService;
import cn.axuu.flowkit.admin.system.dto.Reqs;
import cn.axuu.flowkit.admin.system.entity.SysDept;
import cn.axuu.flowkit.admin.system.entity.SysRole;
import cn.axuu.flowkit.admin.system.entity.SysUser;
import cn.axuu.flowkit.admin.system.entity.SysUserPost;
import cn.axuu.flowkit.admin.system.entity.SysUserRole;
import cn.axuu.flowkit.admin.system.mapper.SysDeptMapper;
import cn.axuu.flowkit.admin.system.mapper.SysRoleMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserPostMapper;
import cn.axuu.flowkit.admin.system.mapper.SysUserRoleMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import cn.axuu.flowkit.admin.security.PasswordCrypto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 用户 CRUD（组织主数据权威源，ADR-0012）。
 * 事务内只入队同步任务（DB 写），真实推送由调度器在提交后消费——回滚即不同步。
 */
@Service
public class SysUserService {
    /** 账号即引擎 principal：限 NCName 风格字符，创建后不可改。 */
    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{1,63}$");

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysUserPostMapper userPostMapper;
    private final SysRoleMapper roleMapper;
    private final SysDeptMapper deptMapper;
    private final PasswordEncoder encoder;
    private final OrgSyncService sync;
    private final PasswordCrypto crypto;

    public SysUserService(SysUserMapper userMapper, SysUserRoleMapper userRoleMapper, SysUserPostMapper userPostMapper,
                          SysRoleMapper roleMapper, SysDeptMapper deptMapper, PasswordEncoder encoder, OrgSyncService sync, PasswordCrypto crypto) {
        this.userMapper = userMapper; this.userRoleMapper = userRoleMapper; this.userPostMapper = userPostMapper;
        this.roleMapper = roleMapper; this.deptMapper = deptMapper; this.encoder = encoder; this.sync = sync; this.crypto = crypto;
    }

    public Page<SysUser> page(int page, int size, String keyword, Integer status, Long deptId) {
        QueryWrapper<SysUser> qw = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) qw.and(w -> w.like("username", keyword).or().like("nickname", keyword));
        if (status != null) qw.eq("status", status);
        if (deptId != null) qw.eq("dept_id", deptId);
        qw.orderByAsc("id");
        Page<SysUser> p = userMapper.selectPage(new Page<>(page, size), qw);
        p.getRecords().forEach(u -> u.setPassword(null));
        return p;
    }

    public Map<String, Object> detail(Long id) {
        SysUser u = mustGet(id);
        u.setPassword(null);
        List<Long> roleIds = new ArrayList<>();
        userRoleMapper.selectList(new QueryWrapper<SysUserRole>().eq("user_id", id)).forEach(r -> roleIds.add(r.getRoleId()));
        List<Long> postIds = new ArrayList<>();
        userPostMapper.selectList(new QueryWrapper<SysUserPost>().eq("user_id", id)).forEach(r -> postIds.add(r.getPostId()));
        return Map.of("user", u, "roleIds", roleIds, "postIds", postIds);
    }

    @Transactional
    public SysUser create(Reqs.UserReq req) {
        if (!USERNAME.matcher(req.username()).matches()) throw new BizException("账号需以字母开头，仅含字母数字_-，长度2-64");
        if (req.password() == null || req.password().isBlank()) throw new BizException("新用户必须提供初始密码");
        if (userMapper.selectCount(new QueryWrapper<SysUser>().eq("username", req.username())) > 0) throw new BizException("账号已存在: " + req.username());
        SysUser u = new SysUser();
        u.setUsername(req.username()); u.setNickname(req.nickname());
        u.setPassword(encoder.encode(crypto.open(req.password()))); // Delegating -> {bcrypt}...
        u.setEmail(req.email()); u.setMobile(req.mobile()); u.setDeptId(req.deptId());
        u.setStatus(req.status() == null ? Constants.STATUS_ENABLED : req.status());
        u.setTenantId(""); u.setRemark(req.remark());
        try {
            userMapper.insert(u); // 逻辑删除行仍占 uk_username，撞键转业务错
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new BizException("账号已存在(含历史回收): " + req.username());
        }
        replaceRelations(u.getId(), req.roleIds(), req.postIds());
        sync.userUpsert(u);
        fanOutJoinedGroups(sync.groupsOfUser(u)); // 新建即入组：组关系要推引擎（前科：锚点静默失配）
        return u;
    }

    @Transactional
    public void update(Long id, Reqs.UserReq req) {
        SysUser u = mustGet(id);
        List<String> beforeGroups = sync.groupsOfUser(u);
        u.setNickname(req.nickname()); u.setEmail(req.email()); u.setMobile(req.mobile());
        u.setDeptId(req.deptId());
        if (req.status() != null) u.setStatus(req.status());
        u.setRemark(req.remark());
        if (req.password() != null && !req.password().isBlank()) u.setPassword(encoder.encode(crypto.open(req.password())));
        userMapper.updateById(u);
        replaceRelations(id, req.roleIds(), req.postIds());
        List<String> afterGroups = sync.groupsOfUser(u);
        sync.userUpsert(u);
        fanOutJoinedGroups(afterGroups);
        fanOutLeftGroups(beforeGroups, afterGroups, u.getUsername());
    }

    @Transactional
    public void delete(Long id) {
        SysUser u = mustGet(id);
        if ("admin".equals(u.getUsername())) throw new BizException("内置 admin 不可删除");
        List<String> groups = sync.groupsOfUser(u);
        userRoleMapper.delete(new QueryWrapper<SysUserRole>().eq("user_id", id));
        userPostMapper.delete(new QueryWrapper<SysUserPost>().eq("user_id", id));
        userMapper.deleteById(id);
        sync.userDelete(u.getUsername());
        fanOutLeftGroups(groups, List.of(), u.getUsername());
    }

    public void resetPassword(Long id, String newPwd) {

        newPwd = crypto.open(newPwd); // M11: 密文入口
        if (newPwd == null || newPwd.length() < 8) throw new BizException("新密码至少 8 位");
        SysUser u = mustGet(id);
        u.setPassword(encoder.encode(newPwd));
        userMapper.updateById(u);
    }

    private SysUser mustGet(Long id) {
        SysUser u = userMapper.selectById(id);
        if (u == null) throw new BizException("用户不存在: " + id);
        return u;
    }

    private void replaceRelations(Long userId, List<Long> roleIds, List<Long> postIds) {
        userRoleMapper.delete(new QueryWrapper<SysUserRole>().eq("user_id", userId));
        if (roleIds != null) for (Long rid : roleIds) {
            SysUserRole ur = new SysUserRole(); ur.setUserId(userId); ur.setRoleId(rid); userRoleMapper.insert(ur);
        }
        userPostMapper.delete(new QueryWrapper<SysUserPost>().eq("user_id", userId));
        if (postIds != null) for (Long pid : postIds) {
            SysUserPost up = new SysUserPost(); up.setUserId(userId); up.setPostId(pid); userPostMapper.insert(up);
        }
    }

    /** 用户加入的组：把组整体重推一遍（组不存在会创建，成员按 admin 真相源全量补齐）。 */
    private void fanOutJoinedGroups(List<String> groups) {
        for (String g : groups) {
            if (g.startsWith(Constants.GROUP_DEPT_PREFIX)) {
                SysDept d = deptMapper.selectById(Long.valueOf(g.substring(Constants.GROUP_DEPT_PREFIX.length())));
                if (d != null) sync.deptGroupUpsert(d, List.of());
            } else {
                SysRole r = roleMapper.selectOne(new QueryWrapper<SysRole>().eq("code", g));
                if (r != null) sync.roleGroupUpsert(r, List.of());
            }
        }
    }

    /** 用户离开了某些组 -> 通知引擎把这些组的成员表里移除他（角色组/部门组分别重推）。 */
    private void fanOutLeftGroups(List<String> before, List<String> after, String username) {
        for (String g : before) {
            if (after.contains(g)) continue;
            if (g.startsWith(Constants.GROUP_DEPT_PREFIX)) {
                Long deptId = Long.valueOf(g.substring(Constants.GROUP_DEPT_PREFIX.length()));
                SysDept d = deptMapper.selectById(deptId);
                if (d != null) sync.deptGroupUpsert(d, List.of(username));
            } else {
                SysRole r = roleMapper.selectOne(new QueryWrapper<SysRole>().eq("code", g));
                if (r != null) sync.roleGroupUpsert(r, List.of(username));
            }
        }
    }
}
