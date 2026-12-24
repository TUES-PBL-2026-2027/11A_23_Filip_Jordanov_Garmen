-- The tabs of the start page that the user arranged. A tab is a ready one (skiing or cycling), or the user's own
-- category with the activity types in it.
CREATE TABLE tabs (
    id       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id  BIGINT  NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    name     TEXT    NOT NULL,
    preset   TEXT,
    types    TEXT[]  NOT NULL DEFAULT '{}'
);

CREATE INDEX tabs_by_user ON tabs (user_id, position);

-- False means that the user never changed the tabs, so they see skiing and cycling.
ALTER TABLE users ADD COLUMN own_tabs BOOLEAN NOT NULL DEFAULT false;

-- A card can show one of the user's categories. It goes away with the category.
ALTER TABLE cards ADD COLUMN tab_id BIGINT REFERENCES tabs (id) ON DELETE CASCADE;
