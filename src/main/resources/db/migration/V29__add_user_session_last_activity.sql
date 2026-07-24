ALTER TABLE user_sessions
    ADD COLUMN last_activity_at TIMESTAMP WITH TIME ZONE;

-- Give sessions that are active during deployment a full inactivity window.
UPDATE user_sessions
SET last_activity_at = CURRENT_TIMESTAMP
WHERE last_activity_at IS NULL;

ALTER TABLE user_sessions
    ALTER COLUMN last_activity_at SET DEFAULT CURRENT_TIMESTAMP,
    ALTER COLUMN last_activity_at SET NOT NULL;
