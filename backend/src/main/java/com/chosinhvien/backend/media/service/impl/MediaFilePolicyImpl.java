package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.UploadKind;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.MediaFilePolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

/**
 * Triển khai chính sách domain thuần (không chứa DB/Storage I/O): dùng chung ở bước init và bước worker kiểm dịch.
 */
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
@Component
@RequiredArgsConstructor
public class MediaFilePolicyImpl implements MediaFilePolicy {

    private final MediaUploadProperties properties;

    // Danh sách đuôi tệp thực thi, script, HTML/SVG chủ động và tài liệu chứa macro bị cấm tuyệt đối
    private static final Set<String> EXECUTABLE = Set.of(
            "exe", "dll", "msi", "com", "bat", "cmd", "ps1", "sh", "bash", "js", "mjs",
            "php", "jsp", "html", "htm", "svg", "docm", "xlsm", "pptm");

    private static final Set<String> IMAGES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final Set<String> VIDEOS = Set.of("video/mp4", "video/quicktime", "video/webm");
    private static final Set<String> FILES = Set.of(
            "application/octet-stream",
            "application/pdf",
            "text/plain",
            "text/csv",
            "application/json",
            "application/zip",
            "application/x-zip-compressed",
            "application/msword",
            "application/vnd.ms-excel",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation");

    @Override
    public String filename(String raw) {
        if (raw == null) {
            throw MediaException.invalid("INVALID_FILENAME");
        }
        // Chuẩn hóa Unicode NFC, cắt đường dẫn path traversal và bỏ ký tự điều khiển ẩn
        String name = Normalizer.normalize(raw.replace('\\', '/'), Normalizer.Form.NFC);
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cc}\\p{Cf}]", "").strip();
        if (name.isBlank() || name.length() > 255 || name.equals(".") || name.equals("..")) {
            throw MediaException.invalid("INVALID_FILENAME");
        }
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (EXECUTABLE.contains(ext)) {
            throw MediaException.rejected("ACTIVE_CONTENT_NOT_ALLOWED");
        }
        return name;
    }

    @Override
    public UploadKind kind(String mime) {
        if (IMAGES.contains(mime)) {
            return UploadKind.IMAGE;
        }
        if (VIDEOS.contains(mime)) {
            return UploadKind.VIDEO;
        }
        if (FILES.contains(mime)) {
            return UploadKind.FILE;
        }
        throw MediaException.rejected("UNSUPPORTED_FILE_TYPE");
    }

    @Override
    public void validate(String mime, long size) {
        UploadKind kind = kind(mime);
        long max = switch (kind) {
            case IMAGE -> properties.getImageBytes();
            case VIDEO -> properties.getVideoBytes();
            case FILE -> properties.getFileBytes();
        };
        if (size <= 0 || size > max) {
            throw MediaException.invalid("FILE_TOO_LARGE");
        }
    }

    @Override
    public void actual(String declared, String detected, long size) {
        // Kiểm tra dung lượng theo chính loại nội dung phát hiện thực tế
        validate(detected, size);

        // Cho phép tài liệu Office OOXML (vốn là container ZIP), CSV (text/plain), và MP4/QuickTime (cùng container ISO ftyp)
        boolean officeZip = "application/zip".equals(detected)
                && declared.startsWith("application/vnd.openxmlformats-officedocument.");
        boolean csvAsText = "text/csv".equals(declared) && "text/plain".equals(detected);
        boolean isoVideoAlias = ("video/mp4".equals(declared) && "video/quicktime".equals(detected))
                || ("video/quicktime".equals(declared) && "video/mp4".equals(detected));

        if (!"application/octet-stream".equals(declared)
                && !declared.equals(detected)
                && !officeZip
                && !csvAsText
                && !isoVideoAlias) {
            throw MediaException.rejected("MIME_MISMATCH");
        }
    }
}
