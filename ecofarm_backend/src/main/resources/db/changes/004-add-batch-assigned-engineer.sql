-- liquibase formatted sql

-- changeset ecofarm:004-add-batch-assigned-engineer
-- comment: Add assigned_engineer_id to batches table and backfill from created_by_user_id

ALTER TABLE "batches"
    ADD COLUMN "assigned_engineer_id" BIGINT;

UPDATE "batches"
SET "assigned_engineer_id" = "created_by_user_id"
WHERE "assigned_engineer_id" IS NULL
  AND "created_by_user_id" IS NOT NULL;

CREATE INDEX "idx_batches_assigned_engineer_id" ON "batches" ("assigned_engineer_id");

-- rollback DROP INDEX IF EXISTS "idx_batches_assigned_engineer_id"; ALTER TABLE "batches" DROP COLUMN IF EXISTS "assigned_engineer_id";
