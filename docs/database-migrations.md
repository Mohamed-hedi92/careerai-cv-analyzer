# Database migrations

The schema is owned by Flyway (`src/main/resources/db/migration`). Hibernate
never creates or changes tables (`spring.jpa.hibernate.ddl-auto=none`).

| Version | Purpose |
| --- | --- |
| V1 | `app_users` |
| V2 | `cv_profiles` with `owner_id`, foreign key and index. Never assigns an owner; rows without an owner stay `NULL`. |
| V3 | Same idempotent ensure as V2, for databases whose history holds the original V2 checksum and were repaired by hand. |
| V4 | Read-only verification: column types, a validated foreign key `owner_id → app_users(id)`, an index on `owner_id`. Aborts with a clear message; changes nothing. |

The original V2 from commit `10348e1` ran `UPDATE cv_profiles SET owner_id = 1`.
It is kept only under `src/test/resources/db/legacy-flyway-v2/` to replay that
history on throwaway databases in tests. Never restore it to `db/migration`.

## Three starting points

**Empty database.** The app runs V1 to V4 on startup. Nothing else to do.

**Existing database without `flyway_schema_history`** (tables created by
Hibernate or by running SQL by hand). Startup fails on purpose with
"Found non-empty schema(s) … but no schema history table".
`baseline-on-migrate` is `false` because such a database may already contain
`owner_id = 1` assignments from the original V2, and no migration can tell
those apart from real ownership. Follow the manual procedure below.

**History already contains the original V2 checksum.** Startup fails with a
`FlywayValidateException`. Follow the procedure below; step 4 is `flyway repair`
instead of a baseline.

## Manual procedure for an existing database

1. **Back up.** `docker compose exec postgres pg_dump -U cv_user -d cv_analyzer -Fc > backup.dump`
2. **Run the proof SELECTs** (read-only) and keep the output:

   ```sql
   SELECT to_regclass('flyway_schema_history') AS history_table;

   SELECT column_name, data_type, is_nullable
   FROM information_schema.columns
   WHERE table_schema = current_schema() AND table_name IN ('app_users', 'cv_profiles')
   ORDER BY table_name, ordinal_position;

   SELECT conname, pg_get_constraintdef(oid) AS definition, convalidated
   FROM pg_constraint
   WHERE conrelid = 'cv_profiles'::regclass;

   SELECT
     (SELECT COUNT(*) FROM app_users) AS users,
     (SELECT COUNT(*) FROM cv_profiles) AS profiles,
     (SELECT COUNT(*) FROM cv_profiles WHERE owner_id IS NULL) AS unowned,
     (SELECT COUNT(*) FROM cv_profiles WHERE owner_id = 1) AS owned_by_user_one,
     (SELECT COUNT(*) FROM cv_profiles p
       WHERE p.owner_id IS NOT NULL
         AND NOT EXISTS (SELECT 1 FROM app_users u WHERE u.id = p.owner_id)) AS dangling_owner;
   ```

   If the history table exists, also run
   `SELECT version, checksum, success FROM flyway_schema_history ORDER BY installed_rank;`

3. **Decide.**
   - `app_users` missing: stop. Baselining at version 1 would skip creating it.
   - `dangling_owner > 0`: stop. V2 cannot add the foreign key. Map or remove those rows by hand first.
   - `owned_by_user_one > 0`: these rows may come from the original V2. Check
     each one before continuing; the migrations will not revert them.
   - If the data is only local test data, consider restoring nothing:
     drop the database, start fresh, and let V1 to V4 run.
4. **Baseline or repair, once, deliberately.**
   - No history table: start the app one time with
     `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true`. Flyway records V1 as baseline and runs V2 to V4.
   - Original V2 checksum in history: run `flyway repair` once (Flyway CLI or
     Maven plugin) against this database, then start the app normally.
5. **Check the result.** `SELECT version, success FROM flyway_schema_history;`
   must list V2, V3 and V4 as successful. Startup logs a warning if rows
   without an owner remain.

## Known open point

`CvProfile.owner` is mapped `nullable = false`, while `cv_profiles.owner_id`
stays nullable as long as unowned rows exist. Every repository query filters by
owner, so such rows are not reachable through the API (covered by
`OrphanSchemaDdlNoneTest`). Do not add queries such as `findAll()` on profiles
until all rows have an owner and the column is `NOT NULL`.

## Tests and the Compose database

Migration tests only use throwaway databases: Zonky embedded PostgreSQL on a
random port and Testcontainers `postgres:17`. A guard
(`ComposeDatabaseGuard`, registered for every Spring test context through
`src/test/resources/META-INF/spring.factories`) stops any context whose
`spring.datasource.url` points at `localhost:5432` or the `cv_analyzer`
database before Flyway or Hibernate can connect.

The PostgreSQL 17 tests are skipped locally without Docker. In CI
(`CI=true`) or with `./mvnw verify -Drequire.docker=true` they always run, so
a missing Docker daemon fails the build.
