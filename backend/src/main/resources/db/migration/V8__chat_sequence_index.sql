-- Duplicate historical sequences deliberately fail this migration; never delete or renumber automatically.
CREATE UNIQUE INDEX CONCURRENTLY uq_chat_sequence ON messages(conversation_id, sequence_number);
