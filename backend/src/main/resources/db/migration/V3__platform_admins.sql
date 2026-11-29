-- Relay super admins (plataforma host). Separate from panel users: they never see customers' chat data.
CREATE TABLE platform_admin (
    id            uuid        PRIMARY KEY DEFAULT uuidv7(),
    email         text        NOT NULL CHECK (email = lower(btrim(email)) AND email LIKE '%_@_%'),
    password_hash text        NOT NULL,
    enabled       boolean     NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX platform_admin_email_uk ON platform_admin (email);
