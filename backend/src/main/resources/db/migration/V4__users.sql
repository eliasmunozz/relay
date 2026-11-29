-- Panel users: a global identity (no RLS), since one person can belong to several organizations. What they can do in
-- each organization lives in member (V5).
CREATE TABLE app_user (
    id                   uuid        PRIMARY KEY DEFAULT uuidv7(),
    email                text        NOT NULL CHECK (email = lower(btrim(email)) AND email LIKE '%_@_%' AND length(email) <= 254),
    name                 text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 120),
    password_hash        text        NOT NULL,
    -- Set when someone else chose the password (temporary): the next login only allows changing it
    must_change_password boolean     NOT NULL DEFAULT false,
    failed_login_count   integer     NOT NULL DEFAULT 0 CHECK (failed_login_count >= 0),
    locked_until         timestamptz,
    created_at           timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX app_user_email_uk ON app_user (email);

-- Password recovery by email. Only the SHA-256 of the token is stored; single use.
CREATE TABLE password_reset_token (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    user_id    uuid        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    token_hash text        NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX password_reset_token_user_idx ON password_reset_token (user_id);

-- Same lockout as panel users: a run of failed logins blocks the account for a while.
ALTER TABLE platform_admin
    ADD COLUMN failed_login_count integer NOT NULL DEFAULT 0 CHECK (failed_login_count >= 0),
    ADD COLUMN locked_until       timestamptz;
