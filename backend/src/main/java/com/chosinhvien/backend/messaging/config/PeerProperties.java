package com.chosinhvien.backend.messaging.config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cấu hình cho WebRTC/signaling.
 *
 * Mặc định tắt để việc bổ sung code không tự chuyển hành vi runtime.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.chat.peer")
public class PeerProperties {

    private boolean enabled = false;

    /**
     * Kể cả bật flag này, direct vẫn phải có consent của cả hai phía.
     */
    private boolean directEnabled = false;

    /**
     * Owner phải heartbeat trước khi lease hết hạn.
     * Không dùng trạng thái WebSocket connected thay cho lease hợp lệ.
     */
    private Duration ownerLease = Duration.ofSeconds(45);

    private Duration heartbeatInterval = Duration.ofSeconds(10);

    /**
     * Giới hạn phiên owner theo tài khoản để tránh tạo tài nguyên không giới hạn.
     * Một browser/origin dùng chung một owner group.
     */
    private int maxOwnerGroupsPerAccount = 4;

    private int maxSessions = 10_000;

    private int maxPeerLinks = 10_000;

    private int maxPeerLinksPerSession = 4;

    /**
     * Danh sách URL TURN do backend cấp.
     * Không để frontend tự quyết định ICE server ngoài cấu hình được cấp.
     */
    private List<String> turnUrls = new ArrayList<>();

    /**
     * Shared secret chỉ tồn tại ở backend và Coturn.
     * Không trả giá trị này về frontend.
     */
    private String turnSharedSecret = "";

    private Duration turnCredentialTtl = Duration.ofMinutes(10);
    private boolean turnControlEnabled;
    private String turnControlUrl = "";
}
