ALTER TABLE users ADD COLUMN public_user_id VARCHAR(10);

-- Generate public_user_id for existing users
UPDATE users
SET public_user_id = 'FZ' 
  || to_char(coalesce(created_at, NOW()), 'YYMM') 
  || upper(substring(md5(random()::text) from 1 for 4))
WHERE public_user_id IS NULL;

-- Make it NOT NULL
ALTER TABLE users ALTER COLUMN public_user_id SET NOT NULL;

CREATE UNIQUE INDEX ux_users_public_user_id ON users(public_user_id);
