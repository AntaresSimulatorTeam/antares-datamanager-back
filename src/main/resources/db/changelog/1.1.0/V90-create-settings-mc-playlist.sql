-- liquibase formatted sql
-- changeset vargastat:V90-1

CREATE SEQUENCE settings_mc_playlist_sequence START WITH 1 INCREMENT BY 1;

CREATE TABLE settings_mc_playlist
(
    id            INTEGER PRIMARY KEY,
    trajectory_id INTEGER NOT NULL REFERENCES trajectory (id),
    playlist_year INTEGER NOT NULL CHECK (playlist_year > 0),
    weight        NUMERIC,
    CONSTRAINT settings_mc_playlist_trajectory_year_uk UNIQUE (trajectory_id, playlist_year)
);

-- changeset copilot:V90-2 dbms:h2
ALTER TABLE settings_mc_playlist ALTER COLUMN weight DECFLOAT(100000);
