DO $$
BEGIN
    IF EXISTS (
        SELECT LOWER(BTRIM(email))
        FROM users
        GROUP BY LOWER(BTRIM(email))
        HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION 'Duplicate user emails exist after normalization. Resolve duplicates before applying V15.';
    END IF;
END $$;

UPDATE users
SET email = LOWER(BTRIM(email))
WHERE email IS NOT NULL
  AND email <> LOWER(BTRIM(email));

UPDATE user_profiles
SET mobile_number = CASE
    WHEN regexp_replace(BTRIM(mobile_number), '[^0-9+]', '', 'g') ~ '^\+91[6-9][0-9]{9}$'
        THEN regexp_replace(BTRIM(mobile_number), '[^0-9+]', '', 'g')
    WHEN regexp_replace(BTRIM(mobile_number), '[^0-9+]', '', 'g') ~ '^91[6-9][0-9]{9}$'
        THEN '+' || regexp_replace(BTRIM(mobile_number), '[^0-9+]', '', 'g')
    WHEN regexp_replace(BTRIM(mobile_number), '[^0-9+]', '', 'g') ~ '^0[6-9][0-9]{9}$'
        THEN '+91' || SUBSTRING(regexp_replace(BTRIM(mobile_number), '[^0-9+]', '', 'g') FROM 2)
    WHEN regexp_replace(BTRIM(mobile_number), '[^0-9+]', '', 'g') ~ '^[6-9][0-9]{9}$'
        THEN '+91' || regexp_replace(BTRIM(mobile_number), '[^0-9+]', '', 'g')
    ELSE BTRIM(mobile_number)
END
WHERE mobile_number IS NOT NULL;

DO $$
BEGIN
    IF EXISTS (
        SELECT mobile_number
        FROM user_profiles
        WHERE mobile_number IS NOT NULL
        GROUP BY mobile_number
        HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION 'Duplicate mobile numbers exist after normalization. Resolve duplicates before applying V15.';
    END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS idx_users_lower_email_unique
    ON users (LOWER(email));

CREATE UNIQUE INDEX IF NOT EXISTS idx_user_profiles_mobile_number_unique
    ON user_profiles (mobile_number)
    WHERE mobile_number IS NOT NULL;
