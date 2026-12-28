-- liquibase formatted sql
-- changeset elazaarmou:V97-1

CREATE TABLE geographic_trimming
(
    id             INTEGER     NOT NULL,
    trajectory_id  INTEGER     NOT NULL,
    area           VARCHAR(60) NOT NULL,
    filter_by_year BOOLEAN,
    CONSTRAINT pk_geographic_trimming PRIMARY KEY (id)
);

ALTER TABLE geographic_trimming ADD CONSTRAINT "geographic_trimming_FK1" FOREIGN KEY (trajectory_id) REFERENCES trajectory (id);

CREATE SEQUENCE geographic_trimming_sequence
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;
