package com.chosinhvien.backend.messaging.rabbit;

import com.chosinhvien.backend.messaging.worker.ChatPersistBatchWorker;
import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "app.chat.rabbit.enabled", havingValue = "true", matchIfMissing = true)
public class ChatRabbitConfiguration {

    public static final String EXCHANGE = "chat.persist.exchange";
    public static final String QUEUE_PREFIX = "chat.persist.q";
    public static final String DEAD_QUEUE = "chat.persist.dead";

    public static String queueName(int shard) {
        return QUEUE_PREFIX + shard;
    }

    public static int resolveShard(int shardCount, java.util.UUID conversationId) {
        return Math.floorMod(conversationId.hashCode(), Math.max(1, shardCount));
    }

    @Bean
    public Declarables chatPersistDeclarables(ChatRabbitProperties properties) {
        int shards = Math.max(1, properties.getShards());
        DirectExchange exchange = new DirectExchange(EXCHANGE, true, false);
        Queue deadQueue = QueueBuilder.durable(DEAD_QUEUE).quorum().build();

        List<Declarable> items = new ArrayList<>();
        items.add(exchange);
        items.add(deadQueue);
        items.add(BindingBuilder.bind(deadQueue).to(exchange).with(DEAD_QUEUE));

        for (int index = 0; index < shards; index++) {
            String name = queueName(index);
            Queue shardQueue = QueueBuilder.durable(name)
                    .quorum()
                    .singleActiveConsumer()
                    .deliveryLimit(5)
                    .deadLetterExchange(EXCHANGE)
                    .deadLetterRoutingKey(DEAD_QUEUE)
                    .maxLength(50000)
                    .overflow(QueueBuilder.Overflow.rejectPublish)
                    .build();
            items.add(shardQueue);
            items.add(BindingBuilder.bind(shardQueue).to(exchange).with(name));
        }

        return new Declarables(items);
    }

    @Bean("chatRabbitTemplate")
    public RabbitTemplate chatRabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMandatory(true);
        return template;
    }

    @Bean
    public SmartLifecycle chatShardBatchContainers(
            ConnectionFactory connectionFactory,
            ChatRabbitProperties properties,
            ChatPersistBatchWorker worker
    ) {
        int shards = Math.max(1, properties.getShards());
        int batchSize = Math.max(1, properties.getBatchSize());
        long receiveTimeout = Math.max(50L, properties.getBatchTimeoutMs());
        List<SimpleMessageListenerContainer> containers = new ArrayList<>(shards);

        for (int index = 0; index < shards; index++) {
            SimpleMessageListenerContainer container = new SimpleMessageListenerContainer(connectionFactory);
            container.setQueueNames(queueName(index));
            container.setAcknowledgeMode(AcknowledgeMode.MANUAL);
            container.setPrefetchCount(batchSize);
            container.setConcurrentConsumers(1);
            container.setMaxConcurrentConsumers(1);
            container.setConsumerBatchEnabled(true);
            container.setBatchSize(batchSize);
            container.setReceiveTimeout(receiveTimeout);
            container.setDeBatchingEnabled(true);
            container.setMissingQueuesFatal(false);
            container.setMessageListener(worker);
            containers.add(container);
        }

        return new SmartLifecycle() {
            private volatile boolean running;

            @Override
            public void start() {
                containers.forEach(SimpleMessageListenerContainer::start);
                running = true;
            }

            @Override
            public void stop() {
                containers.forEach(SimpleMessageListenerContainer::stop);
                running = false;
            }

            @Override
            public boolean isRunning() {
                return running;
            }
        };
    }
}
