package com.chosinhvien.backend.common.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Filter ưu tiên cao nhất: Gán Correlation ID vào MDC, bảo vệ chống CRLF Injection,
 * hỗ trợ ERROR dispatch và tự động ghi nhận Access Log đo lường độ trễ.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdAndAccessLogFilter extends OncePerRequestFilter {

    public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    public static final String MDC_CORRELATION_ID = "correlationId";
    public static final String MDC_CLIENT_IP = "clientIp";
    public static final String REQ_ATTR_CORRELATION_ID = "correlationId";

    // Chỉ cho phép chữ, số, dấu gạch dưới và gạch ngang, độ dài từ 1 đến 64 ký tự (Chống Log Injection / CRLF)
    private static final Pattern CORRELATION_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    /**
     * Cho phép Filter chạy cả trong luồng ERROR dispatch của Servlet Container (ví dụ khi forward sang /error)
     * để đảm bảo MDC không bị mất dấu vết.
     */
    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        long startTime = System.currentTimeMillis();

        // 1. Lấy correlationId từ Request Attribute (nếu là ERROR dispatch) hoặc từ Header hoặc tự sinh mới
        String correlationId = resolveCorrelationId(request);
        String clientIp = request.getRemoteAddr();

        // 2. Lưu vào Request Attribute để tái sử dụng xuyên suốt luồng forward / error
        request.setAttribute(REQ_ATTR_CORRELATION_ID, correlationId);

        // 3. Nạp vào SLF4J MDC
        MDC.put(MDC_CORRELATION_ID, correlationId);
        MDC.put(MDC_CLIENT_IP, clientIp);

        // 4. Trả Correlation ID về Header của Response
        response.setHeader(CORRELATION_ID_HEADER, correlationId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            long duration = System.currentTimeMillis() - startTime;
            int status = response.getStatus();
            String method = request.getMethod();
            String uri = request.getRequestURI();

            // 5. Ghi nhận Access Log tự động (bỏ qua các endpoint ồn ào như OPTIONS, Actuator, Swagger, WebSocket)
            if (!isAccessLogIgnored(request)) {
                if (status >= 500) {
                    log.error("HTTP {} {} -> Status: {} [{}ms]", method, uri, status, duration);
                } else if (status >= 400) {
                    log.warn("HTTP {} {} -> Status: {} [{}ms]", method, uri, status, duration);
                } else {
                    log.info("HTTP {} {} -> Status: {} [{}ms]", method, uri, status, duration);
                }
            }

            // Dọn dẹp MDC để an toàn cho ThreadPool & Java 21 Virtual Threads
            MDC.clear();
        }
    }

    private String resolveCorrelationId(HttpServletRequest request) {
        // Kiểm tra trong request attribute trước (nếu đang trong vòng ERROR dispatch)
        Object existingAttr = request.getAttribute(REQ_ATTR_CORRELATION_ID);
        if (existingAttr instanceof String str && StringUtils.hasText(str)) {
            return str;
        }

        // Kiểm tra Header từ Client kèm kiểm tra Regex chống CRLF Injection
        String header = request.getHeader(CORRELATION_ID_HEADER);
        if (StringUtils.hasText(header)) {
            String trimmed = header.trim();
            if (CORRELATION_ID_PATTERN.matcher(trimmed).matches()) {
                return trimmed;
            }
            log.warn("Giá trị X-Correlation-ID không hợp lệ hoặc chứa ký tự đặc biệt (có thể là CRLF Injection): '{}'. Đã hủy và sinh ID mới.",
                    trimmed.replace('\n', '_').replace('\r', '_'));
        }

        return UUID.randomUUID().toString();
    }

    private boolean isAccessLogIgnored(HttpServletRequest request) {
        // Bỏ qua preflight CORS request
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String uri = request.getRequestURI();
        return uri.startsWith("/actuator")
                || uri.startsWith("/ws")
                || uri.startsWith("/swagger-ui")
                || uri.startsWith("/v3/api-docs")
                || uri.endsWith(".ico")
                || uri.endsWith(".png")
                || uri.endsWith(".jpg")
                || uri.endsWith(".svg")
                || uri.endsWith(".css")
                || uri.endsWith(".js");
    }
}
