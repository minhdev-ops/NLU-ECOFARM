-- liquibase formatted sql

-- changeset ecofarm:003-add-variety-qc-thresholds
-- comment: Add Brix, weight, and tolerance threshold columns to varieties table

ALTER TABLE "varieties"
    ADD COLUMN "max_brix"             DECIMAL(5, 2),
    ADD COLUMN "min_weight"           DECIMAL(5, 2),
    ADD COLUMN "max_weight"           DECIMAL(5, 2),
    ADD COLUMN "tolerance_min_brix"   DECIMAL(5, 2),
    ADD COLUMN "tolerance_max_brix"   DECIMAL(5, 2),
    ADD COLUMN "tolerance_min_weight" DECIMAL(5, 2),
    ADD COLUMN "tolerance_max_weight" DECIMAL(5, 2);

-- rollback ALTER TABLE "varieties" DROP COLUMN IF EXISTS "max_brix", DROP COLUMN IF EXISTS "min_weight", DROP COLUMN IF EXISTS "max_weight", DROP COLUMN IF EXISTS "tolerance_min_brix", DROP COLUMN IF EXISTS "tolerance_max_brix", DROP COLUMN IF EXISTS "tolerance_min_weight", DROP COLUMN IF EXISTS "tolerance_max_weight";
