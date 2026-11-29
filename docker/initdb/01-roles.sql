-- Runs only when the Postgres volume is empty (first start).
-- Role the app connects with: no superuser and no BYPASSRLS, so row level security applies.
CREATE ROLE app LOGIN PASSWORD 'app' NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;

\connect relay
GRANT CONNECT ON DATABASE relay TO app;
GRANT USAGE ON SCHEMA public TO app;
-- Everything Flyway (admin) creates from now on is available to app.
ALTER DEFAULT PRIVILEGES FOR ROLE admin IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO app;
ALTER DEFAULT PRIVILEGES FOR ROLE admin IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO app;
