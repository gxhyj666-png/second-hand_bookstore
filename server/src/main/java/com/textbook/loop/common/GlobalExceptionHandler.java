package com.textbook.loop.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理：业务异常按错误码返回，其余兜底 50000。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BizException.class)
    public ApiResponse<Void> handleBiz(BizException e) {
        return ApiResponse.fail(e.getCode(), e.getMessage());
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public ApiResponse<Void> handleValidation(BindException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(f -> f.getField() + " " + f.getDefaultMessage())
                .orElse("参数校验失败");
        return ApiResponse.fail(40000, msg);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ApiResponse<Void> handleUnreadable(HttpMessageNotReadableException e) {
        return ApiResponse.fail(40000, "请求体格式错误");
    }

    /**
     * 上传文件超过 Spring 的 max-file-size（100MB）时，容器会在这层就抛异常，
     * 走不到 FileController 的业务提示。这里翻译成人话，否则前端只能显示
     * 50000「服务器内部错误：MaxUploadSizeExceededException」。
     */
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ApiResponse<Void> handleTooLarge(org.springframework.web.multipart.MaxUploadSizeExceededException e) {
        return ApiResponse.fail(40000, "文件太大：视频不能超过 100MB、图片不能超过 10MB，请压缩后再上传");
    }

    /**
     * 已下架的接口（如 `POST /v1/verify/face`）会走到这里，而不是被
     * `Exception.class` 兜成 50000「服务器内部错误」。返回 HTTP 404 + 40400。
     */
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public org.springframework.http.ResponseEntity<ApiResponse<Void>> handleNoResource() {
        return org.springframework.http.ResponseEntity.status(404).body(ApiResponse.fail(40400, "接口不存在或已下架"));
    }

    @ExceptionHandler(Exception.class)
    public ApiResponse<Void> handleOther(Exception e) {
        log.error("unhandled exception", e);
        return ApiResponse.fail(50000, "服务器内部错误：" + e.getClass().getSimpleName());
    }
}
