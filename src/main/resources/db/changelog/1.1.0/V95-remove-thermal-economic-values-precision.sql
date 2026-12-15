-- liquibase formatted sql
-- changeset vargastat:110V95-1

ALTER TABLE thermal_costs_rate ALTER COLUMN rate_value TYPE NUMERIC;
ALTER TABLE thermal_economic_co2 ALTER COLUMN co2_emission_fuel TYPE NUMERIC;
ALTER TABLE thermal_economic_ener_content ALTER COLUMN ener_value TYPE NUMERIC;
