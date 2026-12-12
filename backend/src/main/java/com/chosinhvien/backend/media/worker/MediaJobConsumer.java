package com.chosinhvien.backend.media.worker;

import com.chosinhvien.backend.media.dto.response.MediaJobPayload;
import com.chosinhvien.backend.media.service.MediaJobProcessor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Consumer lắng nghe queue RabbitMQ (media.light hoặc media.video) với chế độ Manual ACK.
 * Chỉ gọi basicAck SAU KHI MediaJobProcessor đã commit kết quả hoặc lịch retry xuống PostgreSQL.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
public class MediaJobConsumer {

    private final MediaJobProcessor processor;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = "#{@mediaConsumerQueues}", containerFactory = "mediaListenerFactory")
    public void onMessage(Message message, Channel channel) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        try {
            String json = new String(message.getBody(), StandardCharsets.UTF_8);
            MediaJobPayload payload = objectMapper.readValue(json, MediaJobPayload.class);
            processor.process(payload.jobId());
            // Chỉ ACK sau khi toàn bộ xử lý & commit DB đã hoàn tất
            channel.basicAck(deliveryTag, false);
        } catch (Exception ex) {
            log.error("Không thể giải mã hoặc xử lý message RabbitMQ, chuyển sang DLQ (requeue=false)", ex);
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
