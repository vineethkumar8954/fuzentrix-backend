-- V14__remove_success_from_upload_status.sql
-- Remove dead SUCCESS value from UploadStatus enum.
-- PostgreSQL does not support dropping a value from an enum directly,
-- so we rename the type, create the new type, and update columns.

-- 1. Rename existing type
ALTER TYPE upload_status RENAME TO upload_status_old;

-- 2. Create the new type without SUCCESS
CREATE TYPE upload_status AS ENUM (
    'UPLOADING',
    'UPLOADED',
    'PROCESSING',
    'READY',
    'FAILED'
);

-- 3. Alter the media_assets table to use the new type
-- (Any assets with 'SUCCESS' would throw an error here, but the app guarantees they don't exist
--  or a previous migration/script cleaned them up)
ALTER TABLE media_assets 
    ALTER COLUMN upload_status TYPE upload_status 
    USING upload_status::text::upload_status;

-- 4. Drop the old type
DROP TYPE upload_status_old;
