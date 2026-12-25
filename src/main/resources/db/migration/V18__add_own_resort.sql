-- The resort that the user says an alpine day was in. NULL means that the app finds it. A sync never changes it.
ALTER TABLE activities ADD COLUMN own_resort TEXT;
