ALTER TABLE activities
    ADD COLUMN started_local         TIMESTAMP, -- the clock time where the activity took place
    ADD COLUMN location              TEXT,
    ADD COLUMN elapsed_seconds       INTEGER,
    ADD COLUMN moving_seconds        INTEGER,
    ADD COLUMN elevation_loss_meters DOUBLE PRECISION,
    ADD COLUMN min_elevation_meters  DOUBLE PRECISION,
    ADD COLUMN max_elevation_meters  DOUBLE PRECISION,
    ADD COLUMN avg_speed_mps         DOUBLE PRECISION,
    ADD COLUMN max_speed_mps         DOUBLE PRECISION,
    ADD COLUMN steps                 INTEGER,
    ADD COLUMN training_load         DOUBLE PRECISION,
    ADD COLUMN hr_zone_1_seconds     INTEGER,
    ADD COLUMN hr_zone_2_seconds     INTEGER,
    ADD COLUMN hr_zone_3_seconds     INTEGER,
    ADD COLUMN hr_zone_4_seconds     INTEGER,
    ADD COLUMN hr_zone_5_seconds     INTEGER;

-- Parts of an activity, for example all ski runs or all lift rides of one day.
CREATE TABLE activity_splits (
    activity_id      BIGINT  NOT NULL REFERENCES activities (id) ON DELETE CASCADE,
    split_type       TEXT    NOT NULL,
    split_count      INTEGER NOT NULL,
    duration_seconds DOUBLE PRECISION,
    distance_meters  DOUBLE PRECISION,
    ascent_meters    DOUBLE PRECISION,
    descent_meters   DOUBLE PRECISION,
    max_speed_mps    DOUBLE PRECISION,
    PRIMARY KEY (activity_id, split_type)
);

-- The next sync reads the full history again and fills the new columns.
UPDATE data_connections SET last_synced_at = NULL;
