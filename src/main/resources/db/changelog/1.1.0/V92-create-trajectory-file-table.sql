-- liquibase formatted sql
-- changeset elazaarmou:V92-01

CREATE TABLE IF NOT EXISTS trajectory_file
(
    id                     INTEGER      NOT NULL,
    trajectory_id          INTEGER      NOT NULL,
    file_name              VARCHAR(255) NOT NULL,
    file_path              VARCHAR(1024) NOT NULL,
    file_size              BIGINT,
    last_modification_date TIMESTAMP,
    checksum               VARCHAR(64),
    CONSTRAINT pk_trajectory_file PRIMARY KEY (id)
);

ALTER TABLE trajectory_file ADD CONSTRAINT "trajectory_file_FK1" FOREIGN KEY (trajectory_id) REFERENCES trajectory (id);

CREATE SEQUENCE trajectory_file_sequence
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;
