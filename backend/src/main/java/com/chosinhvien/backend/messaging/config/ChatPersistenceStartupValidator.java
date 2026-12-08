package com.chosinhvien.backend.messaging.config;

import com.chosinhvien.backend.messaging.repository.ChatRolloutRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.durable-enabled", havingValue = "true")
public class ChatPersistenceStartupValidator implements InitializingBean {
    private final ChatRolloutRepository rolloutRepository;

    @Override
    public void afterPropertiesSet() {
        // Chỉ bật writer mới khi trạng thái cutover đã được xác nhận và cả hai unique index hợp lệ.
        // Fail ngay lúc startup thay vì cho phép hai cơ chế ghi cùng hoạt động trên dữ liệu thật.
        // Kiểm tra này không thay thế việc drain/reconcile stream trong quy trình vận hành.
        if (!rolloutRepository.isEnabled() || !rolloutRepository.hasValidUniqueIndexes()) {
            throw new IllegalStateException("Durable chat requires verified cutover and valid unique indexes");
        }
    }
}
