package cn.axuu.flowkit.admin.common;

/**
 * 与引擎应用同构的统一返回包装（common 技术双写，ADR-0003 精神；admin 不依赖他们的 common）。
 */
public record ApiResponse<T>(boolean ok, T data, String error) {
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null);
    }

    public static <T> ApiResponse<T> error(String message) {
        return new ApiResponse<>(false, null, message);
    }
}