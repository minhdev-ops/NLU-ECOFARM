-- liquibase formatted sql

-- changeset ecofarm:002-create-fruits-table
-- comment: Create fruits table linked to shared qr_code with sequential serial_no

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

CREATE INDEX "idx_fruits_qr_code_id" ON "fruits" ("qr_code_id");

-- rollback DROP TABLE IF EXISTS "fruits";
