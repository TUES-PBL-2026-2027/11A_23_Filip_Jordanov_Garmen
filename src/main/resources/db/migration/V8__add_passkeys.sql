-- A passkey signs a user in with a face, a fingerprint, or the PIN of a device.
-- Devices save this random id with the passkey. It says nothing about the user.
ALTER TABLE users ADD COLUMN passkey_user_id VARCHAR(64) NOT NULL UNIQUE
    DEFAULT replace(gen_random_uuid()::text || gen_random_uuid()::text, '-', '');

-- The columns come from Spring Security. The table has only public keys. The secret key never leaves the device.
CREATE TABLE user_credentials (
    credential_id                VARCHAR(1400) NOT NULL PRIMARY KEY,
    user_entity_user_id          VARCHAR(64)   NOT NULL REFERENCES users (passkey_user_id) ON DELETE CASCADE,
    public_key                   BYTEA         NOT NULL,
    signature_count              BIGINT        NOT NULL,
    uv_initialized               BOOLEAN       NOT NULL,
    backup_eligible              BOOLEAN       NOT NULL,
    authenticator_transports     TEXT          NOT NULL,
    public_key_credential_type   VARCHAR(100)  NOT NULL,
    backup_state                 BOOLEAN       NOT NULL,
    attestation_object           BYTEA         NOT NULL,
    attestation_client_data_json BYTEA,
    created                      TIMESTAMPTZ   NOT NULL,
    last_used                    TIMESTAMPTZ   NOT NULL,
    label                        VARCHAR(100)  NOT NULL
);

CREATE INDEX user_credentials_by_user ON user_credentials (user_entity_user_id);
