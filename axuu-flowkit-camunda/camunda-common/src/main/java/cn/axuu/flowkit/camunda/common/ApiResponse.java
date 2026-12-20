package cn.axuu.flowkit.camunda.common;

import java.util.Map;

/**
 * 统一 REST 返回包装。
 */
public record ApiResponse<T>(boolean ok, T data, String error) {
    public static <T> ApiResponse<T> ok(T d) {
        return new ApiResponse<>(true, d, null);
    }

    public static <T> ApiResponse<T> fail(String e) {
        return new ApiResponse<>(false, null, e);
    }

    public static ApiResponse<Map<String, Object>> okMap(Map<String, Object> d) {
        return new ApiResponse<>(true, d, null);
    }
}
