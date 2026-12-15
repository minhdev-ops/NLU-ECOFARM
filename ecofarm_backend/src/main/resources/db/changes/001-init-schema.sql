-- liquibase formatted sql

-- changeset ecofarm:001-init-schema-v2 splitStatements:false
-- comment: Consolidated schema (24 tables) + account seed. Safe on empty DB and on legacy schema (preserves users/roles/user_roles).

BEGIN;

-- 1. Move legacy account tables (and their sequences) aside so the new schema can own those names.
DROP TABLE IF EXISTS "users_legacy_v1", "roles_legacy_v1", "user_roles_legacy_v1" CASCADE;
DROP SEQUENCE IF EXISTS "users_id_seq" CASCADE;
DROP SEQUENCE IF EXISTS "roles_id_seq" CASCADE;

DO $$
BEGIN
    IF to_regclass('public.users') IS NOT NULL THEN ALTER TABLE public.users RENAME TO users_legacy_v1; END IF;
    IF to_regclass('public.roles') IS NOT NULL THEN ALTER TABLE public.roles RENAME TO roles_legacy_v1; END IF;
    IF to_regclass('public.user_roles') IS NOT NULL THEN ALTER TABLE public.user_roles RENAME TO user_roles_legacy_v1; END IF;
END $$;

-- 2. Legacy app tables hold no data that must survive; the accounts tables were renamed away above.
DROP TABLE IF EXISTS "varieties", "green_houses", "certificates", "batches", "batch_assignments", "cultivation_events", "event_attachments", "batch_tasks", "ledger_records", "qc_records", "packages", "qr_codes", "qr_scan_logs", "recalls", "shipments", "merkle_snapshots", "anchors", "outbox_events", "audit_logs", "refresh_tokens", "fruits", "users", "roles", "user_roles" CASCADE;

-- 2b. Free the constraint/index names the renamed legacy tables still own (users_pkey, uk_users_email, ...).
DO $$
DECLARE
    r record;
BEGIN
    FOR r IN SELECT cl.relname AS tbl, c.conname AS con
             FROM pg_constraint c
             JOIN pg_class cl ON cl.oid = c.conrelid
             JOIN pg_namespace n ON n.oid = cl.relnamespace
             WHERE n.nspname = 'public'
               AND cl.relname IN ('users_legacy_v1', 'roles_legacy_v1', 'user_roles_legacy_v1')
    LOOP
        EXECUTE format('ALTER TABLE public.%I DROP CONSTRAINT %I', r.tbl, r.con);
    END LOOP;
    FOR r IN SELECT indexname FROM pg_indexes
             WHERE schemaname = 'public'
               AND tablename IN ('users_legacy_v1', 'roles_legacy_v1', 'user_roles_legacy_v1')
    LOOP
        EXECUTE format('DROP INDEX IF EXISTS public.%I', r.indexname);
    END LOOP;
END $$;

-- 3. Current schema (24 tables, matches the JPA entities).

CREATE TABLE "users" (
    "id"           BIGSERIAL PRIMARY KEY,
    "version"      BIGINT  NOT NULL DEFAULT 0,
    "is_active"    BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"   BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"   BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "password"     VARCHAR(255) NOT NULL,
    "email"        VARCHAR(255) NOT NULL,
    "full_name"    VARCHAR(255),
    CONSTRAINT "uk_users_email" UNIQUE ("email")
);

CREATE TABLE "roles" (
    "id"         BIGSERIAL PRIMARY KEY,
    "version"    BIGINT  NOT NULL DEFAULT 0,
    "is_active"  BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at" BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at" BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "role_name"  VARCHAR(50) NOT NULL,
    CONSTRAINT "uk_roles_role_name" UNIQUE ("role_name")
);

CREATE TABLE "user_roles" (
    "id"         BIGSERIAL PRIMARY KEY,
    "version"    BIGINT  NOT NULL DEFAULT 0,
    "is_active"  BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at" BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at" BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "user_id" BIGINT NOT NULL,
    "role_id" BIGINT NOT NULL,
    CONSTRAINT "uk_user_roles_user_role" UNIQUE ("user_id", "role_id")
);

