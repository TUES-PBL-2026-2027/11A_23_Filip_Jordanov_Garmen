-- The order of the parts of the start page, and the parts that the user hid.
ALTER TABLE users ADD COLUMN section_order TEXT[] NOT NULL DEFAULT '{}';
ALTER TABLE users ADD COLUMN hidden_sections TEXT[] NOT NULL DEFAULT '{}';
