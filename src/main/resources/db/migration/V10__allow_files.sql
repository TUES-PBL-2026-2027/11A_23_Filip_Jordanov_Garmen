-- Activities can also come from GPX and FIT files. All files of one user share one connection without a key.
ALTER TABLE data_connections DROP CONSTRAINT data_connections_source_check;
ALTER TABLE data_connections ADD CONSTRAINT data_connections_source_check CHECK (source IN ('GARMIN', 'FILE'));
