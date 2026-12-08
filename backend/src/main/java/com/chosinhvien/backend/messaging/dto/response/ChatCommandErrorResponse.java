package com.chosinhvien.backend.messaging.dto.response;

/**
 * Thông tin lỗi đặt trong trường errors của envelope chung để client đối chiếu UUID
 * và quyết định có retry hay chuyển tin sang lỗi vĩnh viễn.
 */
public record ChatCommandErrorResponse(String clientMessageId, String errorCode, boolean retryable) {}
