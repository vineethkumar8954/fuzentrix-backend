ALTER TABLE video_contents
    ADD COLUMN IF NOT EXISTS transcript_text TEXT,
    ADD COLUMN IF NOT EXISTS transcript_summary TEXT,
    ADD COLUMN IF NOT EXISTS transcript_status TEXT,
    ADD COLUMN IF NOT EXISTS transcript_generated_at TIMESTAMPTZ;
