package cn.axuu.flowkit.admin.capability;

import cn.axuu.flowkit.admin.config.AdminProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 能力注册表（M16）：聚合全部贡献者；engine 组带 30s 缓存的在线探活。
 */
@Service
public class CapabilityService {
    private static final Logger log = LoggerFactory.getLogger(CapabilityService.class);
    private static final long PROBE_TTL_MS = 30_000;

    private final List<CapabilityContributor> contributors;
    private final AdminProperties props;
    private volatile long probeAt = 0;
    private volatile Map<String, Boolean> probeResult = Map.of();

    public CapabilityService(List<CapabilityContributor> contributors, AdminProperties props) {
        this.contributors = contributors;
        this.props = props;
    }

    public Map<String, List<Capability>> all() {
        Map<String, List<Capability>> out = new LinkedHashMap<>();
        for (CapabilityContributor c : contributors) {
            List<Capability> items = new ArrayList<>();
            for (Capability cap : c.list()) {
                items.add("engine".equals(cap.group()) ? withProbe(cap) : cap);
            }
            out.put(c.group(), items);
        }
        return out;
    }

    public List<Capability> group(String group) {
        return all().getOrDefault(group, List.of());
    }

    private Capability withProbe(Capability cap) {
        boolean online = probe(cap.code());
        return new Capability(cap.group(), cap.code(), cap.label(), cap.mode(), cap.paramKind(), online, cap.description());
    }

    private boolean probe(String engine) {
        long now = System.currentTimeMillis();
        if (now - probeAt > PROBE_TTL_MS) {
            Map<String, Boolean> m = new LinkedHashMap<>();
            m.put("flowable", reachable(props.getEngines().getFlowableBaseUrl() + "/runtime/tasks?maxResults=1"));
            m.put("camunda", reachable(props.getEngines().getCamundaBaseUrl() + "/task?maxResults=1"));
            probeResult = m;
            probeAt = now;
        }
        return probeResult.getOrDefault(engine, false);
    }

    private static boolean reachable(String url) {
        try {
            RestClient.builder().build().get().uri(url).retrieve().toBodilessEntity();
            return true;
        } catch (Exception e) {
            log.debug("引擎探活失败 {}: {}", url, e.getMessage());
            return false;
        }
    }
}