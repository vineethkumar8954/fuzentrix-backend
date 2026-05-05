-- ============================================================
-- 1. Course-level unlock strategy
-- ============================================================
CREATE TYPE course_unlock_strategy AS ENUM ('OPEN_ALL', 'SEQUENTIAL');

ALTER TABLE courses
    ADD COLUMN unlock_strategy course_unlock_strategy NOT NULL DEFAULT 'SEQUENTIAL';

-- ============================================================
-- 2. Enrollment tracking columns
-- ============================================================
ALTER TABLE enrollments
    ADD COLUMN completed_items_count     INT                      NOT NULL DEFAULT 0,
    ADD COLUMN last_accessed_at          TIMESTAMP WITH TIME ZONE,
    ADD COLUMN progress_recalculated_at  TIMESTAMP WITH TIME ZONE;

CREATE INDEX idx_enrollments_user_status_updated
    ON enrollments(user_id, status, updated_at DESC);

-- ============================================================
-- 3. student_progress video tracking columns
-- ============================================================
ALTER TABLE student_progress
    ADD COLUMN highest_watched_position_seconds INT                      NOT NULL DEFAULT 0,
    ADD COLUMN watched_seconds_total            INT                      NOT NULL DEFAULT 0,
    ADD COLUMN last_interaction_at              TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN completion_source                VARCHAR(30);

CREATE INDEX idx_sprogress_enrollment_status
    ON student_progress(enrollment_id, status);

-- ============================================================
-- 4. Quiz time limit (NOT NULL — untimed quizzes are not supported)
-- ============================================================
ALTER TABLE quizzes
    ADD COLUMN time_limit_seconds INT NOT NULL DEFAULT 1800,
    ADD CONSTRAINT chk_quizzes_time_limit_min
        CHECK (time_limit_seconds >= 60);

-- ============================================================
-- 5. student_quiz_attempts timed attempt support
--    submitted_at IS NULL     → attempt is open
--    submitted_at IS NOT NULL → attempt is submitted
--    is_final = TRUE          → student revealed answers; no further attempts allowed
-- ============================================================
CREATE TYPE quiz_submission_mode AS ENUM ('MANUAL', 'AUTO_TIMEOUT');

ALTER TABLE student_quiz_attempts
    ADD COLUMN submission_mode              quiz_submission_mode,
    ADD COLUMN time_limit_seconds_snapshot  INT,
    ADD COLUMN expires_at                   TIMESTAMP WITH TIME ZONE;

-- Prevents two open (not yet submitted) attempts on the same progress row
CREATE UNIQUE INDEX uq_sqa_one_active_attempt
    ON student_quiz_attempts(progress_id)
    WHERE submitted_at IS NULL;

CREATE INDEX idx_sqa_progress_submitted
    ON student_quiz_attempts(progress_id, submitted_at);

-- ============================================================
-- 6. Integrity CHECK constraints on student_progress
-- ============================================================
ALTER TABLE student_progress
    ADD CONSTRAINT chk_sprogress_last_position_non_negative
        CHECK (last_watched_position_seconds >= 0),
    ADD CONSTRAINT chk_sprogress_highest_position_non_negative
        CHECK (highest_watched_position_seconds >= 0),
    ADD CONSTRAINT chk_sprogress_watched_seconds_non_negative
        CHECK (watched_seconds_total >= 0);

-- ============================================================
-- 7. Item reviews table
-- ============================================================
CREATE TABLE item_reviews (
    id              BIGSERIAL   PRIMARY KEY,
    item_id         BIGINT      NOT NULL REFERENCES section_items(id) ON DELETE CASCADE,
    enrollment_id   UUID        NOT NULL REFERENCES enrollments(id)   ON DELETE CASCADE,
    student_id      UUID        NOT NULL REFERENCES users(id)         ON DELETE CASCADE,
    rating          SMALLINT    NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment         TEXT,
    extra_answers   JSONB,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_item_review_student UNIQUE (item_id, student_id)
);

CREATE INDEX idx_item_reviews_item_id    ON item_reviews(item_id);
CREATE INDEX idx_item_reviews_enrollment ON item_reviews(enrollment_id);
