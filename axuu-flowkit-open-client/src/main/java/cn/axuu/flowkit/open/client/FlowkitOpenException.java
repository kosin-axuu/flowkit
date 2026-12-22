package cn.axuu.flowkit.open.client;

/**
 * 调用 FlowKit 开放接口（{@code /api/open/**}）失败时抛出的运行时异常。
 */
public class FlowkitOpenException extends RuntimeException {
    private final int httpStatus;

    public FlowkitOpenException(int httpStatus, String message) {
        super(message);
        this.httpStatus = httpStatus;
    }

    public FlowkitOpenException(int httpStatus, String message, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
    }

    /**
     * 服务端返回的 HTTP 状态码；网络/序列化等本地异常时为 {@code 0}。
     */
    public int getHttpStatus() {
        return httpStatus;
    }
}
