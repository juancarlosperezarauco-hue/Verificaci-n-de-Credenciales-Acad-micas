-- Executed in a transaction by scripts/configure-database-roles.py, after backup.
-- This is an operational transition, not a Flyway migration.
DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'credentials_migrator') THEN
    CREATE ROLE credentials_migrator NOLOGIN;
  END IF;
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'credentials_app') THEN
    CREATE ROLE credentials_app NOLOGIN;
  END IF;
  IF EXISTS (
    SELECT FROM pg_auth_members
    WHERE member IN (SELECT oid FROM pg_roles
      WHERE rolname IN ('credentials_migrator', 'credentials_app'))
  ) THEN
    RAISE EXCEPTION 'Dedicated database roles must not inherit other roles';
  END IF;
END $$;

ALTER ROLE credentials_migrator NOSUPERUSER NOCREATEDB NOCREATEROLE
  NOREPLICATION NOBYPASSRLS NOINHERIT;
ALTER ROLE credentials_app NOSUPERUSER NOCREATEDB NOCREATEROLE
  NOREPLICATION NOBYPASSRLS NOINHERIT;

-- Leave the database and administrative role under operator control.
DO $$
BEGIN
  EXECUTE format('REVOKE CREATE, TEMPORARY ON DATABASE %I FROM PUBLIC', current_database());
  EXECUTE format('GRANT CONNECT ON DATABASE %I TO credentials_app, credentials_migrator', current_database());
  EXECUTE format('GRANT TEMPORARY ON DATABASE %I TO credentials_migrator', current_database());
END $$;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
ALTER SCHEMA public OWNER TO credentials_migrator;
GRANT USAGE ON SCHEMA public TO credentials_app;

-- Transfer only application objects in public, never extension or system objects.
DO $$
DECLARE item record;
BEGIN
  FOR item IN
    SELECT c.oid, c.relname, c.relkind
    FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
    WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p', 'S', 'v', 'm')
      AND NOT EXISTS (SELECT FROM pg_depend d
        WHERE d.classid = 'pg_class'::regclass AND d.objid = c.oid AND d.deptype = 'e')
    ORDER BY CASE WHEN c.relkind = 'S' THEN 1 ELSE 0 END
  LOOP
    EXECUTE format('ALTER %s public.%I OWNER TO credentials_migrator',
      CASE item.relkind WHEN 'S' THEN 'SEQUENCE' WHEN 'v' THEN 'VIEW'
        WHEN 'm' THEN 'MATERIALIZED VIEW' ELSE 'TABLE' END, item.relname);
  END LOOP;
  FOR item IN
    SELECT p.oid::regprocedure AS signature
    FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'public' AND p.prokind IN ('f', 'p')
      AND NOT EXISTS (SELECT FROM pg_depend d
        WHERE d.classid = 'pg_proc'::regclass AND d.objid = p.oid AND d.deptype = 'e')
  LOOP
    EXECUTE format('ALTER ROUTINE %s OWNER TO credentials_migrator', item.signature);
  END LOOP;
END $$;

REVOKE ALL ON ALL TABLES IN SCHEMA public FROM credentials_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO credentials_app;
REVOKE ALL ON public.flyway_schema_history FROM credentials_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO credentials_app;
ALTER DEFAULT PRIVILEGES FOR ROLE credentials_migrator IN SCHEMA public
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO credentials_app;
ALTER DEFAULT PRIVILEGES FOR ROLE credentials_migrator IN SCHEMA public
  GRANT USAGE, SELECT ON SEQUENCES TO credentials_app;
