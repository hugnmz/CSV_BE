package com.chosinhvien.backend.messaging.service.impl;

import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;

/** Bounded streaming and signature checks, shared by upload and quarantine verification. */
final class ChatAttachmentContent {
    private ChatAttachmentContent() { }
    static void spool(InputStream input, Path target, long expectedSize, String expectedHash) throws IOException {
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
        long count = 0;
        try (OutputStream output = Files.newOutputStream(target)) {
            byte[] buffer = new byte[8192];
            for (int read; (read = input.read(buffer)) != -1;) {
                count += read;
                if (count > expectedSize || count > 100L * 1024 * 1024) throw ChatAttachmentStateService.invalid();
                output.write(buffer, 0, read); digest.update(buffer, 0, read);
            }
        }
        if (count != expectedSize || !HexFormat.of().formatHex(digest.digest()).equals(expectedHash)) {
            throw ChatAttachmentStateService.invalid();
        }
    }
    static String contentType(Path file, String declared) throws IOException {
        byte[] magic;
        try (InputStream input = Files.newInputStream(file)) { magic = input.readNBytes(16); }
        String detected = "application/octet-stream";
        if (starts(magic, new byte[]{(byte) 137,80,78,71,13,10,26,10})) detected = "image/png";
        else if (starts(magic, new byte[]{(byte) 255,(byte) 216,(byte) 255})) detected = "image/jpeg";
        else if (starts(magic, "%PDF-".getBytes(StandardCharsets.US_ASCII))) detected = "application/pdf";
        else if (magic.length >= 12 && new String(magic, 0, 4, StandardCharsets.US_ASCII).equals("RIFF")
                && new String(magic, 8, 4, StandardCharsets.US_ASCII).equals("WEBP")) detected = "image/webp";
        if (declared.equals("text/plain")) {
            CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            try (Reader reader = new InputStreamReader(Files.newInputStream(file), decoder)) {
                char[] buffer = new char[4096];
                for (int read; (read = reader.read(buffer)) != -1;) {
                    for (int i = 0; i < read; i++) {
                        if (Character.isISOControl(buffer[i]) && buffer[i] != '\n' && buffer[i] != '\r' && buffer[i] != '\t') {
                            throw ChatAttachmentStateService.invalid();
                        }
                    }
                }
            } catch (CharacterCodingException invalid) { throw ChatAttachmentStateService.invalid(); }
            return "text/plain";
        }
        if (!declared.equals("application/octet-stream") && !declared.equals(detected)) throw ChatAttachmentStateService.invalid();
        return detected;
    }
    private static boolean starts(byte[] raw, byte[] prefix) {
        if (raw.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) if (raw[i] != prefix[i]) return false;
        return true;
    }
}
