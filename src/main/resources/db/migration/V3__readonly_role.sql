-- The role the application uses to run generated SQL.
-- It can read the five shop tables and nothing else, every transaction is read-only,
-- and every statement is cut off after 5 seconds, even if application-level checks fail.
DO
$$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${readonly_user}') THEN
        EXECUTE format('CREATE ROLE %I LOGIN PASSWORD %L', '${readonly_user}', '${readonly_password}');
    END IF;
    EXECUTE format('GRANT CONNECT ON DATABASE %I TO %I', current_database(), '${readonly_user}');
END
$$;

REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO "${readonly_user}";
-- Explicit table list: the flyway_schema_history table is deliberately not granted.
GRANT SELECT ON categories, users, products, orders, order_items TO "${readonly_user}";

ALTER ROLE "${readonly_user}" SET default_transaction_read_only = on;
ALTER ROLE "${readonly_user}" SET statement_timeout = '5s';
ALTER ROLE "${readonly_user}" SET idle_in_transaction_session_timeout = '30s';
