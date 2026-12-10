package com.chosinhvien.backend.messaging.call;

import com.chosinhvien.backend.messaging.call.dto.CallSummaryPayload;
import com.chosinhvien.backend.messaging.enums.CallEndReason;
import com.chosinhvien.backend.messaging.enums.CallMediaMode;
import com.chosinhvien.backend.messaging.rabbit.ChatPersistEnvelope;
import com.chosinhvien.backend.messaging.service.ChatIngestService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class CallHistoryRecorder {

    private final ChatIngestService ingestService;
    private final ObjectMapper objectMapper;

    public CallSummaryPayload record(
            UUID callId,
            UUID conversationId,
            UUID callerId,
            String callerName,
            CallMediaMode mediaMode,
            CallEndReason reason,
            long durationSeconds
    ) {
        if (callId == null
                || conversationId == null
                || callerId == null
                || reason == CallEndReason.GLARE_LOSE
                || reason == CallEndReason.ACCEPTED_ELSEWHERE) {
            return null;
        }

        Instant createdAt = Instant.now();
        String content = formatContent(mediaMode, reason, durationSeconds);
        String metadata = buildMetadata(callId, mediaMode, reason, durationSeconds);

        ChatPersistEnvelope envelope = new ChatPersistEnvelope(
                UUID.randomUUID(),
                conversationId,
                callerId,
                callerName,
                content,
                callId,
                null,
                "CALL",
                metadata,
                createdAt
        );

        try {
            ingestService.enqueueInternal(envelope);
        } catch (RuntimeException ex) {
            log.warn("Failed to enqueue call history callId={} ({})", callId, ex.getClass().getSimpleName());
        }

        return new CallSummaryPayload(
                callId,
                conversationId,
                callerId,
                callerName,
                content,
                metadata,
                createdAt
        );
    }

    private String formatContent(CallMediaMode mediaMode, CallEndReason reason, long durationSeconds) {
        String label = mediaMode == CallMediaMode.VIDEO ? "Cuộc gọi video" : "Cuộc gọi thoại";
        if (reason == CallEndReason.COMPLETED || (reason == CallEndReason.DISCONNECTED && durationSeconds > 0)) {
            return label + " • " + formatDuration(durationSeconds);
        }
        return switch (reason) {
            case REJECTED -> label + " bị từ chối";
            case CANCELLED -> label + " đã hủy";
            case BUSY -> label + " (người nhận đang bận)";
            case TIMEOUT, PEER_OFFLINE -> label + " nhỡ";
            default -> label + " đã kết thúc";
        };
    }

    private String formatDuration(long totalSeconds) {
        long safe = Math.max(0L, totalSeconds);
        long hours = safe / 3600;
        long minutes = (safe % 3600) / 60;
        long seconds = safe % 60;
        if (hours > 0) {
            return String.format("%02d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%02d:%02d", minutes, seconds);
    }

    private String buildMetadata(UUID callId, CallMediaMode mediaMode, CallEndReason reason, long durationSeconds) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("version", 1);
        data.put("callId", callId.toString());
        data.put("mediaMode", mediaMode.name());
        data.put("outcome", reason.name());
        data.put("durationSeconds", Math.max(0L, durationSeconds));
        try {
            return objectMapper.writeValueAsString(data);
        } catch (JsonProcessingException ex) {
            return "{\"version\":1}";
        }
    }
}
