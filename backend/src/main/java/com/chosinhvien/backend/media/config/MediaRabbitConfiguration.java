package com.chosinhvien.backend.media.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình RabbitMQ riêng cho pipeline xử lý media.
 * Không thay thế STOMP broker của chat; message chỉ chứa ID công việc, không chứa byte file.
 */
@Configuration
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class MediaRabbitConfiguration {

    public static final String EXCHANGE = "media.jobs";
    public static final String LIGHT_QUEUE = "media.light";
    public static final String VIDEO_QUEUE = "media.video";
    public static final String DEAD_QUEUE = "media.dead";

    // Exchange trực tiếp để điều phối job nhẹ (ảnh/file) và job nặng (video) sang 2 queue riêng
    @Bean
    public DirectExchange mediaExchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

    // Queue xử lý ảnh, file tổng quát và thumbnail (tách riêng để video không chặn ảnh/chat)
    @Bean
    public Queue mediaLightQueue() {
        return QueueBuilder.durable(LIGHT_QUEUE)
                .quorum()
                .deadLetterExchange(EXCHANGE)
                .deadLetterRoutingKey(DEAD_QUEUE)
                .maxLength(10000)
                .overflow(QueueBuilder.Overflow.rejectPublish)
                .build();
    }

    // Queue chuyên dụng cho video (nặng CPU/RAM, chạy trên worker video riêng)
    @Bean
    public Queue mediaVideoQueue() {
        return QueueBuilder.durable(VIDEO_QUEUE)
                .quorum()
                .deadLetterExchange(EXCHANGE)
                .deadLetterRoutingKey(DEAD_QUEUE)
                .maxLength(10000)
                .overflow(QueueBuilder.Overflow.rejectPublish)
                .build();
    }

    // Dead-letter queue giữ các job đã hết retry để kiểm tra và phát lại có kiểm soát
    @Bean
    public Queue mediaDeadQueue() {
        return QueueBuilder.durable(DEAD_QUEUE).quorum().build();
    }

    // Gắn kết (binding) 3 queue vào exchange theo routing key tương ứng
    @Bean
    public Binding mediaLightBinding() {
        return BindingBuilder.bind(mediaLightQueue()).to(mediaExchange()).with(LIGHT_QUEUE);
    }

    @Bean
    public Binding mediaVideoBinding() {
        return BindingBuilder.bind(mediaVideoQueue()).to(mediaExchange()).with(VIDEO_QUEUE);
    }

    @Bean
    public Binding mediaDeadBinding() {
        return BindingBuilder.bind(mediaDeadQueue()).to(mediaExchange()).with(DEAD_QUEUE);
    }

    // RabbitTemplate bật mandatory=true để phát hiện message không route được (trả về ReturnsCallback)
    @Bean("mediaRabbitTemplate")
    public RabbitTemplate mediaRabbitTemplate(ConnectionFactory factory) {
        RabbitTemplate template = new RabbitTemplate(factory);
        template.setMandatory(true);
        return template;
    }

    // Factory cho worker consumer: Manual ACK sau commit DB, prefetch=1 để tránh ôm nhiều job cùng lúc
    @Bean("mediaListenerFactory")
    @ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
    public SimpleRabbitListenerContainerFactory mediaListenerFactory(ConnectionFactory factory) {
        SimpleRabbitListenerContainerFactory containerFactory = new SimpleRabbitListenerContainerFactory();
        containerFactory.setConnectionFactory(factory);
        containerFactory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        containerFactory.setPrefetchCount(1);
        containerFactory.setConcurrentConsumers(1);
        containerFactory.setMaxConcurrentConsumers(1);
        containerFactory.setMissingQueuesFatal(false);
        return containerFactory;
    }

    // Chọn danh sách queue lắng nghe dựa trên vai trò của container worker ("video", "all" hoặc "light")
    @Bean("mediaConsumerQueues")
    @ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
    public String[] mediaConsumerQueues(MediaUploadProperties properties) {
        String kind = properties.getWorkerKind();
        if ("all".equalsIgnoreCase(kind)) {
            return new String[]{LIGHT_QUEUE, VIDEO_QUEUE};
        }
        if ("video".equalsIgnoreCase(kind)) {
            return new String[]{VIDEO_QUEUE};
        }
        return new String[]{LIGHT_QUEUE};
    }
}