CREATE TABLE "varieties" (
    "id"                         BIGSERIAL PRIMARY KEY,
    "version"                    BIGINT  NOT NULL DEFAULT 0,
    "is_active"                  BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"                 BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"                 BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "code"                       VARCHAR(32),
    "name"                       VARCHAR(255) NOT NULL,
    "description"                TEXT,
    "days_pollination_to_harvest" INTEGER,
    "growth_cycle_days"          INTEGER,
    "min_brix"                   DECIMAL(5,2),
    "min_isolation_days"         INTEGER,
    "max_brix"                   DECIMAL(5,2),
    "min_weight"                 DECIMAL(5,2),
    "max_weight"                 DECIMAL(5,2),
    "tolerance_min_brix"         DECIMAL(5,2),
    "tolerance_max_brix"         DECIMAL(5,2),
    "tolerance_min_weight"       DECIMAL(5,2),
    "tolerance_max_weight"       DECIMAL(5,2),
    CONSTRAINT "uk_varieties_code" UNIQUE ("code")
);

CREATE TABLE "green_houses" (
    "id"         BIGSERIAL PRIMARY KEY,
    "version"    BIGINT  NOT NULL DEFAULT 0,
    "is_active"  BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at" BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at" BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "code"       VARCHAR(32),
    "name"       VARCHAR(255) NOT NULL,
    "location"   VARCHAR(500),
    "gps_lat"    DECIMAL(9,6),
    "gps_lng"    DECIMAL(9,6),
    "area_sqm"   DECIMAL(10,2),
    "status"     VARCHAR(50) NOT NULL,
    CONSTRAINT "uk_green_houses_code" UNIQUE ("code")
);

CREATE TABLE "certificates" (
    "id"               BIGSERIAL PRIMARY KEY,
    "version"          BIGINT  NOT NULL DEFAULT 0,
    "is_active"        BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"       BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"       BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "greenhouse_id"    BIGINT,
    "certificate_type" VARCHAR(100),
    "issuer"           VARCHAR(255),
    "issue_date"       BIGINT,
    "expiry_date"      BIGINT,
    "certificate_url"  VARCHAR(1000)
);

CREATE TABLE "batches" (
    "id"                    BIGSERIAL PRIMARY KEY,
    "version"               BIGINT  NOT NULL DEFAULT 0,
    "is_active"             BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"            BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"            BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "greenhouse_id"         BIGINT,
    "variety_id"            BIGINT,
    "created_by_user_id"    BIGINT,
    "assigned_engineer_id"  BIGINT,
    "batch_code"            VARCHAR(100) NOT NULL,
    "start_date"            BIGINT,
    "expected_harvest_date" BIGINT,
    "actual_harvest_date"   BIGINT,
    "quantity_planted"      INTEGER,
    "status"                VARCHAR(50) NOT NULL,
    "notes"                 TEXT,
    CONSTRAINT "uk_batches_batch_code" UNIQUE ("batch_code")
);

CREATE TABLE "batch_assignments" (
    "id"               BIGSERIAL PRIMARY KEY,
    "version"          BIGINT  NOT NULL DEFAULT 0,
    "is_active"        BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"       BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"       BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "batch_id"         BIGINT NOT NULL,
    "assignee_user_id" BIGINT NOT NULL,
    "assigned_by_user_id" BIGINT,
    "assigned_at"      BIGINT,
    "role_description" VARCHAR(255)
);

CREATE TABLE "cultivation_events" (
    "id"                  BIGSERIAL PRIMARY KEY,
    "version"             BIGINT  NOT NULL DEFAULT 0,
    "is_active"           BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"          BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"          BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "batch_id"            BIGINT,
    "seq"                 INTEGER,
    "event_type"          VARCHAR(50) NOT NULL,
    "status"              VARCHAR(50) NOT NULL,
    "review_status"       VARCHAR(50) NOT NULL DEFAULT 'UNREVIEWED',
    "recorded_by_user_id" BIGINT,
    "recorded_at"         BIGINT,
    "reviewed_by_user_id" BIGINT,
    "reviewed_at"         BIGINT,
    "pending_approver_id" BIGINT,
    "amends_event_id"     BIGINT,
    "amend_reason"        VARCHAR(50),
    "event_data"          TEXT,
    "notes"               TEXT,
    "prev_hash"           VARCHAR(255),
    "merkle_proof"        TEXT
);

CREATE TABLE "event_attachments" (
    "id"          BIGSERIAL PRIMARY KEY,
    "version"     BIGINT  NOT NULL DEFAULT 0,
    "is_active"   BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"  BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"  BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "event_id"    BIGINT NOT NULL,
    "file_url"    VARCHAR(1000),
    "file_type"   VARCHAR(50),
    "file_size"   BIGINT,
    "description" VARCHAR(500)
);

