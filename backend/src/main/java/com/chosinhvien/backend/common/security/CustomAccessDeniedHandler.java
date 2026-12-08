package com.chosinhvien.backend.common.security;

import com.chosinhvien.backend.common.exception.ErrorCode;
import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * AccessDeniedHandler chịu trách nhiệm phản hồi 403 Forbidden chuẩn hóa
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CustomAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {

        log.warn("Truy cập bị từ chối do không đủ quyền (403 Forbidden) tại [{} {}]: {}",
                request.getMethod(), request.getRequestURI(), accessDeniedException.getMessage());

        ApiResponse<Void> apiResponse = ApiResponse.<Void>builder()
                .success(false)
                .status(HttpStatus.FORBIDDEN.value())
                .errorCode(ErrorCode.ACCESS_DENIED.getCode())
                .requestId(ResponseBuilder.getCurrentRequestId())
                .timestamp(LocalDateTime.now().format(FORMATTER))
                .message("Forbidden - Bạn không có quyền thực hiện thao tác này")
                .path(request.getRequestURI())
                .data(null)
                .errors(accessDeniedException.getMessage())
                .duration(null)
                .build();

        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(apiResponse));
    }
}
