# QueueLess – Flyway Database Migration & Deployment Guide

This guide covers safe schema management using **Flyway** for:
- `auth-user-service` (`queueless_auth_db`, `V1__init_auth_schema.sql`)
- `appointment-service` (`queueless_appointment_db`, `V1__init_appointment_schema.sql`)

*(Neither `eureka-server` nor `api-gateway` uses a database or Flyway.)*

---

## 1. Configuration Overview

| File | Purpose | `ddl-auto` | `spring.flyway.enabled` | `baseline-on-migrate` |
| --- | --- | --- | --- | --- |
| `application.yml` | Local MySQL default | `${JPA_DDL_AUTO:update}` | `${FLYWAY_ENABLED:true}` | `${FLYWAY_BASELINE_ON_MIGRATE:true}` |
| `application-prod.yml` | Production profile (`prod`) | `${JPA_DDL_AUTO:validate}` | `true` | `${FLYWAY_BASELINE_ON_MIGRATE:false}` |
| `application-test.yml` | H2 unit/integration tests | `create-drop` | `false` | N/A |

---

## 2. Mandatory Pre-Migration Backup Procedure

Always back up both MySQL 8 databases **before** enabling Flyway or switching to `prod` (`validate`):

```powershell
# Prompt securely for the database password (never pass passwords inline on the command line)
mysqldump -u <db-user> -p --single-transaction --routines --triggers queueless_auth_db > queueless_auth_db_backup.sql
mysqldump -u <db-user> -p --single-transaction --routines --triggers queueless_appointment_db > queueless_appointment_db_backup.sql
```

Verify both `.sql` backup files are non-empty before proceeding.

---

## 3. Existing Populated Database Baseline Procedure

Use this controlled procedure when adopting Flyway on existing `queueless_auth_db` and `queueless_appointment_db` instances that already contain tables and data:

1. **Confirm schema state**: Ensure existing databases already include all Phase 1–3 tables and columns (`users`, `services`, `appointments`, `queue_tokens` with `called_at`/`serving_started_at`/`completed_at`, `queue_counters`, `customer_notifications`).
2. **Take backups** (Section 2).
3. **Run initial baseline startup once** (using default profile or `prod` with `FLYWAY_BASELINE_ON_MIGRATE=true`):
   - Flyway detects existing tables and no `flyway_schema_history` table.
   - Flyway creates `flyway_schema_history` and inserts **Baseline `1`** (`<< Flyway Baseline >>`) **without** running `V1__init_*_schema.sql` and without touching existing rows.
4. **Verify `flyway_schema_history`** in MySQL:
   ```sql
   SELECT installed_rank, version, description, type, success
   FROM queueless_auth_db.flyway_schema_history;

   SELECT installed_rank, version, description, type, success
   FROM queueless_appointment_db.flyway_schema_history;
   ```
   Confirm version `1` shows `type = 'BASELINE'` and `success = 1`.
5. **Disable `baseline-on-migrate` immediately after baselining**:
   - Set `FLYWAY_BASELINE_ON_MIGRATE=false` in environment variables (note `application-prod.yml` already defaults `baseline-on-migrate` to `false`).
   - Why: leaving `baseline-on-migrate=true` permanently could mask an accidentally uninitialized schema or misconfigured database target.
6. **Activate Production Profile (`validate`)**:
   - Start both services with `--spring.profiles.active=prod` (or `SPRING_PROFILES_ACTIVE=prod`).
   - Verify Hibernate starts cleanly under `ddl-auto: validate`.

---

## 4. Fresh Empty Database Initialization Procedure

For a brand-new environment (e.g., staging or fresh production MySQL server):

1. Run [docs/sql/init-auth-db.sql](../sql/init-auth-db.sql) and [docs/sql/init-appointment-db.sql](../sql/init-appointment-db.sql) using strong environment-specific passwords.
2. Start `auth-user-service` and `appointment-service` with `SPRING_PROFILES_ACTIVE=prod` (`FLYWAY_BASELINE_ON_MIGRATE=false`, `JPA_DDL_AUTO=validate`).
3. Because the schemas are empty (0 tables), Flyway executes `V1__init_auth_schema.sql` and `V1__init_appointment_schema.sql`, records version `1` in `flyway_schema_history`, and Hibernate validates every entity mapping against the newly created tables.
4. If starter services should be seeded on first boot in a fresh environment, set `SEED_DEFAULT_SERVICES=true` for initial startup only, then return it to `false`.

---

## 5. Adding Future Schema Changes (`V2+`)

- **Never edit an already-applied `V1` script** (`flyway_schema_history` stores checksums).
- Add `V2__<description>.sql` inside the owning service's `src/main/resources/db/migration/` directory.
- Keep `ddl-auto: validate` in `prod`; any entity change without a matching `V2+` migration will fail fast at startup rather than silently mutating production tables.
