package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.exception.MediaException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ImageMagicByteDetectorTest {

    private ImageMagicByteDetectorImpl detector;

    @BeforeEach
    void setUp() {
        MediaFilePolicyImpl policy = new MediaFilePolicyImpl(new MediaUploadProperties());
        detector = new ImageMagicByteDetectorImpl(policy);
    }

    @Test
    void detectsJpegPngAndWebpHeadersOnRam() {
        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16};
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13};
        byte[] webp = "RIFF1234WEBP".getBytes(StandardCharsets.US_ASCII);

        assertEquals("image/jpeg", detector.detectHeader(jpeg, jpeg.length));
        assertEquals("image/png", detector.detectHeader(png, png.length));
        assertEquals("image/webp", detector.detectHeader(webp, webp.length));
    }

    @Test
    void rejectsSpoofedHtmlSvgPhpPdfHeaders() {
        byte[][] attacks = {
                "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8),
                "<html><body>xss</body></html>".getBytes(StandardCharsets.UTF_8),
                "<?php system($_GET['c']); ?>".getBytes(StandardCharsets.UTF_8),
                "%PDF-1.7\n1 0 obj".getBytes(StandardCharsets.US_ASCII),
                new byte[]{'P', 'K', 0x03, 0x04, 0, 0, 0, 0, 0, 0, 0, 0}
        };
        for (byte[] payload : attacks) {
            assertThrows(MediaException.class, () -> detector.detectHeader(payload, payload.length));
        }
    }

    @Test
    void abortsStreamBeforeWritingWhenMagicBytesInvalid(@TempDir Path tmpDir) {
        byte[] fakeJpg = "<svg onload=alert(1)>".getBytes(StandardCharsets.UTF_8);
        Path dest = tmpDir.resolve("source.bin");

        assertThrows(
                MediaException.class,
                () -> detector.streamVerifiedToFile(
                        new ByteArrayInputStream(fakeJpg), "image/jpeg", fakeJpg.length, dest));
        assertFalse(Files.exists(dest), "Không được tạo file tạm khi 12 byte đầu giả mạo");
    }

    @Test
    void rejectsWhenActualByteCountExceedsDeclaredSize(@TempDir Path tmpDir) {
        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
        Path dest = tmpDir.resolve("source.bin");

        assertThrows(
                MediaException.class,
                () -> detector.streamVerifiedToFile(
                        new ByteArrayInputStream(jpeg), "image/jpeg", 12, dest));
    }
}
