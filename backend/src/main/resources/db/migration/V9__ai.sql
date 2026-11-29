-- Phase 7: AI with the Claude API. Whether each organization may use it (set by the platform admin) and the tokens it
-- spent, which count against a monthly limit. No row in ai_settings = AI off with the default limit.

CREATE TABLE ai_settings (
    organization_id     uuid        PRIMARY KEY REFERENCES organization (id),
    enabled             boolean     NOT NULL DEFAULT false,
    monthly_token_limit integer     NOT NULL DEFAULT 2000000 CHECK (monthly_token_limit BETWEEN 0 AND 1000000000),
    updated_at          timestamptz NOT NULL DEFAULT now()
);

-- One row per call to the API, whatever it was for. Kept to show and later bill the usage of each organization.
CREATE TABLE ai_usage (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    purpose         text        NOT NULL CHECK (purpose IN ('CONNECTION_TEST', 'CLASSIFY', 'REPORT', 'ASSISTANT', 'ASSISTANT_TEST')),
    model           text        NOT NULL CHECK (length(model) <= 100),
    input_tokens    integer     NOT NULL CHECK (input_tokens >= 0),
    output_tokens   integer     NOT NULL CHECK (output_tokens >= 0),
    created_at      timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ai_usage_month_idx ON ai_usage (organization_id, created_at);

ALTER TABLE ai_settings ENABLE ROW LEVEL SECURITY;
CREATE POLICY ai_settings_tenant_isolation ON ai_settings
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

ALTER TABLE ai_usage ENABLE ROW LEVEL SECURITY;
CREATE POLICY ai_usage_tenant_isolation ON ai_usage
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);
