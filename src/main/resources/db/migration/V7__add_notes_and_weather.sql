-- The user's own text about an activity, and one link, for example to race results.
ALTER TABLE activities ADD COLUMN note TEXT;
ALTER TABLE activities ADD COLUMN link TEXT;

-- The start, rounded to about 1 km. This is enough for the weather and does not show an exact address.
ALTER TABLE activities ADD COLUMN latitude  NUMERIC(4, 2);
ALTER TABLE activities ADD COLUMN longitude NUMERIC(5, 2);

-- Known activities have no start yet, so the next sync reads the full history again.
UPDATE data_connections SET last_synced_at = NULL;

-- Weather comes from another service, so it is off until the user turns it on.
ALTER TABLE users ADD COLUMN weather_allowed BOOLEAN NOT NULL DEFAULT false;

-- Past weather does not change, so the app asks for it only once.
CREATE TABLE activity_weather (
    activity_id     BIGINT           PRIMARY KEY REFERENCES activities (id) ON DELETE CASCADE,
    code            INT              NOT NULL, -- WMO weather code
    min_temperature DOUBLE PRECISION NOT NULL,
    max_temperature DOUBLE PRECISION NOT NULL,
    feels_like      DOUBLE PRECISION,
    max_wind_kmh    DOUBLE PRECISION,
    max_gusts_kmh   DOUBLE PRECISION,
    rain_mm         DOUBLE PRECISION,
    snowfall_cm     DOUBLE PRECISION
);
