-- The hash of a code that sets a new password. NULL means that the user has no code.
ALTER TABLE users ADD COLUMN recovery_hash BYTEA;

-- Recent wrong passwords. "who" is a hash, because people sometimes type a password into the email field.
CREATE TABLE failed_attempts (
    who       BYTEA       NOT NULL,
    failed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX failed_attempts_by_who ON failed_attempts (who, failed_at);
