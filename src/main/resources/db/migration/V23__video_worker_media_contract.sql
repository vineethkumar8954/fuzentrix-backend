ALTER TABLE media_assets
    ADD COLUMN IF NOT EXISTS manifest_key TEXT,
    ADD COLUMN IF NOT EXISTS source_width INTEGER,
    ADD COLUMN IF NOT EXISTS source_height INTEGER,
    ADD COLUMN IF NOT EXISTS source_video_codec TEXT,
    ADD COLUMN IF NOT EXISTS source_audio_codec TEXT,
    ADD COLUMN IF NOT EXISTS transcode_heartbeat_at TIMESTAMPTZ;

ALTER TABLE media_assets
    ALTER COLUMN upload_status SET DEFAULT 'UPLOADING'::upload_status;

CREATE INDEX IF NOT EXISTS idx_media_assets_uploaded_claim
    ON media_assets (created_at, id)
    WHERE upload_status = 'UPLOADED' AND is_deleted = false;

CREATE INDEX IF NOT EXISTS idx_media_assets_processing_heartbeat
    ON media_assets (transcode_heartbeat_at)
    WHERE upload_status = 'PROCESSING' AND is_deleted = false;
