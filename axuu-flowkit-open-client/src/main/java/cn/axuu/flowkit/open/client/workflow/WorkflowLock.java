package cn.axuu.flowkit.open.client.workflow;

/**
 * 流程操作并发锁 SPI（可选接入）。
 * <p>
 * 用于防止同一业务单据重复发起、同一任务并发办理或同一办结回调并发重入。
 * 默认实现为 {@link #NOOP}（无锁直通）；接入方可在外部基于 Redis / Redisson / 数据库行锁等自行实现并注入
 * {@link AbstractWorkflowHandler}。
 */
public interface WorkflowLock {

    /** 默认空实现：始终加锁成功、解锁空操作。 */
    WorkflowLock NOOP = new WorkflowLock() {
        @Override
        public boolean tryLock(String key) {
            return true;
        }

        @Override
        public void unlock(String key) {
            // no-op
        }
    };

    /**
     * 尝试获取指定键的锁。
     *
     * @param key 锁键（例如 {@code fk:start:leave:LEAVE-1001} 或 {@code fk:task:12345}）
     * @return {@code true} 表示加锁成功；{@code false} 表示锁被占用
     */
    boolean tryLock(String key);

    /**
     * 释放指定键的锁（模板方法保证在 {@code finally} 块中调用）。
     *
     * @param key 锁键
     */
    void unlock(String key);
}
