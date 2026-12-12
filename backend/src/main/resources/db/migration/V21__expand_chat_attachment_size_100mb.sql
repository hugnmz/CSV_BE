-- Mở rộng giới hạn dung lượng chat_attachments lên 100 MiB để đồng bộ với video pipeline.
ALTER TABLE chat_attachments DROP CONSTRAINT IF EXISTS chat_attachments_size_bytes_check;

ALTER TABLE chat_attachments ADD CONSTRAINT chat_attachments_size_bytes_check
    CHECK (size_bytes BETWEEN 0 AND 104857600);
