-- A name that the user gives to an activity in Kinora. The name from Garmin stays in "name".
ALTER TABLE activities ADD COLUMN own_name TEXT;

-- Boots, skis, bikes and other things of one user.
CREATE TABLE gear (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name       TEXT        NOT NULL,
    categories TEXT[]      NOT NULL, -- the app asks about this gear for these activities
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX gear_by_user ON gear (user_id);

-- The user's own answers. No row means that the user did not answer yet.
CREATE TABLE activity_gear (
    activity_id BIGINT  NOT NULL REFERENCES activities (id) ON DELETE CASCADE,
    gear_id     BIGINT  NOT NULL REFERENCES gear (id) ON DELETE CASCADE,
    used        BOOLEAN NOT NULL,
    PRIMARY KEY (activity_id, gear_id)
);

CREATE INDEX activity_gear_by_gear ON activity_gear (gear_id);
