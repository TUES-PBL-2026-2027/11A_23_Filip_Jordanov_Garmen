-- Until sign-in exists, the only API key is in the local .env file, not in the database.
ALTER TABLE data_connections ALTER COLUMN encrypted_api_key DROP NOT NULL;
