-- Cho phép lưu thẻ lịch sử cuộc gọi (kind = 'CALL', attachment_id IS NULL) vào bảng messages.
ALTER TABLE messages DROP CONSTRAINT IF EXISTS messages_kind_attachment;

ALTER TABLE messages ADD CONSTRAINT messages_kind_attachment CHECK (
    (kind IN ('TEXT', 'CALL') AND attachment_id IS NULL)
    OR (kind = 'FILE' AND attachment_id IS NOT NULL)
);
