package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.config.ChatAttachmentProperties;
import com.chosinhvien.backend.messaging.service.ChatAttachmentScanner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.DisposableBean;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.*;

/** Clamd INSTREAM, with a wall-clock deadline covering writes as well as reads. */
@Component
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class ClamAvChatAttachmentScanner implements ChatAttachmentScanner, DisposableBean {
    private final ChatAttachmentProperties properties;
    private final ScheduledExecutorService deadlines = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "chat-scan-deadline"); thread.setDaemon(true); return thread;
    });
    public ClamAvChatAttachmentScanner(ChatAttachmentProperties properties) { this.properties = properties; }

    @Override public Verdict scan(Path file) throws IOException {
        try (Socket socket = new Socket()) {
            ScheduledFuture<?> timeout = deadlines.schedule(() -> {
                try { socket.close(); } catch (IOException ignored) { }
            }, properties.getScanTimeoutSeconds(), TimeUnit.SECONDS);
            try {
                socket.connect(new InetSocketAddress(properties.getScannerHost(), properties.getScannerPort()), 3000);
                socket.setSoTimeout(properties.getScanTimeoutSeconds() * 1000);
                DataOutputStream output = new DataOutputStream(socket.getOutputStream());
                output.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
                try (InputStream input = Files.newInputStream(file)) {
                    byte[] chunk = new byte[8192];
                    for (int read; (read = input.read(chunk)) != -1;) {
                        output.writeInt(read); output.write(chunk, 0, read);
                    }
                }
                output.writeInt(0); output.flush();
                ByteArrayOutputStream result = new ByteArrayOutputStream();
                InputStream input = socket.getInputStream();
                int read;
                for (; (read = input.read()) != -1 && read != 0;) {
                    if (result.size() >= 4096) throw new IOException("Invalid scanner response");
                    result.write(read);
                }
                String response = result.toString(StandardCharsets.US_ASCII);
                if (read != 0) throw new IOException("Truncated scanner response");
                if (response.equals("stream: OK")) return Verdict.CLEAN;
                if (response.startsWith("stream: ") && response.endsWith(" FOUND")) return Verdict.INFECTED;
                throw new IOException("Scanner did not return a verdict");
            } finally { timeout.cancel(false); }
        }
    }
    @Override public void destroy() { deadlines.shutdownNow(); }
}
