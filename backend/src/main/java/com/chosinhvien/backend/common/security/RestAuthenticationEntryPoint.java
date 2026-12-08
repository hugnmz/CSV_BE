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
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Slf4j
@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException) throws IOException {

        log.warn("Truy cập chưa xác thực (401 Unauthorized) tại [{} {}]: {}",
                request.getMethod(), request.getRequestURI(), authException.getMessage());

        ApiResponse<Void> apiResponse = ApiResponse.<Void>builder()
                .success(false)
                .status(HttpStatus.UNAUTHORIZED.value())
                .errorCode(ErrorCode.UNAUTHENTICATED.getCode())
                .requestId(ResponseBuilder.getCurrentRequestId())
                .timestamp(LocalDateTime.now().format(FORMATTER))
                .message("Unauthorized - Bạn cần đăng nhập để truy cập tài nguyên này")
                .path(request.getRequestURI())
                .data(null)
                .errors(authException.getMessage())
                .duration(null)
                .build();

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(apiResponse));
    }
}