CREATE TABLE "batch_tasks" (
    "id"                  BIGSERIAL PRIMARY KEY,
    "version"             BIGINT  NOT NULL DEFAULT 0,
    "is_active"           BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"          BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"          BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "batch_id"            BIGINT NOT NULL,
    "task_type"           VARCHAR(50) NOT NULL,
    "status"              VARCHAR(50) NOT NULL DEFAULT 'ASSIGNED',
    "worker_id"           BIGINT,
    "assigned_by_user_id" BIGINT,
    "assigned_at"         BIGINT,
    "due_date"            BIGINT,
    "completed_at"        BIGINT,
    "event_id"            BIGINT,
    "completion_event_id" BIGINT,
    "description"         TEXT
);

CREATE TABLE "ledger_records" (
    "id"              BIGSERIAL PRIMARY KEY,
    "version"         BIGINT  NOT NULL DEFAULT 0,
    "is_active"       BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"      BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"      BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "event_id"        BIGINT NOT NULL,
    "status"          VARCHAR(50) NOT NULL,
    "blockchain_hash" VARCHAR(255),
    "transaction_id"  VARCHAR(255),
    "block_number"    BIGINT,
    "confirmed_at"    BIGINT
);

CREATE TABLE "qc_records" (
    "id"           BIGSERIAL PRIMARY KEY,
    "version"      BIGINT  NOT NULL DEFAULT 0,
    "is_active"    BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"   BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"   BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "batch_id"     BIGINT NOT NULL,
    "inspected_by_user_id" BIGINT,
    "inspected_at" BIGINT,
    "reviewed_by_user_id"  BIGINT,
    "reviewed_at"  BIGINT,
    "status"       VARCHAR(50) NOT NULL,
    "sample_size"  INTEGER,
    "pass_count"   INTEGER,
    "fail_count"   INTEGER,
    "test_results" TEXT,
    "notes"        TEXT
);

CREATE TABLE "packages" (
    "id"           BIGSERIAL PRIMARY KEY,
    "version"      BIGINT  NOT NULL DEFAULT 0,
    "is_active"    BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"   BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"   BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "batch_id"     BIGINT NOT NULL,
    "packed_by_user_id" BIGINT,
    "packed_at"    BIGINT,
    "package_code" VARCHAR(100),
    "weight_kg"    DECIMAL(10,3),
    "unit_count"   INTEGER,
    "notes"        TEXT,
    CONSTRAINT "uk_packages_package_code" UNIQUE ("package_code")
);

CREATE TABLE "qr_codes" (
    "id"           BIGSERIAL PRIMARY KEY,
    "version"      BIGINT  NOT NULL DEFAULT 0,
    "is_active"    BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"   BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"   BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "package_id"   BIGINT NOT NULL,
    "qr_code"      VARCHAR(255) NOT NULL,
    "status"       VARCHAR(50) NOT NULL,
    "generated_at" BIGINT,
    "activated_at" BIGINT,
    CONSTRAINT "uk_qr_codes_qr_code" UNIQUE ("qr_code")
);

CREATE TABLE "qr_scan_logs" (
    "id"               BIGSERIAL PRIMARY KEY,
    "version"          BIGINT  NOT NULL DEFAULT 0,
    "is_active"        BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"       BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"       BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "qr_code_id"       BIGINT NOT NULL,
    "scanned_at"       BIGINT,
    "scanner_ip"       VARCHAR(50),
    "scanner_location" VARCHAR(255),
    "user_agent"       TEXT
);

CREATE TABLE "recalls" (
    "id"                BIGSERIAL PRIMARY KEY,
    "version"           BIGINT  NOT NULL DEFAULT 0,
    "is_active"         BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"        BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"        BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "batch_id"          BIGINT NOT NULL,
    "created_by_user_id" BIGINT,
    "recall_reason"     TEXT,
    "initiated_at"      BIGINT,
    "completed_at"      BIGINT,
    "affected_quantity" INTEGER,
    "notes"             TEXT
);

CREATE TABLE "shipments" (
    "id"              BIGSERIAL PRIMARY KEY,
    "version"         BIGINT  NOT NULL DEFAULT 0,
    "is_active"       BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"      BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"      BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "batch_id"        BIGINT NOT NULL,
    "status"          VARCHAR(50) NOT NULL,
    "destination"     VARCHAR(500),
    "shipped_at"      BIGINT,
    "delivered_at"    BIGINT,
    "carrier"         VARCHAR(255),
    "tracking_number" VARCHAR(255),
    "notes"           TEXT
);

