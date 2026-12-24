-- The user's one training goal: climb so many meters on skis in less than so many minutes.
CREATE TABLE goals (
    user_id      BIGINT PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    climb_meters INTEGER NOT NULL CHECK (climb_meters BETWEEN 100 AND 3000),
    minutes      INTEGER NOT NULL CHECK (minutes BETWEEN 10 AND 600),
    due          DATE    NOT NULL,
    created      DATE    NOT NULL
);
