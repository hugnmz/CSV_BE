package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.exception.MediaException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class FileHeaderSecurityValidatorTest {

    private final FileHeaderSecurityValidatorImpl validator = new FileHeaderSecurityValidatorImpl();

    @Test
    void acceptsValidPdfZipAndPlainTextHeaders() {
        assertDoesNotThrow(() -> validator.validateHeader(
                "%PDF-1.7\n%âãÏÓ\n".getBytes(StandardCharsets.ISO_8859_1),
                "application/pdf",
                "tailieu.pdf"));

        assertDoesNotThrow(() -> validator.validateHeader(
                new byte[]{'P', 'K', 0x03, 0x04, 0x14, 0x00, 0x06, 0x00},
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "baocao.docx"));

        assertDoesNotThrow(() -> validator.validateHeader(
                "{\"name\":\"chosinhvien\"}".getBytes(StandardCharsets.UTF_8),
                "application/json",
                "data.json"));
    }

    @Test
    void rejectsExecutableAndActiveScriptPayloads() {
        byte[][] malicious = {
                new byte[]{'M', 'Z', (byte) 0x90, 0x00, 0x03, 0x00}, // Windows EXE
                new byte[]{0x7F, 'E', 'L', 'F', 0x02, 0x01},         // Linux ELF
                "#!/bin/bash\nrm -rf /".getBytes(StandardCharsets.UTF_8),
                "<svg onload=alert(1)>".getBytes(StandardCharsets.UTF_8),
                "<!DOCTYPE html><script>alert(1)</script>".getBytes(StandardCharsets.UTF_8),
                "<?php echo 'pwn'; ?>".getBytes(StandardCharsets.UTF_8)
        };
        for (byte[] payload : malicious) {
            assertThrows(
                    MediaException.class,
                    () -> validator.validateHeader(payload, "text/plain", "notes.txt"));
        }
    }

    @Test
    void rejectsDeclaredPdfWithoutPdfMagicHeader() {
        byte[] fakePdf = "Hello plain text pretending to be PDF".getBytes(StandardCharsets.UTF_8);
        MediaException ex = assertThrows(
                MediaException.class,
                () -> validator.validateHeader(fakePdf, "application/pdf", "fake.pdf"));
        assertEquals("MIME_MISMATCH", ex.getReason());
    }
}
