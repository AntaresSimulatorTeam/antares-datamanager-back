package com.rte_france.antares.datamanager_back.service;

import com.rte_france.antares.datamanager_back.dto.ThermalClusterGenerationDto;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.thermal.impl.ThermalCostAssembler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ThermalCostAssemblerTest {
    private static final String STUDY = "test-study";
    private static final String HORIZON = "2030-2031";
    private static final String AREA = "FR";
    private static final String CLUSTER = "Cluster";
    private static final String EURO_DOLLAR = "0.84745762711864414";
    private static final String EURO_POUND = "1.18";

    private ThermalCostAssembler assembler;

    @BeforeEach
    void setUp() {
        assembler = new ThermalCostAssembler();
    }

    @ParameterizedTest(name = "{0} is converted to EUR/MWh thermal")
    @CsvSource({
            "euro/mwht, 1",
            "euro/gj, 3.5999999999999969904",
            "euro/ton, 0.1433076",
            "dollar/ton, 0.121447118644067806957464",
            "dollar/mbtu, 2.8916454491525426192495482",
            "dollar/barrel, 0.4926142203389830928181892",
            "pence/therm, 0.4026326992073049309403029463"
    })
    void convertsAllSupportedFuelCostUnits(String unit, String expected) {
        var fixture = fixture("gas", unit, BigDecimal.ONE, "1", 1.0, BigDecimal.ZERO,
                BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);

        calculate(fixture);

        assertThat(fixture.dto.getMarginalCost().doubleValue())
                .isCloseTo(Double.parseDouble(expected), within(1e-12));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "C oil, oil, dollar/barrel, 68.19988774836294, 0.24770172797676701, 1, 269, 1.1, 0.21, 36, 28.4, 273.11703629430514, 1136",
            "D hard coal, hard coal, dollar/ton, 78.926980066839505, 0.31388871493465498, 1, 345, 3.3, 18, 69.69, 15.2, 171.47421101884896, 5076.8",
            "E nuclear, nuclear, euro/gj, 0.61688432723722497, 0.36, 1, 0, 9, 14, 21, 1028, 15.16884327237225, 30840",
            "F gas CCGT, gas, euro/mwht, 25.717081424277101, 0.52246793945455205, 1.11, 204, 1.6, 7.6, 43.07, 34.1, 105.03515203215463, 4978.6",
            "G gas conventional, gas, euro/mwht, 25.717081424277101, 0.27773244428192601, 1.11, 204, 1.1, 7.6, 68.13, 30, 195.22279366074312, 5130",
            "H nuclear, nuclear, euro/gj, 0.61688432723722497, 0.33, 1, 0, 4, 14, 21, 906.6, 10.729647206224271, 27198"
    })
    void matchesEmbeddedWorkbookExamples(String scenario, String fuel, String unit, String fuelCost,
                                         String efficiency, double ratio, String emission, double om,
                                         double startupFuel, double fixedCost, double capacity,
                                         String expectedMarginal, double expectedStartup) {
        var fixture = fixture(fuel, unit, new BigDecimal(fuelCost), efficiency, ratio,
                new BigDecimal(emission), new BigDecimal("125.12405776577801"),
                om, startupFuel, fixedCost, capacity);

        calculate(fixture);

        assertThat(fixture.dto.getMarginalCost().doubleValue()).as("%s marginal cost", scenario)
                .isCloseTo(Double.parseDouble(expectedMarginal), within(1e-10));
        assertThat(fixture.dto.getStartupCost()).as("%s startup cost", scenario)
                .isEqualTo(expectedStartup);
    }

    @Test
    void matchesHardCoalOldOneWorkbookColumnD() {
        var fixture = fixture("hard coal", "dollar/ton", new BigDecimal("78.9269800668395"),
                "0.373714285714286", 1.0, new BigDecimal("345"),
                new BigDecimal("125.124057765778"), 3.3, 18.0, 69.69, 15.2);

        calculate(fixture);
        assembler.computeMarketBidCost(fixture.dto, List.of(fixture.common), fixture.specifics);

        assertThat(fixture.dto.getCo2()).isEqualTo(0.92);
        assertThat(fixture.dto.getMarginalCost().doubleValue())
                .isCloseTo(144.063284592057, within(1e-10));
        assertThat(fixture.dto.getStartupCost()).isEqualTo(5061.6);
        assertThat(fixture.dto.getMarketBidCost()).isEqualByComparingTo(fixture.dto.getMarginalCost());
    }

    @Test
    void selectsYearAtEndOfStudyHorizonForCostsRatesAndEmissions() {
        var fixture = fixture("gas", "euro/mwht", new BigDecimal("25.717081424277101"),
                "0.52246793945455205", 1.11, new BigDecimal("204"),
                new BigDecimal("125.12405776577801"), 1.6, 7.6, 43.07, 34.1);
        fixture.costs.getThermalCosts().add(cost("gas", "euro/mwht", "999", 2030, 1.11));
        fixture.costs.getThermalCostsRates().add(rate("euro/dollar", "99", 2030));
        fixture.economic.getThermalEconomicCo2s().add(emission("gas", "999", 2030));

        calculate(fixture);

        assertThat(fixture.dto.getCo2()).isEqualTo(0.39);
        assertThat(fixture.dto.getMarginalCost().doubleValue())
                .isCloseTo(105.03515203215463, within(1e-10));
    }

    @Test
    void matchesFuelCostEnergyAndRateUnitsWithoutCaseOrOuterSpacingSensitivity() {
        var fixture = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        fixture.costs.getThermalCosts().getFirst().getThermalType().setFuel(" GAS ");
        fixture.costs.getThermalCosts().getFirst().getThermalType().setUnit(" DOLLAR/TON ");
        fixture.costs.getThermalCosts().get(1).getThermalType().setFuel(" co2 ");
        fixture.economic.getThermalEconomicCo2s().getFirst().setFuel(" GAS ");
        fixture.costs.getThermalCostsRates().getFirst().setRateType(" EURO/DOLLAR ");
        fixture.economic.getThermalEconomicEnerContents().stream()
                .filter(content -> content.getUnit().equals("ton/mwht"))
                .findFirst().orElseThrow().setUnit(" TON/MWHT ");

        calculate(fixture);

        assertThat(fixture.dto.getCo2()).isEqualTo(0.2);
        assertThat(fixture.dto.getMarginalCost()).isEqualByComparingTo("2.42894237288135613914928");
    }

    @Test
    void prefersTechnicalCo2WhenItProducesANonZeroRoundedRate() {
        var fixture = fixture("gas", "euro/mwht", new BigDecimal("10"), "0.5",
                0.9, new BigDecimal("999"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        fixture.common.setCo2(50.0);

        calculate(fixture);

        assertThat(fixture.dto.getCo2()).isEqualTo(0.32);
    }

    @Test
    void fallsBackToYearMatchedEconomicCo2WhenTechnicalRateRoundsToZero() {
        var fixture = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("187.5"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        fixture.common.setCo2(0.00001);

        calculate(fixture);

        assertThat(fixture.dto.getCo2()).isEqualTo(0.38);
    }

    @Test
    void usesOnlyClusterMatchingSpecificEfficiencyAndMarginalCostButCalculatesStartupSeparately() {
        var fixture = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("500"), BigDecimal.ZERO, 2.0, 3.0, 10.0, 5.0);
        fixture.common.setCo2(100.0);
        fixture.common.setThermalClusterRef(ThermalClusterRef.builder().name(CLUSTER).build());
        var irrelevant = ThermalSpecificParametersEntity.builder().cluster("Other")
                .efficiency(new BigDecimal("0.1")).marginalCost(new BigDecimal("900")).build();
        var selected = ThermalSpecificParametersEntity.builder().cluster(CLUSTER)
                .efficiency(new BigDecimal("0.5")).marginalCost(new BigDecimal("77"))
                .marketBid(new BigDecimal("65")).build();
        fixture.specifics.clear();
        fixture.specifics.addAll(List.of(irrelevant, selected));

        calculate(fixture);
        assembler.computeMarketBidCost(fixture.dto, List.of(fixture.common), fixture.specifics);

        assertThat(fixture.dto.getCo2()).isEqualTo(0.72);
        assertThat(fixture.dto.getMarginalCost()).isEqualByComparingTo("77");
        assertThat(fixture.dto.getMarginalCostSource())
                .isEqualTo(ThermalCostAssembler.MarginalCostResult.Source.SPECIFIC_PARAM);
        assertThat(fixture.dto.getStartupCost()).isEqualTo(90.0);
        assertThat(fixture.dto.getMarketBidCost()).isEqualByComparingTo("65");
    }

    @Test
    void preservesPrecisionOfClusterMatchingSpecificEfficiencyForMarginalCost() {
        var fixture = fixture("gas", "euro/mwht", new BigDecimal("1000000000"), "0.9",
                1.0, BigDecimal.ZERO, BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        fixture.specifics.clear();
        fixture.specifics.add(ThermalSpecificParametersEntity.builder().cluster(CLUSTER)
                .efficiency(new BigDecimal("0.50000000000000000001")).build());

        calculate(fixture);

        assertThat(fixture.dto.getMarginalCost())
                .isEqualByComparingTo("1999999999.99999999996000");
    }

    @Test
    void usesNcvHcvRatioToConvertEfficiencyForTechnicalEmissionsAndFuelCost() {
        var fixture = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.4",
                0.8, new BigDecimal("900"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        fixture.common.setCo2(50.0);

        calculate(fixture);

        assertThat(fixture.dto.getCo2()).isEqualTo(0.36);
        assertThat(fixture.dto.getMarginalCost()).isEqualByComparingTo("20");
    }

    @Test
    void fallsBackToMarginalCostForMarketBidWhenNoSpecificBidExists() {
        var fixture = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("500"), BigDecimal.ZERO, 2.0, 0.0, 0.0, 1.0);
        fixture.common.setCo2(100.0);
        fixture.common.setThermalClusterRef(ThermalClusterRef.builder().name(CLUSTER).build());
        fixture.specifics.add(ThermalSpecificParametersEntity.builder().cluster(CLUSTER).build());

        calculate(fixture);
        assembler.computeMarketBidCost(fixture.dto, List.of(fixture.common), fixture.specifics);

        assertThat(fixture.dto.getMarginalCost()).isEqualByComparingTo("22");
        assertThat(fixture.dto.getMarketBidCost()).isEqualByComparingTo("22");
    }

    @Test
    void rejectsMissingFuelAndFuelCost() {
        var noFuel = fixture(null, "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        noFuel.capacities.clear();
        noFuel.common.setFuel(null);
        assertBusinessFailure(noFuel);

        var noCost = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        noCost.costs.setThermalCosts(List.of(cost("CO2", null, "0", 2031, null)));
        assertBusinessFailure(noCost);

        var noCo2Cost = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        noCo2Cost.costs.setThermalCosts(List.of(cost("gas", "euro/mwht", "10", 2031, 1.0)));
        assertBusinessFailure(noCo2Cost);
    }

    @Test
    void rejectsUnknownCostUnitsAndAmbiguousYearMatchedFuelCosts() {
        var unknownUnit = fixture("gas", "widgets", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        assertBusinessFailure(unknownUnit);

        var ambiguous = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        ambiguous.costs.getThermalCosts().add(cost(" GAS ", " euro/mwht ", "12", 2031, 1.0));
        assertBusinessFailure(ambiguous);
    }

    @Test
    void rejectsMissingAndAmbiguousConversionInputs() {
        var missingRate = fixture("gas", "dollar/ton", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        missingRate.costs.setThermalCostsRates(List.of());
        assertBusinessFailure(missingRate);

        var ambiguousEnergy = fixture("gas", "euro/gj", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        ambiguousEnergy.economic.getThermalEconomicEnerContents().add(
                energy("mwht/gj", "0.3", ambiguousEnergy.economic));
        assertBusinessFailure(ambiguousEnergy);
    }

    @Test
    void rejectsMissingOrAmbiguousEmissionFactorWhenTechnicalCo2IsZero() {
        var missingEmission = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, null, BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        assertBusinessFailure(missingEmission);

        var ambiguousEmission = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        ambiguousEmission.economic.getThermalEconomicCo2s().add(emission(" GAS ", "120", 2031));
        assertBusinessFailure(ambiguousEmission);
    }

    @Test
    void requiresPositiveEfficiencyAndValidStudyYear() {
        var zeroEfficiency = fixture("gas", "euro/mwht", BigDecimal.TEN, "0",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        assertBusinessFailure(zeroEfficiency);

        var missingEfficiency = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        missingEfficiency.common.setEfficiencyDefault(null);
        missingEfficiency.specifics.getFirst().setEfficiency(null);
        assertBusinessFailure(missingEfficiency);

        var invalidHorizon = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        assertThatThrownBy(() -> calculateAtHorizon(invalidHorizon, "not-a-year"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void requiresMwhtGjEnergyOnlyWhenStartupFuelIsNonzero() {
        var noStartupFuel = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 0.0, 0.0, 1.0);
        noStartupFuel.economic.getThermalEconomicEnerContents()
                .removeIf(content -> content.getUnit().equalsIgnoreCase("mwht/gj"));

        calculate(noStartupFuel);

        assertThat(noStartupFuel.dto.getStartupCost()).isZero();

        var startupNeedsEnergy = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 0.0, 1.0, 0.0, 1.0);
        startupNeedsEnergy.economic.getThermalEconomicEnerContents()
                .removeIf(content -> content.getUnit().equalsIgnoreCase("mwht/gj"));
        assertBusinessFailure(startupNeedsEnergy);
    }

    @Test
    void skipsStartupCalculationWhenNominalCapacityIsMissing() {
        var fixture = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 2.0, 3.0, 10.0, 1.0);
        fixture.economic.getThermalEconomicEnerContents()
                .removeIf(content -> content.getUnit().equalsIgnoreCase("mwht/gj"));

        fixture.assembler.computeStudyCosts(fixture.dto, List.of(fixture.common), fixture.specifics,
                fixture.capacities, fixture.economic, fixture.costs, STUDY, HORIZON, AREA, CLUSTER, null);

        assertThat(fixture.dto.getMarginalCost()).isEqualByComparingTo("22");
        assertThat(fixture.dto.getStartupCost()).isNull();
    }

    @Test
    void defaultsStartupAndOmCostsToZeroWhenCommonParametersAreMissing() {
        var fixture = fixture("gas", "euro/mwht", BigDecimal.TEN, "0.5",
                1.0, new BigDecimal("100"), BigDecimal.ZERO, 2.0, 3.0, 10.0, 1.0);

        fixture.assembler.computeStudyCosts(fixture.dto, List.of(), fixture.specifics,
                fixture.capacities, fixture.economic, fixture.costs, STUDY, HORIZON, AREA, CLUSTER, fixture.capacity);

        assertThat(fixture.dto.getMarginalCost()).isEqualByComparingTo("20");
        assertThat(fixture.dto.getStartupCost()).isZero();
    }

    private static void assertBusinessFailure(Fixture fixture) {
        assertThatThrownBy(() -> calculate(fixture)).isInstanceOf(BusinessException.class);
    }

    private static void calculate(Fixture fixture) {
        calculateAtHorizon(fixture, fixture.horizon);
    }

    private static void calculateAtHorizon(Fixture fixture, String horizon) {
        fixture.assembler.computeStudyCosts(fixture.dto, fixture.common == null
                        ? List.of() : List.of(fixture.common), fixture.specifics, fixture.capacities,
                fixture.economic, fixture.costs, STUDY, horizon, AREA, CLUSTER, fixture.capacity);
    }

    private Fixture fixture(String fuel, String unit, BigDecimal fuelCost, String efficiency,
                            double ratio, BigDecimal emission, BigDecimal co2Price,
                            double om, double startupFuel, double fixedCost, double capacity) {
        var dto = ThermalClusterGenerationDto.builder().build();
        var common = ThermalCommonParameterEntity.builder().fuel(fuel)
                .efficiencyDefault(Double.valueOf(efficiency)).co2(null).omCost(om)
                .startUpFuel(startupFuel).startUpFixCost(fixedCost)
                .thermalClusterRef(ThermalClusterRef.builder().name(CLUSTER).build()).build();
        var specific = ThermalSpecificParametersEntity.builder().cluster(CLUSTER)
                .efficiency(new BigDecimal(efficiency)).build();
        var capacityEntity = ThermalClusterCapacityEntity.builder().fuel(fuel).value(capacity).build();
        var economic = TrajectoryEntity.builder().horizon(HORIZON)
                .thermalEconomicEnerContents(new ArrayList<>(List.of(
                        energy("ton/mwht", "0.1433076", null),
                        energy("mwht/gj", "0.27777777777777801", null),
                        energy("mbtu/mwht", "3.41214163", null),
                        energy("barrel/mwht", "0.58128478", null),
                        energy("mwht/therm", "0.29307108", null))))
                .thermalEconomicCo2s(new ArrayList<>(emission == null ? List.of()
                        : List.of(emission(fuel, emission.toPlainString(), 2031))))
                .build();
        economic.getThermalEconomicEnerContents().forEach(e -> e.setTrajectory(economic));
        var costs = TrajectoryEntity.builder().horizon(HORIZON)
                .thermalCosts(new ArrayList<>(List.of(
                        cost(fuel, unit, fuelCost.toPlainString(), 2031, ratio),
                        cost("CO2", null, co2Price.toPlainString(), 2031, null))))
                .thermalCostsRates(new ArrayList<>(List.of(
                        rate("euro/dollar", EURO_DOLLAR, 2031),
                        rate("euro/pound", EURO_POUND, 2031))))
                .build();
        return new Fixture(assembler, dto, common, new ArrayList<>(List.of(specific)),
                new ArrayList<>(List.of(capacityEntity)), economic, costs, capacity, HORIZON);
    }

    private static ThermalCostEntity cost(String fuel, String unit, String value, int year, Double ratio) {
        return ThermalCostEntity.builder().year(year).cost(new BigDecimal(value))
                .thermalType(ThermalCostTypeEntity.builder().fuel(fuel).unit(unit)
                        .ratioNcvHcv(ratio).build()).build();
    }

    private static ThermalCostsRateEntity rate(String type, String value, int year) {
        return ThermalCostsRateEntity.builder().rateType(type).value(new BigDecimal(value)).year(year).build();
    }

    private static ThermalEconomicCo2Entity emission(String fuel, String value, int year) {
        return ThermalEconomicCo2Entity.builder().fuel(fuel).year(year)
                .co2EmissionFuel(new BigDecimal(value)).build();
    }

    private static ThermalEconomicEnerContentEntity energy(String unit, String value, TrajectoryEntity trajectory) {
        return ThermalEconomicEnerContentEntity.builder().unit(unit).value(new BigDecimal(value))
                .trajectory(trajectory).build();
    }

    private record Fixture(
            ThermalCostAssembler assembler,
            ThermalClusterGenerationDto dto,
            ThermalCommonParameterEntity common,
            List<ThermalSpecificParametersEntity> specifics,
            List<ThermalClusterCapacityEntity> capacities,
            TrajectoryEntity economic,
            TrajectoryEntity costs,
            double capacity,
            String horizon) {
    }

}
