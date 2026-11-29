-- Phase 7.1: the site's AI assistant attends conversations (status AI) and its messages carry the name it had when it
-- wrote them. The check constraints of V7 are unnamed: Postgres named them after the column, so they are replaced here.

ALTER TABLE conversation DROP CONSTRAINT conversation_status_check;
ALTER TABLE conversation ADD CONSTRAINT conversation_status_check
    CHECK (status IN ('WAITING', 'AI', 'ASSIGNED', 'CLOSED'));

-- While the assistant attends, nobody is assigned: taking or replying to it assigns it (and ends the AI's part)
ALTER TABLE conversation ADD CONSTRAINT conversation_ai_unassigned_check
    CHECK (status <> 'AI' OR assigned_member_id IS NULL);

ALTER TABLE message DROP CONSTRAINT message_sender_type_check;
ALTER TABLE message ADD CONSTRAINT message_sender_type_check
    CHECK (sender_type IN ('CONTACT', 'MEMBER', 'AI', 'SYSTEM'));

-- The assistant's name as it was when it answered (the assistant can be renamed later)
ALTER TABLE message ADD COLUMN sender_label text
    CONSTRAINT message_sender_label_check
    CHECK (sender_label IS NULL OR (btrim(sender_label) <> '' AND length(sender_label) <= 60));

ALTER TABLE message ADD CONSTRAINT message_ai_label_check
    CHECK ((sender_type = 'AI') = (sender_label IS NOT NULL));
