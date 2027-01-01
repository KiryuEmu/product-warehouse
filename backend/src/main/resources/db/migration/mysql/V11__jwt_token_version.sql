-- Server-side credential generation: incrementing this value invalidates all earlier JWTs.
ALTER TABLE sys_user ADD COLUMN token_version BIGINT NOT NULL DEFAULT 0;
