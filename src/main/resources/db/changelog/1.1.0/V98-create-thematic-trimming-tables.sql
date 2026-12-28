-- liquibase formatted sql
-- changeset elazaarmou:V98-1

CREATE TABLE trimming_category
(
    id       INTEGER     NOT NULL,
    category VARCHAR(60) NOT NULL,
    CONSTRAINT pk_trimming_category PRIMARY KEY (id)
);

CREATE SEQUENCE trimming_category_sequence
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

INSERT INTO trimming_category (id, category) VALUES
    (1, 'General'),
    (2, 'Generation Hydro'),
    (3, 'Génération Renouvelables'),
    (4, 'Génération Stockages court terme'),
    (5, 'Generation Thermal');

-- changeset elazaarmou:V98-2
CREATE TABLE thematic_trimming
(
    id            INTEGER     NOT NULL,
    trajectory_id INTEGER     NOT NULL,
    variable      VARCHAR(60) NOT NULL,
    category_id   INTEGER     NOT NULL,
    output        BOOLEAN,
    CONSTRAINT pk_thematic_trimming PRIMARY KEY (id)
);

ALTER TABLE thematic_trimming ADD CONSTRAINT "thematic_trimming_FK1" FOREIGN KEY (trajectory_id) REFERENCES trajectory (id);
ALTER TABLE thematic_trimming ADD CONSTRAINT "thematic_trimming_FK2" FOREIGN KEY (category_id) REFERENCES trimming_category (id);

CREATE SEQUENCE thematic_trimming_sequence
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;
