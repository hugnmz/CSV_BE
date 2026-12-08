package com.chosinhvien.backend.messaging.peer;

import com.chosinhvien.backend.messaging.exception.PeerCommandException;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.chosinhvien.backend.messaging.peer.PeerProtocol.Ice;

/**
 * Chỉ hỗ trợ WebRTC DataChannel ở phase này.
 *
 * Relay policy được kiểm tra trên cả SDP lẫn trickle ICE.
 * Không log SDP/candidate vì chúng có thể chứa địa chỉ mạng.
 */
@Component
@ConditionalOnProperty(
        name = "app.chat.peer.enabled",
        havingValue = "true"
)
public class PeerSignalPolicy {

    private static final Set<String> CANDIDATE_TYPES =
            Set.of("host", "srflx", "prflx", "relay");

    public String sdp(
            String raw,
            boolean directAllowed
    ) {
        if (raw == null
                || raw.indexOf('\0') >= 0
                || raw.getBytes(StandardCharsets.UTF_8).length > 49152) {
            throw invalid();
        }

        List<String> output = new ArrayList<>();
        boolean application = false;

        for (String line : raw.split("\\r?\\n")) {
            if (line.startsWith("m=")) {
                if (!line.startsWith("m=application ")) {
                    throw invalid();
                }

                application = true;
            }

            if (line.startsWith("a=candidate:")) {
                line = "a=" + candidate(
                        line.substring(2),
                        directAllowed
                );
            }

            // Không chuyển tiếp danh sách địa chỉ remote nhúng trong SDP.
            if (line.startsWith("a=remote-candidates:")) {
                continue;
            }

            // Địa chỉ vận chuyển thực tế do ICE quyết định.
            if (line.startsWith("c=IN IP4 ")) {
                line = "c=IN IP4 0.0.0.0";
            } else if (line.startsWith("c=IN IP6 ")) {
                line = "c=IN IP6 ::";
            }

            if (line.startsWith("o=")) {
                String[] parts = line.split(" ");

                if (parts.length != 6) {
                    throw invalid();
                }

                parts[5] = "IP6".equals(parts[4])
                        ? "::"
                        : "0.0.0.0";

                line = String.join(" ", parts);
            }

            output.add(line);
        }

        if (!application || !raw.contains("a=fingerprint:")) {
            throw invalid();
        }

        return String.join("\r\n", output) + "\r\n";
    }

    public Ice ice(
            Ice raw,
            boolean directAllowed
    ) {
        if (raw == null
                || (raw.sdpMid() == null
                && raw.sdpMLineIndex() == null)) {
            throw invalid();
        }

        return new Ice(
                candidate(raw.candidate(), directAllowed),
                raw.sdpMid(),
                raw.sdpMLineIndex(),
                raw.usernameFragment()
        );
    }

    private String candidate(
            String raw,
            boolean directAllowed
    ) {
        if (raw == null
                || raw.length() > 2048
                || raw.contains("\r")
                || raw.contains("\n")
                || raw.indexOf('\0') >= 0) {
            throw invalid();
        }

        // End-of-candidates.
        if (raw.isEmpty()) {
            return "";
        }

        String[] fields = raw.trim().split("\\s+");

        if (fields.length < 8
                || !fields[0].startsWith("candidate:")
                || !"typ".equals(fields[6])
                || !CANDIDATE_TYPES.contains(fields[7])) {
            throw invalid();
        }

        if (!directAllowed && !"relay".equals(fields[7])) {
            throw PeerCommandException.invalid(
                    "PEER_RELAY_REQUIRED"
            );
        }

        // Relay candidate vẫn có thể chứa related address.
        // Không chuyển địa chỉ đó sang peer khi đang relay-only.
        if (!directAllowed) {
            for (int index = 8; index + 1 < fields.length; index++) {
                if ("raddr".equals(fields[index])) {
                    fields[index + 1] =
                            fields[index + 1].contains(":")
                                    ? "::"
                                    : "0.0.0.0";
                } else if ("rport".equals(fields[index])) {
                    fields[index + 1] = "0";
                }
            }
        }

        return String.join(" ", fields);
    }

    private PeerCommandException invalid() {
        return PeerCommandException.invalid(
                "PEER_INVALID_SIGNAL"
        );
    }
}