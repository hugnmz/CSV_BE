package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.entity.Conversation;
import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import com.chosinhvien.backend.messaging.repository.ConversationRepository;
import com.chosinhvien.backend.messaging.service.model.ConversationParticipants;
import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class ConversationAccessCache {

    private static final int MAX_ENTRIES = 10_000;
    private static final long TTL_NANOS = Duration.ofMinutes(10).toNanos();

    private final ConversationRepository conversationRepository;
    private final LongSupplier nanoClock;
    private final Map<UUID, ConversationParticipants> cache = new ConcurrentHashMap<>();

    @Autowired
    public ConversationAccessCache(ConversationRepository conversationRepository) {
        this(conversationRepository, System::nanoTime);
    }

    public ConversationAccessCache(ConversationRepository conversationRepository, LongSupplier nanoClock) {
        this.conversationRepository = conversationRepository;
        this.nanoClock = nanoClock;
    }

    public UUID verifyAndGetPartner(UUID accountId, UUID conversationId) {
        if (accountId == null || conversationId == null) {
            throw new ChatCommandException(ChatErrorCode.FORBIDDEN);
        }
        long now = nanoClock.getAsLong();

        // lấy thông tin cuộc hội thoại
        ConversationParticipants entry = cache.get(conversationId);

        if (entry == null || entry.expiresAtNanos() <= now) {
            Conversation conversation = conversationRepository.findById(conversationId)
                    .orElseThrow(() -> new ChatCommandException(ChatErrorCode.FORBIDDEN));

            evictIfFull(now);

            //  gia hạn
            entry = new ConversationParticipants(
                    conversation.getBuyer().getId(),
                    conversation.getSeller().getId(),
                    now + TTL_NANOS
            );
            cache.put(conversationId, entry);
        }

        if (!entry.includes(accountId)) {
            throw new ChatCommandException(ChatErrorCode.FORBIDDEN);
        }

        return entry.partnerOf(accountId);
    }

    // check lru evictation
    private void evictIfFull(long now) {
        if (cache.size() < MAX_ENTRIES) {
            return;
        }

        Iterator<Map.Entry<UUID, ConversationParticipants>> iterator = cache.entrySet().iterator();
        int removed = 0;

        while (iterator.hasNext() && removed < 1024) {
            Map.Entry<UUID, ConversationParticipants> item = iterator.next();
            if (item.getValue().expiresAtNanos() <= now || removed < 256) {
                iterator.remove();
                removed++;
            }
        }
    }
}
