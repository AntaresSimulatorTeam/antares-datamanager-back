-- liquibase formatted sql
-- changeset elazaarmou:V99-1

-- Seeded categories use explicit ids 1..5, so the sequence must start after them
ALTER SEQUENCE trimming_category_sequence RESTART WITH 6;
