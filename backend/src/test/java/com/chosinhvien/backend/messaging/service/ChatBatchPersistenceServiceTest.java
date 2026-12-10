package com.chosinhvien.backend.messaging.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.chosinhvien.backend.media.service.MediaChatBindingService;
import com.chosinhvien.backend.messaging.entity.ChatCounter;
import com.chosinhvien.backend.messaging.entity.Conversation;
import com.chosinhvien.backend.messaging.rabbit.ChatPersistEnvelope;
import com.chosinhvien.backend.messaging.repository.ChatCounterRepository;
import com.chosinhvien.backend.messaging.repository.ConversationRepository;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import com.chosinhvien.backend.messaging.service.impl.ChatBatchPersistenceServiceImpl;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ParameterizedPreparedStatementSetter;
import org.springframework.jdbc.core.RowMapper;

@ExtendWith(MockitoExtension.class)
class ChatBatchPersistenceServiceTest {

    @Mock
    private ConversationRepository conversationRepository;

    @Mock
    private ChatCounterRepository counterRepository;

    @Mock
    private MessageRepository messageRepository;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private ObjectProvider<MediaChatBindingService> mediaBindingProvider;

    private ChatBatchPersistenceServiceImpl persistenceService;

    @BeforeEach
    void setUp() {
        persistenceService = new ChatBatchPersistenceServiceImpl(
                conversationRepository,
                counterRepository,
                messageRepository,
                jdbcTemplate,
                mediaBindingProvider
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void persistsInterleavedConversationsInOneJdbcBatchWithoutSequenceGaps() {
        UUID convA = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID convB = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID sender = UUID.randomUUID();
        UUID duplicateId = UUID.randomUUID();
        UUID freshA1 = UUID.randomUUID();
        UUID freshA2 = UUID.randomUUID();
        UUID freshB1 = UUID.randomUUID();

        when(conversationRepository.findByIdForUpdate(convA)).thenReturn(Optional.of(new Conversation()));
        when(conversationRepository.findByIdForUpdate(convB)).thenReturn(Optional.of(new Conversation()));

        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    Object firstArg = invocation.getArgument(2);
                    if (convA.equals(firstArg)) {
                        return List.of(duplicateId);
                    }
                    return List.of();
                });

        ChatCounter counterA = ChatCounter.builder().conversationId(convA).lastSequence(10L).build();
        ChatCounter counterB = ChatCounter.builder().conversationId(convB).lastSequence(0L).build();
        when(counterRepository.findById(convA)).thenReturn(Optional.of(counterA));
        when(counterRepository.findById(convB)).thenReturn(Optional.of(counterB));

        Instant now = Instant.now();
        List<ChatPersistEnvelope> batch = List.of(
                new ChatPersistEnvelope(UUID.randomUUID(), convA, sender, "A", "Old retry", duplicateId, null, "TEXT", "{\"version\":1}", now),
                new ChatPersistEnvelope(UUID.randomUUID(), convA, sender, "A", "Msg A1", freshA1, null, "TEXT", "{\"version\":1}", now),
                new ChatPersistEnvelope(UUID.randomUUID(), convB, sender, "A", "Msg B1", freshB1, null, "TEXT", "{\"version\":1}", now),
                new ChatPersistEnvelope(UUID.randomUUID(), convA, sender, "A", "Msg A1 dup in batch", freshA1, null, "TEXT", "{\"version\":1}", now),
                new ChatPersistEnvelope(UUID.randomUUID(), convA, sender, "A", "Msg A2", freshA2, null, "TEXT", "{\"version\":1}", now)
        );

        int inserted = persistenceService.persistBatch(batch);

        assertThat(inserted).isEqualTo(3);
        assertThat(counterA.getLastSequence()).isEqualTo(12L);
        assertThat(counterB.getLastSequence()).isEqualTo(1L);

        ArgumentCaptor<Collection<?>> rowsCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(jdbcTemplate, times(2)).batchUpdate(
                anyString(),
                rowsCaptor.capture(),
                anyInt(),
                any(ParameterizedPreparedStatementSetter.class)
        );
        assertThat(rowsCaptor.getAllValues().get(0)).hasSize(3);
        assertThat(rowsCaptor.getAllValues().get(1)).hasSize(2);
    }
}
