-- liquibase formatted sql

-- changeset thaniel:001-init-schema
-- comment: Initial schema - all entity tables

BEGIN;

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
    "role_id" BIGINT NOT NULL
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

CREATE INDEX "idx_rt_family" ON "refresh_tokens" ("family_id");
CREATE INDEX "idx_rt_user" ON "refresh_tokens" ("user_id");
CREATE INDEX "idx_rt_expires" ON "refresh_tokens" ("expires_at");

COMMIT;

-- rollback: DROP TABLE IF EXISTS "refresh_tokens", "audit_logs", "outbox_events", "anchors", "merkle_snapshots", "shipments", "recalls", "qr_scan_logs", "qr_codes", "packages", "qc_records", "ledger_records", "batch_tasks", "event_attachments", "cultivation_events", "batch_assignments", "batches", "certificates", "green_houses", "varieties", "user_roles", "roles", "users" CASCADE;
