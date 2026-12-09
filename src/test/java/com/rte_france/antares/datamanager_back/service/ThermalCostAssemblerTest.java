package com.rte_france.antares.datamanager_back.service;

import com.rte_france.antares.datamanager_back.dto.ThermalClusterGenerationDto;
import com.rte_france.antares.datamanager_back.repository.ThermalCostTypeRepository;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.thermal.impl.ThermalCostAssembler;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;


import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ThermalCostAssemblerTest {

    private ThermalCostTypeRepository thermalCostTypeRepository;
    private ThermalCostAssembler thermalCostAssembler;

    @BeforeEach
    void setUp() {
        thermalCostTypeRepository = mock(ThermalCostTypeRepository.class);
        thermalCostAssembler = new ThermalCostAssembler(thermalCostTypeRepository);
    }

    @Test
    void computeCo2_shouldCalculateCorrectlyWithEfficiencyAsPercentage() {
        // given
        // Case 1: efficiency > 1 (e.g., 66.0 for 66%)
        // Example: CO2 = 57, Efficiency = 66
        // Result = 57 * (3.6 / 1000) / (66 / 100) = 57 * 0.0036 / 0.66 = 0.2052 / 0.66 = 0.3109... -> 0.311
        ThermalClusterGenerationDto dto1 = ThermalClusterGenerationDto.builder().efficiency(66.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setCo2(57.0);

        // Case 2: efficiency <= 1 (e.g., 0.66 for 66%)
        ThermalClusterGenerationDto dto2 = ThermalClusterGenerationDto.builder().efficiency(0.66).build();

        // when
        thermalCostAssembler.computeCo2(dto1, List.of(commonParam), null, null);
        thermalCostAssembler.computeCo2(dto2, List.of(commonParam), null, null);

        // then
        assertThat(dto1.getCo2()).isEqualTo(0.31);
        assertThat(dto2.getCo2()).isEqualTo(0.31);
    }

    @Test
    void findFuelCost_shouldBeCaseInsensitive() {
        // given
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).co2(20.0).build();
        ThermalTechnology tech = new ThermalTechnology();
        tech.setId(1);

        ThermalClusterRef clusterRef = new ThermalClusterRef();
        clusterRef.setThermalTechnology(tech);

        ThermalCostTypeEntity type = new ThermalCostTypeEntity();
        type.setFuel("GAS"); // Uppercase in DB

        ThermalCostEntity costEntity = new ThermalCostEntity();
        costEntity.setThermalType(type);
        costEntity.setCost(BigDecimal.valueOf(123.45));

        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setThermalCosts(List.of(costEntity));
        costEntity.setTrajectory(trajectory);

        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setOmCost(10.0);
        commonParam.setThermalClusterRef(clusterRef);

        ThermalSpecificParametersEntity specificParam = new ThermalSpecificParametersEntity();
        specificParam.setCluster("Cluster1");


        // when
        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(commonParam), List.of(specificParam), List.of(), trajectory, null);

        // then
        ThermalCostTypeEntity co2Type = new ThermalCostTypeEntity();
        co2Type.setFuel("CO2");
        ThermalCostEntity co2CostEntity = new ThermalCostEntity();
        co2CostEntity.setThermalType(co2Type);
        co2CostEntity.setCost(BigDecimal.valueOf(50.0));
        co2CostEntity.setTrajectory(trajectory);

        trajectory.setThermalCosts(List.of(costEntity, co2CostEntity));
        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(commonParam), List.of(specificParam), List.of(), trajectory, null);

        assertThat(dto.getMarginalCost()).isNotNull();
        //(fuelCost / efficiency) + (co2Cost * co2Value) + omCost;
        assertThat(dto.getMarginalCost()).isEqualByComparingTo(BigDecimal.valueOf(1256.9));
    }

    @Test
    void computeStartupAndMarginalCost_withoutRawCapacityDoesNotUseDtoCapacity() {
        var dto = ThermalClusterGenerationDto.builder().efficiency(100.0).nominalCapacity(100.0).build();
        var commonParam = ThermalCommonParameterEntity.builder()
                .fuel("gas")
                .startUpFixCost(10.0)
                .build();

        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(commonParam), List.of(), List.of(), null, null);

        assertThat(dto.getMarginalCost()).isNotNull();
        assertThat(dto.getStartupCost()).isNull();
    }

    @Test
    void computeStartupAndMarginalCost_shouldUseStartUpFixCostFromCommonParam() {
        // given
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(100.0).build();
        dto.setNominalCapacity(100.0);

        ThermalTechnology tech = new ThermalTechnology();
        tech.setId(1);

        ThermalClusterRef clusterRef = new ThermalClusterRef();
        clusterRef.setThermalTechnology(tech);
        clusterRef.setName("Cluster1");

        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setThermalClusterRef(clusterRef);
        commonParam.setStartUpFixCost(10.0);
        commonParam.setStartUpFuel(50.0);

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setValue(BigDecimal.valueOf(2.0));
        enerContent.setUnit("mwht/gj");

        TrajectoryEntity economicTrajectory = new TrajectoryEntity();
        economicTrajectory.setThermalEconomicEnerContents(List.of(enerContent));
        enerContent.setTrajectory(economicTrajectory);

        ThermalSpecificParametersEntity specificParam = new ThermalSpecificParametersEntity();
        specificParam.setMarginalCost(BigDecimal.valueOf(5.0));
        specificParam.setCluster("Cluster1");


        // when
        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(commonParam),
                List.of(specificParam), List.of(), null, 100.0);

        // then
        // (startup_fuel * 1/3.6 * efficiency * marginal_cost + startup_fix_cost)*nominal capacity = 7944
        // startupFuel = 50.0 (from commonParam.getStartUpFuel())
        // efficiency = 1.0 (100%)
        // marginalCostValue is 5.0 from specificParam.
        // startup_fix_cost = 10.0
        // nominalCapacity = 100.0

        assertThat(dto.getStartupCost()).isEqualTo(7900);
    }

    @Test
    void rounding_shouldNoRoundingForStartupCost() {
        // given
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder()
                .efficiency(100.0)
                .nominalCapacity(100.0)
                .build();

        ThermalTechnology tech = new ThermalTechnology();
        tech.setId(1);

        ThermalClusterRef clusterRef = new ThermalClusterRef();
        clusterRef.setThermalTechnology(tech);

        // 1. Test CO2 rounding
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setCo2(10.23333333331); // 10.23333333331 * 3.6 / 1000 = 0.036839999999916
        thermalCostAssembler.computeCo2(dto, List.of(commonParam), null, null);
        assertThat(dto.getCo2()).isEqualTo(0.04); // Correct rounding to 2 decimals

        // 2. Test Marginal Cost (fallback)
        TrajectoryEntity costTrajectory = getTrajectoryEntity();

        ThermalCommonParameterEntity commonParam2 = new ThermalCommonParameterEntity();
        commonParam2.setFuel("gas");
        commonParam2.setOmCost(0.5);
        commonParam2.setStartUpFixCost(20.0);
        commonParam2.setStartUpFuel(10.0);
        commonParam2.setThermalClusterRef(clusterRef);

        ThermalSpecificParametersEntity specificParam = new ThermalSpecificParametersEntity();

        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(commonParam2),
                List.of(specificParam), List.of(), costTrajectory, 100.0);
        // Expected marginal cost: 10.2333 / (100/100) + 2.0 * 0.037 + 0.5 = 10.2333 + 0.074 + 0.5 = 10.8073 -> rounded to 10.807
        assertThat(dto.getMarginalCost()).isEqualByComparingTo(BigDecimal.valueOf(10.8133));

        // 3. Test Startup Cost rounding
        // startup_fuel = 10.0, coefficient =1/3.6, efficiency = 1.0, marginal_cost = 10.807, startup_fix_cost = 20.1, nominalCapacity = 100.0
        // Formula: startup_fuel * 1/3.6 * efficiency * marginal_cost + startup_fix_cost) * nominalCapacity =
        // (10 * 1/3.6 * 1* 11)+20.1) * 100 =11.0
        commonParam2.setStartUpFixCost(11.0);

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setValue(BigDecimal.valueOf(1.0));
        enerContent.setUnit("mwht/gj");
        TrajectoryEntity economicTrajectory = new TrajectoryEntity();
        economicTrajectory.setThermalEconomicEnerContents(List.of(enerContent));
        enerContent.setTrajectory(economicTrajectory);

        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(commonParam2), List.of(specificParam), List.of(), costTrajectory, 100.0);

        assertThat(dto.getStartupCost()).isEqualTo(4000);

        // 4. Test Market Bid Cost rounding
        // Formula: marginalCost - omCost
        // 10.807 - 0.5678 = 10.2392 -> rounded to 10.239
        commonParam2.setOmCost(0.5678);
        thermalCostAssembler.computeMarketBidCost(dto, List.of(commonParam2), List.of(specificParam));
        assertThat(dto.getMarketBidCost()).isEqualByComparingTo(BigDecimal.valueOf(10.8133));
    }

    @Test
    void computeFallbackMarginalCostWithOm_shouldReturnOmCostWhenDataMissing() {
        // given
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder()
                .efficiency(0.5)
                .nominalCapacity(100.0)
                .build();

        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setOmCost(15.0);
        commonParam.setStartUpFixCost(100.0);
        commonParam.setStartUpFuel(10.0);
        commonParam.setFuel("gas");

        // when - economicCostTrajectory is null, so it will fallback
        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(commonParam), List.of(), List.of(), null, 100.0);

        // then
        // marginalCost should be omCost (15.0) instead of 0.0
        assertThat(dto.getMarginalCost()).isEqualByComparingTo(BigDecimal.valueOf(15.0));
        assertThat(dto.getMarginalCostSource()).isEqualTo(ThermalCostAssembler.MarginalCostResult.Source.FALLBACK_OM);

        // marginalCostAdjustment = marginalCost - omCost = 15.0 - 15.0 = 0.0
        // startupCost = (startupFuel * (1 / 3.6) * efficiency * marginalCostAdjustment) + startupFixCost
        // startupCost = (10.0 * (1 / 3.6) * 0.5 * 0.0) + 100.0 = 100.0
        // startupCostFinal = 100.0 * 100.0 = 10000.0
        assertThat(dto.getStartupCost()).isEqualTo(10000.0);
    }

    private static @NonNull TrajectoryEntity getTrajectoryEntity() {
        ThermalCostTypeEntity fuelType = new ThermalCostTypeEntity();
        fuelType.setFuel("gas");
        ThermalCostEntity fuelCostEntity = new ThermalCostEntity();
        fuelCostEntity.setThermalType(fuelType);
        fuelCostEntity.setCost(BigDecimal.valueOf(10.2333));

        ThermalCostTypeEntity co2Type = new ThermalCostTypeEntity();
        co2Type.setFuel("CO2");
        ThermalCostEntity co2CostEntity = new ThermalCostEntity();
        co2CostEntity.setThermalType(co2Type);
        co2CostEntity.setCost(BigDecimal.valueOf(2.0));

        TrajectoryEntity costTrajectory = new TrajectoryEntity();
        costTrajectory.setThermalCosts(List.of(fuelCostEntity, co2CostEntity));
        fuelCostEntity.setTrajectory(costTrajectory);
        co2CostEntity.setTrajectory(costTrajectory);
        return costTrajectory;
    }

    @Test
    void getEnergyValue_shouldFilterByUnit() {
        // given
        ThermalTechnology tech = new ThermalTechnology();
        tech.setId(1);

        ThermalClusterRef clusterRef = new ThermalClusterRef();
        clusterRef.setThermalTechnology(tech);
        clusterRef.setName("Cluster1");


        ThermalEconomicEnerContentEntity wrongUnit = new ThermalEconomicEnerContentEntity();
        wrongUnit.setValue(BigDecimal.valueOf(4.56));
        wrongUnit.setUnit("other");

        TrajectoryEntity economicTrajectory = new TrajectoryEntity();
        economicTrajectory.setThermalEconomicEnerContents(List.of(wrongUnit));
        wrongUnit.setTrajectory(economicTrajectory);


        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(100.0).build();
        dto.setNominalCapacity(1.0);

        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setThermalClusterRef(clusterRef);
        commonParam.setStartUpFixCost(5.0);
        commonParam.setStartUpFuel(2.0);

        ThermalSpecificParametersEntity specificParam = new ThermalSpecificParametersEntity();
        specificParam.setMarginalCost(BigDecimal.valueOf(10.0));
        specificParam.setCluster("Cluster1");

        // when
        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(commonParam), List.of(specificParam), List.of(), null, 1.0);

        // then
        // startupCost = (startupFuel * 1/3.6 * efficiency * marginalCost + startupFixCost) * nominalCapacity
        // startup_fuel = 2.0 (from startUpFuel), coefficient = 3.6 , efficiency = 1.0, marginal_cost = 10.0, startup_fix_cost = 5.0
        // nominalCapacity = 1.0
        // startupCost = (2.0 * 1/3.6 * 1.0 * 10.0 + 5.0) * 1.0 = 5.555 + 5 = 10.555 -> 11
        assertThat(dto.getStartupCost()).isEqualTo(11);
    }

    @Test
    void getStartupFuelCapacity_shouldFilterByClusterRef() {
        // given
        ThermalTechnology tech = new ThermalTechnology();
        tech.setId(1);

        ThermalClusterRef ref1 = new ThermalClusterRef();
        ref1.setId(1);
        ref1.setName("GAS NEW DK6");
        ref1.setThermalTechnology(tech);

        ThermalClusterRef ref2 = new ThermalClusterRef();
        ref2.setId(2);
        ref2.setName("OTHER CLUSTER");
        ref2.setThermalTechnology(tech);

        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setStartUpFixCost(100.0);
        commonParam.setStartUpFuel(200.0);
        commonParam.setThermalClusterRef(ref1);

        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(100.0).nominalCapacity(100.0).build();
        ThermalSpecificParametersEntity specificParam = new ThermalSpecificParametersEntity();
        specificParam.setMarginalCost(BigDecimal.valueOf(60.0));
        specificParam.setCluster("GAS NEW DK6");

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setValue(BigDecimal.valueOf(1.0));
        enerContent.setUnit("mwht/gj");

        // when
        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(commonParam), List.of(specificParam), List.of(), null, 100.0);

        // then
        // startupCost = (startupFuel *1/3.6 * efficiency * marginalCost + startupFixCost) * nominalCapacity
        // startupFuel = 200.0 (from commonParam.getStartUpFuel())
        // efficiency = 1.0 (100%)
        // marginalCost = 1.0
        // startupFixCost = 100.0 (from commonParam)
        // nominalCapacity = 100.0
        // startupCost = (200.0 * 1/3.6 * 1.0 * 60.0 + 100.0) * 100.0 = 343333
        assertThat(dto.getStartupCost()).isEqualTo(343300.0);
    }

    @Test
    void computeStartupAndMarginalCost_shouldUseCorrectSpecificParam() {
        // given
        ThermalClusterRef refCommon = new ThermalClusterRef();
        refCommon.setId(1);
        refCommon.setName("Cluster1");

        ThermalClusterRef refSpec1 = new ThermalClusterRef();
        refSpec1.setId(2);
        refSpec1.setName("Cluster1"); // same name as common

        ThermalClusterRef refSpec2 = new ThermalClusterRef();
        refSpec2.setId(3);
        refSpec2.setName("Cluster2"); // different name

        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setThermalClusterRef(refCommon);

        ThermalSpecificParametersEntity spec1 = new ThermalSpecificParametersEntity();
        spec1.setCluster("Cluster1");
        spec1.setMarginalCost(BigDecimal.valueOf(10.0));

        ThermalSpecificParametersEntity spec2 = new ThermalSpecificParametersEntity();
        spec2.setCluster("Cluster2");
        spec2.setMarginalCost(BigDecimal.valueOf(20.0));

        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(100.0).build();
        dto.setNominalCapacity(100.0);

        // when
        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(commonParam), List.of(spec1, spec2), List.of(), null, 100.0);

        // then
        // Should pick spec1 because the commonParam.name is Cluster1
        assertThat(dto.getMarginalCost()).isEqualByComparingTo(BigDecimal.valueOf(10));

        // when
        refCommon.setName("Cluster2");
        dto.setMarginalCost(null);
        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(commonParam), List.of(spec1, spec2), List.of(), null, 100.0);

        // then
        // Should pick spec2 because the commonParam.name is Cluster2
        assertThat(dto.getMarginalCost()).isEqualByComparingTo(BigDecimal.valueOf(20));
    }

    @Test
    void getStartupFuelCapacity_shouldReturnZeroIfCommonParamIsNull() {
        // given
        ThermalClusterRef refSpec1 = new ThermalClusterRef();
        refSpec1.setId(2);
        refSpec1.setName("Cluster1");
        ThermalClusterCapacityEntity capacity = new ThermalClusterCapacityEntity();
        capacity.setFuel("gas");
        capacity.setValue(100.0);
        capacity.setThermalClusterRef(refSpec1);



        ThermalSpecificParametersEntity spec1 = new ThermalSpecificParametersEntity();
        spec1.setCluster("Cluster1");
        spec1.setMarginalCost(BigDecimal.valueOf(10.0));

        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(100.0).nominalCapacity(200.0).build();

        // when
        thermalCostAssembler.computeStartupAndMarginalCost(dto, List.of(), List.of(spec1), List.of(capacity)
              , null, 200.0);

        // then
        assertThat(dto.getStartupCost()).isZero(); // because marginalCost is null, startupCost is not even computed if marginal cost is null
    }


    @Test
    void frCCGT_new_shouldCalculateCorrectly() {

        // Given: plant configuration from a reference issue
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder()
                .efficiency(15.0)
                .unitCount(13)
                .nominalCapacity(452.6)
                .spinning(0.0)
                .build();

        String fuel = "Gas";

        ThermalTechnology tech = new ThermalTechnology();
        tech.setId(1);

        ThermalClusterRef clusterRef = new ThermalClusterRef();
        clusterRef.setThermalTechnology(tech);

        // Common parameters used in cost computations
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel(fuel);
        commonParam.setThermalClusterRef(clusterRef);
        commonParam.setCo2(57.0);        // Produces CO2 ≈ 1.368 for 15% efficiency
        commonParam.setOmCost(1.6);
        commonParam.setStartUpFixCost(1607.63202);
        commonParam.setStartUpFuel(100.0);

        ThermalSpecificParametersEntity specificParam = new ThermalSpecificParametersEntity();

        // Fuel and CO2 costs used to compute marginal cost
        ThermalCostEntity fuelCost = new ThermalCostEntity();
        fuelCost.setThermalType(ThermalCostTypeEntity.builder().fuel(fuel).build());
        fuelCost.setCost(BigDecimal.valueOf(38.26095));

        ThermalCostEntity co2Cost = new ThermalCostEntity();
        co2Cost.setThermalType(ThermalCostTypeEntity.builder().fuel("CO2").build());
        co2Cost.setCost(BigDecimal.valueOf(100.0));

        TrajectoryEntity costTrajectory = new TrajectoryEntity();
        costTrajectory.setThermalCosts(List.of(fuelCost, co2Cost));

        fuelCost.setTrajectory(costTrajectory);
        co2Cost.setTrajectory(costTrajectory);

        // Energy content used for startup calculation
        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setValue(BigDecimal.valueOf(1.0));
        enerContent.setUnit("mwht/gj");

        TrajectoryEntity economicTrajectory = new TrajectoryEntity();
        economicTrajectory.setThermalEconomicEnerContents(List.of(enerContent));
        enerContent.setTrajectory(economicTrajectory);

        // When
        thermalCostAssembler.computeCo2(dto, List.of(commonParam), enerContent, null);
        thermalCostAssembler.computeStartupAndMarginalCost(
                dto,
                List.of(commonParam),
                List.of(specificParam),
                List.of(),
                costTrajectory,
                452.6
        );
        thermalCostAssembler.computeMarketBidCost(dto, List.of(commonParam), List.of(specificParam));

        // Then
        assertThat(dto.getCo2()).isEqualTo(1.37);
        assertThat(dto.getMarginalCost()).isEqualByComparingTo(BigDecimal.valueOf(393.673));
        assertThat(dto.getStartupCost()).isEqualTo(1466876.6);
        assertThat(dto.getMarketBidCost()).isEqualByComparingTo(BigDecimal.valueOf(393.673));
    }

    @Test
    void computeCo2_shouldUseFallbackWhenCommonParamCo2IsNull() {
        // given
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setCo2(null);

        // Scenario 1: findEconomicCo2 returns a value
        ThermalEconomicCo2Entity economicCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("gas")
                .year(2025)
                .co2EmissionFuel(BigDecimal.valueOf(100.0))
                .build();

        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setHorizon("2025");
        trajectory.setThermalEconomicCo2s(List.of(economicCo2));
        trajectory.setThermalCosts(List.of());

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setTrajectory(trajectory);


        // when
        thermalCostAssembler.computeCo2(dto, List.of(commonParam), enerContent, trajectory);

        // then
        // Formula: (co2EmissionFuel / 1000) / efficiency / ratio
        // (100.0 / 1000.0) / 0.5 / 1.0 = 0.1 / 0.5 = 0.2
        assertThat(dto.getCo2()).isEqualTo(0.2);

        // Scenario 2: findEconomicCo2 is empty, findCo2Cost returns a value
        dto.setCo2(null);
        trajectory.setThermalEconomicCo2s(List.of());

        ThermalCostTypeEntity co2Type = new ThermalCostTypeEntity();
        co2Type.setFuel("CO2");
        ThermalCostEntity co2CostEntity = new ThermalCostEntity();
        co2CostEntity.setThermalType(co2Type);
        co2CostEntity.setCost(BigDecimal.valueOf(50.0));

        trajectory.setThermalCosts(List.of(co2CostEntity));
        co2CostEntity.setTrajectory(trajectory);

        // when
        thermalCostAssembler.computeCo2(dto, List.of(commonParam), enerContent, trajectory);

        // then
        // Formula: (co2Cost / 1000.0) / efficiency / ratio
        // (50.0 / 1000.0) / 0.5 / 1.0 = 0.05 / 0.5 = 0.1
        assertThat(dto.getCo2()).isEqualTo(0.1);
    }

    @Test
    void ratioNcvHcv_shouldExtractSuccessfullyWhenFuelMatches() {
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setCo2(null);

        ThermalCostTypeEntity thermalType = new ThermalCostTypeEntity();
        thermalType.setFuel("gas");
        thermalType.setRatioNcvHcv(0.95);

        ThermalCostEntity costEntity = new ThermalCostEntity();
        costEntity.setThermalType(thermalType);

        ThermalEconomicCo2Entity economicCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("gas")
                .year(2025)
                .co2EmissionFuel(BigDecimal.valueOf(50.0))
                .build();

        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setThermalCosts(List.of(costEntity));
        trajectory.setHorizon("2025");
        trajectory.setThermalEconomicCo2s(List.of(economicCo2));

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setTrajectory(trajectory);

        thermalCostAssembler.computeCo2(dto, List.of(commonParam), enerContent, trajectory);

        assertThat(dto.getCo2()).isNotNull();
    }

    @Test
    void ratioNcvHcv_shouldDefaultWhenFirstMatchingFuelHasNullRatio() {
        var dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        var commonParam = ThermalCommonParameterEntity.builder().fuel("gas").build();
        var nullRatioCost = ThermalCostEntity.builder()
                .thermalType(ThermalCostTypeEntity.builder().fuel("GAS").build()).build();
        var secondCost = ThermalCostEntity.builder()
                .thermalType(ThermalCostTypeEntity.builder().fuel("gas").ratioNcvHcv(0.5).build()).build();
        var economicCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("gas").year(2025).co2EmissionFuel(BigDecimal.valueOf(100)).build();
        var trajectory = TrajectoryEntity.builder().horizon("2025")
                .thermalCosts(List.of(nullRatioCost, secondCost))
                .thermalEconomicCo2s(List.of(economicCo2)).build();
        var energy = ThermalEconomicEnerContentEntity.builder().trajectory(trajectory).build();

        thermalCostAssembler.computeCo2(dto, List.of(commonParam), energy, trajectory);

        assertThat(dto.getCo2()).isEqualTo(0.2);
    }

    @Test
    void ratioNcvHcv_shouldBeNullWhenFuelIsNull() {
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel(null);
        commonParam.setCo2(50.0);

        ThermalCostTypeEntity thermalType = new ThermalCostTypeEntity();
        thermalType.setFuel("gas");
        thermalType.setRatioNcvHcv(0.95);

        ThermalCostEntity costEntity = new ThermalCostEntity();
        costEntity.setThermalType(thermalType);

        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setThermalCosts(List.of(costEntity));

        thermalCostAssembler.computeCo2(dto, List.of(commonParam), null, trajectory);

        assertThat(dto.getCo2()).isNotNull();
    }

    @Test
    void ratioNcvHcv_shouldBeNullWhenEconomicCostTrajectoryIsNull() {
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setCo2(50.0);

        thermalCostAssembler.computeCo2(dto, List.of(commonParam), null, null);

        assertThat(dto.getCo2()).isEqualTo(0.36);
    }

    @Test
    void ratioNcvHcv_shouldBeNullWhenThermalCostsListIsEmpty() {
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setCo2(null);

        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setThermalCosts(List.of());
        trajectory.setThermalEconomicCo2s(List.of());

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setTrajectory(trajectory);

        thermalCostAssembler.computeCo2(dto, List.of(commonParam), enerContent, trajectory);

        assertThat(dto.getCo2()).isNull();
    }

    @Test
    void ratioNcvHcv_shouldBeNullWhenNoMatchingFuelFound() {
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("coal");
        commonParam.setCo2(null);

        ThermalCostTypeEntity thermalType = new ThermalCostTypeEntity();
        thermalType.setFuel("gas");
        thermalType.setRatioNcvHcv(0.95);

        ThermalCostEntity costEntity = new ThermalCostEntity();
        costEntity.setThermalType(thermalType);

        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setThermalCosts(List.of(costEntity));
        trajectory.setThermalEconomicCo2s(List.of());

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setTrajectory(trajectory);

        thermalCostAssembler.computeCo2(dto, List.of(commonParam), enerContent, trajectory);

        assertThat(dto.getCo2()).isNull();
    }

    @Test
    void ratioNcvHcv_shouldBeNullWhenThermalTypeIsNull() {
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setCo2(null);

        ThermalCostEntity costEntity = new ThermalCostEntity();
        costEntity.setThermalType(null);

        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setThermalCosts(List.of(costEntity));
        trajectory.setThermalEconomicCo2s(List.of());

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setTrajectory(trajectory);

        thermalCostAssembler.computeCo2(dto, List.of(commonParam), enerContent, trajectory);

        assertThat(dto.getCo2()).isNull();
    }

    @Test
    void ratioNcvHcv_shouldMatchFuelCaseInsensitively() {
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("GAS");
        commonParam.setCo2(null);

        ThermalCostTypeEntity thermalType = new ThermalCostTypeEntity();
        thermalType.setFuel("gas");
        thermalType.setRatioNcvHcv(0.95);

        ThermalCostEntity costEntity = new ThermalCostEntity();
        costEntity.setThermalType(thermalType);

        ThermalEconomicCo2Entity economicCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("gas")
                .year(2025)
                .co2EmissionFuel(BigDecimal.valueOf(50.0))
                .build();

        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setThermalCosts(List.of(costEntity));
        trajectory.setHorizon("2025");
        trajectory.setThermalEconomicCo2s(List.of(economicCo2));

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setTrajectory(trajectory);

        thermalCostAssembler.computeCo2(dto, List.of(commonParam), enerContent, trajectory);

        assertThat(dto.getCo2()).isNotNull();
    }

    @Test
    void ratioNcvHcv_shouldReturnFirstMatchWhenMultipleThermalCostsExist() {
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setCo2(null);

        ThermalCostTypeEntity type1 = new ThermalCostTypeEntity();
        type1.setFuel("coal");
        type1.setRatioNcvHcv(0.80);

        ThermalCostEntity cost1 = new ThermalCostEntity();
        cost1.setThermalType(type1);

        ThermalCostTypeEntity type2 = new ThermalCostTypeEntity();
        type2.setFuel("gas");
        type2.setRatioNcvHcv(0.95);

        ThermalCostEntity cost2 = new ThermalCostEntity();
        cost2.setThermalType(type2);

        ThermalCostTypeEntity type3 = new ThermalCostTypeEntity();
        type3.setFuel("gas");
        type3.setRatioNcvHcv(0.99);

        ThermalCostEntity cost3 = new ThermalCostEntity();
        cost3.setThermalType(type3);

        ThermalEconomicCo2Entity economicCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("gas")
                .year(2025)
                .co2EmissionFuel(BigDecimal.valueOf(50.0))
                .build();

        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setThermalCosts(List.of(cost1, cost2, cost3));
        trajectory.setHorizon("2025");
        trajectory.setThermalEconomicCo2s(List.of(economicCo2));

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setTrajectory(trajectory);

        thermalCostAssembler.computeCo2(dto, List.of(commonParam), enerContent, trajectory);

        assertThat(dto.getCo2()).isNotNull();
    }

    @Test
    void ratioNcvHcv_shouldFilterOutThermalTypeWithNullFuel() {
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("gas");
        commonParam.setCo2(null);

        ThermalCostTypeEntity type1 = new ThermalCostTypeEntity();
        type1.setFuel(null);
        type1.setRatioNcvHcv(0.95);

        ThermalCostEntity cost1 = new ThermalCostEntity();
        cost1.setThermalType(type1);

        ThermalCostTypeEntity type2 = new ThermalCostTypeEntity();
        type2.setFuel("gas");
        type2.setRatioNcvHcv(0.92);

        ThermalCostEntity cost2 = new ThermalCostEntity();
        cost2.setThermalType(type2);

        ThermalEconomicCo2Entity economicCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("gas")
                .year(2025)
                .co2EmissionFuel(BigDecimal.valueOf(50.0))
                .build();

        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setThermalCosts(List.of(cost1, cost2));
        trajectory.setHorizon("2025");
        trajectory.setThermalEconomicCo2s(List.of(economicCo2));

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setTrajectory(trajectory);

        thermalCostAssembler.computeCo2(dto, List.of(commonParam), enerContent, trajectory);

        assertThat(dto.getCo2()).isNotNull();
    }

    @Test
    void ratioNcvHcv_shouldHandleMixedCaseComparison() {
        ThermalClusterGenerationDto dto = ThermalClusterGenerationDto.builder().efficiency(50.0).build();
        ThermalCommonParameterEntity commonParam = new ThermalCommonParameterEntity();
        commonParam.setFuel("GaS");
        commonParam.setCo2(null);

        ThermalCostTypeEntity thermalType = new ThermalCostTypeEntity();
        thermalType.setFuel("gAs");
        thermalType.setRatioNcvHcv(0.87);

        ThermalCostEntity costEntity = new ThermalCostEntity();
        costEntity.setThermalType(thermalType);

        ThermalEconomicCo2Entity economicCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("gAs")
                .year(2025)
                .co2EmissionFuel(BigDecimal.valueOf(50.0))
                .build();

        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setThermalCosts(List.of(costEntity));
        trajectory.setHorizon("2025");
        trajectory.setThermalEconomicCo2s(List.of(economicCo2));

        ThermalEconomicEnerContentEntity enerContent = new ThermalEconomicEnerContentEntity();
        enerContent.setTrajectory(trajectory);

        thermalCostAssembler.computeCo2(dto, List.of(commonParam), enerContent, trajectory);

        assertThat(dto.getCo2()).isNotNull();
    }
}
