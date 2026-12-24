-- The user's own choice. NULL means that the app decides. A sync never changes it.
ALTER TABLE activities ADD COLUMN counts_as_day BOOLEAN;

ALTER TABLE users ADD COLUMN first_name TEXT;
