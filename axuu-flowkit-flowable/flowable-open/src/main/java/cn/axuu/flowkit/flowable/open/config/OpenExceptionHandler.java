package cn.axuu.flowkit.flowable.open.config;

import cn.axuu.flowkit.flowable.open.security.OpenContext;

import cn.axuu.flowkit.flowable.common.ApiResponse;
import cn.axuu.flowkit.flowable.common.BizException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 开放接口异常映射：BizException 统一返 HTTP 400 并同步写入审计错误原因。 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "cn.axuu.flowkit.flowable.open")
public class OpenExceptionHandler {
    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> biz(BizException e) {
        OpenContext.markError(e.getMessage());
        return ResponseEntity.badRequest().body(ApiResponse.fail(e.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> other(Exception e) {
        Throwable cur = e.getCause();
        while (cur != null) {
            if (cur instanceof BizException biz) {
                OpenContext.markError(biz.getMessage());
                return ResponseEntity.badRequest().body(ApiResponse.fail(biz.getMessage()));
            }
            cur = cur.getCause();
        }
        String msg = e.getClass().getSimpleName() + ": " + e.getMessage();
        OpenContext.markError(msg);
        return ResponseEntity.internalServerError().body(ApiResponse.fail(msg));
    }
}
