package com.chosinhvien.backend.messaging.mapper;

import com.chosinhvien.backend.messaging.dto.response.ChatInboxResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.repository.projection.ChatInboxProjection;
import com.chosinhvien.backend.messaging.repository.projection.ChatMessageProjection;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ChatMessageMapper {
    @Mapping(target = "protocolVersion", constant = "1")
    @Mapping(target = "persistence", constant = "persisted")
    ChatMessageResponse toResponse(ChatMessageProjection message);

    ChatInboxResponse toInboxResponse(ChatInboxProjection inbox);
}
