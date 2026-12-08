package com.chosinhvien.backend.messaging.peer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * Contract riêng cho signaling.
 *
 * Không dùng DTO signaling làm DTO lưu lịch sử chat.
 * Không nhận senderId hay STOMP session đích do client cung cấp.
 */
public final class PeerProtocol {

    private PeerProtocol() {
    }

    public enum SignalKind {
        OFFER,
        ANSWER,
        ICE,
        CLOSE
    }

    public record RegisterCommand(
            @NotNull UUID requestId,
            @NotNull UUID ownerGroupId
    ) {
    }

    public record OwnerCommand(
            @NotNull UUID requestId,
            @NotNull UUID sessionId,
            @Positive long ownerGeneration
    ) {
    }

    /**
     * sessionId là application session do server cấp,
     * không phải simpSessionId.
     */
    public record OwnerView(
            UUID sessionId,
            long ownerGeneration,
            long leaseMillis,
            long heartbeatMillis,
            int maxPeerLinks,
            boolean directEnabled
    ) {
    }

    public record OwnerState(
            OwnerView owner,
            List<LinkView> links
    ) {
    }

    public record CreateLinkCommand(
            @NotNull UUID sessionId,
            @Positive long ownerGeneration,
            @NotNull UUID conversationId
    ) {
    }

    /**
     * Hai generation có trách nhiệm khác nhau:
     *
     * ownerGeneration: fence tab/phiên owner cũ.
     * generation: fence PeerConnection/negotiation cũ.
     */
    public record LinkAuth(
            @NotNull UUID sessionId,
            @Positive long ownerGeneration,
            @NotNull UUID linkId,
            @Positive long generation,
            @Positive long policyVersion
    ) {
    }

    public record ConsentCommand(
            @NotNull @Valid LinkAuth auth,
            boolean allowed
    ) {
    }

    public record LinkView(
            UUID id,
            UUID conversationId,
            UUID selfSessionId,
            UUID remoteSessionId,
            UUID remoteAccountId,
            long generation,
            long policyVersion,
            long revision,
            boolean initiator,
            boolean directAllowed,
            boolean ownConsent,
            boolean peerConsent
    ) {
    }

    public record Ice(
            @NotNull @Size(max = 2048) String candidate,
            @Size(max = 32) String sdpMid,
            @Min(0) @Max(8) Integer sdpMLineIndex,
            @Size(max = 256) String usernameFragment
    ) {
    }

    public record SignalCommand(
            @NotNull UUID requestId,
            @NotNull @Valid LinkAuth auth,
            @NotNull UUID negotiationId,
            @NotNull SignalKind kind,
            @Size(max = 49152) String sdp,
            @Valid Ice ice
    ) {
    }

    public record SignalFrame(
            LinkView link,
            UUID negotiationId,
            SignalKind kind,
            String sdp,
            Ice ice
    ) {
    }

    public record Closed(
            UUID linkId,
            long generation
    ) {
    }

    /**
     * requestId dùng cho ACK nghiệp vụ của signaling.
     *
     * ACK không có nghĩa DataChannel đã mở hoặc tin chat đã được lưu.
     */
    public record Event(
            String type,
            UUID requestId,
            Object payload,
            String errorCode,
            boolean retryable
    ) {

        public static Event success(
                String type,
                UUID requestId,
                Object payload
        ) {
            return new Event(type, requestId, payload, null, false);
        }

        public static Event error(
                String code,
                boolean retryable
        ) {
            return new Event("ERROR", null, null, code, retryable);
        }

        public static Event error(UUID requestId, String code, boolean retryable) {
            return new Event("ERROR", requestId, null, code, retryable);
        }
    }

    public record IceServer(
            List<String> urls,
            String username,
            String credential
    ) {
    }

    public record Credentials(
            UUID linkId,
            long generation,
            long policyVersion,
            String iceTransportPolicy,
            long expiresAtEpochMillis,
            List<IceServer> iceServers
    ) {
    }
}
