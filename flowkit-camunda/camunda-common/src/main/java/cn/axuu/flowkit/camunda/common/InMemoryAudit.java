package cn.axuu.flowkit.camunda.common;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Supplier;

/**
 * 监听器/引擎事件演示用的内存环形审计日志。
 * tour 的执行监听器、任务监听器、引擎全局事件监听器都往这里写，REST 查询端点读它。
 */
public final class InMemoryAudit {
    private static final int MAX = 500;
    private static final Deque<String> LOG = new ArrayDeque<>();

    private InMemoryAudit() {
    }

    public static synchronized void add(String source, Supplier<String> msg) {
        LOG.addFirst(LocalDateTime.now() + " [" + source + "] " + msg.get());
        while (LOG.size() > MAX) {
            LOG.removeLast();
        }
    }

    public static synchronized List<String> recent(int n) {
        List<String> out = new ArrayList<>();
        var it = LOG.iterator();
        while (it.hasNext() && out.size() < n) {
            out.add(it.next());
        }
        return out;
    }
}
