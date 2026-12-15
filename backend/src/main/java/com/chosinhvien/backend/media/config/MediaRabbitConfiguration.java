package com.chosinhvien.backend.media.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình RabbitMQ chuyên dụng duy nhất cho xử lý VIDEO (media.video + media.dead).
 * Ảnh và File tổng quát đã chuyển sang Fast-Path đồng bộ (không qua RabbitMQ).
 */
@Configuration
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class MediaRabbitConfiguration {

    public static final String EXCHANGE = "media.jobs";
    public static final String VIDEO_QUEUE = "media.video";
    public static final String DEAD_QUEUE = "media.dead";

    @Bean
    public DirectExchange mediaExchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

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

    @Bean
    public Queue mediaDeadQueue() {
        return QueueBuilder.durable(DEAD_QUEUE).quorum().build();
    }

    @Bean
    public Binding mediaVideoBinding() {
        return BindingBuilder.bind(mediaVideoQueue()).to(mediaExchange()).with(VIDEO_QUEUE);
    }

    @Bean
    public Binding mediaDeadBinding() {
        return BindingBuilder.bind(mediaDeadQueue()).to(mediaExchange()).with(DEAD_QUEUE);
    }

    @Bean("mediaRabbitTemplate")
    public RabbitTemplate mediaRabbitTemplate(ConnectionFactory factory) {
        RabbitTemplate template = new RabbitTemplate(factory);
        template.setMandatory(true);
        return template;
    }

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

    @Bean("mediaConsumerQueues")
    @ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
    public String[] mediaConsumerQueues() {
        return new String[]{VIDEO_QUEUE};
    }
}
