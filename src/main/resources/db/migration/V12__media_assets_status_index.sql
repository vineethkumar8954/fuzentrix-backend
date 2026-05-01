-- Partial index for TranscodeScheduler — runs in a separate migration so that the
-- new enum values added by V11 (UPLOADING, UPLOADED, READY) are committed and
-- visible before this WHERE clause references them.
CREATE INDEX IF NOT EXISTS idx_media_assets_status
    ON media_assets (upload_status)
    WHERE upload_status IN ('UPLOADING', 'UPLOADED', 'PROCESSING');
