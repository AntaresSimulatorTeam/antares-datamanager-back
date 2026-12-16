package com.rte_france.antares.datamanager_back.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.ThermalClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.ThermalMEClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.repository.ThermalCostTypeRepository;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.service.thermal.AreaClusterRefKey;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalParamModulationService;
import com.rte_france.antares.datamanager_back.service.thermal.impl.ThermalCostAssembler;
import com.rte_france.antares.datamanager_back.service.thermal.impl.ThermalPropertiesAssemblerServiceImpl;
import com.rte_france.antares.datamanager_back.service.study.impl.ThermalToJsonService;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaClusterKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class ThermalPropertiesAssemblerServiceTest {

    @Mock
    private ThermalParamModulationService paramModulationService;

    @Mock
    private ThermalCostTypeRepository thermalCostTypeRepository;

    @Mock
    private ThermalCostAssembler thermalCostAssembler;

    @Mock
    private AntaresDataManagerProperties antaresDataManagerProperties;

    @TempDir
    Path tempDir;

    @InjectMocks
    private ThermalPropertiesAssemblerServiceImpl service;

    private ThermalClusterRef gasRef;
    private ThermalClusterRef nucRef;

    @BeforeEach
    void init() throws Exception {
        ReflectionTestUtils.setField(
                service,
                "thermalCostAssembler",
                thermalCostAssembler
        );

        gasRef = ThermalClusterRef.builder().name("Gas1").build();
        nucRef = ThermalClusterRef.builder().name("NuclearA").build();
        lenient().when(paramModulationService.createMatrixParamModulationTsFiles(any())).thenReturn(List.of());
    }

    private ThermalCostAssembler useRealCostAssembler() {
        var realAssembler = new ThermalCostAssembler();
        ReflectionTestUtils.setField(service, "thermalCostAssembler", realAssembler);
        return realAssembler;
    }

    @Test
    void assembleGroup_usesFirstNonBlankCapacityFuelVerbatimInJson() {
        var trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").fuel(" ").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").fuel("  Biogas  ").build(),
                        cap(gasRef, CategoryEnum.POWER, 90.0, true).toBuilder().area("FR").fuel("biogas").build()
                ))
                .build();

        var result = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(trajectory)).build());
        var dto = result.get(AreaClusterRefKey.of("FR", gasRef));

        assertThat(dto.getGroup()).isEqualTo("  Biogas  ");
        var json = new ObjectMapper().valueToTree(new ThermalToJsonService().thermalsMapGenerator(Map.of("FR_Gas1", dto)));
        assertThat(json.path("FR_Gas1").path("properties").path("group").asText()).isEqualTo("  Biogas  ");
    }

    @Test
    void assembleGroup_omitsGroupFromJsonWhenFuelsAreNullOrBlank() {
        var trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").fuel("  ").build()
                ))
                .build();

        var result = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(trajectory)).build());
        var dto = result.get(AreaClusterRefKey.of("FR", gasRef));

        assertThat(dto.getGroup()).isNull();
        var json = new ObjectMapper().valueToTree(new ThermalToJsonService().thermalsMapGenerator(Map.of("FR_Gas1", dto)));
        assertThat(json.path("FR_Gas1").path("properties").has("group")).isFalse();
    }

    @Test
    void assembleGroup_usesSharedFuelAcrossTwelveMonthlyPowerNumberPairs() {
        var capacities = new ArrayList<ThermalClusterCapacityEntity>();
        for (int month = 1; month <= 12; month++) {
            String monthYear = String.format("%02d/2025", month);
            capacities.add(cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder()
                    .area("FR").fuel("  Gas  ").monthYear(monthYear).build());
            capacities.add(cap(gasRef, CategoryEnum.NUMBER, 2.0, true).toBuilder()
                    .area("FR").fuel("  Gas  ").monthYear(monthYear).build());
        }
        var trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(capacities)
                .build();

        var result = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(trajectory)).build());
        var dto = result.get(AreaClusterRefKey.of("FR", gasRef));

        assertThat(dto.getGroup()).isEqualTo("  Gas  ");
        assertThat(dto.getNominalCapacity()).isEqualTo(50.00);
        assertThat(dto.getUnitCount()).isEqualTo(2);
    }

    @Test
    void assembleGroup_rejectsLaterMonthConflictWithoutRepeatingFuelsInMessage() {
        var capacities = new ArrayList<ThermalClusterCapacityEntity>();
        for (int month = 1; month <= 12; month++) {
            String monthYear = String.format("%02d/2025", month);
            capacities.add(cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder()
                    .area("FR").fuel("Gas").monthYear(monthYear).build());
            capacities.add(cap(gasRef, CategoryEnum.NUMBER, 2.0, true).toBuilder()
                    .area("FR").fuel(month == 12 ? "Oil" : "Gas").monthYear(monthYear).build());
        }
        var trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(capacities)
                .build();

        var exception = assertThrows(BusinessException.class,
                () -> service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(trajectory)).build()));

        assertThat(exception.getMessage()).contains("Conflicting fuels");
        assertThat(exception.getErrorMessageArguments()).containsExactly("Gas1", "FR", "Gas, Oil");
    }

    @Test
    void assembleGroup_rejectsDifferentFuelsForSameAreaAndCluster() {
        var trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").fuel("Gas").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").fuel("Oil").build()
                ))
                .build();

        var exception = assertThrows(BusinessException.class,
                () -> service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(trajectory)).build()));

        assertThat(exception.getMessage()).contains("Conflicting fuels");
        assertThat(exception.getErrorMessageArguments()).containsExactly("Gas1", "FR", "Gas, Oil");
    }

    @Test
    void assembleGroup_keepsFuelsSeparateAcrossAreas() {
        var trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").fuel("Gas").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").fuel("Gas").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("DE").fuel("Oil").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("DE").fuel("Oil").build()
                ))
                .build();

        var result = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(trajectory)).build());

        assertThat(result.get(AreaClusterRefKey.of("FR", gasRef)).getGroup()).isEqualTo("Gas");
        assertThat(result.get(AreaClusterRefKey.of("DE", gasRef)).getGroup()).isEqualTo("Oil");
    }

    @Test
    void extractCommonParams_skipsNA_andNullRef_andNullName_thenGroupsByClusterName() {
        // given
        // Capacity for FR with a valid ref name "Gas1" to build the output key and nominal capacity
        ThermalClusterRef refIncluded = ThermalClusterRef.builder().name("Gas1").build();
        var capTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(refIncluded, CategoryEnum.NUMBER, 2.0, true).toBuilder().area("FR").fuel("GAS").build(),
                        cap(refIncluded, CategoryEnum.POWER, 600.0, true).toBuilder().area("FR").fuel("GAS").build()
                ))
                .build();

        // Common parameters with various refs to test the filters in extractCommonParamsByClusterRef
        ThermalClusterRef refNA = ThermalClusterRef.builder().name("Gas1").namePemmdb("NA").build(); // should be skipped
        ThermalClusterRef refNullName = ThermalClusterRef.builder().name(null).build(); // should be skipped
        ThermalClusterRef refOk = ThermalClusterRef.builder().name("Gas1").namePemmdb(null).build(); // should be kept

        var commonNA = params(refNA, 0.9, 1, 1, 0.33, 1.0);         // skipped by name_pemmdb == "NA"
        var commonNullName = params(refNullName, 0.8, 1, 1, 0.33, 1.0); // skipped by null name
        var commonOk = params(refOk, 0.40, 3, 2, 0.415, 7.2);          // kept

        var commonTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(commonNA, commonNullName, commonOk))
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTraj, commonTraj)).build());

        // then
        var key = AreaClusterRefKey.of("FR", refIncluded);
        assertThat(out).containsKey(key);
        var dto = out.get(key);

        // nominal = 600 / 2 = 300
        assertThat(dto.getNominalCapacity()).isEqualTo(300.0);
        // minStablePower should come from the kept common (0.40 * nominal)
        assertThat(dto.getMinStablePower()).isEqualByComparingTo("120.0");
        // group resolved
        assertThat(dto.getGroup()).isEqualTo("GAS");
    }

    @Test
    void assembleForTrajectories_whenCapacityClusterNameNull_thenNoCommonParametersApplied() {
        // given
        // Capacity ref with null name -> clusterName == null => commonsForRef should be empty
        ThermalClusterRef refWithNullName = ThermalClusterRef.builder().name(null).build();
        var capTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(refWithNullName, CategoryEnum.NUMBER, 2.0, true).toBuilder().area("FR").build(),
                        cap(refWithNullName, CategoryEnum.POWER, 600.0, true).toBuilder().area("FR").build()
                ))
                .build();

        // A common parameter for a different ref (with name), which should NOT be picked because capacity ref name is null
        ThermalClusterRef refCommon = ThermalClusterRef.builder().name("Gas1").build();
        var commonTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(params(refCommon, 0.5, 1, 1, 0.35, 1.0)))
                .build();

        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTraj, commonTraj)).build());

        // then
        var key = AreaClusterRefKey.of("FR", refWithNullName);
        assertThat(out).containsKey(key);
        var dto = out.get(key);

        // nominal = 600 / 2 = 300
        assertThat(dto.getNominalCapacity()).isEqualTo(300.0);
        // Because clusterName == null for capacity ref, no common params should be applied
        assertThat(dto.getMinStablePower()).isNull();
    }

    @Test
    void assembleForTrajectory_buildsOneCluster_withSpecificParametersApplied() {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        // unit count = 3 (max), power = 600 (max) => nominal = 600/3 = 200
                        cap(gasRef, CategoryEnum.NUMBER, 2.0, true).toBuilder().area("FR").fuel("GAS").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 3.0, true).toBuilder().area("FR").fuel("GAS").build(),
                        cap(gasRef, CategoryEnum.POWER, 500.0, true).toBuilder().area("FR").fuel("GAS").build(),
                        cap(gasRef, CategoryEnum.POWER, 600.0, true).toBuilder().area("FR").fuel("GAS").build()
                ))
                .build();

        // Common params present but will be overridden by specific ones where applicable
        var commonTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(
                        params(gasRef, 0.30, 1, 1, 0.33, 1.0)
                ))
                .build();

        // Specific parameters
        var foMonthly = List.of(0.01, 0.02, 0.03, 0.04, 0.05, 0.06, 0.07, 0.08, 0.09, 0.10, 0.11, 0.12);
        var poMonthly = List.of(0.12, 0.11, 0.10, 0.09, 0.08, 0.07, 0.06, 0.05, 0.04, 0.03, 0.02, 0.01);

        var specificTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(
                        specificParams(

                                0.50123456789, // minStableGeneration (ratio of nominal)
                                0.23, // spinning
                                BigDecimal.valueOf(0.37777777777777), // efficiency (ratio)
                                2.5,  // FO duration
                                3.75, // PO duration
                                5,    // NPO max winter
                                7,    // NPO max summer
                                4,    // nb unit
                                foMonthly,
                                poMonthly
                        )
                ))
                .build();


        // when
        StudyEntity study = StudyEntity.builder().trajectories(Set.of(capacityTrajectory, commonTrajectory, specificTrajectory)).build();
        var out = service.assembleThermalForTrajectories(study);

        // then
        var key = AreaClusterRefKey.of("FR", gasRef);
        assertThat(out).containsKey(key);
        var dto = out.get(key);

        // From capacity
        assertThat(dto.getUnitCount()).isEqualTo(3);
        assertThat(dto.getNominalCapacity()).isEqualTo(200.0);
        assertThat(dto.getEnabled()).isTrue();
        assertThat(dto.getGroup()).isEqualTo("GAS");

        // From specific parameters (override common)
        assertThat(dto.getMinStablePower()).isEqualByComparingTo("100.246913578");
        assertThat(dto.getEfficiency()).isEqualTo(37.777777777777); //
        assertThat(dto.getSpinning()).isEqualTo(23.0); //0.23 ->23%
        assertThat(dto.getFoDuration()).isEqualTo(2.5);
        assertThat(dto.getPoDuration()).isEqualByComparingTo(BigDecimal.valueOf(3.75));

        assertThat(dto.getFoMonthlyRate()).containsExactlyElementsOf(foMonthly.stream().map(BigDecimal::valueOf).toList());
        assertThat(dto.getPoMonthlyRate()).containsExactlyElementsOf(poMonthly.stream().map(BigDecimal::valueOf).toList());

        assertThat(dto.getNpoMaxWinter()).isEqualTo(5.0);
        assertThat(dto.getNpoMaxSummer()).isEqualTo(7.0);
        assertThat(dto.getNbUnit()).isEqualTo(4);
    }

    @Test
    void assembleForTrajectory_buildsOneCluster_withComputedValues() {
        // given
        var capTraj = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 2.0, true).toBuilder().area("FR").fuel("GAS").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 3.0, null).toBuilder().area("FR").fuel("GAS").build(), // max NUMBER = 3
                        cap(gasRef, CategoryEnum.POWER, 0.415, null).toBuilder().area("FR").fuel("GAS").build(),
                        cap(gasRef, CategoryEnum.POWER, 500.0, null).toBuilder().area("FR").fuel("GAS").build()  // max POWER = 500
                ))
                .build();

        var paramTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(
                        params(gasRef, 0.40, 3, 2, 0.415, 7.2) // minStablePower = 0.40 * 500
                ))
                .build();


        // when
        StudyEntity study = StudyEntity.builder().trajectories(Set.of(capTraj, paramTraj)).build();

        var out = service.assembleThermalForTrajectories(study);

        // then
        assertThat(out).hasSize(1).containsKey(AreaClusterRefKey.of("FR", gasRef));
        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));

        assertThat(dto.getEnabled()).isTrue();
        assertThat(dto.getUnitCount()).isEqualTo(3);
        assertThat(dto.getNominalCapacity()).isEqualTo(166.7);
        assertThat(dto.getGroup()).isEqualTo("GAS");

        assertThat(dto.getMinStablePower()).isEqualByComparingTo("66.68"); // 0.40 * nominalCapacity (rounded)
        assertThat(dto.getMinUpTime()).isEqualTo(3);
        assertThat(dto.getMinDownTime()).isEqualTo(2);
        assertThat(dto.getEfficiency()).isEqualTo(41.5);
        assertThat(dto.getVariableOMCost()).isEqualTo(7.2);
    }

    @Test
    void assembleForTrajectory_groupsByClusterRef_multipleClusters() {
        // given
        var capTraj = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").fuel("GAS").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").fuel("GAS").build(),
                        cap(nucRef, CategoryEnum.POWER, 1200.0, true).toBuilder().area("FR").fuel("NUCLEAR").build(),
                        cap(nucRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").fuel("NUCLEAR").build()
                ))
                .build();

        var paramTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(
                        params(gasRef, 0.30, 1, 1, 55.0, 1.0),
                        params(nucRef, 0.90, 10, 8, 33.0, 3.0)
                ))
                .build();


        // when

        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTraj, paramTraj)).build());

        // then
        assertThat(out.keySet()).containsExactlyInAnyOrder(
                AreaClusterRefKey.of("FR", gasRef),
                AreaClusterRefKey.of("FR", nucRef)
        );
        assertThat(out.get(AreaClusterRefKey.of("FR", gasRef)).getGroup()).isEqualTo("GAS");
        assertThat(out.get(AreaClusterRefKey.of("FR", nucRef)).getGroup()).isEqualTo("NUCLEAR");
    }

    @Test
    void assembleAreaRefMap_missingCategories_fallsBackToNull() {
        // given: Add a POWER category so we don't have nulls on outputs
        var capTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").fuel("GAS").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").fuel("GAS").build()
                ))
                .build();

        var paramTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(
                        // Use efficiency as a ratio (0.60 => 60%) to match other tests' convention
                        params(gasRef, 0.50, 2, 2, 0.60, 5.0)
                ))
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTrajectory, paramTraj)).build());

        // then
        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));
        assertThat(dto.getNominalCapacity()).isEqualTo(100.0);
        assertThat(dto.getMinStablePower()).isEqualByComparingTo("50.0");
        assertThat(dto.getEnabled()).isTrue();
        assertThat(dto.getUnitCount()).isEqualTo(1);
        assertThat(dto.getGroup()).isEqualTo("GAS");

    }

    @Test
    void assembleForTrajectory_buildsOneCluster_withEnabledLogicApplied() {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        // NUMBER capacities → max = 3
                        cap(gasRef, CategoryEnum.NUMBER, 2.0, true).toBuilder().area("FR").fuel("GAS").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 3.0, null).toBuilder().area("FR").build(),

                        // POWER capacities
                        cap(gasRef, CategoryEnum.POWER, 0.0, true).toBuilder().area("FR").build(),  // zero value (ignored for nominal)
                        cap(gasRef, CategoryEnum.POWER, 500.0, true).toBuilder().area("FR").build(), // valid nominal (toUse = true)
                        cap(gasRef, CategoryEnum.POWER, 600.0, false).toBuilder().area("FR").build() // higher but disabled
                ))
                .build();

        var parameterTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(
                        params(gasRef, 0.40, 3, 2, 0.415, 7.2)
                ))
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capacityTrajectory, parameterTrajectory)).build());

        // then
        assertThat(out)
                .hasSize(1)
                .containsKey(AreaClusterRefKey.of("FR", gasRef));

        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));

        assertThat(dto.getNominalCapacity()).isEqualTo(200.0);
        assertThat(dto.getUnitCount()).isEqualTo(3);
        assertThat(dto.getGroup()).isEqualTo("GAS");

        assertThat(dto.getEnabled()).isTrue();

        assertThat(dto.getMinStablePower()).isEqualByComparingTo("80.0"); // 0.40 * nominalCapacity(200.00)
        assertThat(dto.getMinUpTime()).isEqualTo(3);
        assertThat(dto.getMinDownTime()).isEqualTo(2);
        assertThat(dto.getEfficiency()).isEqualTo(41.5);
        assertThat(dto.getVariableOMCost()).isEqualTo(7.2);
    }
    @Test
    void assembleForTrajectory_dividesNominalCapacityByUnitCount() {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 3.0, true).toBuilder().area("FR").build(), // unit count = 3
                        cap(gasRef, CategoryEnum.POWER, 1000.0, true).toBuilder().area("FR").build() // max POWER
                ))
                .build();

        var paramTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(
                        params(gasRef, 0.4, 3, 2, 0.415, 7.2)
                ))
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capacityTrajectory, paramTraj)).build());

        // then
        assertThat(out).hasSize(1);
        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));

        // nominal capacity = 1000 / 3 = 333.3333... -> should be rounded to 333.3
        assertThat(dto.getNominalCapacity()).isEqualTo(333.3);

        assertThat(dto.getUnitCount()).isEqualTo(3);
    }

    @Disabled("Replaced by strict computeStudyCosts integration coverage")
    @Test
    void assembleForTrajectory_convertsCo2FromKgPerNetGJToTPerMWhe() {
        // given
        var capTraj = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build()
                ))
                .build();

        // CO2 = 100 kg/Net GJ. Conversion: 100 * (3.6 / 1000) / (efficiency / 100)
        // efficiency = 0.415 (41.5%)
        // Result = 100 * 0.0036 / 0.415 = 0.36 / 0.415 = 0.8674... -> 0.867
        var paramTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(
                        params(gasRef, 0.4, 3, 2, 0.415, 7.2, 100.0)
                ))
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTraj, paramTraj)).build());

        // then
        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));
        assertThat(dto.getCo2()).isEqualTo(0.87);
    }

    @Disabled("Replaced by strict computeStudyCosts integration coverage")
    @Test
    void assembleForTrajectory_computesFallbackCo2_whenCo2IsMissingInParams() {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build()
                ))
                .build();

        // Common parameters with CO2 = 0.0 or null
        var commonParam = params(gasRef, 0.4, 3, 2, 0.40, 7.2, 0.0);
        commonParam.setFuel("GAS");

        var paramTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .horizon("2026")
                .thermalCommonParameters(List.of(commonParam))
                .build();

        var econCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("GAS")
                .year(2026)
                .co2EmissionFuel(new BigDecimal("100.0")) // kg/MWht
                .build();

        var enerContent = ThermalEconomicEnerContentEntity.builder()
                .value(new BigDecimal("1.0"))
                .unit("mwht/gj")
                .build();

        var economicTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_PARAMETER.name())
                .thermalEconomicCo2s(List.of(econCo2))
                .thermalEconomicEnerContents(List.of(enerContent))
                .build();
        enerContent.setTrajectory(economicTrajectory);
        econCo2.setTrajectory(economicTrajectory);

        var specificParam = ThermalSpecificParametersEntity.builder()
                .cluster("Gas1")
                .area("FR")
                .marginalCost(BigDecimal.valueOf(10.0))
                .build();
        var specificTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(specificParam))
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capacityTrajectory, paramTraj, economicTrajectory, specificTrajectory)).build());

        // then
        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));
        // Calculation: (100.0 / 1000) / (40.0 / 100) / 1.0 = 0.1 / 0.4 = 0.25 (ratioNcvHcv defaults to 1.0 when null)
        assertThat(dto.getCo2()).isEqualTo(0.25);
    }

    @Disabled("Replaced by strict computeStudyCosts integration coverage")
    @Test
    void assembleForTrajectory_retrievesRatioNcvHcvViaAreaTrajectoryLink() {
        // given
        var capTraj = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder()
                                .area("FR")
                                .fuel("GAS")
                                .build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder()
                                .area("FR")
                                .fuel("GAS")
                                .build()
                ))
                .build();

        var commonParam = params(gasRef, 0.2, 1, 1, 0.5, 10.0);
        commonParam.setFuel("gas"); // Lowercase fuel
        commonParam.setCo2(null); // Force fallback

        var economicCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("gas") // Lowercase fuel
                .year(2025)
                .co2EmissionFuel(new BigDecimal("1000"))
                .build();

        var econTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_PARAMETER.name())
                .horizon("2025")
                .thermalEconomicCo2s(List.of(economicCo2))
                .thermalEconomicEnerContents(List.of(
                        ThermalEconomicEnerContentEntity.builder().unit("mwht/gj").value(BigDecimal.ONE).build()
                ))
                .build();
        for (ThermalEconomicEnerContentEntity e : econTraj.getThermalEconomicEnerContents()) {
            e.setTrajectory(econTraj);
        }


        // Match with area linkage (AREA_FR -> COUNTRY_FR)
        ThermalCostTypeEntity gasCostType = ThermalCostTypeEntity.builder()
                .fuel("GAS")
                .country("COUNTRY_FR")
                .ratioNcvHcv(0.8)
                .build();

        // Setup economicCostTrajectory with thermalCosts for ratio_ncv_hcv
        var gasCost = ThermalCostEntity.builder().thermalType(gasCostType).cost(BigDecimal.valueOf(40.0)).build();
        gasCostType.setThermalCostEntities(List.of(gasCost));

        var economicCostTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name())
                .thermalCosts(List.of(gasCost))
                .build();
        gasCost.setTrajectory(economicCostTrajectory);

        var commonTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .horizon("2025")
                .thermalCommonParameters(List.of(commonParam))
                .build();

        var specificParam = ThermalSpecificParametersEntity.builder()
                .cluster("Gas1")
                .area("FR")
                .marginalCost(BigDecimal.valueOf(10.0))
                .build();
        var specificTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(specificParam))
                .build();


        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTraj, commonTraj, specificTrajectory, econTraj)).build());

        // then
        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));

        // Formula: (co2EmissionFuel / 1000) / (efficiency / 100) / ratioNcvHcv
        // co2EmissionFuel = 1000
        // efficiency = 50 (from 0.5 * 100)
        // ratioNcvHcv = 1.0 (null defaults to 1.0)
        // co2 = (1000 / 1000) / (50 / 100) / 1.0 = 1 / 0.5 = 2.0
        assertThat(dto.getCo2()).isEqualTo(2.0);
    }

    @Disabled("Replaced by strict computeStudyCosts integration coverage")
    @Test
    void assembleForTrajectory_handlesNullRatioForMatchingFuel() {
        var capacity = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build()))
                .build();
        var common = params(gasRef, 0.4, 3, 2, 0.5, 7.2);
        common.setFuel("gas");
        common.setCo2(50.0);
        var commonTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(common)).build();
        var gasCost = ThermalCostEntity.builder()
                .thermalType(ThermalCostTypeEntity.builder().fuel("GAS").build())
                .cost(BigDecimal.valueOf(40)).build();
        var costs = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name())
                .thermalCosts(List.of(gasCost)).build();
        var economic = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_PARAMETER.name())
                .horizon("2025")
                .thermalEconomicEnerContents(List.of(ThermalEconomicEnerContentEntity.builder().unit("mwht/gj").build()))
                .thermalEconomicCo2s(List.of(ThermalEconomicCo2Entity.builder()
                        .fuel("gas").year(2025).co2EmissionFuel(BigDecimal.valueOf(100)).build()))
                .build();
        var study = StudyEntity.builder().trajectories(Set.of(capacity, commonTrajectory, costs, economic)).build();

        var result = service.assembleThermalForTrajectories(study);
        assertThat(result.get(AreaClusterRefKey.of("FR", gasRef)).getCo2()).isEqualTo(0.36);

        common.setCo2(null);
        result = service.assembleThermalForTrajectories(study);
        assertThat(result.get(AreaClusterRefKey.of("FR", gasRef)).getCo2()).isEqualTo(0.2);
    }

    @Test
    void assembleForTrajectory_returnsNullCo2WhenNoLink() {
        // given
        var capTraj = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder()
                                .area("AT") // Area AT
                                .fuel("GAS")
                                .build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder()
                                .area("AT").build()
                ))
                .build();

        var commonParam = params(gasRef, 0.2, 1, 1, 0.5, 10.0);
        commonParam.setFuel("GAS");
        commonParam.setCo2(null);

        var economicCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("GAS")
                .year(2025)
                .co2EmissionFuel(new BigDecimal("1000"))
                .build();

        var commonTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .horizon("2025")
                .thermalCommonParameters(List.of(commonParam))
                .thermalEconomicCo2s(List.of(economicCo2))
                .thermalEconomicEnerContents(List.of(
                        ThermalEconomicEnerContentEntity.builder().unit("mwht/gj").value(BigDecimal.ONE).build()
                ))
                .build();
        for (ThermalEconomicEnerContentEntity e : commonTraj.getThermalEconomicEnerContents()) {
            e.setTrajectory(commonTraj);
        }


        var specificParam = ThermalSpecificParametersEntity.builder()
                .cluster("Gas1")
                .area("AT")
                .marginalCost(BigDecimal.valueOf(10.0))
                .build();
        var specificTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(specificParam))
                .build();

        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTraj, commonTraj, specificTraj)).build());

        // then
        var dto = out.get(AreaClusterRefKey.of("AT", gasRef));
        assertThat(dto.getCo2()).isNull();
    }

    private static ThermalClusterCapacityEntity cap(ThermalClusterRef ref, CategoryEnum cat, double value, Boolean toUse) {
        var capacity = ThermalClusterCapacityEntity.builder()
                .thermalClusterRef(ref)
                .category(cat)
                .value(value)
                .toUse(toUse)
                .build();
        capacity.setTrajectory(TrajectoryEntity.builder().fileName("test-trajectory.xlsx").build());
        return capacity;
    }

    private static ThermalCommonParameterEntity params(ThermalClusterRef ref,
                                                       double minStableGenDefault,
                                                       int minUp, int minDown,
                                                       double effDefault, double omCost,
                                                       double co2) {
        return ThermalCommonParameterEntity.builder()
                .thermalClusterRef(ref)
                .minStableGenerationDefault(minStableGenDefault)
                .minUpTime((double) minUp)
                .minDownTime((double) minDown)
                .efficiencyDefault(effDefault)
                .omCost(omCost)
                .co2(co2)
                // ensure no nulls in common parameters used by service mapping
                .foRateDefault(BigDecimal.ZERO)
                .foDurationDefault(0.0)
                .poWinterDefault(0.0)
                .poDurationDefault(0.0)
                .build();
    }

    private static ThermalCommonParameterEntity params(ThermalClusterRef ref,
                                                       double minStableGenDefault,
                                                       int minUp, int minDown,
                                                       double effDefault, double omCost) {
        return params(ref, minStableGenDefault, minUp, minDown, effDefault, omCost, 0.0);
    }

    private static ThermalSpecificParametersEntity specificParams(
            double minStableGeneration,
            double spinning,
            BigDecimal efficiency,
            double foDuration,
            double poDuration,
            int npoMaxWinter,
            int npoMaxSummer,
            int nbUnit,
            List<Double> foMonthlyRate,
            List<Double> poMonthlyRate
    ) {
        return ThermalSpecificParametersEntity.builder()
                .cluster("Gas1")
                .minStableGeneration(BigDecimal.valueOf(minStableGeneration))
                .spinning(spinning)
                .efficiency(efficiency)
                .foDuration(foDuration)
                .poDuration(poDuration)
                .npoMaxWinter(npoMaxWinter)
                .npoMaxSummer(npoMaxSummer)
                .nbUnit(nbUnit)
                .f1(BigDecimal.valueOf(foMonthlyRate.get(0))).f2(BigDecimal.valueOf(foMonthlyRate.get(1))).f3(BigDecimal.valueOf(foMonthlyRate.get(2)))
                .f4(BigDecimal.valueOf(foMonthlyRate.get(3))).f5(BigDecimal.valueOf(foMonthlyRate.get(4))).f6(BigDecimal.valueOf(foMonthlyRate.get(5)))
                .f7(BigDecimal.valueOf(foMonthlyRate.get(6))).f8(BigDecimal.valueOf(foMonthlyRate.get(7))).f9(BigDecimal.valueOf(foMonthlyRate.get(8)))
                .f10(BigDecimal.valueOf(foMonthlyRate.get(9))).f11(BigDecimal.valueOf(foMonthlyRate.get(10))).f12(BigDecimal.valueOf(foMonthlyRate.get(11)))
                .p1(BigDecimal.valueOf(poMonthlyRate.get(0))).p2(BigDecimal.valueOf(poMonthlyRate.get(1))).p3(BigDecimal.valueOf(poMonthlyRate.get(2)))
                .p4(BigDecimal.valueOf(poMonthlyRate.get(3))).p5(BigDecimal.valueOf(poMonthlyRate.get(4))).p6(BigDecimal.valueOf(poMonthlyRate.get(5)))
                .p7(BigDecimal.valueOf(poMonthlyRate.get(6))).p8(BigDecimal.valueOf(poMonthlyRate.get(7))).p9(BigDecimal.valueOf(poMonthlyRate.get(8)))
                .p10(BigDecimal.valueOf(poMonthlyRate.get(9))).p11(BigDecimal.valueOf(poMonthlyRate.get(10))).p12(BigDecimal.valueOf(poMonthlyRate.get(11)))
                .build();
    }

    @Test
    void assembleForTrajectory_usesUnroundedNominalCapacityForStartupCost() {
        var capacityTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 2.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 3.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.POWER, 400.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.POWER, 500.0, true).toBuilder().area("FR").build()
                ))
                .build();
        var commonParam = params(gasRef, 0.4, 3, 2, 0.5, 0.0);
        commonParam.setFuel("GAS");
        commonParam.setStartUpFixCost(10.1);
        var commonTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(commonParam))
                .build();

        var study = StudyEntity.builder().trajectories(Set.of(capacityTrajectory, commonTrajectory)).build();
        var dto = service.assembleThermalForTrajectories(study).get(AreaClusterRefKey.of("FR", gasRef));

        assertThat(dto.getNominalCapacity()).isEqualTo(166.7);
        assertThat(dto.getMinStablePower()).isEqualByComparingTo("66.68");
    }

    @Test
    void assembleForTrajectory_withoutPowerDoesNotComputeStartupCost() {
        var capacityTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 3.0, true).toBuilder().area("FR").build()
                ))
                .build();
        var commonParam = params(gasRef, 0.4, 3, 2, 0.5, 0.0);
        commonParam.setFuel("GAS");
        commonParam.setStartUpFixCost(10.0);
        var commonTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(commonParam))
                .build();

        var study = StudyEntity.builder().trajectories(Set.of(capacityTrajectory, commonTrajectory)).build();
        var dto = service.assembleThermalForTrajectories(study).get(AreaClusterRefKey.of("FR", gasRef));

        assertThat(dto.getNominalCapacity()).isNull();
        assertThat(dto.getStartupCost()).isNull();
    }

    @Disabled("Replaced by strict computeStudyCosts integration coverage")
    @Test
    void assembleForTrajectory_computesStartupCost() {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build(),
                        ThermalClusterCapacityEntity.builder()
                                .thermalClusterRef(gasRef)
                                .fuel("GAS")
                                .area("FR")
                                .build()
                ))
                .build();

        var commonParam = params(gasRef, 0.4, 3, 2, 40.0, 7.2, 100.0);
        commonParam.setFuel("GAS");
        commonParam.setStartUpFixCost(1000.0);
        commonParam.setStartUpFuel(500.0);

        var econTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_PARAMETER.name())
                .thermalEconomicEnerContents(List.of(
                        ThermalEconomicEnerContentEntity.builder()
                                .value(new BigDecimal("2.0")) // ener_value
                                .unit("mwht/gj")
                                .build()
                ))
                .build();
        for (ThermalEconomicEnerContentEntity e : econTraj.getThermalEconomicEnerContents()) {
            e.setTrajectory(econTraj);
        }

        var commonTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(commonParam))
                .build();

        var specificParam = ThermalSpecificParametersEntity.builder()
                .cluster("Gas1")
                .marginalCost(BigDecimal.valueOf(30.0)) // marginal_cost
                .minStableGeneration(BigDecimal.valueOf(0.4))
                .spinning(0.0)
                .efficiency(BigDecimal.valueOf(0.44444444))
                .foDuration(0.0)
                .poDuration(0.0)
                .f1(BigDecimal.valueOf(0.0)).f2(BigDecimal.valueOf(0.0)).f3(BigDecimal.valueOf(0.0)).f4(BigDecimal.valueOf(0.0)).f5(BigDecimal.valueOf(0.0)).f6(BigDecimal.valueOf(0.0)).f7(BigDecimal.valueOf(0.0)).f8(BigDecimal.valueOf(0.0)).f9(BigDecimal.valueOf(0.0)).f10(BigDecimal.valueOf(0.0)).f11(BigDecimal.valueOf(0.0)).f12(BigDecimal.valueOf(0.0))
                .p1(BigDecimal.valueOf(0.0)).p2(BigDecimal.valueOf(0.0)).p3(BigDecimal.valueOf(0.0)).p4(BigDecimal.valueOf(0.0)).p5(BigDecimal.valueOf(0.0)).p6(BigDecimal.valueOf(0.0)).p7(BigDecimal.valueOf(0.0)).p8(BigDecimal.valueOf(0.0)).p9(BigDecimal.valueOf(0.0)).p10(BigDecimal.valueOf(0.0)).p11(BigDecimal.valueOf(0.0)).p12(BigDecimal.valueOf(0.0))
                .npoMaxWinter(0)
                .npoMaxSummer(0)
                .nbUnit(3)
                .area("FR")
                .build();

        var specificTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(specificParam))
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capacityTrajectory, commonTraj, econTraj, specificTraj)).build());

        // then
        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));
        // Startup cost per unit: (500 * 1/3.6 * 0.44444444 * 30.0) + 1000 = 2851.85185.
        // Rounded to 2852, then multiplied by nominalCapacity (100): 285200.
        assertThat(dto.getStartupCost()).isEqualTo(285200.0);
    }

    @Test
    void assembleForTrajectory_computesStartupCost_withFallbackMarginalCost() {
        useRealCostAssembler();
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build(),
                        ThermalClusterCapacityEntity.builder()
                                .thermalClusterRef(gasRef)
                                .fuel("GAS")
                                .area("FR")
                                .build()
                ))
                .build();

        var commonParam = params(gasRef, 0.4, 3, 2, 0.50, 7.2, 0.0); // efficiency 0.5 (50%), om_cost 7.2
        commonParam.setFuel("GAS");
        commonParam.setStartUpFixCost(1000.0);
        commonParam.setStartUpFuel(500.0);

        // Economic CO2 for computeCo2
        var econCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("GAS")
                .year(2026)
                .co2EmissionFuel(new BigDecimal("90.0")) // kg/MWht
                .build();

        // Fuel costs for fallback marginal cost
        var gasCostType = ThermalCostTypeEntity.builder().fuel("GAS").country("FR")
                .unit("euro/mwht").ratioNcvHcv(0.9).build();
        var gasCost = ThermalCostEntity.builder().thermalType(gasCostType)
                .cost(BigDecimal.valueOf(40.0)).year(2026).build();
        gasCostType.setThermalCostEntities(List.of(gasCost));

        var co2CostType = ThermalCostTypeEntity.builder().fuel("CO2").country("FR").build();
        var co2Cost = ThermalCostEntity.builder().thermalType(co2CostType)
                .cost(BigDecimal.valueOf(25.0)).year(2026).build();
        co2CostType.setThermalCostEntities(List.of(co2Cost));

        var commonTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .horizon("2026")
                .thermalCommonParameters(List.of(commonParam))
                .build();

        var econTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_PARAMETER.name())
                .horizon("2026")
                .thermalEconomicEnerContents(List.of(
                        ThermalEconomicEnerContentEntity.builder()
                                .value(new BigDecimal("2.0")) // ener_value
                                .unit("mwht/gj")
                                .build()
                ))
                .thermalEconomicCo2s(List.of(econCo2))
                .build();
        for (ThermalEconomicEnerContentEntity e : econTraj.getThermalEconomicEnerContents()) {
            e.setTrajectory(econTraj);
        }
        econCo2.setTrajectory(econTraj);

        var costTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name())
                .horizon("2026")
                .thermalCosts(List.of(gasCost, co2Cost))
                .build();
        gasCost.setTrajectory(costTraj);
        co2Cost.setTrajectory(costTraj);


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().name("test-study").horizon("2026")
                .trajectories(Set.of(capacityTrajectory, commonTraj, econTraj, costTraj)).build());

        // then
        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));

        // 1. CO2 calculation: (90 / 1000) / (0.5 / 0.9) / 0.9 = 0.18
        assertThat(dto.getCo2()).isCloseTo(0.18, within(0.0001));

        // (40 / (0.5 / 0.9)) + (25 * 0.18) + 7.2 = 83.7.
        // Startup uses the converted energy content and independently calculated marginal cost.
        assertThat(dto.getMarginalCost().doubleValue()).isCloseTo(83.7, within(1e-10));
        assertThat(dto.getStartupCost()).isEqualTo(4350000.0);
    }

    @Disabled("Replaced by strict computeStudyCosts integration coverage")
    @Test
    void assembleForTrajectory_computesMarketBidCost() {
        // given
        var capTraj = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build()
                ))
                .build();

        var commonParam = params(gasRef, 0.4, 3, 2, 0.50, 7.2, 100.0);
        commonParam.setFuel("GAS");

        var specificParam = ThermalSpecificParametersEntity.builder()
                .cluster("Gas1")
                .marketBid(BigDecimal.valueOf(105.0)) // market_bid exists
                .marginalCost(BigDecimal.valueOf(100.0))
                .spinning(0.0)
                .efficiency(BigDecimal.valueOf(0.40245564646464))
                .foDuration(0.0)
                .poDuration(0.0)
                .f1(BigDecimal.valueOf(0.0)).f2(BigDecimal.valueOf(0.0)).f3(BigDecimal.valueOf(0.0)).f4(BigDecimal.valueOf(0.0)).f5(BigDecimal.valueOf(0.0)).f6(BigDecimal.valueOf(0.0)).f7(BigDecimal.valueOf(0.0)).f8(BigDecimal.valueOf(0.0)).f9(BigDecimal.valueOf(0.0)).f10(BigDecimal.valueOf(0.0)).f11(BigDecimal.valueOf(0.0)).f12(BigDecimal.valueOf(0.0))
                .p1(BigDecimal.valueOf(0.0)).p2(BigDecimal.valueOf(0.0)).p3(BigDecimal.valueOf(0.0)).p4(BigDecimal.valueOf(0.0)).p5(BigDecimal.valueOf(0.0)).p6(BigDecimal.valueOf(0.0)).p7(BigDecimal.valueOf(0.0)).p8(BigDecimal.valueOf(0.0)).p9(BigDecimal.valueOf(0.0)).p10(BigDecimal.valueOf(0.0)).p11(BigDecimal.valueOf(0.0)).p12(BigDecimal.valueOf(0.0))
                .nbUnit(3)
                .area("FR")
                .build();

        var specificTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(specificParam))
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTraj, TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(commonParam))
                .build(), specificTraj)).build());

        // then
        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));
        assertThat(dto.getMarketBidCost()).isEqualByComparingTo(BigDecimal.valueOf(105.0));
    }

    @Disabled("Replaced by strict computeStudyCosts integration coverage")
    @Test
    void assembleForTrajectory_computesMarketBidCost_fallbackToMarginalMinusOm() {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build()
                ))
                .build();

        var commonParam = params(gasRef, 0.4, 3, 2, 0.50, 7.2, 100.0); // om_cost = 7.2
        commonParam.setFuel("GAS");

        var specificParam = ThermalSpecificParametersEntity.builder()
                .cluster("Gas1")
                .marketBid(null) // market_bid missing
                .marginalCost(BigDecimal.valueOf(100.0))
                .spinning(0.0)
                .efficiency(BigDecimal.valueOf(0.454644646464646460))
                .foDuration(0.0)
                .poDuration(0.0)
                .f1(BigDecimal.valueOf(0.0)).f2(BigDecimal.valueOf(0.0)).f3(BigDecimal.valueOf(0.0)).f4(BigDecimal.valueOf(0.0)).f5(BigDecimal.valueOf(0.0)).f6(BigDecimal.valueOf(0.0)).f7(BigDecimal.valueOf(0.0)).f8(BigDecimal.valueOf(0.0)).f9(BigDecimal.valueOf(0.0)).f10(BigDecimal.valueOf(0.0)).f11(BigDecimal.valueOf(0.0)).f12(BigDecimal.valueOf(0.0))
                .p1(BigDecimal.valueOf(0.0)).p2(BigDecimal.valueOf(0.0)).p3(BigDecimal.valueOf(0.0)).p4(BigDecimal.valueOf(0.0)).p5(BigDecimal.valueOf(0.0)).p6(BigDecimal.valueOf(0.0)).p7(BigDecimal.valueOf(0.0)).p8(BigDecimal.valueOf(0.0)).p9(BigDecimal.valueOf(0.0)).p10(BigDecimal.valueOf(0.0)).p11(BigDecimal.valueOf(0.0)).p12(BigDecimal.valueOf(0.0))
                .nbUnit(3)
                .area("FR")
                .build();

        var specificTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(specificParam))
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capacityTrajectory, TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(commonParam))
                .build(), specificTraj)).build());

        // then
        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));
        // market_bid_cost should be null since marginalCostSource is SPECIFIC_PARAM
        assertThat(dto.getMarketBidCost()).isNull();
    }

    @Disabled("Replaced by strict computeStudyCosts integration coverage")
    @Test
    void assembleForTrajectory_computesCosts_correctlyPopulated() {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder()
                                .area("FR")
                                .fuel("GAS")
                                .build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build()
                ))
                .build();

        var commonParam = ThermalCommonParameterEntity.builder()
                .thermalClusterRef(gasRef)
                .efficiencyDefault(0.5)
                .minStableGenerationDefault(0.2)
                .minUpTime(1.0)
                .minDownTime(1.0)
                .foRateDefault(BigDecimal.ZERO)
                .foDurationDefault(0.0)
                .poWinterDefault(0.0)
                .poDurationDefault(0.0)
                .omCost(10.0)
                .co2(100.0) // 100 * 0.0036 = 0.36
                .build();

        var specificParam = ThermalSpecificParametersEntity.builder()
                .cluster("Gas1")
                .marginalCost(BigDecimal.valueOf(200.0))
                .area("FR")
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(
                capacityTrajectory,
                TrajectoryEntity.builder().type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name()).thermalCommonParameters(List.of(commonParam)).build(),
                TrajectoryEntity.builder().type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name()).thermalSpecificParameters(List.of(specificParam)).build()
        )).build());

        // then
        var dto = out.get(AreaClusterRefKey.of("FR", gasRef));

        assertThat(dto.getCo2()).isEqualTo(0.72);
        assertThat(dto.getMarginalCost()).isEqualByComparingTo(BigDecimal.valueOf(200));
        assertThat(dto.getMarketBidCost()).isNull(); // Because marginalCostSource is SPECIFIC_PARAM
    }

    @Disabled("Replaced by strict computeStudyCosts integration coverage")
    @Test
    void assembleForTrajectory_computesFallbackCo2_withCaseInsensitiveFuelAndArea() {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("fr").fuel("Gas").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("fr").fuel("Gas").build()
                ))
                .build();

        var commonParam = params(gasRef, 0.2, 1, 1, 0.5, 10.0);
        commonParam.setFuel("Gas");
        commonParam.setCo2(null); // Force fallback


        var economicCo2 = ThermalEconomicCo2Entity.builder()
                .fuel("Gas")
                .year(2025)
                .co2EmissionFuel(new BigDecimal("1000"))
                .build();

        var economicTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_PARAMETER.name())
                .horizon("2025")
                .thermalEconomicCo2s(List.of(economicCo2))
                .thermalEconomicEnerContents(List.of(
                        ThermalEconomicEnerContentEntity.builder().unit("mwht/gj").value(BigDecimal.ONE).build()
                ))
                .build();
        for (ThermalEconomicEnerContentEntity e : economicTrajectory.getThermalEconomicEnerContents()) {
            e.setTrajectory(economicTrajectory);
        }


        // when
        var commonTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .horizon("2025")
                .thermalCommonParameters(List.of(commonParam))
                .build();

        var specificParam = ThermalSpecificParametersEntity.builder()
                .area("FR")
                .cluster("Gas1")
                .marginalCost(BigDecimal.valueOf(10.0))
                .build();

        var specificTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(specificParam))
                .build();


        var out = service.assembleThermalForTrajectories(StudyEntity.builder()
                .trajectories(Set.of(capacityTrajectory, commonTrajectory, specificTrajectory, economicTrajectory)).build());

        // then
        var dto = out.get(AreaClusterRefKey.of("fr", gasRef));

        // Formula: (co2EmissionFuel / 1000) / (efficiency / 100) / ratioNcvHcv
        // co2EmissionFuel = 1000
        // efficiency = 50 (from 0.5 * 100)
        // ratioNcvHcv = 1.0 (null defaults to 1.0)
        // co2 = (1000 / 1000) / (50 / 100) / 1.0 = 1 / 0.5 = 2.0
        assertThat(dto.getCo2()).isEqualTo(2.0);
    }

    @Disabled("Replaced by strict computeStudyCosts integration coverage")
    @Test
    void assembleForTrajectory_computesCosts_evenWhenCommonParametersMissing() {
        // given
        var capTraj = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder()
                                .area("FR")
                                .fuel("GAS") // fuel is in capacity
                                .build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder()
                                .area("FR").build()

                ))
                .build();

        // NO THERMAL_TECHNICAL_COMMON_PARAMETER trajectory

        var specificParam = ThermalSpecificParametersEntity.builder()
                .cluster("Gas1")
                .marginalCost(BigDecimal.valueOf(100.0)) // specifically set marginal cost
                .efficiency(BigDecimal.valueOf(0.50454646464646))
                .area("FR")
                .build();

        var specificTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(specificParam))
                .build();


        // when
        var resultMapFinal = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTraj, specificTraj)).build());

        // then
        assertNotNull(resultMapFinal);
        assertFalse(resultMapFinal.isEmpty());
        ThermalClusterGenerationDto dtoFound = resultMapFinal.values().iterator().next();
        assertNotNull(dtoFound);
        assertThat(dtoFound.getMarginalCost()).isEqualByComparingTo(BigDecimal.valueOf(100.0));
        // om_cost should be 0.0 since common parameters are missing
        // market_bid_cost is null because marginalCostSource is SPECIFIC_PARAM
        assertNull(dtoFound.getMarketBidCost());
    }

    @Test
    void assembleForTrajectories_doesNotThrow_andKeepsCommonFieldsNull_whenCommonPropertiesAreNull() {
        // given
        // Capacity trajectory: ensures nominalCapacity is computed (POWER max / NUMBER max)
        var capTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 2.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.POWER, 200.0, true).toBuilder().area("FR").build()
                ))
                .build();

        // Common parameters: all fields used by buildFromCommonParameters are null
        var commonAllNull = ThermalCommonParameterEntity.builder()
                .thermalClusterRef(gasRef)
                .minStableGenerationDefault(null)
                .minUpTime(null)
                .minDownTime(null)
                .efficiencyDefault(null)
                .omCost(null)
                .foRateDefault(null)
                .foDurationDefault(null)
                .poWinterDefault(null)
                .poDurationDefault(null)
                .build();

        var commonTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(commonAllNull))
                .build();


        // when
        var out = service.assembleThermalForTrajectories(
                StudyEntity.builder().trajectories(Set.of(capTraj, commonTraj)).build()
        );

        // then
        var key = AreaClusterRefKey.of("FR", gasRef);
        assertThat(out).containsKey(key);

        var dto = out.get(key);

        // capacity-derived values exist
        assertThat(dto.getNominalCapacity()).isNotNull();
        assertThat(dto.getEnabled()).isTrue();

        // common-parameter-derived values remain null (because inputs were null and should not NPE)
        assertThat(dto.getMinStablePower()).isNull();
        assertThat(dto.getMinUpTime()).isNull();
        assertThat(dto.getMinDownTime()).isNull();
        assertThat(dto.getEfficiency()).isNull();
        assertThat(dto.getVariableOMCost()).isNull();
        assertThat(dto.getFoCommonRate()).isNull();
        assertThat(dto.getFoCommonDuration()).isNull();
        assertThat(dto.getPoCommonRate()).isNull();
        assertThat(dto.getPoCommonDuration()).isNull();
    }

    @Test
    void assembleForTrajectory_buildsOneCluster_withSpecificParametersFallbackToCommon() {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build()
                ))
                .build();

        // Common parameters with durations
        var commonParam = params(gasRef, 0.30, 1, 1, 0.33, 1.0);
        commonParam.setFoDurationDefault(10.0);
        commonParam.setPoDurationDefault(20.0);

        var commonTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(commonParam))
                .build();

        // Specific parameters with NULL durations
        var specificParam = ThermalSpecificParametersEntity.builder()
           //     .thermalClusterRef(gasRef)
                .foDuration(null)
                .poDuration(null)
                .build();

        var specificTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(specificParam))
                .build();


        // when
        StudyEntity study = StudyEntity.builder().trajectories(Set.of(capacityTrajectory, commonTrajectory, specificTrajectory)).build();
        var out = service.assembleThermalForTrajectories(study);

        // then
        var key = AreaClusterRefKey.of("FR", gasRef);
        assertThat(out).containsKey(key);
        var dto = out.get(key);

        // Fallback to common duration values
        assertThat(dto.getFoDuration()).isEqualTo(10.0);
        assertThat(dto.getPoDuration()).isEqualByComparingTo("20.0");

        // Common duration fields should also be populated as before
        assertThat(dto.getFoCommonDuration()).isEqualTo(10.0);
        assertThat(dto.getPoCommonDuration()).isEqualTo(20.0);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void assembleForTrajectory_buildsOneCluster_withSpecificMonthlyRatesFallbackToCommon(boolean withSpecificParameters) {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build()
                ))
                .build();

        // Common parameters with default rates
        var commonParam = params(gasRef, 0.30, 1, 1, 0.33, 1.0);
        commonParam.setFoRateDefault(new BigDecimal("0.051234567890123456789"));
        commonParam.setPoWinterDefault(0.15);

        var commonTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(commonParam))
                .build();

        // Specific parameters with NULL monthly rates (f1 and p1 are null)
        var specificParam = ThermalSpecificParametersEntity.builder()
            //    .thermalClusterRef(gasRef)
                .f1(null).f2(null).f3(null).f4(null).f5(null).f6(null).f7(null).f8(null).f9(null).f10(null).f11(null).f12(null)
                .p1(null).p2(null).p3(null).p4(null).p5(null).p6(null).p7(null).p8(null).p9(null).p10(null).p11(null).p12(null)
                .build();

        var specificTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(specificParam))
                .build();


        // when
        StudyEntity study = StudyEntity.builder().trajectories(withSpecificParameters
                ? Set.of(capacityTrajectory, commonTrajectory, specificTrajectory)
                : Set.of(capacityTrajectory, commonTrajectory)).build();
        var out = service.assembleThermalForTrajectories(study);

        // then
        var key = AreaClusterRefKey.of("FR", gasRef);
        assertThat(out).containsKey(key);
        var dto = out.get(key);

        // Fallback to common rate values for all 12 months
        assertThat(dto.getFoMonthlyRate()).hasSize(12).allSatisfy(rate -> assertThat(rate).isEqualByComparingTo("0.051234567890123456789"));
        assertThat(dto.getFoCommonRate()).isEqualTo(0.051234567890123456);
        assertThat(dto.getPoMonthlyRate()).hasSize(12).allSatisfy(rate -> assertThat(rate).isEqualByComparingTo("0.15"));
    }

    @Test
    void assembleForTrajectories_specificParametersTakenByArea() {
        // given
        // 1. Standard Ref
        var standardRef = ThermalClusterRef.builder()
                .id(101)
                .name("ClusterX")
                .namePemmdb("SomePemmdb")
                .thermalTechnology(new ThermalTechnology())
                .build();


        // Capacity Trajectory for standard ref
        var capacityTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(standardRef, CategoryEnum.POWER, 100.0, true)
                                .toBuilder().area("FR").build(),
                        cap(standardRef, CategoryEnum.NUMBER, 1.0, true)
                                .toBuilder().area("FR").build()

                ))
                .build();

        // Specific Trajectory containing same cluster for FR et IT
        var standardParams = ThermalSpecificParametersEntity.builder()
                .cluster("ClusterX")
                .efficiency(BigDecimal.valueOf(0.8212131313131313))
                .area("FR")
                .build();

        var naParams = ThermalSpecificParametersEntity.builder()
                .cluster("ClusterX")
                .efficiency(BigDecimal.valueOf(0.9111111111154545))
                .area("IT")
                .build();

        var specificTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(standardParams, naParams))
                .area("FR")
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capacityTrajectory, specificTraj)).build());

        // then
        var key = AreaClusterRefKey.of("FR", standardRef);
        assertThat(out).containsKey(key);
        var dto = out.get(key);

        // Efficiency should be 80.0 for FR
        assertThat(dto.getEfficiency()).isEqualTo(82.12131313131313);
    }

    @Test
    void assembleForTrajectories_usesPreciseSpecificEfficiencyForCo2InMatchingArea() {
        useRealCostAssembler();
        var capacity = TrajectoryEntity.builder().type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").fuel("Gas").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").fuel("Gas").build()))
                .build();
        var common = ThermalCommonParameterEntity.builder().thermalClusterRef(gasRef)
                .fuel("Gas").co2(25.0).efficiencyDefault(0.5).omCost(0.0).build();
        var commonTrajectory = TrajectoryEntity.builder().type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(common)).build();
        var otherArea = ThermalSpecificParametersEntity.builder().cluster("Gas1").area("IT")
                .efficiency(new BigDecimal("0.9")).build();
        var matching = ThermalSpecificParametersEntity.builder().cluster("Gas1").area("FR")
                .efficiency(new BigDecimal("0.24000000000000000001")).build();
        var specificTrajectory = TrajectoryEntity.builder().type(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name())
                .thermalSpecificParameters(List.of(otherArea, matching)).build();
        var economicTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_PARAMETER.name())
                .horizon("2026")
                .thermalEconomicEnerContents(List.of(ThermalEconomicEnerContentEntity.builder()
                        .unit("mwht/gj").value(new BigDecimal("0.27777777777777801")).build()))
                .build();
        economicTrajectory.getThermalEconomicEnerContents().forEach(e -> e.setTrajectory(economicTrajectory));
        var fuelCost = ThermalCostEntity.builder().year(2026).cost(BigDecimal.ZERO)
                .thermalType(ThermalCostTypeEntity.builder().fuel("Gas").unit("euro/mwht").ratioNcvHcv(1.0).build())
                .build();
        var co2Cost = ThermalCostEntity.builder().year(2026).cost(BigDecimal.ZERO)
                .thermalType(ThermalCostTypeEntity.builder().fuel("CO2").build()).build();
        var economicCostTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name())
                .horizon("2026")
                .thermalCosts(List.of(fuelCost, co2Cost))
                .build();

        var output = service.assembleThermalForTrajectories(StudyEntity.builder().name("study").horizon("2026")
                .trajectories(Set.of(capacity, commonTrajectory, specificTrajectory,
                        economicTrajectory, economicCostTrajectory)).build());
        var dto = output.get(AreaClusterRefKey.of("FR", gasRef));

        assertThat(dto.getEfficiency()).isEqualTo(24.0);
        assertThat(dto.getCo2()).isEqualTo(0.37);
    }

    @Test
    void assembledCostsAreSerializedByThermalToJsonService() {
        useRealCostAssembler();
        var capacity = TrajectoryEntity.builder().type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").fuel("gas").build(),
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").fuel("gas").build(),
                        ThermalClusterCapacityEntity.builder().thermalClusterRef(gasRef).area("FR")
                                .fuel("gas").build()))
                .build();
        var common = params(gasRef, 0.4, 3, 2, 0.5, 2.0, 50.0);
        common.setFuel("gas");
        common.setStartUpFuel(3.0);
        common.setStartUpFixCost(5.0);
        var commonTrajectory = TrajectoryEntity.builder().type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(common)).build();
        var economic = TrajectoryEntity.builder().type(TrajectoryType.THERMAL_ECONOMIC_PARAMETER.name())
                .horizon("2031")
                .thermalEconomicEnerContents(List.of(ThermalEconomicEnerContentEntity.builder()
                        .unit("mwht/gj").value(new BigDecimal("0.27777777777777801")).build()))
                .build();
        economic.getThermalEconomicEnerContents().forEach(e -> e.setTrajectory(economic));
        var costs = TrajectoryEntity.builder().type(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name())
                .horizon("2031")
                .thermalCosts(List.of(
                        ThermalCostEntity.builder().year(2031).cost(BigDecimal.TEN)
                                .thermalType(ThermalCostTypeEntity.builder().fuel("gas")
                                        .unit("euro/mwht").ratioNcvHcv(1.0).build()).build(),
                        ThermalCostEntity.builder().year(2031).cost(new BigDecimal("20"))
                                .thermalType(ThermalCostTypeEntity.builder().fuel("CO2").build()).build()))
                .build();

        var assembled = service.assembleThermalForTrajectories(StudyEntity.builder().name("study").horizon("2031")
                .trajectories(Set.of(capacity, commonTrajectory, economic, costs)).build());
        var dto = assembled.get(AreaClusterRefKey.of("FR", gasRef));
        assertThat(dto.getMarginalCost()).as("assembled DTO marginal cost, source=%s", dto.getMarginalCostSource())
                .isEqualByComparingTo("29.20");
        assertThat(dto.getStartupCost()).isEqualTo(1600.0);
        var json = new ObjectMapper().valueToTree(
                new ThermalToJsonService().thermalsMapGenerator(Map.of("FR_Gas1", dto)));

        assertThat(json.path("FR_Gas1").path("properties").path("marginal_cost").decimalValue())
                .isEqualByComparingTo("29.20");
        assertThat(json.path("FR_Gas1").path("properties").path("startup_cost").doubleValue()).isEqualTo(1600.0);
    }

    @Test
    void assembleForTrajectories_shouldThrowExceptionWhenUnitCountIsMissing() {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .fileName("capacity.xlsx")
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder()
                                .area("FR")
                                .build()
                        // No CategoryEnum.NUMBER provided, or it will be empty
                ))
                .build();
        for (var cap : capacityTrajectory.getThermalClusterCapacities()) {
            cap.setTrajectory(capacityTrajectory);
        }

        var study = StudyEntity.builder().trajectories(Set.of(capacityTrajectory)).build();

        // when & then
        var exception = assertThrows(BusinessException.class, () -> service.assembleThermalForTrajectories(study));

        assertThat(exception.getMessage()).contains("Failed to generate study. unit count must not be zero for thermal cluster");
        assertThat(exception.getErrorMessageArguments()).contains(gasRef.getName(), "capacity.xlsx");
    }

    @Test
    void assembleForTrajectories_shouldThrowExceptionWhenUnitCountIsZero() {
        // given
        var capacityTrajectory = TrajectoryEntity.builder()
                .fileName("capacity_null.xlsx")
                .type("THERMAL_CAPACITY")
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder()
                                .area("FR")
                                .build(),
                        cap(gasRef, CategoryEnum.NUMBER, 0.0, true).toBuilder()
                                .area("FR")
                                .build()
                ))
                .build();
        for (var cap : capacityTrajectory.getThermalClusterCapacities()) {
            cap.setTrajectory(capacityTrajectory);
        }

        var study = StudyEntity.builder().trajectories(Set.of(capacityTrajectory)).build();

        // when & then
        var exception = assertThrows(BusinessException.class, () -> service.assembleThermalForTrajectories(study));

        assertThat(exception.getMessage()).contains("Failed to generate study. unit count must not be zero for thermal cluster");
        assertThat(exception.getErrorMessageArguments()).contains(gasRef.getName(), "capacity_null.xlsx");
    }

    @Test
    void assembleThermalMeProperties_nullTrajectoryOrNullEntities_returnsEmptyMap() {
        assertThat(service.assembleThermalMeProperties(null)).isEmpty();
        assertThat(service.assembleThermalMeProperties(TrajectoryEntity.builder().build())).isEmpty();
    }

    @Test
    void assembleThermalMeProperties_hourlyModulationFiles_groupsAndCallsService() throws IOException {
        String trajectoryFileName = "traj_me_2025";
        Path baseDir = tempDir.resolve("nas/trajectories/thermal_me");
        Path mcDir = baseDir.resolve("marginal_cost_modulation");
        Path cmDir = baseDir.resolve("capacity_modulation");
        Files.createDirectories(mcDir);
        Files.createDirectories(cmDir);

        Path mcFile = mcDir.resolve("marginal_cost_modulation_" + trajectoryFileName + ".xlsx");
        Path cmFile = cmDir.resolve("capacity_modulation_" + trajectoryFileName + ".xlsx");
        Files.createFile(mcFile);
        Files.createFile(cmFile);

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.resolve("nas").toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getThermalMeDirectory()).thenReturn("thermal_me");
        when(antaresDataManagerProperties.getThermalMeMarginalCostModulationDirectory()).thenReturn("marginal_cost_modulation");
        when(antaresDataManagerProperties.getThermalMeCapacityModulationDirectory()).thenReturn("capacity_modulation");

        ThermalMeEntity entity1 = ThermalMeEntity.builder()
                .node("FR")
                .clusterName("gas_1")
                .groupName("GAS")
                .enabled(true)
                .marginalCostTimestep("hourly")
                .cmTimestep("annual")
                .mrTimestep("annual")
                .marketBidCostTimestep("annual")
                .build();

        ThermalMeEntity entity2 = ThermalMeEntity.builder()
                .node("FR")
                .clusterName("gas_2")
                .groupName("GAS")
                .enabled(true)
                .marginalCostTimestep("hourly")
                .cmTimestep("hourly")
                .mrTimestep("annual")
                .marketBidCostTimestep("annual")
                .build();

        TrajectoryEntity trajectoryEntity = TrajectoryEntity.builder()
                .fileName(trajectoryFileName)
                .horizon("2025")
                .thermalMeEntities(List.of(entity1, entity2))
                .build();

        when(paramModulationService.createThermalMeModulationArrowFile("2025", List.of("FR_gas_1", "FR_gas_2"), mcFile, trajectoryFileName))
                .thenReturn(Map.of(
                        "FR_gas_1", List.of("arrow_mc_1.arrow"),
                        "FR_gas_2", List.of("arrow_mc_2.arrow")
                ));

        when(paramModulationService.createThermalMeModulationArrowFile("2025", List.of("FR_gas_2"), cmFile, trajectoryFileName))
                .thenReturn(Map.of(
                        "FR_gas_2", List.of("arrow_cm_2.arrow")
                ));

        Map<AreaClusterKey, ThermalMEClusterGenerationDto> result = service.assembleThermalMeProperties(trajectoryEntity);

        assertThat(result).hasSize(2).containsKey(AreaClusterKey.of("FR", "gas_1")).containsKey(AreaClusterKey.of("FR", "gas_2"));

        ThermalMEClusterGenerationDto dto1 = result.get(AreaClusterKey.of("FR", "gas_1"));
        assertThat(dto1.getTsList()).containsExactly("arrow_mc_1.arrow");

        ThermalMEClusterGenerationDto dto2 = result.get(AreaClusterKey.of("FR", "gas_2"));
        assertThat(dto2.getTsList()).containsExactly("arrow_mc_2.arrow", "arrow_cm_2.arrow");
    }

    @Test
    void extractCommonParams_skipsNonNullTechnology() {
        // given
        ThermalTechnology tech = ThermalTechnology.builder().name("CCGT").build();
        ThermalClusterRef refWithTech = ThermalClusterRef.builder().name("Gas1").thermalTechnology(tech).build();
        ThermalClusterRef refWithoutTech = ThermalClusterRef.builder().name("Gas1").thermalTechnology(null).build();

        var commonWithTech = params(refWithTech, 0.9, 1, 1, 0.33, 1.0);
        var commonWithoutTech = params(refWithoutTech, 0.40, 3, 2, 0.415, 7.2);

        var commonTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())
                .thermalCommonParameters(List.of(commonWithTech, commonWithoutTech))
                .build();

        var capTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(refWithoutTech, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build(),
                        cap(refWithoutTech, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build()
                ))
                .build();


        // when
        var out = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTraj, commonTraj)).build());

        // then
        var key = AreaClusterRefKey.of("FR", refWithoutTech);
        assertThat(out).containsKey(key);
        var dto = out.get(key);
        // minStablePower should be computed from commonWithoutTech (0.40 * 100 = 40.0), not commonWithTech (0.9 * 100 = 90.0)
        assertThat(dto.getMinStablePower()).isEqualByComparingTo("40.0");
    }

    @Test
    void extractThermalCapacitiesByAreaClusterRef_whenSpecificTrajectoryExists_filtersGlobalCapacitiesForThatTechnologyAndArea() {
        // given
        ThermalTechnology techCcgt = ThermalTechnology.builder().name("CCGT").build();
        ThermalTechnology techNuclear = ThermalTechnology.builder().name("NUCLEAR").build();

        ThermalClusterRef refCcgtGlobal = ThermalClusterRef.builder().name("CCGT_old").thermalTechnology(techCcgt).build();
        ThermalClusterRef refCcgtSpecific = ThermalClusterRef.builder().name("CCGT_new").thermalTechnology(techCcgt).build();
        ThermalClusterRef refNuclear = ThermalClusterRef.builder().name("NUC_1").thermalTechnology(techNuclear).build();
        ThermalClusterRef refCcgtBe = ThermalClusterRef.builder().name("CCGT_BE").thermalTechnology(techCcgt).build();

        // Global capacity trajectory (technology = null) containing:
        // - FR / CCGT (should be filtered out because a specific CCGT trajectory exists for FR)
        // - FR / NUCLEAR (should be kept because no specific NUCLEAR trajectory exists for FR)
        // - BE / CCGT (should be kept because no specific CCGT trajectory exists for BE)
        var globalCapTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .technology(null)
                .area(null)
                .thermalClusterCapacities(List.of(
                        cap(refCcgtGlobal, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build(),
                        cap(refCcgtGlobal, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build(),
                        cap(refNuclear, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build(),
                        cap(refNuclear, CategoryEnum.POWER, 200.0, true).toBuilder().area("FR").build(),
                        cap(refCcgtBe, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("BE").build(),
                        cap(refCcgtBe, CategoryEnum.POWER, 300.0, true).toBuilder().area("BE").build()
                ))
                .build();

        // Specific capacity trajectory for FR with technology "CCGT"
        var specificCapTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .technology("CCGT")
                .area("FR")
                .thermalClusterCapacities(List.of(
                        cap(refCcgtSpecific, CategoryEnum.NUMBER, 2.0, true).toBuilder().area("FR").build(),
                        cap(refCcgtSpecific, CategoryEnum.POWER, 400.0, true).toBuilder().area("FR").build()
                ))
                .build();

        // when
        var result = ThermalPropertiesAssemblerServiceImpl.extractThermalCapacitiesByAreaClusterRef(
                List.of(globalCapTraj, specificCapTraj)
        );

        // then
        // FR - CCGT_old (global) was filtered out
        assertThat(result).doesNotContainKey(AreaClusterRefKey.of("FR", refCcgtGlobal))
        // FR - CCGT_new (specific) was kept
        .containsKey(AreaClusterRefKey.of("FR", refCcgtSpecific))
        // FR - NUC_1 (global, but technology NUCLEAR has no specific trajectory) was kept
        .containsKey(AreaClusterRefKey.of("FR", refNuclear))
        // BE - CCGT_BE (global, area BE has no specific trajectory) was kept
        .containsKey(AreaClusterRefKey.of("BE", refCcgtBe));
    }

    @Test
    void extractThermalCapacitiesByAreaClusterRef_whenOnlyGlobalTrajectories_keepsAllCapacities() {
        // given
        ThermalTechnology techCcgt = ThermalTechnology.builder().name("CCGT").build();
        ThermalClusterRef refCcgt = ThermalClusterRef.builder().name("CCGT_1").thermalTechnology(techCcgt).build();

        var globalCapTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .technology(null)
                .thermalClusterCapacities(List.of(
                        cap(refCcgt, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build(),
                        cap(refCcgt, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build()
                ))
                .build();

        // when
        var result = ThermalPropertiesAssemblerServiceImpl.extractThermalCapacitiesByAreaClusterRef(List.of(globalCapTraj));

        // then
        assertThat(result).containsKey(AreaClusterRefKey.of("FR", refCcgt));
        assertThat(result.get(AreaClusterRefKey.of("FR", refCcgt))).hasSize(2);
    }

    @Test
    void assembleForTrajectories_whenStudyIsNull_returnsEmptyMap() {
        assertThat(service.assembleThermalForTrajectories(null)).isEmpty();
    }

    @Test
    void assembleForTrajectories_whenTrajectoriesNull_throwsNPE() {
        StudyEntity study = StudyEntity.builder().trajectories(null).build();
        assertThrows(NullPointerException.class, () -> service.assembleThermalForTrajectories(study));
    }

    @Test
    void assembleForTrajectories_withModulationParamTsFiles_populatesParamModulationTsList() {
        // given
        var capTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build()
                ))
                .build();

        var study = StudyEntity.builder().trajectories(Set.of(capTraj)).build();

        String matchingFile = "MR_BP23_T2_2022_dsr_AFL_2026-2027_FR_Gas1.csv.uuid.arrow";
        String nonMatchingFile = "MR_BP23_T2_2022_dsr_AFL_2026-2027_BE_Gas1.csv.uuid.arrow";

        when(paramModulationService.createMatrixParamModulationTsFiles(study))
                .thenReturn(List.of(matchingFile, nonMatchingFile));

        // when
        var result = service.assembleThermalForTrajectories(study);

        // then
        var key = AreaClusterRefKey.of("FR", gasRef);
        assertThat(result).containsKey(key);
        assertThat(result.get(key).getParamModulationTsList()).containsExactly(matchingFile);
    }

    @Test
    void assembleForTrajectories_withEconomicEnerContentMwhtGj_setsTrajectory() {
        // given
        var capTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, true).toBuilder().area("FR").build()
                ))
                .build();

        var enerContentMwht = ThermalEconomicEnerContentEntity.builder()
                .unit("mwht/gj")
                .build();
        var enerContentOther = ThermalEconomicEnerContentEntity.builder()
                .unit("other")
                .build();

        var econTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_PARAMETER.name())
                .thermalEconomicEnerContents(List.of(enerContentOther, enerContentMwht))
                .build();
        enerContentMwht.setTrajectory(econTraj);

        var study = StudyEntity.builder().trajectories(Set.of(capTraj, econTraj)).build();

        // when
        var result = service.assembleThermalForTrajectories(study);

        // then
        assertThat(result).containsKey(AreaClusterRefKey.of("FR", gasRef));
        assertThat(enerContentMwht.getTrajectory()).isSameAs(econTraj);
    }

    @Test
    void assembleThermalMeProperties_whenIOExceptionThrown_throwsTechnicalException() throws IOException {
        String trajectoryFileName = "traj_me_ioe";
        Path baseDir = tempDir.resolve("nas/trajectories/thermal_me");
        Path mcDir = baseDir.resolve("marginal_cost_modulation");
        Files.createDirectories(mcDir);

        Path mcFile = mcDir.resolve("marginal_cost_modulation_" + trajectoryFileName + ".xlsx");
        Files.createFile(mcFile);

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.resolve("nas").toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getThermalMeDirectory()).thenReturn("thermal_me");
        when(antaresDataManagerProperties.getThermalMeMarginalCostModulationDirectory()).thenReturn("marginal_cost_modulation");

        ThermalMeEntity entity = ThermalMeEntity.builder()
                .node("FR")
                .clusterName("gas_1")
                .groupName("GAS")
                .enabled(true)
                .marginalCostTimestep("hourly")
                .build();

        TrajectoryEntity trajectoryEntity = TrajectoryEntity.builder()
                .fileName(trajectoryFileName)
                .horizon("2025-2026")
                .thermalMeEntities(List.of(entity))
                .build();

        when(paramModulationService.createThermalMeModulationArrowFile(eq("2026"), any(), eq(mcFile), eq(trajectoryFileName)))
                .thenThrow(new IOException("Simulated disk error"));

        TechnicalException ex = assertThrows(TechnicalException.class, () -> service.assembleThermalMeProperties(trajectoryEntity));
        assertThat(ex.getMessage()).isEqualTo("Failed to create thermal ME modulation arrow files");
    }

    @Test
    void assembleThermalMeProperties_marketBidAndMustRunModulationFiles() throws IOException {
        String trajectoryFileName = "traj_me_all";
        Path baseDir = tempDir.resolve("nas/trajectories/thermal_me");
        Path bidDir = baseDir.resolve("market_bid_cost_modulation");
        Path mrDir = baseDir.resolve("must_run_modulation");
        Files.createDirectories(bidDir);
        Files.createDirectories(mrDir);

        Path bidFile = bidDir.resolve("market_bid_cost_modulation_" + trajectoryFileName + ".xlsx");
        Path mrFile = mrDir.resolve("must_run_modulation_" + trajectoryFileName + ".xlsx");
        Files.createFile(bidFile);
        Files.createFile(mrFile);

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.resolve("nas").toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getThermalMeDirectory()).thenReturn("thermal_me");
        when(antaresDataManagerProperties.getThermalMeMarketBidCostModulationDirectory()).thenReturn("market_bid_cost_modulation");
        when(antaresDataManagerProperties.getThermalMeMustRunModulationDirectory()).thenReturn("must_run_modulation");

        ThermalMeEntity entity = ThermalMeEntity.builder()
                .node("FR")
                .clusterName("gas_bid")
                .groupName("GAS")
                .enabled(true)
                .marginalCostTimestep("annual")
                .cmTimestep("annual")
                .marketBidCostTimestep("hourly")
                .mrTimestep("hourly")
                .build();

        TrajectoryEntity trajectoryEntity = TrajectoryEntity.builder()
                .fileName(trajectoryFileName)
                .horizon("2028")
                .thermalMeEntities(List.of(entity))
                .build();

        when(paramModulationService.createThermalMeModulationArrowFile("2028", List.of("FR_gas_bid"), bidFile, trajectoryFileName))
                .thenReturn(Map.of("FR_gas_bid", List.of("arrow_bid.arrow")));
        when(paramModulationService.createThermalMeModulationArrowFile("2028", List.of("FR_gas_bid"), mrFile, trajectoryFileName))
                .thenReturn(Map.of("FR_gas_bid", List.of("arrow_mr.arrow")));

        Map<AreaClusterKey, ThermalMEClusterGenerationDto> result = service.assembleThermalMeProperties(trajectoryEntity);

        assertThat(result).containsKey(AreaClusterKey.of("FR", "gas_bid"));
        assertThat(result.get(AreaClusterKey.of("FR", "gas_bid")).getTsList()).containsExactly("arrow_bid.arrow", "arrow_mr.arrow");
    }

    @Test
    void extractModulationParamTsFilesByAreaClusterRefKey_whenThermalClusterRefNull_usesNullSegment() {
        AreaClusterRefKey keyWithNullRef = AreaClusterRefKey.of("FR", null);
        List<String> files = List.of(
                "modulation_FR_null.csv.arrow",
                "modulation_FR_gas.csv.arrow"
        );

        List<String> matched = ThermalPropertiesAssemblerServiceImpl.extractModulationParamTsFilesByAreaClusterRefKey(files, keyWithNullRef);
        assertThat(matched).containsExactly("modulation_FR_null.csv.arrow");
    }

    @Test
    void extractThermalCapacitiesByAreaClusterRef_whenListNullOrEmpty_returnsEmptyMap() {
        assertThat(ThermalPropertiesAssemblerServiceImpl.extractThermalCapacitiesByAreaClusterRef(null)).isEmpty();
        assertThat(ThermalPropertiesAssemblerServiceImpl.extractThermalCapacitiesByAreaClusterRef(List.of())).isEmpty();
    }

    @Test
    void extractThermalCapacitiesByAreaClusterRef_handlesBlankAndNullAreasAndTechnologies() {
        ThermalTechnology tech = ThermalTechnology.builder().name("CCGT").build();
        ThermalClusterRef ref = ThermalClusterRef.builder().name("CCGT").thermalTechnology(tech).build();

        var trajBlankTech = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .technology("   ")
                .area("   ")
                .thermalClusterCapacities(List.of(
                        cap(ref, CategoryEnum.NUMBER, 1.0, true).toBuilder().area("FR").build()
                ))
                .build();

        var trajNullCapacities = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .technology("CCGT")
                .thermalClusterCapacities(null)
                .build();

        var result = ThermalPropertiesAssemblerServiceImpl.extractThermalCapacitiesByAreaClusterRef(
                Arrays.asList(trajBlankTech, trajNullCapacities, null)
        );

        assertThat(result).containsKey(AreaClusterRefKey.of("FR", ref));
    }

    @Test
    void buildFromClusterCapacity_whenNoPowerCategory_enabledIsFalseAndNominalCapacityNull() {
        // given
        var capTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 2.0, true).toBuilder().area("FR").build()
                ))
                .build();


        // when
        var result = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTraj)).build());

        // then
        var key = AreaClusterRefKey.of("FR", gasRef);
        assertThat(result).containsKey(key);
        assertThat(result.get(key).getNominalCapacity()).isNull();
        assertThat(result.get(key).getEnabled()).isFalse();
        assertThat(result.get(key).getUnitCount()).isEqualTo(2);
    }

    @Test
    void buildFromClusterCapacity_whenToUseIsFalse_enabledIsFalse() {
        // given
        var capTraj = TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_CAPACITY.name())
                .thermalClusterCapacities(List.of(
                        cap(gasRef, CategoryEnum.NUMBER, 1.0, false).toBuilder().area("FR").build(),
                        cap(gasRef, CategoryEnum.POWER, 100.0, false).toBuilder().area("FR").build()
                ))
                .build();


        // when
        var result = service.assembleThermalForTrajectories(StudyEntity.builder().trajectories(Set.of(capTraj)).build());

        // then
        var key = AreaClusterRefKey.of("FR", gasRef);
        assertThat(result).containsKey(key);
        assertThat(result.get(key).getEnabled()).isFalse();
    }
}
