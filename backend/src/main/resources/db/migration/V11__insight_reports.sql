-- Phase 7.2: written reports of a period, drafted by the model from the aggregated analysis and kept so they are not
-- generated again. scope_label keeps the filters as they read then (a site or area may be renamed or deleted later).

CREATE TABLE insight_report (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES organization (id),
    period_from     date        NOT NULL,
    period_to       date        NOT NULL CHECK (period_to >= period_from),
    scope_label     text        NOT NULL CHECK (length(scope_label) <= 300),
    conversations   integer     NOT NULL CHECK (conversations >= 0),
    analyzed        integer     NOT NULL CHECK (analyzed >= 0),
    headline        text        NOT NULL CHECK (btrim(headline) <> '' AND length(headline) <= 200),
    findings        jsonb       NOT NULL,
    recommendations jsonb       NOT NULL,
    model           text        NOT NULL CHECK (length(model) <= 100),
    created_by      uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id, created_by) REFERENCES member (organization_id, id) ON DELETE SET NULL (created_by)
);

CREATE INDEX insight_report_created_idx ON insight_report (organization_id, created_at DESC);

ALTER TABLE insight_report ENABLE ROW LEVEL SECURITY;
CREATE POLICY insight_report_tenant_isolation ON insight_report
    USING (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid)
    WITH CHECK (organization_id = nullif(current_setting('app.organization_id', true), '')::uuid);
