-- Phase 7.1: the AI assistant of a site, one row per site (no row = no assistant). The instructions and the knowledge
-- are the owner's configuration and go to the model in the system prompt; what a visitor writes never does.
-- team_ids: the areas it attends; empty = every area of the site's channel.

CREATE TABLE ai_assistant (
    organization_id uuid        NOT NULL REFERENCES organization (id),
    site_id         uuid        NOT NULL,
    enabled         boolean     NOT NULL DEFAULT false,
    name            text        NOT NULL DEFAULT 'Asistente' CHECK (btrim(name) <> '' AND length(name) <= 40),
    instructions    text        NOT NULL DEFAULT '' CHECK (length(instructions) <= 4000),
    knowledge       text        NOT NULL DEFAULT '' CHECK (length(knowledge) <= 20000),
    team_ids        uuid[]      NOT NULL DEFAULT '{}',
    -- ALWAYS: every conversation; OUTSIDE_HOURS: when the area is closed; NO_AGENTS: when it is closed or nobody
    -- connected may take it
    mode            text        NOT NULL DEFAULT 'NO_AGENTS' CHECK (mode IN ('ALWAYS', 'OUTSIDE_HOURS', 'NO_AGENTS')),
    max_replies     int         NOT NULL DEFAULT 8 CHECK (max_replies BETWEEN 1 AND 30),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (organization_id, site_id),
    FOREIGN KEY (organization_id, site_id) REFERENCES site (organization_id, id) ON DELETE CASCADE
);

ALTER TABLE ai_assistant ENABLE ROW LEVEL SECURITY;
CREATE POLICY ai_assistant_tenant_isolation ON ai_assistant
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);
