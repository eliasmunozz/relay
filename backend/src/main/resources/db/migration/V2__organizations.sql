-- Tenant = organization (a Relay customer). Platform-level table: no RLS; the platform admin manages it and the
-- panel only ever reads the organization of the current member.
CREATE TABLE organization (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    name       text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 120),
    slug       text        NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND length(slug) BETWEEN 3 AND 40),
    status     text        NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    created_at timestamptz NOT NULL DEFAULT now()
);

-- Every organization starts with one default company; "Empresas" only shows up in the panel when there is more than one.
CREATE TABLE company (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    name            text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 120),
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (organization_id, name)
);

-- The app connects as a role without BYPASSRLS: it only sees the rows of the organization bound to the connection
-- (app.organization_id, set by TenantAwareDataSource). No organization bound -> no rows.
ALTER TABLE company ENABLE ROW LEVEL SECURITY;
CREATE POLICY company_tenant_isolation ON company
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);
