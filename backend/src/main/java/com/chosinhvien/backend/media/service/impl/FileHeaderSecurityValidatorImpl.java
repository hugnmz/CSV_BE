package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.FileHeaderSecurityValidator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Kiểm tra 8 KB đầu tiên trên RAM cho file tổng quát (PDF, Office, ZIP, TXT, CSV, JSON):
 * - Chặn tuyệt đối chữ ký tệp thực thi (PE/MZ, ELF, Mach-O, Shebang) và nội dung chủ động (HTML, SVG, PHP, JS).
 * - Đối chiếu chữ ký cơ bản với nhóm định dạng đã khai báo.
 */
@Component
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class FileHeaderSecurityValidatorImpl implements FileHeaderSecurityValidator {

    @Override
    public void validateHeader(byte[] header, String declaredMime, String filename) {
        if (header == null || header.length == 0) {
            throw MediaException.rejected("CONTENT_REJECTED");
        }

        // 1. Chặn chữ ký file thực thi nhị phân (Windows EXE/DLL, Linux ELF, Mach-O, Java Class, Shebang script)
        if (isExecutableBinary(header)) {
            throw MediaException.rejected("ACTIVE_CONTENT_NOT_ALLOWED");
        }

        // 2. Chặn HTML / SVG / PHP / Script nhúng ở phần đầu file
        String headText = new String(header, 0, Math.min(header.length, 1024), StandardCharsets.ISO_8859_1)
                .trim()
                .toLowerCase(Locale.ROOT);
        if (containsActiveMarkup(headText)) {
            throw MediaException.rejected("ACTIVE_CONTENT_NOT_ALLOWED");
        }

        // 3. Xác thực chữ ký cho các định dạng nhị phân rõ ràng (PDF / ZIP / OOXML / OLE2)
        String mime = declaredMime == null ? "" : declaredMime.toLowerCase(Locale.ROOT);
        if ("application/pdf".equals(mime) && !startsWithAscii(header, "%PDF-")) {
            throw MediaException.rejected("MIME_MISMATCH");
        }
        if (("application/zip".equals(mime)
                || "application/x-zip-compressed".equals(mime)
                || mime.startsWith("application/vnd.openxmlformats-officedocument."))
                && !isZipHeader(header)) {
            throw MediaException.rejected("MIME_MISMATCH");
        }
        if (("application/msword".equals(mime)
                || "application/vnd.ms-excel".equals(mime)
                || "application/vnd.ms-powerpoint".equals(mime))
                && !isOle2Header(header)
                && !isZipHeader(header)) {
            throw MediaException.rejected("MIME_MISMATCH");
        }
    }

    private boolean isExecutableBinary(byte[] h) {
        // Windows PE / DOS MZ
        if (h.length >= 2 && h[0] == 'M' && h[1] == 'Z') {
            return true;
        }
        // Linux ELF: 7F 45 4C 46
        if (h.length >= 4 && h[0] == 0x7F && h[1] == 'E' && h[2] == 'L' && h[3] == 'F') {
            return true;
        }
        // Shebang script: #!
        if (h.length >= 2 && h[0] == '#' && h[1] == '!') {
            return true;
        }
        // Mach-O / Java class magic (FE ED FA CE / FE ED FA CF / CA FE BA BE / CF FA ED FE / CE FA ED FE)
        if (h.length >= 4) {
            int b0 = h[0] & 0xFF;
            int b1 = h[1] & 0xFF;
            int b2 = h[2] & 0xFF;
            int b3 = h[3] & 0xFF;
            if ((b0 == 0xCA && b1 == 0xFE && b2 == 0xBA && b3 == 0xBE)
                    || (b0 == 0xFE && b1 == 0xED && b2 == 0xFA && (b3 == 0xCE || b3 == 0xCF))
                    || ((b0 == 0xCE || b0 == 0xCF) && b1 == 0xFA && b2 == 0xED && b3 == 0xFE)) {
                return true;
            }
        }
        return false;
    }

    private boolean containsActiveMarkup(String headLower) {
        return headLower.startsWith("<!doctype html")
                || headLower.startsWith("<html")
                || headLower.startsWith("<svg")
                || headLower.startsWith("<?php")
                || headLower.startsWith("<script")
                || headLower.contains("<svg ")
                || headLower.contains("<script");
    }

    private boolean startsWithAscii(byte[] h, String prefix) {
        if (h.length < prefix.length()) {
            return false;
        }
        return prefix.equals(new String(h, 0, prefix.length(), StandardCharsets.US_ASCII));
    }

    private boolean isZipHeader(byte[] h) {
        return h.length >= 4
                && h[0] == 'P' && h[1] == 'K'
                && ((h[2] == 0x03 && h[3] == 0x04) || (h[2] == 0x05 && h[3] == 0x06));
    }

    private boolean isOle2Header(byte[] h) {
        return h.length >= 8
                && (h[0] & 0xFF) == 0xD0 && (h[1] & 0xFF) == 0xCF
                && (h[2] & 0xFF) == 0x11 && (h[3] & 0xFF) == 0xE0;
    }
}
