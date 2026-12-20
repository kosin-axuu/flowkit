package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.common.BizException;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.model.entity.BpmFormAdapter;
import cn.axuu.flowkit.admin.model.mapper.BpmFormAdapterMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

@Service
public class FormAdapterService {
    private static final Pattern CODE = Pattern.compile("^[a-z][a-z0-9_-]{1,63}$");
    private final BpmFormAdapterMapper mapper;

    public FormAdapterService(BpmFormAdapterMapper mapper) { this.mapper = mapper; }

    public Page<BpmFormAdapter> page(int page, int size, String keyword) {
        QueryWrapper<BpmFormAdapter> qw = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like("code", keyword).or().like("name", keyword));
        }
        return mapper.selectPage(new Page<>(page, size), qw.orderByDesc("id"));
    }

    public List<BpmFormAdapter> enabled() {
        return mapper.selectList(new QueryWrapper<BpmFormAdapter>()
                .eq("status", Constants.STATUS_ENABLED).orderByAsc("code"));
    }

    public BpmFormAdapter get(Long id) {
        BpmFormAdapter a = mapper.selectById(id);
        if (a == null) throw new BizException("适配器不存在");
        return a;
    }

    @Transactional
    public BpmFormAdapter create(BpmFormAdapter req) {
        if (req.getCode() == null || !CODE.matcher(req.getCode()).matches()) {
            throw new BizException("code 需小写字母开头，仅小写字母数字_-");
        }
        if (mapper.selectCount(new QueryWrapper<BpmFormAdapter>().eq("code", req.getCode())) > 0) {
            throw new BizException("code 已存在: " + req.getCode());
        }
        if (req.getName() == null || req.getName().isBlank()) throw new BizException("name 必填");
        if (req.getBaseUrl() == null || req.getBaseUrl().isBlank()) throw new BizException("baseUrl 必填");
        req.setId(null);
        if (req.getStatus() == null) req.setStatus(Constants.STATUS_ENABLED);
        if (req.getTimeoutMs() == null) req.setTimeoutMs(8000);
        mapper.insert(req);
        return req;
    }

    @Transactional
    public void update(Long id, BpmFormAdapter req) {
        BpmFormAdapter a = get(id);
        if (req.getName() != null) a.setName(req.getName());
        if (req.getBaseUrl() != null) a.setBaseUrl(req.getBaseUrl());
        if (req.getHmacSecret() != null) a.setHmacSecret(req.getHmacSecret().isBlank() ? null : req.getHmacSecret());
        if (req.getTimeoutMs() != null) a.setTimeoutMs(req.getTimeoutMs());
        if (req.getStatus() != null) a.setStatus(req.getStatus());
        if (req.getRemark() != null) a.setRemark(req.getRemark());
        mapper.updateById(a);
    }

    @Transactional
    public void delete(Long id) {
        get(id);
        mapper.deleteById(id);
    }
}
