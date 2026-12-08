package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.VirusScanVerdict;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.service.MediaVirusScanner;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Trình quét ClamAV qua giao thức TCP zINSTREAM có deadline tổng (wall-clock) bao phủ cả ghi lẫn đọc.
 * Thiết kế fail-closed: chỉ duy nhất "stream: OK" mới được coi là CLEAN.
 */
@Component
@ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
public class ClamAvMediaVirusScanner implements MediaVirusScanner, DisposableBean {

    private static final int CHUNK_SIZE = 16 * 1024;
    private static final int MAX_RESPONSE_BYTES = 4096;

    private final MediaUploadProperties properties;
    private final ScheduledExecutorService deadlines = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "media-scan-deadline");
        thread.setDaemon(true);
        return thread;
    });

    public ClamAvMediaVirusScanner(MediaUploadProperties properties) {
        this.properties = properties;
    }

    @Override
    public VirusScanVerdict scan(Path file) throws IOException {
        long timeoutMs = Math.max(5_000L, properties.getScanTimeout().toMillis());
        try (Socket socket = new Socket()) {
            // Hẹn giờ đóng cưỡng bức socket nếu tổng thời gian truyền + quét vượt quá scanTimeout
            ScheduledFuture<?> deadline = deadlines.schedule(() -> {
                try {
                    socket.close();
                } catch (IOException ignored) {
                }
            }, timeoutMs, TimeUnit.MILLISECONDS);

            try {
                socket.connect(new InetSocketAddress(properties.getScannerHost(), properties.getScannerPort()), 3_000);
                socket.setSoTimeout((int) Math.min(Integer.MAX_VALUE, timeoutMs));

                // Gửi lệnh zINSTREAM\0 và từng chunk 16 KiB kèm độ dài big-endian 4 byte
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
                out.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
                try (InputStream in = Files.newInputStream(file)) {
                    byte[] buffer = new byte[CHUNK_SIZE];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.writeInt(read);
                        out.write(buffer, 0, read);
                    }
                }
                // Kết thúc stream bằng chunk độ dài 0
                out.writeInt(0);
                out.flush();

                // Đọc phản hồi kết thúc bằng byte NUL (\0), chặn response quá dài hoặc bị cắt cụt
                ByteArrayOutputStream result = new ByteArrayOutputStream();
                InputStream in = socket.getInputStream();
                int b;
                while ((b = in.read()) != -1 && b != 0) {
                    if (result.size() >= MAX_RESPONSE_BYTES) {
                        throw new IOException("Phản hồi từ ClamAV vượt giới hạn cho phép");
                    }
                    result.write(b);
                }
                if (b != 0) {
                    throw new IOException("Phản hồi từ ClamAV bị cắt cụt");
                }

                String verdict = result.toString(StandardCharsets.US_ASCII).trim();
                if ("stream: OK".equals(verdict)) {
                    return VirusScanVerdict.CLEAN;
                }
                if (verdict.startsWith("stream: ") && verdict.endsWith(" FOUND")) {
                    return VirusScanVerdict.INFECTED;
                }
                // Mọi kết quả khác (ví dụ vượt MaxScanSize hoặc ERROR) đều không được coi là sạch
                throw new IOException("ClamAV không trả kết quả xác định: " + verdict);
            } finally {
                deadline.cancel(false);
            }
        }
    }

    @Override
    public void destroy() {
        deadlines.shutdownNow();
    }
}