CREATE TABLE "merkle_snapshots" (
    "id"          BIGSERIAL PRIMARY KEY,
    "version"     BIGINT  NOT NULL DEFAULT 0,
    "is_active"   BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"  BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"  BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "batch_id"    BIGINT NOT NULL,
    "root_hash"   VARCHAR(255) NOT NULL,
    "snapshot_at" BIGINT,
    "event_count" INTEGER,
    "metadata"    TEXT
);

CREATE TABLE "anchors" (
    "id"                 BIGSERIAL PRIMARY KEY,
    "version"            BIGINT  NOT NULL DEFAULT 0,
    "is_active"          BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"         BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"         BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "snapshot_id"        BIGINT NOT NULL,
    "status"             VARCHAR(50) NOT NULL,
    "blockchain_tx_hash" VARCHAR(255),
    "block_number"       BIGINT,
    "anchored_at"        BIGINT,
    "chain_name"         VARCHAR(50)
);

CREATE TABLE "outbox_events" (
    "id"            BIGSERIAL PRIMARY KEY,
    "version"       BIGINT  NOT NULL DEFAULT 0,
    "is_active"     BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"    BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"    BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "batch_id_hash" VARCHAR(255) NOT NULL,
    "seq"           INTEGER NOT NULL,
    "target_chain"  VARCHAR(50) NOT NULL DEFAULT 'BOTH',
    "payload"       TEXT,
    "status"        VARCHAR(50),
    "processed_at"  BIGINT,
    "retry_count"   INTEGER DEFAULT 0,
    CONSTRAINT "uk_outbox_events_batch_seq" UNIQUE ("batch_id_hash", "seq")
);

CREATE TABLE "audit_logs" (
    "id"          BIGSERIAL PRIMARY KEY,
    "version"     BIGINT  NOT NULL DEFAULT 0,
    "is_active"   BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"  BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"  BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "actor_id"    BIGINT,
    "action"      VARCHAR(100) NOT NULL,
    "entity_type" VARCHAR(100),
    "entity_id"   BIGINT,
    "changes"     TEXT,
    "ip_address"  VARCHAR(50),
    "user_agent"  TEXT,
    "timestamp"   BIGINT
);

CREATE TABLE "refresh_tokens" (
    "id"               BIGSERIAL PRIMARY KEY,
    "version"          BIGINT  NOT NULL DEFAULT 0,
    "is_active"        BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at"       BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at"       BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "user_id"          BIGINT NOT NULL,
    "token_hash"       VARCHAR(64) NOT NULL,
    "family_id"        VARCHAR(36) NOT NULL,
    "expires_at"       BIGINT NOT NULL,
    "revoked"          BOOLEAN NOT NULL DEFAULT FALSE,
    "revoked_at"       BIGINT,
    "replaced_by_hash" VARCHAR(64),
    "ip"               VARCHAR(45),
    "user_agent"       VARCHAR(512),
    CONSTRAINT "uk_rt_token_hash" UNIQUE ("token_hash")
);


CREATE TABLE "fruits" (
    "id"         BIGSERIAL PRIMARY KEY,
    "version"    BIGINT  NOT NULL DEFAULT 0,
    "is_active"  BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at" BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at" BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "qr_code_id" BIGINT  NOT NULL,
    "serial_no"  INTEGER NOT NULL,
    CONSTRAINT "uk_fruits_qr_code_serial" UNIQUE ("qr_code_id", "serial_no")
);


CREATE INDEX "idx_rt_family" ON "refresh_tokens" ("family_id");
CREATE INDEX "idx_rt_user" ON "refresh_tokens" ("user_id");
CREATE INDEX "idx_rt_expires" ON "refresh_tokens" ("expires_at");
CREATE INDEX "idx_fruits_qr_code_id" ON "fruits" ("qr_code_id");
CREATE INDEX "idx_batches_assigned_engineer_id" ON "batches" ("assigned_engineer_id");

-- 4. Restore the accounts rows from the legacy tables, if they were present.
DO $$
BEGIN
    IF to_regclass('public.users_legacy_v1') IS NOT NULL THEN
        IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='users_legacy_v1' AND column_name='password') THEN
            INSERT INTO public.users (id, version, is_active, created_at, updated_at, full_name, email, password)
            SELECT id, version, is_active, created_at, updated_at, full_name, email, password FROM public.users_legacy_v1 ON CONFLICT (email) DO NOTHING;
        ELSE
            INSERT INTO public.users (id, version, is_active, created_at, updated_at, full_name, email, password)
            SELECT id, version, is_active, created_at, updated_at, full_name, email, password_hash FROM public.users_legacy_v1 ON CONFLICT (email) DO NOTHING;
        END IF;
        DROP TABLE public.users_legacy_v1;
    END IF;
    IF to_regclass('public.roles_legacy_v1') IS NOT NULL THEN
        INSERT INTO public.roles (id, version, is_active, created_at, updated_at, role_name)
        SELECT id, version, is_active, created_at, updated_at, role_name FROM public.roles_legacy_v1 ON CONFLICT (role_name) DO NOTHING;
        DROP TABLE public.roles_legacy_v1;
    END IF;
    IF to_regclass('public.user_roles_legacy_v1') IS NOT NULL THEN
        INSERT INTO public.user_roles (user_id, role_id)
        SELECT user_id, role_id FROM public.user_roles_legacy_v1 ON CONFLICT (user_id, role_id) DO NOTHING;
        DROP TABLE public.user_roles_legacy_v1;
    END IF;
