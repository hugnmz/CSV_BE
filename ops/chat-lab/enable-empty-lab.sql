\set ON_ERROR_STOP on
BEGIN;
DO $$
BEGIN
    IF current_database() <> 'csv_chat_lab' THEN RAISE EXCEPTION 'Only csv_chat_lab is allowed'; END IF;
    LOCK TABLE messages IN ACCESS EXCLUSIVE MODE;
    IF EXISTS (SELECT 1 FROM messages) OR EXISTS (SELECT 1 FROM chat_event_outbox) THEN
        RAISE EXCEPTION 'Fresh empty lab required; use existing migration runbook for historical data';
    END IF;
    IF (SELECT count(*) FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid
        WHERE c.relname IN ('uq_chat_identity','uq_chat_sequence') AND i.indisvalid AND i.indisunique
          AND i.indrelid='messages'::regclass) <> 2 THEN
        RAISE EXCEPTION 'Missing valid chat unique indexes';
    END IF;
END $$;
UPDATE chat_rollout SET enabled=TRUE WHERE id=TRUE;
COMMIT;
