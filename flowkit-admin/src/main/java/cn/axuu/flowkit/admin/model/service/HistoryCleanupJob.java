package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import cn.axuu.flowkit.admin.config.AdminProperties;
import cn.axuu.flowkit.admin.model.entity.BpmCCRecord;
import cn.axuu.flowkit.admin.model.entity.BpmDeferredAssign;
import cn.axuu.flowkit.admin.model.entity.BpmHookLog;
import cn.axuu.flowkit.admin.model.mapper.BpmCCRecordMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmDeferredAssignMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmHookLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 历史清理定时化（M21）：每日 03:30 按可配保留天数裁剪四张只增表。
 * 手动触发 POST /api/admin/system/cleanup/run（超管），返回各项删除数——e2e 也走它。
 */
@Service
public class HistoryCleanupJob {
    private static final Logger log = LoggerFactory.getLogger(HistoryCleanupJob.class);

    private final AdminProperties props;
    private final BpmHookLogMapper hookLogMapper;
    private final BpmDeferredAssignMapper deferredMapper;
    private final BpmCCRecordMapper ccMapper;
    private final cn.axuu.flowkit.admin.system.mapper.AdminSyncTaskMapper syncTaskMapper;

    public HistoryCleanupJob(AdminProperties props, BpmHookLogMapper hookLogMapper, BpmDeferredAssignMapper deferredMapper,
                             BpmCCRecordMapper ccMapper, cn.axuu.flowkit.admin.system.mapper.AdminSyncTaskMapper syncTaskMapper) {
        this.props = props; this.hookLogMapper = hookLogMapper; this.deferredMapper = deferredMapper;
        this.ccMapper = ccMapper; this.syncTaskMapper = syncTaskMapper;
    }

    @Scheduled(cron = "0 30 3 * * ?")
    public void scheduled() {
        if (!props.getCleanup().isEnabled()) return;
        var r = runOnce();
        log.info("M21 历史清理：{}", r);
    }

    public Map<String, Integer> runOnce() {
        AdminProperties.Cleanup c = props.getCleanup();
        Map<String, Integer> out = new LinkedHashMap<>();
        out.put("hookLog", hookLogMapper.delete(new QueryWrapper<BpmHookLog>()
                .lt("created_at", LocalDateTime.now().minusDays(c.getHookDays()))));
        out.put("deferred", deferredMapper.delete(new QueryWrapper<BpmDeferredAssign>()
                .ne("status", "PENDING").lt("created_at", LocalDateTime.now().minusDays(c.getDeferredDays()))));
        out.put("ccRead", ccMapper.delete(new QueryWrapper<BpmCCRecord>()
                .eq("read_flag", 1).lt("created_at", LocalDateTime.now().minusDays(c.getCcReadDays()))));
        out.put("syncTask", syncTaskMapper.delete(new QueryWrapper<cn.axuu.flowkit.admin.system.entity.AdminSyncTask>()
                .eq("status", "SUCCESS").lt("created_at", LocalDateTime.now().minusDays(c.getSyncDays()))));
        return out;
    }
}