ALTER TABLE user_profiles
ADD COLUMN branch VARCHAR(100),
ADD COLUMN semester_or_year VARCHAR(50),
ADD COLUMN organization VARCHAR(255),
ADD COLUMN designation VARCHAR(100),
ADD COLUMN expertise_area VARCHAR(255);

-- =============================================================================
-- Video Upload Pipeline
-- =============================================================================

-- Extend the upload_status enum
ALTER TYPE upload_status ADD VALUE IF NOT EXISTS 'UPLOADING';
ALTER TYPE upload_status ADD VALUE IF NOT EXISTS 'UPLOADED';
ALTER TYPE upload_status ADD VALUE IF NOT EXISTS 'READY';

-- Public UUID exposed to the frontend; also used as the S3 path segment.
ALTER TABLE media_assets ADD COLUMN IF NOT EXISTS public_id UUID;
ALTER TABLE media_assets ALTER COLUMN public_id SET NOT NULL;

-- Provider-assigned multipart upload session ID (null for single-part uploads).
ALTER TABLE media_assets ADD COLUMN IF NOT EXISTS upload_id VARCHAR(255);

-- Timestamps tracking when FFmpeg transcoding started and ended.
ALTER TABLE media_assets ADD COLUMN IF NOT EXISTS transcode_started_at TIMESTAMPTZ;
ALTER TABLE media_assets ADD COLUMN IF NOT EXISTS transcode_ended_at   TIMESTAMPTZ;

-- Optimistic lock counter — prevents duplicate transcode dispatches under concurrent load.
ALTER TABLE media_assets ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- FK from video_contents back to their source media asset.
ALTER TABLE video_contents ADD COLUMN IF NOT EXISTS media_asset_id BIGINT
    REFERENCES media_assets(id) ON DELETE SET NULL;

-- Fast public-ID lookup used by every frontend-facing endpoint.
CREATE UNIQUE INDEX IF NOT EXISTS idx_media_assets_public_id
    ON media_assets (public_id);

-- Note: partial index on upload_status is in V12 (must run after this transaction
-- commits so new enum values are visible to the WHERE clause).
