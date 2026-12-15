-- Read-only verification of the cv_profiles ownership schema.
--
-- Why V4 exists: V2 and V3 "ensure" objects only by existence. A pre-Flyway
-- database can already contain a foreign key that points at another table,
-- a foreign key added NOT VALID (never checked against existing rows), a
-- column of another type, or no index on owner_id under another name. V2 and
-- V3 would skip all of those silently. V4 checks the end state and aborts
-- with a clear message instead.
--
-- Safety:
--   - Reads catalog tables only. Changes no schema object and no row.
--   - NULL owners are allowed (they stay NULL until mapped by hand).
--   - A failure rolls back V4 only; V1..V3 stay as recorded.

DO $$
DECLARE
    wrong_columns TEXT;
BEGIN
    SELECT string_agg(expected.column_name || ' ' || expected.data_type, ', ')
    INTO wrong_columns
    FROM (VALUES
              ('app_users', 'id', 'bigint'),
              ('cv_profiles', 'id', 'bigint'),
              ('cv_profiles', 'profile_data', 'text'),
              ('cv_profiles', 'created_at', 'timestamp with time zone'),
              ('cv_profiles', 'owner_id', 'bigint')
         ) AS expected(table_name, column_name, data_type)
    WHERE NOT EXISTS (
        SELECT 1
        FROM information_schema.columns c
        WHERE c.table_schema = current_schema()
          AND c.table_name = expected.table_name
          AND c.column_name = expected.column_name
          AND c.data_type = expected.data_type
    );

    IF wrong_columns IS NOT NULL THEN
        RAISE EXCEPTION 'cv_profiles schema check failed: missing column or wrong type for: %. No data was changed.',
            wrong_columns;
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint con
        JOIN pg_class rel ON rel.oid = con.conrelid
        JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
        JOIN pg_class ref ON ref.oid = con.confrelid
        JOIN pg_attribute col ON col.attrelid = con.conrelid AND col.attnum = con.conkey[1]
        JOIN pg_attribute refcol ON refcol.attrelid = con.confrelid AND refcol.attnum = con.confkey[1]
        WHERE con.contype = 'f'
          AND nsp.nspname = current_schema()
          AND rel.relname = 'cv_profiles'
          AND ref.relname = 'app_users'
          AND ref.relnamespace = rel.relnamespace
          AND col.attname = 'owner_id'
          AND refcol.attname = 'id'
          AND array_length(con.conkey, 1) = 1
          AND con.convalidated
    ) THEN
        RAISE EXCEPTION 'cv_profiles schema check failed: owner_id has no validated foreign key to app_users(id). It is missing, points at another table, or was added NOT VALID. Inspect the constraint and the rows it would reject. No data was changed.';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_index idx
        JOIN pg_class tbl ON tbl.oid = idx.indrelid
        JOIN pg_namespace nsp ON nsp.oid = tbl.relnamespace
        JOIN pg_attribute col ON col.attrelid = tbl.oid AND col.attnum = idx.indkey[0]
        WHERE nsp.nspname = current_schema()
          AND tbl.relname = 'cv_profiles'
          AND col.attname = 'owner_id'
    ) THEN
        RAISE EXCEPTION 'cv_profiles schema check failed: no index with owner_id as its first column. No data was changed.';
    END IF;
END $$;
