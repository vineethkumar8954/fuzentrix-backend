-- 1: reviewer_id was NOT NULL but FK uses ON DELETE SET NULL — drop NOT NULL
ALTER TABLE review_logs ALTER COLUMN reviewer_id DROP NOT NULL;


-- 2: Track per-question answers per attempt; is_final locks the attempt and reveals answers
ALTER TABLE student_quiz_attempts
    ADD COLUMN is_final BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE student_answers (
    id                  BIGSERIAL PRIMARY KEY,
    attempt_id          BIGINT NOT NULL,
    question_id         BIGINT NOT NULL,
    selected_option_ids BIGINT[],
    short_answer_text   TEXT,
    is_correct          BOOLEAN NOT NULL,
    points_awarded      INT NOT NULL DEFAULT 0,

    CONSTRAINT fk_sa_attempt  FOREIGN KEY (attempt_id)  REFERENCES student_quiz_attempts (id) ON DELETE CASCADE,
    CONSTRAINT fk_sa_question FOREIGN KEY (question_id) REFERENCES quiz_questions (id) ON DELETE CASCADE,
    CONSTRAINT uq_sa_attempt_question UNIQUE (attempt_id, question_id)
);

CREATE INDEX idx_student_answers_attempt_id ON student_answers(attempt_id);


-- 3: Only recompute tsvector when title or description change
DROP TRIGGER IF EXISTS courses_search_trigger ON courses;

CREATE TRIGGER courses_search_trigger
    BEFORE INSERT OR UPDATE ON courses
    FOR EACH ROW
    WHEN (
        pg_trigger_depth() = 0
        AND (
            TG_OP = 'INSERT'
            OR NEW.title IS DISTINCT FROM OLD.title
            OR NEW.description IS DISTINCT FROM OLD.description
        )
    )
    EXECUTE FUNCTION update_search_vector();


-- 4: S3 keys and URLs can exceed 255 chars — widen to TEXT
ALTER TABLE courses           ALTER COLUMN thumbnail_img_key     TYPE TEXT;
ALTER TABLE video_contents    ALTER COLUMN s3_bucket             TYPE TEXT;
ALTER TABLE video_contents    ALTER COLUMN s3_key                TYPE TEXT;
ALTER TABLE resource_contents ALTER COLUMN file_url              TYPE TEXT;
ALTER TABLE quiz_questions    ALTER COLUMN attached_image_s3_key TYPE TEXT;
ALTER TABLE question_options  ALTER COLUMN attached_image_s3_key TYPE TEXT;


-- 5: User profile data separate from auth credentials (1-to-1 with users)
CREATE TABLE user_profiles (
    id              BIGSERIAL PRIMARY KEY,
    user_id         UUID NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    first_name      VARCHAR(100),
    last_name       VARCHAR(100),
    display_name    VARCHAR(150),
    avatar_s3_key   TEXT,
    headline        TEXT,
    bio             TEXT,
    date_of_birth   DATE,
    gender          TEXT,
    phone_number    VARCHAR(20),
    phone_verified  BOOLEAN DEFAULT FALSE,
    address_line1   TEXT,
    address_line2   TEXT,
    city            TEXT,
    state           TEXT,
    country         TEXT,
    postal_code     VARCHAR(10),
    college_name    TEXT,
    degree          TEXT,
    graduation_year SMALLINT,
    linkedin_url    TEXT,
    github_url      TEXT,
    website_url     TEXT,
    extended_data   JSONB,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_user_profiles_user_id ON user_profiles(user_id);


-- 6: Course-scoped media library; upload_status must be 'SUCCESS' before mapping to content tables
-- mime_type reflects final stored format (videos transcoded to MP4 regardless of upload format)
-- Quiz/answer images bypass this table and store s3_key inline on quiz_questions/question_options
CREATE TYPE upload_status AS ENUM ('PROCESSING', 'SUCCESS', 'FAILED');

CREATE TABLE media_assets (
    id                  BIGSERIAL PRIMARY KEY,
    course_id           UUID NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    uploaded_by         UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    original_filename   TEXT NOT NULL,
    s3_key              TEXT NOT NULL,
    mime_type           TEXT,
    file_size_bytes     BIGINT,
    duration_seconds    INT,
    upload_status       upload_status NOT NULL DEFAULT 'PROCESSING',
    failure_reason      TEXT,
    is_deleted          BOOLEAN NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_media_assets_course_id ON media_assets(course_id);


-- 7: Drop s3_bucket (app config) from video_contents; drop file_size_bytes from resource_contents (lives in media_assets)
-- Join back to media_assets via s3_key when needed; file_url stores both S3 paths and external URLs
ALTER TABLE video_contents    DROP COLUMN s3_bucket;
ALTER TABLE resource_contents DROP COLUMN file_size_bytes;

-- Fix 1: missing description column on course_sections
ALTER TABLE course_sections ADD COLUMN description TEXT;

-- Fix 2: missing updated_at on enrollments
ALTER TABLE enrollments
    ADD COLUMN updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP;

-- Fix 4: prevent duplicate sort_order within same parent
ALTER TABLE course_sections
    ADD CONSTRAINT uq_csections_course_sort UNIQUE (course_id, sort_order);
ALTER TABLE section_items
    ADD CONSTRAINT uq_sitems_section_sort UNIQUE (section_id, sort_order);

-- Fix 5: missing description column on permissions
ALTER TABLE permissions ADD COLUMN description TEXT;