package com.chosinhvien.backend.messaging.peer;

import com.chosinhvien.backend.messaging.config.PeerProperties;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.*;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

/** Private control protocol v1, authenticated request and ACK, no redirect/proxy fallback. */
public final class TurnControlClient {
    private final URI endpoint;
    private final byte[] key;
    private final HttpClient http;
    public TurnControlClient(PeerProperties properties) {
        endpoint = URI.create(properties.getTurnControlUrl());
        if (!Set.of("http", "https").contains(endpoint.getScheme()) || endpoint.getHost() == null
                || endpoint.getUserInfo() != null || endpoint.getQuery() != null || endpoint.getFragment() != null
                || !endpoint.getPath().equals("/internal/revocations")) throw new IllegalArgumentException("Invalid TURN control URL");
        try {
            InetAddress address = InetAddress.getByName(endpoint.getHost());
            if (!address.isLoopbackAddress() && !address.isSiteLocalAddress()) throw new IllegalArgumentException("TURN control URL must be private");
        } catch (UnknownHostException invalid) { throw new IllegalArgumentException("Cannot resolve TURN control URL", invalid); }
        key = hmac(properties.getTurnSharedSecret().getBytes(StandardCharsets.UTF_8), "csv-turn-control-v1".getBytes(StandardCharsets.UTF_8));
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).followRedirects(HttpClient.Redirect.NEVER).build();
    }
    public boolean revoke(UUID credential, Instant until) throws Exception {
        UUID request = UUID.randomUUID();
        byte[] raw = ByteBuffer.allocate(48).putLong(credential.getMostSignificantBits()).putLong(credential.getLeastSignificantBits())
                .putLong(until.getEpochSecond()).putLong(Instant.now().getEpochSecond())
                .putLong(request.getMostSignificantBits()).putLong(request.getLeastSignificantBits()).array();
        String signature = Base64.getUrlEncoder().withoutPadding().encodeToString(hmac(key, raw));
        var flight = http.sendAsync(HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/octet-stream").header("X-Turn-Signature", signature)
                .POST(HttpRequest.BodyPublishers.ofByteArray(raw)).build(), info ->
                        info.statusCode() == 200 && info.headers().firstValueAsLong("Content-Length").orElse(-1) == 48
                                && info.headers().firstValue("Transfer-Encoding").isEmpty()
                                ? HttpResponse.BodySubscribers.ofByteArray() : HttpResponse.BodySubscribers.replacing(new byte[0]));
        try {
            var response = flight.get(5, java.util.concurrent.TimeUnit.SECONDS);
            byte[] body = response.body();
            if (response.statusCode() != 200 || !Arrays.equals(raw, body)) return false;
            byte[] ack = new byte[51]; ack[0] = 'A'; ack[1] = 'C'; ack[2] = 'K'; System.arraycopy(raw, 0, ack, 3, raw.length);
            String header = response.headers().firstValue("X-Turn-Ack").orElse("");
            if (header.length() > 64) return false;
            try { return MessageDigest.isEqual(hmac(key, ack), Base64.getUrlDecoder().decode(header)); }
            catch (IllegalArgumentException invalid) { return false; }
        } finally { if (!flight.isDone()) flight.cancel(true); }
    }
    private static byte[] hmac(byte[] key, byte[] raw) {
        try { Mac mac = Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(key, "HmacSHA256")); return mac.doFinal(raw); }
        catch (GeneralSecurityException impossible) { throw new IllegalStateException(impossible); }
    }
}
