-- How big a card of "My dashboard" is, and how its chart looks.
ALTER TABLE cards ADD COLUMN size TEXT NOT NULL DEFAULT 'SMALL';
ALTER TABLE cards ADD COLUMN look TEXT NOT NULL DEFAULT 'BARS';
UPDATE cards SET size = 'MEDIUM' WHERE kind = 'CHART';
