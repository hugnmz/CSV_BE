package com.chosinhvien.backend.messaging.call;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.chosinhvien.backend.messaging.enums.CallMediaMode;
import com.chosinhvien.backend.messaging.exception.PeerCommandException;
import com.chosinhvien.backend.messaging.peer.dto.Ice;
import org.junit.jupiter.api.Test;

class CallSignalPolicyTest {

    private final CallSignalPolicy policy = new CallSignalPolicy();

    private static final String VIDEO_SDP = String.join("\r\n",
            "v=0",
            "o=- 123456 2 IN IP4 192.168.1.42",
            "s=-",
            "t=0 0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111",
            "c=IN IP4 203.0.113.10",
            "a=fingerprint:sha-256 AA:BB:CC",
            "a=candidate:1 1 udp 2122260223 192.168.1.42 54321 typ host",
            "a=candidate:2 1 udp 16777215 18.136.159.20 50000 typ relay raddr 192.168.1.42 rport 54321",
            "a=remote-candidates:1 198.51.100.1 9",
            "m=video 9 UDP/TLS/RTP/SAVPF 96",
            "c=IN IP4 203.0.113.10"
    );

    @Test
    void sanitizesVideoSdpAndScrubsIpsInRelayMode() {
        String sanitized = policy.sdp(VIDEO_SDP, CallMediaMode.VIDEO, false);

        assertThat(sanitized).contains("o=- 123456 2 IN IP4 0.0.0.0");
        assertThat(sanitized).contains("c=IN IP4 0.0.0.0");
        assertThat(sanitized).doesNotContain("192.168.1.42");
        assertThat(sanitized).doesNotContain("203.0.113.10");
        assertThat(sanitized).doesNotContain("a=remote-candidates:");
        assertThat(sanitized).doesNotContain("typ host");
        assertThat(sanitized).contains("typ relay raddr 0.0.0.0 rport 0");
    }

    @Test
    void rejectsVideoLineInAudioOnlyMode() {
        assertThatThrownBy(() -> policy.sdp(VIDEO_SDP, CallMediaMode.AUDIO, true))
                .isInstanceOf(PeerCommandException.class)
                .extracting("peerErrorCode")
                .isEqualTo("CALL_INVALID_SIGNAL");
    }

    @Test
    void rejectsNonRelayTrickleIceWhenRelayOnly() {
        Ice hostIce = new Ice("candidate:1 1 udp 2122260223 192.168.1.10 50000 typ host", "0", 0, "ufrag");
        assertThatThrownBy(() -> policy.ice(hostIce, false))
                .isInstanceOf(PeerCommandException.class)
                .extracting("peerErrorCode")
                .isEqualTo("CALL_RELAY_REQUIRED");
    }

    @Test
    void allowsAndScrubsRelayTrickleIceWhenRelayOnly() {
        Ice relayIce = new Ice(
                "candidate:2 1 udp 16777215 18.136.159.20 50000 typ relay raddr 10.0.0.5 rport 41234",
                "0",
                0,
                "ufrag"
        );
        Ice sanitized = policy.ice(relayIce, false);
        assertThat(sanitized.candidate()).contains("raddr 0.0.0.0 rport 0");
    }
}
