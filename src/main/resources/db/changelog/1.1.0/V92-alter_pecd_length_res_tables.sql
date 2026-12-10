-- liquibase formatted sql
-- changeset vargas_tat:110V92-1
ALTER TABLE res_cluster_capacity ALTER COLUMN pecd_zone TYPE VARCHAR(50);
-- changeset vargas_tat:110V92-2
ALTER TABLE res_technology_distribution ALTER COLUMN pecd_zone TYPE VARCHAR(50);
-- changeset vargas_tat:110V92-3
ALTER TABLE res_zonal_distribution ALTER COLUMN pecd_zone TYPE VARCHAR(50);