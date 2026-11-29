-- Phase 2: the web chat channel of each site, and the areas it offers.

-- The store's address, shown in the panel and suggested as the channel's allowed origin
ALTER TABLE site ADD COLUMN url text CHECK (url IS NULL OR (url ~ '^https?://[^\s/]+' AND length(url) <= 300));

-- One web chat per site (WhatsApp and others come later as other types). The public key goes in the snippet pasted in
-- the store: it identifies the channel to the widget, it is not a secret.
CREATE TABLE channel (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    site_id         uuid        NOT NULL,
    type            text        NOT NULL DEFAULT 'WEB' CHECK (type IN ('WEB')),
    name            text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 120),
    public_key      text        NOT NULL UNIQUE CHECK (public_key ~ '^pk_[A-Za-z0-9_-]{20,64}$'),
    welcome_message text        NOT NULL CHECK (btrim(welcome_message) <> '' AND length(welcome_message) <= 500),
    -- What the identification form asks for
    name_field      text        NOT NULL DEFAULT 'OPTIONAL' CHECK (name_field IN ('REQUIRED', 'OPTIONAL', 'HIDDEN')),
    email_field     text        NOT NULL DEFAULT 'REQUIRED' CHECK (email_field IN ('REQUIRED', 'OPTIONAL', 'HIDDEN')),
    rut_field       text        NOT NULL DEFAULT 'OPTIONAL' CHECK (rut_field IN ('REQUIRED', 'OPTIONAL', 'HIDDEN')),
    -- Origins allowed to embed the widget (frame-ancestors of its iframe), e.g. https://tienda.cl
    allowed_origins text[]      NOT NULL DEFAULT '{}',
    enabled         boolean     NOT NULL DEFAULT true,
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (site_id, type),
    UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, site_id) REFERENCES site (organization_id, id) ON DELETE CASCADE
);

-- Areas the channel offers, in the order the widget shows them (one area: the visitor goes straight in)
CREATE TABLE channel_team (
    organization_id uuid    NOT NULL REFERENCES organization (id),
    channel_id      uuid    NOT NULL,
    team_id         uuid    NOT NULL,
    position        integer NOT NULL CHECK (position >= 0),
    PRIMARY KEY (channel_id, team_id),
    FOREIGN KEY (organization_id, channel_id) REFERENCES channel (organization_id, id) ON DELETE CASCADE,
    FOREIGN KEY (organization_id, team_id) REFERENCES team (organization_id, id) ON DELETE CASCADE
);

CREATE INDEX channel_team_team_idx ON channel_team (team_id);

ALTER TABLE channel ENABLE ROW LEVEL SECURITY;
CREATE POLICY channel_tenant_isolation ON channel
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

ALTER TABLE channel_team ENABLE ROW LEVEL SECURITY;
CREATE POLICY channel_team_tenant_isolation ON channel_team
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);
