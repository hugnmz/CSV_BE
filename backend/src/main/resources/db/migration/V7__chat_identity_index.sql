CREATE UNIQUE INDEX CONCURRENTLY uq_chat_identity ON messages(conversation_id, sender_id, client_message_id);
