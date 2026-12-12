package com.chosinhvien.backend.messaging.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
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
import com.chosinhvien.backend.messaging.service.model.SequencedPersistRow;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

@ExtendWith(MockitoExtension.class)
class ChatBatchPersistenceServiceTest {

    @Mock
    private ConversationRepository conversationRepository;

    @Mock
    private ChatCounterRepository counterRepository;

    @Mock
    private MessageRepository messageRepository;

    @Mock
    private ObjectProvider<MediaChatBindingService> mediaBindingProvider;

    private ChatBatchPersistenceServiceImpl persistenceService;

    @BeforeEach
    void setUp() {
        persistenceService = new ChatBatchPersistenceServiceImpl(
                conversationRepository,
                counterRepository,
                messageRepository,
                mediaBindingProvider
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void persistsInterleavedConversationsInOneBatchWithoutSequenceGaps() {
        UUID convA = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID convB = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID sender = UUID.randomUUID();
        UUID duplicateId = UUID.randomUUID();
        UUID freshA1 = UUID.randomUUID();
        UUID freshA2 = UUID.randomUUID();
        UUID freshB1 = UUID.randomUUID();

        when(conversationRepository.findByIdForUpdate(convA)).thenReturn(Optional.of(new Conversation()));
        when(conversationRepository.findByIdForUpdate(convB)).thenReturn(Optional.of(new Conversation()));

        when(messageRepository.findExistingClientMessageIds(eq(convA), anyCollection()))
                .thenReturn(List.of(duplicateId));
        when(messageRepository.findExistingClientMessageIds(eq(convB), anyCollection()))
                .thenReturn(List.of());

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

        ArgumentCaptor<List<SequencedPersistRow>> rowsCaptor = ArgumentCaptor.forClass(List.class);
        verify(messageRepository).insertBatchIgnoreConflicts(rowsCaptor.capture());
        assertThat(rowsCaptor.getValue()).hasSize(3);

        ArgumentCaptor<Map<UUID, Instant>> timestampsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(conversationRepository).batchAdvanceUpdatedAt(timestampsCaptor.capture());
        assertThat(timestampsCaptor.getValue()).hasSize(2);
    }
}
