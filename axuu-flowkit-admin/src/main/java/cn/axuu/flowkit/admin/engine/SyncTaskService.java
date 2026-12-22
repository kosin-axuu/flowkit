package cn.axuu.flowkit.admin.engine;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.axuu.flowkit.admin.common.Constants;
import cn.axuu.flowkit.admin.system.entity.AdminSyncTask;
import cn.axuu.flowkit.admin.system.mapper.AdminSyncTaskMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 同步补偿队列：组织变更在事务内入队（同键 PENDING 覆盖旧任务），调度器 5s 消费。
 * 引擎宕机时任务留在队列，恢复后自动补齐——这就是"单向同步"的工程兜底（ADR-0012）。
 */
@Service
public class SyncTaskService {
    private static final Logger log = LoggerFactory.getLogger(SyncTaskService.class);
    private static final int MAX_RETRIES = 6;

    private final AdminSyncTaskMapper taskMapper;
    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, EngineIdentityClient> clients;

    public SyncTaskService(AdminSyncTaskMapper taskMapper, List<EngineIdentityClient> clientList) {
        this.taskMapper = taskMapper;
        this.clients = clientList.stream().collect(Collectors.toMap(EngineIdentityClient::engine, Function.identity()));
    }

    public void enqueue(String engine, String entityType, String entityId, String op, Object payload) {
        taskMapper.delete(new QueryWrapper<AdminSyncTask>()
                .eq("engine", engine).eq("entity_type", entityType).eq("entity_id", entityId).eq("status", Constants.SYNC_PENDING));
        AdminSyncTask t = new AdminSyncTask();
        t.setEngine(engine);
        t.setEntityType(entityType);
        t.setEntityId(entityId);
        t.setOp(op);
        try {
            t.setPayload(json.writeValueAsString(payload));
        } catch (Exception e) {
            throw new IllegalStateException("payload 序列化失败", e);
        }
        t.setStatus(Constants.SYNC_PENDING);
        t.setRetries(0);
        t.setNextRetryAt(LocalDateTime.now());
        taskMapper.insert(t);
    }

    public void enqueueAllEngines(String entityType, String entityId, String op, Object payload) {
        enqueue(Constants.ENGINE_CAMUNDA, entityType, entityId, op, payload);
        enqueue(Constants.ENGINE_FLOWABLE, entityType, entityId, op, payload);
    }

    @Scheduled(fixedDelay = 5000)
    public void drain() {
        List<AdminSyncTask> due = taskMapper.selectList(new QueryWrapper<AdminSyncTask>()
                .in("status", Constants.SYNC_PENDING, Constants.SYNC_FAILED)
                .le("next_retry_at", LocalDateTime.now())
                .orderByAsc("id") // id 即入队序：created_at 秒级精度会乱序，用户任务必须先于组关系
                .last("LIMIT 30"));
        for (AdminSyncTask t : due) run(t);
    }

    public void run(AdminSyncTask t) {
        EngineIdentityClient client = clients.get(t.getEngine());
        if (client == null) {
            fail(t, "未知引擎 " + t.getEngine());
            return;
        }
        try {
            if (Constants.OP_DELETE.equals(t.getOp())) {
                if (Constants.ENTITY_USER.equals(t.getEntityType())) client.deleteUser(t.getEntityId());
                else client.deleteGroup(t.getEntityId());
            } else if (Constants.ENTITY_USER.equals(t.getEntityType())) {
                client.upsertUser(json.readValue(t.getPayload(), Payloads.UserPayload.class));
            } else {
                client.upsertGroup(json.readValue(t.getPayload(), Payloads.GroupPayload.class));
            }
            t.setStatus(Constants.SYNC_SUCCESS);
            t.setLastError(null);
        } catch (Exception e) {
            fail(t, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return;
        }
        taskMapper.updateById(t);
    }

    private void fail(AdminSyncTask t, String err) {
        t.setRetries(t.getRetries() + 1);
        t.setLastError(err.length() > 500 ? err.substring(0, 500) : err);
        t.setStatus(t.getRetries() >= MAX_RETRIES ? Constants.SYNC_DEAD : Constants.SYNC_FAILED);
        t.setNextRetryAt(LocalDateTime.now().plusSeconds(30L * (1L << Math.min(t.getRetries(), 5))));
        log.warn("同步任务失败 engine={} type={} id={} retries={}: {}", t.getEngine(), t.getEntityType(), t.getEntityId(), t.getRetries(), err);
        taskMapper.updateById(t);
    }

    public void retryNow(Long taskId) {
        AdminSyncTask t = taskMapper.selectById(taskId);
        if (t == null) throw new cn.axuu.flowkit.admin.common.BizException("任务不存在");
        t.setStatus(Constants.SYNC_PENDING);
        t.setRetries(0);
        t.setNextRetryAt(LocalDateTime.now());
        taskMapper.updateById(t);
    }
}