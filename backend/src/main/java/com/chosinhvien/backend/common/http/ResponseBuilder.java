package com.chosinhvien.backend.common.http;

import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

public final class ResponseBuilder {

    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ResponseBuilder() {
    }

    /**
     * Lấy correlationId từ SLF4J MDC hoặc Request Attribute để đồng bộ 100% giữa log hệ thống và response trả về,
     * ngay cả trong luồng ERROR dispatch của Servlet container.
     */
    public static String getCurrentRequestId() {
        String correlationId = MDC.get("correlationId");
        if (correlationId != null && !correlationId.isBlank()) {
            return correlationId;
        }

        try {
            RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
            if (requestAttributes instanceof ServletRequestAttributes servletRequestAttributes) {
                Object reqCid = servletRequestAttributes.getRequest().getAttribute("correlationId");
                if (reqCid != null && !reqCid.toString().isBlank()) {
                    return reqCid.toString();
                }
                String headerCid = servletRequestAttributes.getRequest().getHeader("X-Correlation-ID");
                if (headerCid != null && !headerCid.isBlank()) {
                    return headerCid.trim();
                }
            }
        } catch (Exception ignored) {
            // Không trong web request context (ví dụ background job / task worker)
        }

        return UUID.randomUUID().toString();
    }

    public static <T> ResponseEntity<ApiResponse<T>> ok(T data) {
        ApiResponse<T> body = ApiResponse.<T>builder()
                .success(true)
                .status(HttpStatus.OK.value())
                .errorCode(null)
                .requestId(getCurrentRequestId())
                .timestamp(LocalDateTime.now().format(FORMATTER))
                .message("OK")
                .path(null)
                .data(data)
                .errors(null)
                .duration(null)
                .build();
        return ResponseEntity.ok(body);
    }

    public static <T> ResponseEntity<ApiResponse<T>> created(T data) {
        ApiResponse<T> body = ApiResponse.<T>builder()
                .success(true)
                .status(HttpStatus.CREATED.value())
                .errorCode(null)
                .requestId(getCurrentRequestId())
                .timestamp(LocalDateTime.now().format(FORMATTER))
                .message("Created")
                .path(null)
                .data(data)
                .errors(null)
                .duration(null)
                .build();
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    public static <T> ResponseEntity<ApiResponse<T>> accepted(T data) {
        ApiResponse<T> body = ApiResponse.<T>builder()
                .success(true)
                .status(HttpStatus.ACCEPTED.value())
                .errorCode(null)
                .requestId(getCurrentRequestId())
                .timestamp(LocalDateTime.now().format(FORMATTER))
                .message("Accepted")
                .path(null)
                .data(data)
                .errors(null)
                .duration(null)
                .build();
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(body);
    }

    public static ResponseEntity<ApiResponse<Void>> error(HttpStatus status, String message, Object errors) {
        return error(status, null, message, errors);
    }

    public static ResponseEntity<ApiResponse<Void>> error(HttpStatus status, Integer errorCode, String message, Object errors) {
        ApiResponse<Void> body = ApiResponse.<Void>builder()
                .success(false)
                .status(status.value())
                .errorCode(errorCode)
                .requestId(getCurrentRequestId())
                .timestamp(LocalDateTime.now().format(FORMATTER))
                .message(message)
                .path(null)
                .data(null)
                .errors(errors)
                .duration(null)
                .build();
        return ResponseEntity.status(status).body(body);
    }
}
