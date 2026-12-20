package cn.axuu.flowkit.admin.common;

/**
 * 业务校验失败统一异常（消息直接回给调用方）。
 */
public class BizException extends RuntimeException {
    public BizException(String message) {
        super(message);
    }
}