END $$;

-- 5. Seed the six application roles.
INSERT INTO "roles" ("role_name") VALUES
    ('ADMIN'),
    ('FARMER'),
    ('ENGINEER'),
    ('QUALITY_CONTROL'),
    ('PACKER'),
    ('USER')
ON CONFLICT ("role_name") DO NOTHING;

-- 6. Seed the six default accounts (password Ecofarm@123) and their roles.
INSERT INTO "users" ("full_name", "email", "password") VALUES
    ('System Admin',       'systemadmin@gmail.com', 'SPTZIMrWmeW308vpead7RQ==$CM7ffufbFJTLXCpBGPqX2qH/HzQC2betM20fwG9IenA='),
    ('Nguyễn Văn Nông',    'farmer@ecofarm.com',     'SPTZIMrWmeW308vpead7RQ==$CM7ffufbFJTLXCpBGPqX2qH/HzQC2betM20fwG9IenA='),
    ('Trần Kỹ Sư',         'engineer@ecofarm.com',   'SPTZIMrWmeW308vpead7RQ==$CM7ffufbFJTLXCpBGPqX2qH/HzQC2betM20fwG9IenA='),
    ('Lê Chất Lượng',      'qc@ecofarm.com',         'SPTZIMrWmeW308vpead7RQ==$CM7ffufbFJTLXCpBGPqX2qH/HzQC2betM20fwG9IenA='),
    ('Phạm Đóng Gói',      'packer@ecofarm.com',     'SPTZIMrWmeW308vpead7RQ==$CM7ffufbFJTLXCpBGPqX2qH/HzQC2betM20fwG9IenA='),
    ('Người Tiêu Dùng',    'user@ecofarm.com',       'SPTZIMrWmeW308vpead7RQ==$CM7ffufbFJTLXCpBGPqX2qH/HzQC2betM20fwG9IenA=')
ON CONFLICT ("email") DO NOTHING;

INSERT INTO "user_roles" ("user_id", "role_id")
SELECT u."id", r."id"
FROM (VALUES
    ('systemadmin@gmail.com', 'ADMIN'),
    ('farmer@ecofarm.com',    'FARMER'),
    ('engineer@ecofarm.com',  'ENGINEER'),
    ('qc@ecofarm.com',        'QUALITY_CONTROL'),
    ('packer@ecofarm.com',    'PACKER'),
    ('user@ecofarm.com',      'USER')
) AS v("email", "role_name")
JOIN "users" u ON u."email" = v."email"
JOIN "roles" r ON r."role_name" = v."role_name"
ON CONFLICT ("user_id", "role_id") DO NOTHING;

-- 7. Align the serial sequences with the highest ids in use.
DO $$
BEGIN
    PERFORM setval(pg_get_serial_sequence('public.users','id'), COALESCE((SELECT MAX(id) FROM public.users),1), (SELECT COUNT(*) > 0 FROM public.users));
    PERFORM setval(pg_get_serial_sequence('public.roles','id'), COALESCE((SELECT MAX(id) FROM public.roles),1), (SELECT COUNT(*) > 0 FROM public.roles));
    PERFORM setval(pg_get_serial_sequence('public.user_roles','id'), COALESCE((SELECT MAX(id) FROM public.user_roles),1), (SELECT COUNT(*) > 0 FROM public.user_roles));
END $$;

COMMIT;

-- rollback: DROP TABLE IF EXISTS "fruits", "refresh_tokens", "audit_logs", "outbox_events", "anchors", "merkle_snapshots", "shipments", "recalls", "qr_scan_logs", "qr_codes", "packages", "qc_records", "ledger_records", "batch_tasks", "event_attachments", "cultivation_events", "batch_assignments", "batches", "certificates", "green_houses", "varieties", "user_roles", "roles", "users" CASCADE;
