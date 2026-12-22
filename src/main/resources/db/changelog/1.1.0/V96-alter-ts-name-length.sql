-- liquibase formatted sql
-- changeset salemsd:110V96-1
ALTER TABLE dsr_capacity_modulation ALTER COLUMN ts_name TYPE VARCHAR(255);
-- changeset salemsd:110V96-2
ALTER TABLE hydro_series ALTER COLUMN ts_name TYPE VARCHAR(255);
-- changeset salemsd:110V96-3
ALTER TABLE misc_load_factory ALTER COLUMN ts_name TYPE VARCHAR(255);
-- changeset salemsd:110V96-4
ALTER TABLE res_load_factory ALTER COLUMN ts_name TYPE VARCHAR(255);
