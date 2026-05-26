-- Drop partial index on upload_status before altering that column
DROP INDEX IF EXISTS idx_media_assets_status;

-- courses.status (default: DRAFT)
ALTER TABLE courses ALTER COLUMN status DROP DEFAULT;
ALTER TABLE courses ALTER COLUMN status TYPE TEXT USING status::text;
ALTER TABLE courses ALTER COLUMN status SET DEFAULT 'DRAFT';

-- courses.unlock_strategy (default: SEQUENTIAL, NOT NULL)
ALTER TABLE courses ALTER COLUMN unlock_strategy DROP DEFAULT;
ALTER TABLE courses ALTER COLUMN unlock_strategy TYPE TEXT USING unlock_strategy::text;
ALTER TABLE courses ALTER COLUMN unlock_strategy SET DEFAULT 'SEQUENTIAL';

-- course_sections.status (default: DRAFT)
ALTER TABLE course_sections ALTER COLUMN status DROP DEFAULT;
ALTER TABLE course_sections ALTER COLUMN status TYPE TEXT USING status::text;
ALTER TABLE course_sections ALTER COLUMN status SET DEFAULT 'DRAFT';

-- section_items.item_type (NOT NULL, no default)
ALTER TABLE section_items ALTER COLUMN item_type TYPE TEXT USING item_type::text;

-- section_items.status (default: DRAFT)
ALTER TABLE section_items ALTER COLUMN status DROP DEFAULT;
ALTER TABLE section_items ALTER COLUMN status TYPE TEXT USING status::text;
ALTER TABLE section_items ALTER COLUMN status SET DEFAULT 'DRAFT';

-- enrollments.status (default: ACTIVE)
ALTER TABLE enrollments ALTER COLUMN status DROP DEFAULT;
ALTER TABLE enrollments ALTER COLUMN status TYPE TEXT USING status::text;
ALTER TABLE enrollments ALTER COLUMN status SET DEFAULT 'ACTIVE';

-- enrollments.type (default: MANUAL_ADMIN)
ALTER TABLE enrollments ALTER COLUMN type DROP DEFAULT;
ALTER TABLE enrollments ALTER COLUMN type TYPE TEXT USING type::text;
ALTER TABLE enrollments ALTER COLUMN type SET DEFAULT 'MANUAL_ADMIN';

-- student_progress.status (default: NOT_STARTED)
ALTER TABLE student_progress ALTER COLUMN status DROP DEFAULT;
ALTER TABLE student_progress ALTER COLUMN status TYPE TEXT USING status::text;
ALTER TABLE student_progress ALTER COLUMN status SET DEFAULT 'NOT_STARTED';

-- media_assets.upload_status (default: PROCESSING, NOT NULL)
ALTER TABLE media_assets ALTER COLUMN upload_status DROP DEFAULT;
ALTER TABLE media_assets ALTER COLUMN upload_status TYPE TEXT USING upload_status::text;
ALTER TABLE media_assets ALTER COLUMN upload_status SET DEFAULT 'PROCESSING';

-- review_logs (no defaults on either column)
ALTER TABLE review_logs ALTER COLUMN previous_status TYPE TEXT USING previous_status::text;
ALTER TABLE review_logs ALTER COLUMN new_status TYPE TEXT USING new_status::text;

-- item_revisions.status (no default)
ALTER TABLE item_revisions ALTER COLUMN status TYPE TEXT USING status::text;

-- resource_contents.resource_type (no default)
ALTER TABLE resource_contents ALTER COLUMN resource_type TYPE TEXT USING resource_type::text;

-- quiz_questions.question_type (NOT NULL, no default)
ALTER TABLE quiz_questions ALTER COLUMN question_type TYPE TEXT USING question_type::text;

-- student_quiz_attempts.submission_mode (no default)
ALTER TABLE student_quiz_attempts ALTER COLUMN submission_mode TYPE TEXT USING submission_mode::text;

-- Recreate the partial index now that the column is TEXT
CREATE INDEX idx_media_assets_status
    ON media_assets(upload_status)
    WHERE upload_status IN ('UPLOADING', 'UPLOADED', 'PROCESSING');

-- Drop all PostgreSQL enum types — validation is now handled at the application level
DROP TYPE IF EXISTS publish_status;
DROP TYPE IF EXISTS item_type;
DROP TYPE IF EXISTS enrollment_status;
DROP TYPE IF EXISTS progress_status;
DROP TYPE IF EXISTS enrollment_type;
DROP TYPE IF EXISTS resource_type;
DROP TYPE IF EXISTS question_type;
DROP TYPE IF EXISTS upload_status;
DROP TYPE IF EXISTS course_unlock_strategy;
DROP TYPE IF EXISTS quiz_submission_mode;
