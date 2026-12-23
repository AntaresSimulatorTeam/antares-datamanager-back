package com.rte_france.antares.datamanager_back.service.thermal.impl;

import com.rte_france.antares.datamanager_back.dto.ThermalClusterGenerationDto;
import com.rte_france.antares.datamanager_back.repository.model.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
public class ThermalCostAssembler {
    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);
    private static final String EXECUTION_CONTEXT_KEY = "executionContext";
    private static final String THERMAL_COST_CALCULATION_CONTEXT = "THERMAL_COST_CALCULATION";

    public void computeStudyCosts(
            ThermalClusterGenerationDto dto,
            List<ThermalCommonParameterEntity> commonParams,
            List<ThermalSpecificParametersEntity> specificParams,
            List<ThermalClusterCapacityEntity> capacities,
            TrajectoryEntity economicTrajectory,
            TrajectoryEntity economicCostTrajectory,
            String studyName,
            String horizon,
            String area,
            String cluster,
            Double nominalCapacity) {
        String previousExecutionContext = MDC.get(EXECUTION_CONTEXT_KEY);
        MDC.put(EXECUTION_CONTEXT_KEY, THERMAL_COST_CALCULATION_CONTEXT);
        try {
            computeStudyCostsInternal(dto, commonParams, specificParams, capacities, economicTrajectory,
                    economicCostTrajectory, studyName, horizon, area, cluster, nominalCapacity);
        } finally {
            if (previousExecutionContext != null) {
                MDC.put(EXECUTION_CONTEXT_KEY, previousExecutionContext);
            } else {
                MDC.remove(EXECUTION_CONTEXT_KEY);
            }
        }
    }

    private void computeStudyCostsInternal(
            ThermalClusterGenerationDto dto,
            List<ThermalCommonParameterEntity> commonParams,
            List<ThermalSpecificParametersEntity> specificParams,
            List<ThermalClusterCapacityEntity> capacities,
            TrajectoryEntity economicTrajectory,
            TrajectoryEntity economicCostTrajectory,
            String studyName,
            String horizon,
            String area,
            String cluster,
            Double nominalCapacity) {
        var context = new ThermalCostCalculationContext(studyName, horizon, area, cluster,
                economicTrajectory, economicCostTrajectory);
        ThermalCommonParameterEntity common = commonParams.stream().filter(Objects::nonNull).findFirst().orElse(null);
        ThermalSpecificParametersEntity specific = specificParams.stream()
                .filter(Objects::nonNull)
                .filter(p -> Objects.equals(cluster, p.getCluster()))
                .findFirst().orElse(null);
        String fuel = capacities.stream().filter(Objects::nonNull)
                .map(ThermalClusterCapacityEntity::getFuel)
                .filter(f -> f != null && !f.isBlank())
                .findFirst()
                .orElse(common == null ? null : common.getFuel());
        if (fuel == null || fuel.isBlank()) {
            throw context.invalid(fuel, "missing fuel");
        }

        BigDecimal efficiency = specificParams.stream().filter(Objects::nonNull)
                .filter(p -> Objects.equals(cluster, p.getCluster()))
                .map(ThermalSpecificParametersEntity::getEfficiency)
                .filter(Objects::nonNull).findFirst()
                .orElseGet(() -> commonParams.stream().filter(Objects::nonNull)
                        .map(ThermalCommonParameterEntity::getEfficiencyDefault)
                        .filter(Objects::nonNull).map(BigDecimal::valueOf).findFirst().orElse(null));
        if (efficiency == null || efficiency.signum() <= 0) {
            throw context.invalid(fuel, "efficiency must be positive");
        }

        ThermalCostEntity fuelCost = context.cost(fuel, fuel);
        Double rawRatio = fuelCost.getThermalType().getRatioNcvHcv();
        BigDecimal ratio = rawRatio == null ? BigDecimal.ONE : BigDecimal.valueOf(rawRatio);
        if (ratio.signum() <= 0) {
            throw context.invalid(fuel, "NCV/HCV ratio must be positive");
        }
        BigDecimal convertedEfficiency = context.divide(efficiency, ratio, fuel, "NCV/HCV ratio");
        logField(context, fuel, "efficiency convert", "efficiency / NCV/HCV ratio",
                "efficiency=" + efficiency.toPlainString() + ", NCV/HCV ratio=" + ratio.toPlainString(),
                convertedEfficiency.toPlainString());
        BigDecimal co2Rate = calculateCo2Rate(context, fuel, common, efficiency, convertedEfficiency);
        dto.setCo2(co2Rate.doubleValue());

        BigDecimal co2Cost = context.requiredValue(context.cost(fuel, "CO2").getCost(), fuel, "CO2 cost");
        BigDecimal om = common == null || common.getOmCost() == null
                ? BigDecimal.ZERO : BigDecimal.valueOf(common.getOmCost());
        BigDecimal convertedFuelCost = context.convertedFuelCost(fuel, fuelCost);
        logField(context, fuel, "fuel cost 2 (conversion en Euro/MWht)",
                "fuel cost × coefficient(unit)  [coefficient : cf. ThermalCostCalculationContext.convertedFuelCost]",
                "fuel cost=" + fuelCost.getCost().toPlainString() + ", unit=" + fuelCost.getThermalType().getUnit(),
                convertedFuelCost.toPlainString());
        BigDecimal calculatedMarginalCost = context.divide(convertedFuelCost,
                        convertedEfficiency, fuel, "converted efficiency")
                .add(co2Cost.multiply(co2Rate))
                .add(om);
        logField(context, fuel, "marginal cost avec OM(calc)",
                "convertedFuelCost / convertedEfficiency + co2Cost × co2Rate + OM",
                "convertedFuelCost=" + convertedFuelCost.toPlainString()
                        + ", convertedEfficiency=" + convertedEfficiency.toPlainString()
                        + ", co2Cost=" + co2Cost.toPlainString()
                        + ", co2Rate=" + co2Rate.toPlainString()
                        + ", OM=" + om.toPlainString(),
                calculatedMarginalCost.toPlainString());
        setMarginalCost(dto, specific, calculatedMarginalCost);

        if (nominalCapacity != null) {
            BigDecimal startupCost = calculateStartupCost(context, fuel, common, convertedEfficiency,
                    calculatedMarginalCost, om);
            BigDecimal startupCostTotal = startupCost.setScale(0, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(nominalCapacity));
            logField(context, fuel, "start up cost",
                    "round(startupCost, 0) × nominalCapacity",
                    "startupCost=" + startupCost.toPlainString() + ", nominalCapacity=" + nominalCapacity,
                    startupCostTotal.toPlainString());
            dto.setStartupCost(startupCostTotal.doubleValue());
        }
    }

    private static void logField(ThermalCostCalculationContext context, String fuel, String name,
                                 String formula, String inputs, String result) {
        log.info("study={}, horizon={}, area={}, cluster={}, fuel={} : {} | formule={} | entrées={} | résultat={}",
                context.study(), context.horizon(), context.area(), context.cluster(), fuel, name,
                formula, inputs, result);
    }

    private void setMarginalCost(ThermalClusterGenerationDto dto, ThermalSpecificParametersEntity specific,
                                 BigDecimal calculatedMarginalCost) {
        if (specific != null && specific.getMarginalCost() != null) {
            dto.setMarginalCost(specific.getMarginalCost());
            dto.setMarginalCostSource(MarginalCostResult.Source.SPECIFIC_PARAM);
        } else {
            dto.setMarginalCost(calculatedMarginalCost);
            dto.setMarginalCostSource(MarginalCostResult.Source.FALLBACK_OM);
        }
    }

    private BigDecimal calculateStartupCost(ThermalCostCalculationContext context, String fuel,
                                            ThermalCommonParameterEntity common, BigDecimal convertedEfficiency,
                                            BigDecimal calculatedMarginalCost, BigDecimal om) {
        BigDecimal startupFuel = common == null || common.getStartUpFuel() == null
                ? BigDecimal.ZERO : BigDecimal.valueOf(common.getStartUpFuel());
        BigDecimal startupCost = common == null || common.getStartUpFixCost() == null
                ? BigDecimal.ZERO : BigDecimal.valueOf(common.getStartUpFixCost());
        if (startupFuel.signum() != 0) {
            BigDecimal energy = context.energy(fuel, "mwht/gj");
            BigDecimal fixedCost = startupCost;
            startupCost = startupCost.add(startupFuel.multiply(energy)
                    .multiply(convertedEfficiency)
                    .multiply(calculatedMarginalCost.subtract(om)));
            logField(context, fuel, "start up cost (détail)",
                    "startUpFixCost + startUpFuel × energy(mwht/gj) × convertedEfficiency × (marginalCost − OM)",
                    "startUpFixCost=" + fixedCost.toPlainString() + ", startUpFuel=" + startupFuel.toPlainString()
                            + ", energy(mwht/gj)=" + energy.toPlainString()
                            + ", convertedEfficiency=" + convertedEfficiency.toPlainString()
                            + ", marginalCost=" + calculatedMarginalCost.toPlainString()
                            + ", OM=" + om.toPlainString(),
                    startupCost.toPlainString());
        } else {
            logField(context, fuel, "start up cost (détail)",
                    "startUpFixCost (startUpFuel = 0)",
                    "startUpFixCost=" + startupCost.toPlainString(),
                    startupCost.toPlainString());
        }
        return startupCost;
    }

    private BigDecimal calculateCo2Rate(ThermalCostCalculationContext context, String fuel,
                                        ThermalCommonParameterEntity common, BigDecimal efficiency,
                                        BigDecimal convertedEfficiency) {
        if (common != null && common.getCo2() != null && common.getCo2() != 0.0) {
            BigDecimal energy = context.energy(fuel, "mwht/gj");
            BigDecimal divisor = energy.multiply(THOUSAND).multiply(convertedEfficiency);
            BigDecimal technical = context.divide(BigDecimal.valueOf(common.getCo2()), divisor, fuel,
                    "technical CO2 conversion divisor").setScale(2, RoundingMode.HALF_UP);
            logField(context, fuel, "CO2_rate_2 (technical)",
                    "co2 / (energy(mwht/gj) × 1000 × convertedEfficiency)",
                    "co2=" + common.getCo2() + ", energy(mwht/gj)=" + energy.toPlainString()
                            + ", convertedEfficiency=" + convertedEfficiency.toPlainString()
                            + ", divisor=" + divisor.toPlainString(),
                    technical.toPlainString());
            if (technical.signum() != 0) {
                return technical;
            }
        }
        BigDecimal emission = context.emission(fuel);
        BigDecimal co2RateFallback = context.divide(emission, THOUSAND.multiply(efficiency), fuel, "efficiency")
                .setScale(2, RoundingMode.HALF_UP);
        logField(context, fuel, "CO2_rate",
                "emission / (1000 × efficiency)",
                "emission=" + emission.toPlainString() + ", efficiency=" + efficiency.toPlainString(),
                co2RateFallback.toPlainString());
        return co2RateFallback;
    }

    public record MarginalCostResult(BigDecimal value, Source source) {
        public enum Source {
            SPECIFIC_PARAM,
            FALLBACK_OM
        }
    }

    public void computeMarketBidCost(ThermalClusterGenerationDto dto, List<ThermalCommonParameterEntity> commonParams,
                                     List<ThermalSpecificParametersEntity> specificParams) {
        BigDecimal marketBid = null;
        if (!commonParams.isEmpty()) {
            ThermalCommonParameterEntity firstCommon = commonParams.getFirst();
            marketBid = specificParams.stream()
                    .filter(s -> firstCommon.getThermalClusterRef() != null && s.getCluster() != null
                            && Objects.equals(s.getCluster(), firstCommon.getThermalClusterRef().getName()))
                    .map(ThermalSpecificParametersEntity::getMarketBid)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
        }
        if (marketBid != null) {
            dto.setMarketBidCost(marketBid);
        } else if (dto.getMarginalCost() != null
                && MarginalCostResult.Source.FALLBACK_OM.equals(dto.getMarginalCostSource())) {
            dto.setMarketBidCost(dto.getMarginalCost());
        }
    }
}
