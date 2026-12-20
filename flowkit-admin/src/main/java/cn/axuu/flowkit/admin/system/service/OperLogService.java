package cn.axuu.flowkit.admin.system.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.axuu.flowkit.admin.system.entity.SysOperLog;
import cn.axuu.flowkit.admin.system.mapper.SysOperLogMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OperLogService {
    private final SysOperLogMapper mapper;

    public OperLogService(SysOperLogMapper mapper) {
        this.mapper = mapper;
    }

    public Page<SysOperLog> page(int page, int size, String module, String opType, String operator, String keyword) {
        QueryWrapper<SysOperLog> qw = new QueryWrapper<>();
        if (module != null && !module.isBlank()) qw.eq("module", module);
        if (opType != null && !opType.isBlank()) qw.eq("op_type", opType);
        if (operator != null && !operator.isBlank()) qw.like("operator", operator);
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like("op_desc", keyword).or().like("request_uri", keyword).or().like("error_msg", keyword));
        }
        qw.orderByDesc("id");
        return mapper.selectPage(new Page<>(page, size), qw);
    }

    public void record(SysOperLog log) {
        if (log.getCreatedAt() == null) log.setCreatedAt(java.time.LocalDateTime.now());
        if (log.getRequestParam() != null && log.getRequestParam().length() > 2000) {
            log.setRequestParam(log.getRequestParam().substring(0, 2000));
        }
        if (log.getErrorMsg() != null && log.getErrorMsg().length() > 1000) {
            log.setErrorMsg(log.getErrorMsg().substring(0, 1000));
        }
        mapper.insert(log);
    }

    @Transactional
    public void delete(Long id) {
        mapper.deleteById(id);
    }

    @Transactional
    public void clear() {
        mapper.delete(new QueryWrapper<>());
    }
}
