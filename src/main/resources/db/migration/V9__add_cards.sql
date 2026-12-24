-- The cards of "My dashboard". The app calculates their numbers from the activities each time.
CREATE TABLE cards (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT  NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    position   INTEGER NOT NULL, -- the smallest one is first
    kind       TEXT    NOT NULL,
    activities TEXT    NOT NULL,
    measure    TEXT    NOT NULL,
    period     TEXT    NOT NULL
);

CREATE INDEX cards_by_user ON cards (user_id, position);
