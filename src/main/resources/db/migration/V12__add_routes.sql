-- The recorded line of an activity, for the map. It shows exact places, for example the home of the user,
-- so it is encrypted. A route without parts means that the activity has none, and the app does not ask again.
CREATE TABLE activity_routes (
    activity_id BIGINT PRIMARY KEY REFERENCES activities (id) ON DELETE CASCADE,
    route       BYTEA  NOT NULL
);

-- The map background comes from another service, so it is off until the user turns it on.
ALTER TABLE users ADD COLUMN map_allowed BOOLEAN NOT NULL DEFAULT false;
