-- Database tables for the Garmin pilot (PostgreSQL).

CREATE TABLE users (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email         TEXT        NOT NULL,
    password_hash TEXT        NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- The same email in different letter case is the same user.
CREATE UNIQUE INDEX users_email_unique ON users (lower(email));

-- One row per user and data source. Strava can be added later as a new source.
CREATE TABLE data_connections (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id           BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    source            TEXT        NOT NULL CHECK (source IN ('GARMIN')),
    encrypted_api_key BYTEA       NOT NULL, -- encrypted by the app, never plain text
    key_expires_on    DATE,
    last_synced_at    TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, source)
);

CREATE TABLE activities (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    connection_id    BIGINT      NOT NULL REFERENCES data_connections (id) ON DELETE CASCADE,
    external_id      TEXT        NOT NULL, -- the activity's id in the data source
    name             TEXT,
    activity_type    TEXT        NOT NULL,
    started_at       TIMESTAMPTZ NOT NULL,
    duration_seconds INTEGER     NOT NULL CHECK (duration_seconds >= 0),
    distance_meters  DOUBLE PRECISION CHECK (distance_meters >= 0),
    elevation_gain_meters DOUBLE PRECISION CHECK (elevation_gain_meters >= 0),
    calories         INTEGER     CHECK (calories >= 0),
    avg_heart_rate   SMALLINT    CHECK (avg_heart_rate > 0),
    max_heart_rate   SMALLINT    CHECK (max_heart_rate > 0),
    UNIQUE (connection_id, external_id) -- a repeated sync cannot create duplicates
);

CREATE INDEX activities_by_date ON activities (connection_id, started_at);

-- One row per day. A value is empty when the watch did not record it.
CREATE TABLE daily_health (
    connection_id      BIGINT   NOT NULL REFERENCES data_connections (id) ON DELETE CASCADE,
    day                DATE     NOT NULL,
    steps              INTEGER  CHECK (steps >= 0),
    sleep_seconds      INTEGER  CHECK (sleep_seconds >= 0),
    resting_heart_rate SMALLINT CHECK (resting_heart_rate > 0),
    avg_stress         SMALLINT CHECK (avg_stress BETWEEN 0 AND 100),
    body_battery_high  SMALLINT CHECK (body_battery_high BETWEEN 0 AND 100),
    body_battery_low   SMALLINT CHECK (body_battery_low BETWEEN 0 AND 100),
    PRIMARY KEY (connection_id, day)
);
