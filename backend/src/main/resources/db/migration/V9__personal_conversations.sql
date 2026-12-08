-- Một hội thoại cá nhân cho mỗi cặp user, không phân biệt thứ tự.
-- Không sửa checksum V1–V8 hoặc tự gộp/xóa lịch sử của các hội thoại cũ.
SET LOCAL lock_timeout = '1s';
LOCK TABLE conversations IN ACCESS EXCLUSIVE MODE;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM conversations WHERE buyer_id = seller_id) THEN
        RAISE EXCEPTION 'Personal chat migration blocked: self-conversations require review';
    END IF;
    IF EXISTS (
        SELECT 1 FROM conversations
        GROUP BY LEAST(buyer_id, seller_id), GREATEST(buyer_id, seller_id)
        HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION 'Personal chat migration blocked: duplicate participant pairs require history reconciliation';
    END IF;
END;
$$;

ALTER TABLE conversations DROP CONSTRAINT uq_buyer_seller_post;
ALTER TABLE conversations DROP COLUMN market_post_id;
ALTER TABLE conversations ADD CONSTRAINT ck_conversation_distinct_users CHECK (buyer_id <> seller_id);
CREATE UNIQUE INDEX uq_conversation_participants
    ON conversations (LEAST(buyer_id, seller_id), GREATEST(buyer_id, seller_id));
