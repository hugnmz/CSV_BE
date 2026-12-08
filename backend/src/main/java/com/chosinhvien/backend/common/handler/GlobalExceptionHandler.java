package com.chosinhvien.backend.common.handler;

import com.chosinhvien.backend.common.exception.BaseBusinessException;
import com.chosinhvien.backend.common.exception.ErrorCode;
import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 1. Bắt tất cả các ngoại lệ nghiệp vụ thừa kế từ BaseBusinessException (HTTP)
     */
    @ExceptionHandler(BaseBusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBaseBusinessException(
            BaseBusinessException ex, HttpServletRequest request) {
        log.warn("Ngoại lệ nghiệp vụ [{} - {}] tại [{} {}]: {}",
                ex.getErrorCode().getCode(), ex.getErrorCode().name(),
                request.getMethod(), request.getRequestURI(), ex.getMessage());

        ResponseEntity<ApiResponse<Void>> response = ResponseBuilder.error(
                ex.getHttpStatus(),
                ex.getErrorCode().getCode(),
                ex.getMessage(),
                ex.getDetails()
        );
        return withPath(response, request.getRequestURI());
    }

    /**
     * 2. Bắt lỗi phân quyền 403 từ @PreAuthorize / Spring Security
     */
    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(
            org.springframework.security.access.AccessDeniedException ex, HttpServletRequest request) {
        log.warn("Truy cập bị từ chối (403) tại [{} {}]: {}",
                request.getMethod(), request.getRequestURI(), ex.getMessage());
        return withPath(ResponseBuilder.error(
                        HttpStatus.FORBIDDEN,
                        ErrorCode.ACCESS_DENIED.getCode(),
                        ErrorCode.ACCESS_DENIED.getDefaultMessage(),
                        null),
                request.getRequestURI());
    }

    /**
     * 3. Bắt lỗi xác thực 401
     */
    @ExceptionHandler(org.springframework.security.core.AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthentication(
            org.springframework.security.core.AuthenticationException ex, HttpServletRequest request) {
        log.warn("Chưa xác thực (401) tại [{} {}]: {}",
                request.getMethod(), request.getRequestURI(), ex.getMessage());
        return withPath(ResponseBuilder.error(
                        HttpStatus.UNAUTHORIZED,
                        ErrorCode.UNAUTHENTICATED.getCode(),
                        ErrorCode.UNAUTHENTICATED.getDefaultMessage(),
                        null),
                request.getRequestURI());
    }

    /**
     * 4. Bắt lỗi Validation (@Valid) và ghi log rõ trường nào bị sai
     */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest webRequest) {
        Map<String, String> errors = ex.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(
                        FieldError::getField,
                        fieldError -> fieldError.getDefaultMessage() != null
                                ? fieldError.getDefaultMessage()
                                : "Invalid value",
                        (existing, replacement) -> existing
                ));

        String path = webRequest instanceof ServletWebRequest swr
                ? swr.getRequest().getRequestURI() : null;

        log.warn("Validation thất bại tại [{}]: {}", path, errors);

        ApiResponse<Void> body = ApiResponse.<Void>builder()
                .success(false)
                .status(HttpStatus.BAD_REQUEST.value())
                .errorCode(ErrorCode.VALIDATION_FAILED.getCode())
                .requestId(ResponseBuilder.getCurrentRequestId())
                .timestamp(LocalDateTime.now().format(FORMATTER))
                .message(ErrorCode.VALIDATION_FAILED.getDefaultMessage())
                .path(path)
                .data(null)
                .errors(errors)
                .duration(null)
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    /**
     * 5. Chốt chặn đồng bộ toàn bộ lỗi chuẩn của Spring MVC (Sai JSON, Sai URL 404, Sai Method 405...)
     * về chung cấu trúc ApiResponse và kèm requestId từ MDC
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex,
            @Nullable Object body,
            HttpHeaders headers,
            HttpStatusCode statusCode,
            WebRequest request) {
        String path = request instanceof ServletWebRequest swr
                ? swr.getRequest().getRequestURI() : null;

        log.warn("Lỗi chuẩn Spring MVC [{}] tại [{}]: {}", statusCode.value(), path, ex.getMessage());

        ApiResponse<Void> apiResponse = ApiResponse.<Void>builder()
                .success(false)
                .status(statusCode.value())
                .errorCode(ErrorCode.BAD_REQUEST.getCode())
                .requestId(ResponseBuilder.getCurrentRequestId())
                .timestamp(LocalDateTime.now().format(FORMATTER))
                .message(ex.getMessage())
                .path(path)
                .data(null)
                .errors(null)
                .duration(null)
                .build();
        return ResponseEntity.status(statusCode).headers(headers).body(apiResponse);
    }

    /**
     * 6. Bắt tất cả các lỗi hệ thống không lường trước (500) trên HTTP
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGenericException(
            Exception ex, HttpServletRequest request) {
        log.error("Internal Server Error không lường trước tại [{} {}]: ",
                request.getMethod(), request.getRequestURI(), ex);

        ResponseEntity<ApiResponse<Void>> response = ResponseBuilder.error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                ErrorCode.INTERNAL_SERVER_ERROR.getCode(),
                ErrorCode.INTERNAL_SERVER_ERROR.getDefaultMessage(),
                null
        );
        return withPath(response, request.getRequestURI());
    }

    /**
     * 7. Bắt lỗi nghiệp vụ xảy ra trong luồng WebSocket (@MessageMapping)
     * ĐÃ SỬA: Trả về trực tiếp ApiResponse<Void> và truyền đúng chữ ký hàm ResponseBuilder.error()
     */
    @MessageExceptionHandler(BaseBusinessException.class)
    @SendToUser("/queue/errors")
    public ApiResponse<Void> handleWebSocketBusinessException(BaseBusinessException ex) {
        log.warn("WebSocket Business Exception [{} - {}]: {}",
                ex.getErrorCode().getCode(), ex.getErrorCode().name(), ex.getMessage());

        ResponseEntity<ApiResponse<Void>> response = ResponseBuilder.error(
                ex.getHttpStatus(),
                ex.getErrorCode().getCode(),
                ex.getMessage(),
                ex.getDetails()
        );
        return response.getBody();
    }

    /**
     * 8. Bắt lỗi hệ thống 500 không lường trước trong luồng WebSocket (@MessageMapping)
     */
    @MessageExceptionHandler(Exception.class)
    @SendToUser("/queue/errors")
    public ApiResponse<Void> handleWebSocketGenericException(Exception ex) {
        log.error("WebSocket Unhandled Exception: ", ex);

        ResponseEntity<ApiResponse<Void>> response = ResponseBuilder.error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                ErrorCode.INTERNAL_SERVER_ERROR.getCode(),
                ErrorCode.INTERNAL_SERVER_ERROR.getDefaultMessage(),
                null
        );
        return response.getBody();
    }

    private ResponseEntity<ApiResponse<Void>> withPath(
            ResponseEntity<ApiResponse<Void>> original, String path) {
        ApiResponse<Void> body = original.getBody();
        if (body == null) return original;
        ApiResponse<Void> updated = ApiResponse.<Void>builder()
                .success(body.isSuccess())
                .status(body.getStatus())
                .errorCode(body.getErrorCode())
                .requestId(body.getRequestId())
                .timestamp(body.getTimestamp())
                .message(body.getMessage())
                .path(path)
                .data(null)
                .errors(body.getErrors())
                .duration(body.getDuration())
                .build();
        return ResponseEntity.status(original.getStatusCode()).body(updated);
    }

    /**
     * Hàm lấy chính xác Tên File, Tên Hàm và Số Dòng nơi gọi lệnh "throw"
     */
    private String extractErrorOrigin(Throwable ex) {
        StackTraceElement[] stackTrace = ex.getStackTrace();
        if (stackTrace != null && stackTrace.length > 0) {
            // Tìm dòng code đầu tiên thuộc về package dự án của bạn
            for (StackTraceElement element : stackTrace) {
                if (element.getClassName().startsWith("com.chosinhvien.backend")
                        && !element.getClassName().contains(".common.exception.")) {
                    return String.format("%s.%s(%s:%d)",
                            element.getClassName().substring(element.getClassName().lastIndexOf('.') + 1),
                            element.getMethodName(),
                            element.getFileName(),
                            element.getLineNumber());
                }
            }
            // Fallback về phần tử đầu tiên nếu không khớp
            StackTraceElement top = stackTrace[0];
            return String.format("%s:%d", top.getFileName(), top.getLineNumber());
        }
        return "UnknownOrigin";
    }
}