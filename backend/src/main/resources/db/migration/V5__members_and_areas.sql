-- Tenant tables of phase 1: sites and areas (teams) of a company, members and their access by area, invitations.
-- Composite foreign keys (organization_id, ...) keep every reference inside one organization: plain foreign key checks
-- ignore RLS, so without them a row could point at another organization's id.
ALTER TABLE company ADD CONSTRAINT company_organization_id_uk UNIQUE (organization_id, id);

CREATE TABLE site (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    company_id      uuid        NOT NULL,
    name            text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 120),
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (company_id, name),
    UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, company_id) REFERENCES company (organization_id, id)
);

-- "Área" in the UI: SAC, Ventas, Soporte técnico. Areas belong to the company and are shared by its sites.
CREATE TABLE team (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    company_id      uuid        NOT NULL,
    name            text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 120),
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (company_id, name),
    UNIQUE (organization_id, id),
    FOREIGN KEY (organization_id, company_id) REFERENCES company (organization_id, id)
);

CREATE TABLE member (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    user_id         uuid        NOT NULL REFERENCES app_user (id),
    role            text        NOT NULL CHECK (role IN ('OWNER', 'ADMIN', 'AGENT')),
    status          text        NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (organization_id, user_id),
    UNIQUE (organization_id, id)
);

CREATE UNIQUE INDEX member_one_owner_uk ON member (organization_id) WHERE role = 'OWNER';
CREATE INDEX member_user_idx ON member (user_id);

-- Areas an agent works in. No site = the whole area, including sites added later; with a site = that area only there.
-- Owners and admins see every area and need no rows here.
CREATE TABLE team_access (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    member_id       uuid        NOT NULL,
    team_id         uuid        NOT NULL,
    site_id         uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE NULLS NOT DISTINCT (member_id, team_id, site_id),
    FOREIGN KEY (organization_id, member_id) REFERENCES member (organization_id, id) ON DELETE CASCADE,
    FOREIGN KEY (organization_id, team_id) REFERENCES team (organization_id, id) ON DELETE CASCADE,
    FOREIGN KEY (organization_id, site_id) REFERENCES site (organization_id, id) ON DELETE CASCADE
);

CREATE INDEX team_access_team_idx ON team_access (team_id);

-- Invitation links: only the SHA-256 of the token is stored. invited_by is null when the platform admin invited.
CREATE TABLE invitation (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    email           text        NOT NULL CHECK (email = lower(btrim(email)) AND email LIKE '%_@_%' AND length(email) <= 254),
    role            text        NOT NULL CHECK (role IN ('OWNER', 'ADMIN', 'AGENT')),
    token_hash      text        NOT NULL UNIQUE,
    invited_by      uuid,
    expires_at      timestamptz NOT NULL,
    accepted_at     timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id, invited_by) REFERENCES member (organization_id, id) ON DELETE SET NULL (invited_by)
);

CREATE UNIQUE INDEX invitation_pending_email_uk ON invitation (organization_id, email) WHERE accepted_at IS NULL;

ALTER TABLE site ENABLE ROW LEVEL SECURITY;
CREATE POLICY site_tenant_isolation ON site
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

ALTER TABLE team ENABLE ROW LEVEL SECURITY;
CREATE POLICY team_tenant_isolation ON team
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

ALTER TABLE member ENABLE ROW LEVEL SECURITY;
CREATE POLICY member_tenant_isolation ON member
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);
-- At login there is no organization yet: a user can read (only read) their own memberships to choose one.
-- app.user_id is set like app.organization_id, on every connection checkout.
CREATE POLICY member_own_rows ON member FOR SELECT
    USING (user_id = nullif(current_setting('app.user_id', true), '')::uuid);

ALTER TABLE team_access ENABLE ROW LEVEL SECURITY;
CREATE POLICY team_access_tenant_isolation ON team_access
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

ALTER TABLE invitation ENABLE ROW LEVEL SECURITY;
CREATE POLICY invitation_tenant_isolation ON invitation
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

-- Lookups that must happen before the organization is known. They run as the table owner (no RLS) and return the
-- least needed: the caller then binds that organization and reads the rest through RLS.

-- Opening an invitation link: which organization the token belongs to.
CREATE FUNCTION invitation_organization(p_token_hash text) RETURNS uuid
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp
AS $$
    SELECT organization_id FROM invitation WHERE token_hash = p_token_hash
$$;

-- Whether a user also belongs to an organization other than the given one: an organization admin may only set a
-- temporary password for people who belong to their organization alone, or they could take over the other ones.
CREATE FUNCTION user_has_other_memberships(p_user_id uuid, p_organization_id uuid) RETURNS boolean
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp
AS $$
    SELECT EXISTS (SELECT 1 FROM member WHERE user_id = p_user_id AND organization_id <> p_organization_id)
$$;
