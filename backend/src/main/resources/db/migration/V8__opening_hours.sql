-- Phase 6: when each area attends, and the company's holidays. Times are local to the company's time zone.

-- IANA zone name (America/Santiago); checked by the application against the JDK's list
ALTER TABLE company ADD COLUMN time_zone text NOT NULL DEFAULT 'America/Santiago'
    CHECK (time_zone ~ '^[A-Za-z_]+(/[A-Za-z0-9_+-]+)*$' AND length(time_zone) <= 64);

-- Weekly ranges of an area; several per day are allowed (09:00-13:00 and 15:00-19:00). An area without rows attends
-- at any time. Ranges end the same day: closes > opens, and 24:00 is written as 23:59:59.
CREATE TABLE team_hours (
    id              uuid    PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid    NOT NULL REFERENCES organization (id),
    team_id         uuid    NOT NULL,
    weekday         integer NOT NULL CHECK (weekday BETWEEN 1 AND 7), -- ISO: 1 = Monday
    opens           time    NOT NULL,
    closes          time    NOT NULL,
    CHECK (closes > opens),
    FOREIGN KEY (organization_id, team_id) REFERENCES team (organization_id, id) ON DELETE CASCADE
);

CREATE INDEX team_hours_team_idx ON team_hours (team_id, weekday);

-- Days the company does not attend, whatever the hours say
CREATE TABLE holiday (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    company_id      uuid        NOT NULL,
    day             date        NOT NULL,
    name            text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 120),
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (company_id, day),
    FOREIGN KEY (organization_id, company_id) REFERENCES company (organization_id, id) ON DELETE CASCADE
);

ALTER TABLE team_hours ENABLE ROW LEVEL SECURITY;
CREATE POLICY team_hours_tenant_isolation ON team_hours
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);

ALTER TABLE holiday ENABLE ROW LEVEL SECURITY;
CREATE POLICY holiday_tenant_isolation ON holiday
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);
