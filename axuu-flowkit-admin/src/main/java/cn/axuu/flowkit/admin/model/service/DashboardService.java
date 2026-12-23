package cn.axuu.flowkit.admin.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import cn.axuu.flowkit.admin.model.entity.BpmHookLog;
import cn.axuu.flowkit.admin.model.entity.BpmInstanceStartLog;
import cn.axuu.flowkit.admin.model.mapper.BpmHookLogMapper;
import cn.axuu.flowkit.admin.model.mapper.BpmInstanceStartLogMapper;
import cn.axuu.flowkit.admin.security.LoginPrincipal;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 驾驶舱聚合（M9，PLAN §5 增量2）：一个请求出全首页卡片，前端不拼五个列表接口。
 * 运行数走网关实例列表（数据范围在 UI 上是全局统计，故 ALL 语义；明细页仍受 DataScope 约束）。
 */
@Service
public class DashboardService {
    private final Map<String, EngineGateway> gateways;
    private final TaskService taskService;
    private final NotifyService notifyService;
    private final BpmInstanceStartLogMapper startLogMapper;
    private final BpmHookLogMapper hookLogMapper;

    public DashboardService(List<EngineGateway> gatewayList, TaskService taskService, NotifyService notifyService,
                            BpmInstanceStartLogMapper startLogMapper, BpmHookLogMapper hookLogMapper) {
        this.gateways = gatewayList.stream().collect(java.util.stream.Collectors.toMap(EngineGateway::engine, g -> g));
        this.taskService = taskService; this.notifyService = notifyService;
        this.startLogMapper = startLogMapper; this.hookLogMapper = hookLogMapper;
    }

    public Map<String, Object> summary(LoginPrincipal p) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Integer> running = new LinkedHashMap<>();
        int total = 0;
        for (Map.Entry<String, EngineGateway> e : gateways.entrySet()) {
            int n = e.getValue().countRunningInstances();
            running.put(e.getKey(), n);
            total += n;
        }
        out.put("runningByEngine", running);
        out.put("runningTotal", total);
        out.put("myTodo", taskService.todo(p.username(), taskService.groupsFor(p.roleCodes(), p.deptId()), 1, 1).get("total"));
        out.put("unread", notifyService.unreadCount(p.username()));
        LocalDateTime day0 = LocalDate.now().atStartOfDay();
        out.put("todayStarted", startLogMapper.selectCount(new QueryWrapper<BpmInstanceStartLog>().ge("created_at", day0)));
        out.put("timeout7d", hookLogMapper.selectCount(new QueryWrapper<BpmHookLog>()
                .eq("hook_type", "TIMEOUT").ge("created_at", day0.minusDays(6))));
        // 近 7 日发起趋势（按天补零，前端直接画）
        List<Map<String, Object>> trend = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            LocalDate d = LocalDate.now().minusDays(i);
            long c = startLogMapper.selectCount(new QueryWrapper<BpmInstanceStartLog>()
                    .ge("created_at", d.atStartOfDay()).lt("created_at", d.plusDays(1).atStartOfDay()));
            trend.add(Map.of("date", d.toString(), "count", c));
        }
        out.put("trend7d", trend);
        return out;
    }

}