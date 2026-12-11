package com.chosinhvien.backend.messaging.exception;

import com.chosinhvien.backend.common.exception.BaseBusinessException;
import com.chosinhvien.backend.common.exception.ErrorCode;
import java.util.Map;
import lombok.Getter;

/**
 * Lỗi nghiệp vụ của session/signaling.
 *
 * Dùng BaseBusinessException để REST tiếp tục đi qua
 * GlobalExceptionHandler và ApiResponse hiện có.
 *
 * Không đưa SDP, ICE candidate hoặc TURN credential vào message lỗi.
 */
@Getter
public final class PeerCommandException extends BaseBusinessException {

  private final String peerErrorCode;
  private final boolean retryable;

  public PeerCommandException(
          ErrorCode domainErrorCode,
          String peerErrorCode,
          boolean retryable
  ) {
    super(
            domainErrorCode,
            domainErrorCode.getDefaultMessage(),
            Map.of(
                    "errorCode", peerErrorCode,
                    "retryable", retryable
            )
    );

    this.peerErrorCode = peerErrorCode;
    this.retryable = retryable;
  }

  /**
   * Dùng cho session/link/owner đã thay đổi.
   * Client phải lấy lại trạng thái, không tạo clientMessageId mới.
   */
  public static PeerCommandException conflict(String code) {
    return new PeerCommandException(
            ErrorCode.CHAT_PEER_CONFLICT,
            code,
            true
    );
  }

  /**
   * Dùng cho dữ liệu sai định dạng hoặc vi phạm protocol.
   * Retry nguyên request sẽ không giải quyết được lỗi.
   */
  public static PeerCommandException invalid(String code) {
    return new PeerCommandException(
            ErrorCode.CHAT_INVALID_COMMAND,
            code,
            false
    );
  }

  /**
   * Dùng cho truy cập link/session/hội thoại không thuộc người gọi.
   */
  public static PeerCommandException forbidden() {
    return new PeerCommandException(
            ErrorCode.ACCESS_DENIED,
            "PEER_FORBIDDEN",
            false
    );
  }

  /**
   * Client cần backoff khi bị giới hạn.
   */
  public static PeerCommandException rateLimited() {
    return new PeerCommandException(
            ErrorCode.CHAT_PEER_RATE_LIMITED,
            "PEER_RATE_LIMITED",
            true
    );
  }
}