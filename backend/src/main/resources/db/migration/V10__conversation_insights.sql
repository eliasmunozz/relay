-- Phase 7.2: what each closed conversation was about, read by the model, for the reports. Categories are per
-- organization (it starts with a default e-commerce list and can edit it).

CREATE TABLE insight_category (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    name            text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 60),
    description     text        CHECK (description IS NULL OR length(description) <= 300),
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (organization_id, id)
);

CREATE UNIQUE INDEX insight_category_name_uk ON insight_category (organization_id, lower(name));

-- One analysis per conversation. analyzed_message_id is the last message the model read: a conversation reopened and
-- closed again has newer messages and is analyzed again. category_id is null when the model picked none of the list
-- (or its category was deleted).
CREATE TABLE conversation_insight (
    conversation_id     uuid        PRIMARY KEY,
    organization_id     uuid        NOT NULL REFERENCES organization (id),
    category_id         uuid,
    topic               text        NOT NULL CHECK (btrim(topic) <> '' AND length(topic) <= 120),
    kind                text        NOT NULL CHECK (kind IN ('QUESTION', 'COMPLAINT', 'PURCHASE', 'OTHER')),
    sentiment           text        NOT NULL CHECK (sentiment IN ('POSITIVE', 'NEUTRAL', 'NEGATIVE')),
    resolved            boolean     NOT NULL,
    products            text[]      NOT NULL DEFAULT '{}',
    summary             text        NOT NULL CHECK (btrim(summary) <> '' AND length(summary) <= 300),
    analyzed_message_id uuid        NOT NULL,
    model               text        NOT NULL CHECK (length(model) <= 100),
    analyzed_at         timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id, conversation_id) REFERENCES conversation (organization_id, id) ON DELETE CASCADE,
    FOREIGN KEY (organization_id, category_id) REFERENCES insight_category (organization_id, id)
        ON DELETE SET NULL (category_id)
);

CREATE INDEX conversation_insight_category_idx ON conversation_insight (organization_id, category_id);

-- Conversations the model could not analyze: retried a few times, then left alone so they do not spend tokens forever.
CREATE TABLE insight_failure (
    conversation_id uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES organization (id),
    attempts        integer     NOT NULL DEFAULT 1 CHECK (attempts > 0),
    last_attempt_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id, conversation_id) REFERENCES conversation (organization_id, id) ON DELETE CASCADE
);

ALTER TABLE insight_category ENABLE ROW LEVEL SECURITY;
CREATE POLICY insight_category_tenant_isolation ON insight_category
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

ALTER TABLE conversation_insight ENABLE ROW LEVEL SECURITY;
CREATE POLICY conversation_insight_tenant_isolation ON conversation_insight
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

ALTER TABLE insight_failure ENABLE ROW LEVEL SECURITY;
CREATE POLICY insight_failure_tenant_isolation ON insight_failure
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

-- Background jobs run without an organization bound: which ones may use AI now (enabled and active).
CREATE FUNCTION ai_enabled_organizations() RETURNS SETOF uuid
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp
AS $$
    SELECT s.organization_id
    FROM ai_settings s JOIN organization o ON o.id = s.organization_id
    WHERE s.enabled AND o.status = 'ACTIVE'
$$;
