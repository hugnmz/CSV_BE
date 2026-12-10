package com.chosinhvien.backend.messaging.call;

import com.chosinhvien.backend.messaging.enums.CallMediaMode;
import com.chosinhvien.backend.messaging.exception.PeerCommandException;
import com.chosinhvien.backend.messaging.peer.dto.Ice;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class CallSignalPolicy {

    private static final int MAX_SDP_BYTES = 65536;
    private static final Set<String> CANDIDATE_TYPES = Set.of("host", "srflx", "prflx", "relay");

    public String sdp(String raw, CallMediaMode mode, boolean directAllowed) {
        if (raw == null
                || mode == null
                || raw.indexOf('\0') >= 0
                || raw.getBytes(StandardCharsets.UTF_8).length > MAX_SDP_BYTES) {
            throw invalid();
        }

        List<String> output = new ArrayList<>();
        int audioCount = 0;
        int videoCount = 0;

        for (String line : raw.split("\\r?\\n")) {
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("m=")) {
                if (line.startsWith("m=audio ")) {
                    audioCount++;
                } else if (line.startsWith("m=video ")) {
                    videoCount++;
                } else {
                    throw invalid();
                }
            }

            if (line.startsWith("a=remote-candidates:")) {
                continue;
            }

            if (line.startsWith("a=candidate:")) {
                String sanitized = sanitizeEmbeddedCandidate(line.substring(2), directAllowed);
                if (sanitized == null) {
                    continue;
                }
                line = "a=" + sanitized;
            } else if (line.startsWith("c=IN IP4 ")) {
                line = "c=IN IP4 0.0.0.0";
            } else if (line.startsWith("c=IN IP6 ")) {
                line = "c=IN IP6 ::";
            } else if (line.startsWith("o=")) {
                String[] parts = line.split(" ");
                if (parts.length != 6) {
                    throw invalid();
                }
                parts[5] = "IP6".equals(parts[4]) ? "::" : "0.0.0.0";
                line = String.join(" ", parts);
            }

            output.add(line);
        }

        if (audioCount != 1
                || (mode == CallMediaMode.AUDIO && videoCount > 0)
                || videoCount > 1
                || !raw.contains("a=fingerprint:")) {
            throw invalid();
        }

        return String.join("\r\n", output) + "\r\n";
    }

    public Ice ice(Ice raw, boolean directAllowed) {
        if (raw == null || (raw.sdpMid() == null && raw.sdpMLineIndex() == null)) {
            throw invalid();
        }
        return new Ice(
                sanitizeCandidate(raw.candidate(), directAllowed, true),
                raw.sdpMid(),
                raw.sdpMLineIndex(),
                raw.usernameFragment()
        );
    }

    private String sanitizeEmbeddedCandidate(String raw, boolean directAllowed) {
        return sanitizeCandidate(raw, directAllowed, false);
    }

    private String sanitizeCandidate(String raw, boolean directAllowed, boolean failOnRelayViolation) {
        if (raw == null
                || raw.length() > 2048
                || raw.contains("\r")
                || raw.contains("\n")
                || raw.indexOf('\0') >= 0) {
            throw invalid();
        }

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
            if (failOnRelayViolation) {
                throw PeerCommandException.invalid("CALL_RELAY_REQUIRED");
            }
            return null;
        }

        if (!directAllowed) {
            for (int index = 8; index + 1 < fields.length; index++) {
                if ("raddr".equals(fields[index])) {
                    fields[index + 1] = fields[index + 1].contains(":") ? "::" : "0.0.0.0";
                } else if ("rport".equals(fields[index])) {
                    fields[index + 1] = "0";
                }
            }
        }

        return String.join(" ", fields);
    }

    private PeerCommandException invalid() {
        return PeerCommandException.invalid("CALL_INVALID_SIGNAL");
    }
}
