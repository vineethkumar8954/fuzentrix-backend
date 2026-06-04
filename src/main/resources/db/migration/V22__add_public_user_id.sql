ALTER TABLE users ADD COLUMN public_user_id VARCHAR(10);

CREATE UNIQUE INDEX ux_users_public_user_id ON users(public_user_id);
