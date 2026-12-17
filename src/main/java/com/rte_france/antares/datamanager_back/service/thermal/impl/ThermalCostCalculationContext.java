package com.rte_france.antares.datamanager_back.service.thermal.impl;

import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.model.*;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;

record ThermalCostCalculationContext(
        String study, String horizon, String area, String cluster,
        TrajectoryEntity economic, TrajectoryEntity costs) {

    static final MathContext PRECISION = MathContext.DECIMAL128;
    static final String EURO_DOLLAR_RATE_TYPE = "euro/dollar";

    BusinessException invalid(String fuel, String detail) {
        return BusinessException.builder()
                .message("Thermal cost calculation failed for study {0}, horizon {1}, area {2}, cluster {3}, fuel {4}: {5}")
                .errorMessageArguments(List.of(text(study), text(horizon), text(area), text(cluster), text(fuel), detail))
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    private static String text(String value) {
        return value == null || value.isBlank() ? "unknown" : value;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
    }

    private int year(String fuel) {
        if (horizon == null || horizon.isBlank()) {
            throw invalid(fuel, "missing study horizon");
        }
        try {
            String[] years = horizon.strip().split("-");
            return Integer.parseInt(years[years.length - 1].strip());
        } catch (NumberFormatException e) {
            throw invalid(fuel, "invalid study horizon");
        }
    }

    ThermalCostEntity cost(String fuel, String costFuel) {
        int year = year(fuel);
        List<ThermalCostEntity> entries = costs == null || costs.getThermalCosts() == null
                ? List.of() : costs.getThermalCosts();
        return unique(entries, c -> c.getThermalType() != null
                && normalize(costFuel).equals(normalize(c.getThermalType().getFuel()))
                && Objects.equals(year, c.getYear()), fuel, "cost for " + costFuel + " in " + year);
    }

    BigDecimal energy(String fuel, String unit) {
        List<ThermalEconomicEnerContentEntity> entries = economic == null || economic.getThermalEconomicEnerContents() == null
                ? List.of() : economic.getThermalEconomicEnerContents();
        ThermalEconomicEnerContentEntity entry = unique(entries,
                e -> normalize(unit).equals(normalize(e.getUnit())), fuel, "energy content " + unit);
        return requiredValue(entry.getValue(), fuel, "energy content " + unit);
    }

    BigDecimal rate(String fuel, String type) {
        int year = year(fuel);
        List<ThermalCostsRateEntity> entries = costs == null || costs.getThermalCostsRates() == null
                ? List.of() : costs.getThermalCostsRates();
        ThermalCostsRateEntity entry = unique(entries,
                r -> normalize(type).equals(normalize(r.getRateType())) && Objects.equals(year, r.getYear()),
                fuel, "exchange rate " + type + " in " + year);
        return requiredValue(entry.getValue(), fuel, "exchange rate " + type);
    }

    BigDecimal emission(String fuel) {
        int year = year(fuel);
        List<ThermalEconomicCo2Entity> entries = economic == null || economic.getThermalEconomicCo2s() == null
                ? List.of() : economic.getThermalEconomicCo2s();
        ThermalEconomicCo2Entity entry = unique(entries,
                e -> normalize(fuel).equals(normalize(e.getFuel())) && Objects.equals(year, e.getYear()),
                fuel, "CO2 emission factor in " + year);
        return requiredValue(entry.getCo2EmissionFuel(), fuel, "CO2 emission factor");
    }

    BigDecimal convertedFuelCost(String fuel, ThermalCostEntity cost) {
        BigDecimal value = requiredValue(cost.getCost(), fuel, "fuel cost");
        String unit = normalize(cost.getThermalType().getUnit());
        BigDecimal coefficient = switch (unit) {
            case "euro/mwht", "€/mwh" -> BigDecimal.ONE;
            case "euro/gj" -> divide(BigDecimal.ONE, energy(fuel, "mwht/gj"), fuel, "energy content mwht/gj");
            case "euro/ton" -> energy(fuel, "ton/mwht");
            case "dollar/ton" -> rate(fuel, EURO_DOLLAR_RATE_TYPE).multiply(energy(fuel, "ton/mwht"));
            case "dollar/mbtu" -> rate(fuel, EURO_DOLLAR_RATE_TYPE).multiply(energy(fuel, "mbtu/mwht"));
            case "dollar/barrel" -> rate(fuel, EURO_DOLLAR_RATE_TYPE).multiply(energy(fuel, "barrel/mwht"));
            case "pence/therm" -> divide(new BigDecimal("0.1").multiply(rate(fuel, "euro/pound")),
                    energy(fuel, "mwht/therm"), fuel, "energy content mwht/therm");
            default -> throw invalid(fuel, "unsupported fuel cost unit: " + unit);
        };
        return value.multiply(coefficient, PRECISION);
    }

    BigDecimal divide(BigDecimal numerator, BigDecimal divisor, String fuel, String description) {
        if (divisor == null || divisor.signum() == 0) {
            throw invalid(fuel, description + " must not be zero or missing");
        }
        return numerator.divide(divisor, PRECISION);
    }

    BigDecimal requiredValue(BigDecimal value, String fuel, String description) {
        if (value == null) {
            throw invalid(fuel, "missing " + description);
        }
        return value;
    }

    private <T> T unique(List<T> entries, Predicate<T> predicate, String fuel, String description) {
        List<T> matches = entries.stream().filter(Objects::nonNull).filter(predicate).toList();
        if (matches.size() != 1) {
            throw invalid(fuel, (matches.isEmpty() ? "missing " : "ambiguous ") + description);
        }
        return matches.getFirst();
    }
}
