package com.chosinhvien.backend.messaging.config;

import com.chosinhvien.backend.messaging.repository.ChatRolloutRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ChatPersistenceStartupValidator implements InitializingBean {
    private final ChatRolloutRepository rolloutRepository;

    @Override
    public void afterPropertiesSet() {
        if (!rolloutRepository.isEnabled() || !rolloutRepository.hasValidUniqueIndexes()) {
            throw new IllegalStateException("Chat persistence requires active cutover and valid unique indexes");
        }
    }
}
