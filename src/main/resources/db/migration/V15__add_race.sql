-- A race group. Only people with its code can join.
CREATE TABLE race_groups (
    id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code TEXT NOT NULL UNIQUE
);

-- A user is in one group at most. Joining is the user's yes to show the nickname and weekly totals to it.
CREATE TABLE race_members (
    user_id  BIGINT PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    group_id BIGINT NOT NULL REFERENCES race_groups (id) ON DELETE CASCADE,
    nickname TEXT   NOT NULL,
    joined   DATE   NOT NULL
);

CREATE UNIQUE INDEX race_nicknames ON race_members (group_id, lower(nickname));
