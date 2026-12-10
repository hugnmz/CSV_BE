package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.config.ChatAttachmentProperties;
import com.chosinhvien.backend.messaging.enums.AttachmentScanVerdict;
import com.chosinhvien.backend.messaging.service.ChatAttachmentScanner;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class ClamAvChatAttachmentScanner implements ChatAttachmentScanner, DisposableBean {

    private final ChatAttachmentProperties properties;
    private final ScheduledExecutorService deadlines = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "chat-scan-deadline");
        thread.setDaemon(true);
        return thread;
    });

    public ClamAvChatAttachmentScanner(ChatAttachmentProperties properties) {
        this.properties = properties;
    }

    @Override
    public AttachmentScanVerdict scan(Path file) throws IOException {
        try (Socket socket = new Socket()) {
            ScheduledFuture<?> timeout = deadlines.schedule(
                    () -> closeQuietly(socket),
                    properties.getScanTimeoutSeconds(),
                    TimeUnit.SECONDS
            );

            try {
                socket.connect(new InetSocketAddress(properties.getScannerHost(), properties.getScannerPort()), 3000);
                socket.setSoTimeout(properties.getScanTimeoutSeconds() * 1000);

                DataOutputStream output = new DataOutputStream(socket.getOutputStream());
                output.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));

                try (InputStream input = Files.newInputStream(file)) {
                    byte[] chunk = new byte[8192];
                    for (int read; (read = input.read(chunk)) != -1;) {
                        output.writeInt(read);
                        output.write(chunk, 0, read);
                    }
                }

                output.writeInt(0);
                output.flush();

                return readVerdict(socket.getInputStream());
            } finally {
                timeout.cancel(false);
            }
        }
    }

    @Override
    public void destroy() {
        deadlines.shutdownNow();
    }

    private AttachmentScanVerdict readVerdict(InputStream input) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        int read;

        while ((read = input.read()) != -1 && read != 0) {
            if (result.size() >= 4096) {
                throw new IOException("Invalid scanner response");
            }
            result.write(read);
        }

        if (read != 0) {
            throw new IOException("Truncated scanner response");
        }

        String response = result.toString(StandardCharsets.US_ASCII);
        if ("stream: OK".equals(response)) {
            return AttachmentScanVerdict.CLEAN;
        }
        if (response.startsWith("stream: ") && response.endsWith(" FOUND")) {
            return AttachmentScanVerdict.INFECTED;
        }

        throw new IOException("Scanner did not return a verdict");
    }

    private void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            return;
        }
    }
}
