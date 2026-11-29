-- Phase 3: contacts (visitors), their tokens, conversations and messages.

-- A person who writes through a channel. Contacts belong to the organization, so the same customer is recognized in
-- every company of a holding. Identity is not verified: whatever the visitor typed.
CREATE TABLE contact (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    name            text        CHECK (name IS NULL OR (btrim(name) <> '' AND length(name) <= 120)),
    email           text        CHECK (email IS NULL OR (email = lower(btrim(email)) AND email LIKE '%_@_%' AND length(email) <= 254)),
    rut             text        CHECK (rut IS NULL OR rut ~ '^[0-9]{1,8}-[0-9K]$'),
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (organization_id, id)
);

CREATE UNIQUE INDEX contact_email_uk ON contact (organization_id, email) WHERE email IS NOT NULL;

-- The visitor's credential, kept in the widget iframe. Only its SHA-256 is stored; it expires after 30 days without
-- use and every use renews it.
CREATE TABLE visitor_token (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    contact_id      uuid        NOT NULL,
    channel_id      uuid        NOT NULL,
    token_hash      text        NOT NULL UNIQUE,
    expires_at      timestamptz NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, contact_id) REFERENCES contact (organization_id, id) ON DELETE CASCADE,
    FOREIGN KEY (organization_id, channel_id) REFERENCES channel (organization_id, id) ON DELETE CASCADE
);

CREATE INDEX visitor_token_contact_idx ON visitor_token (contact_id);

-- WAITING: in the area's queue ("no tomadas"); ASSIGNED: taken by a member; CLOSED (keeps its last assignee, so a
-- contact who comes back can return to the same member).
-- site_id is the channel's site, copied so that access by area and site filters without joins.
-- The read pointers replace a read_at per message.
CREATE TABLE conversation (
    id                          uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id             uuid        NOT NULL REFERENCES organization (id),
    channel_id                  uuid        NOT NULL,
    site_id                     uuid        NOT NULL,
    team_id                     uuid        NOT NULL,
    contact_id                  uuid        NOT NULL,
    -- The token that started it: a visitor only sees the conversations of their own token. Contacts are matched by
    -- the email typed, which is not verified, so "same contact" must never mean "may read".
    visitor_token_id            uuid,
    status                      text        NOT NULL DEFAULT 'WAITING' CHECK (status IN ('WAITING', 'ASSIGNED', 'CLOSED')),
    assigned_member_id          uuid,
    initiated_by                text        NOT NULL DEFAULT 'CONTACT' CHECK (initiated_by IN ('CONTACT')),
    last_message_at             timestamptz NOT NULL DEFAULT now(),
    contact_last_read_id        uuid,
    agent_last_read_id          uuid,
    created_at                  timestamptz NOT NULL DEFAULT now(),
    closed_at                   timestamptz,
    UNIQUE (organization_id, id),
    CHECK (status <> 'ASSIGNED' OR assigned_member_id IS NOT NULL),
    CHECK (status <> 'WAITING' OR assigned_member_id IS NULL),
    FOREIGN KEY (organization_id, channel_id) REFERENCES channel (organization_id, id),
    FOREIGN KEY (organization_id, site_id) REFERENCES site (organization_id, id),
    FOREIGN KEY (organization_id, team_id) REFERENCES team (organization_id, id),
    FOREIGN KEY (organization_id, contact_id) REFERENCES contact (organization_id, id),
    FOREIGN KEY (organization_id, visitor_token_id) REFERENCES visitor_token (organization_id, id)
        ON DELETE SET NULL (visitor_token_id),
    FOREIGN KEY (organization_id, assigned_member_id) REFERENCES member (organization_id, id)
);

CREATE INDEX conversation_queue_idx ON conversation (organization_id, team_id, site_id, status, last_message_at DESC);
CREATE INDEX conversation_assigned_idx ON conversation (assigned_member_id, status) WHERE assigned_member_id IS NOT NULL;
CREATE INDEX conversation_contact_idx ON conversation (contact_id, created_at DESC);
CREATE INDEX conversation_visitor_token_idx ON conversation (visitor_token_id, created_at DESC);

-- Message ids are UUIDv7, so they sort by creation: a client that reconnects asks for what came after its last id.
CREATE TABLE message (
    id               uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id  uuid        NOT NULL REFERENCES organization (id),
    conversation_id  uuid        NOT NULL,
    sender_type      text        NOT NULL CHECK (sender_type IN ('CONTACT', 'MEMBER', 'SYSTEM')),
    sender_member_id uuid,
    body             text        NOT NULL CHECK (btrim(body) <> '' AND length(body) <= 4000),
    created_at       timestamptz NOT NULL DEFAULT now(),
    CHECK ((sender_type = 'MEMBER') = (sender_member_id IS NOT NULL)),
    FOREIGN KEY (organization_id, conversation_id) REFERENCES conversation (organization_id, id) ON DELETE CASCADE,
    FOREIGN KEY (organization_id, sender_member_id) REFERENCES member (organization_id, id)
);

CREATE INDEX message_conversation_idx ON message (conversation_id, id);

ALTER TABLE contact ENABLE ROW LEVEL SECURITY;
CREATE POLICY contact_tenant_isolation ON contact
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

ALTER TABLE visitor_token ENABLE ROW LEVEL SECURITY;
CREATE POLICY visitor_token_tenant_isolation ON visitor_token
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

ALTER TABLE conversation ENABLE ROW LEVEL SECURITY;
CREATE POLICY conversation_tenant_isolation ON conversation
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

ALTER TABLE message ENABLE ROW LEVEL SECURITY;
CREATE POLICY message_tenant_isolation ON message
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

-- Widget lookups before the organization is known (as the table owner, returning the least needed).

-- The channel of a public key, if it is enabled and its organization active.
CREATE FUNCTION widget_channel(p_public_key text) RETURNS TABLE (channel_id uuid, organization_id uuid)
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp
AS $$
    SELECT c.id, c.organization_id
    FROM channel c JOIN organization o ON o.id = c.organization_id
    WHERE c.public_key = p_public_key AND c.enabled AND o.status = 'ACTIVE'
$$;

-- The organization of a visitor token that has not expired.
CREATE FUNCTION visitor_token_organization(p_token_hash text) RETURNS uuid
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp
AS $$
    SELECT organization_id FROM visitor_token WHERE token_hash = p_token_hash AND expires_at > now()
$$;
