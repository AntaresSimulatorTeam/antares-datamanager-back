package com.rte_france.antares.datamanager_back.service.p2g.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.P2gGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.ResClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.ResClusterPropertiesDto;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.P2GCapacityRepository;
import com.rte_france.antares.datamanager_back.repository.P2GCostRepository;
import com.rte_france.antares.datamanager_back.repository.P2GParametersRepository;
import com.rte_france.antares.datamanager_back.repository.model.AreaEntity;
import com.rte_france.antares.datamanager_back.repository.model.StudyEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GCapacityEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GCostEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GParametersEntity;
import com.rte_france.antares.datamanager_back.service.adequacy.AdequacySettingsAssemblerService;
import com.rte_france.antares.datamanager_back.service.adequacy.impl.AdequacySettingsAssemblerServiceImpl;
import com.rte_france.antares.datamanager_back.service.common.impl.NasFileService;
import com.rte_france.antares.datamanager_back.service.res.ResGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesMatrix;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesMatrixColumn;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class P2gGenerationAssemblerServiceImplTest {

    @Mock private P2GCapacityRepository p2gCapacityRepository;
    @Mock private P2GCostRepository p2gCostRepository;
    @Mock private P2GParametersRepository p2gParametersRepository;
    @Mock private AreaRepository areaRepository;
    @Mock private ResGenerationAssemblerService resGenerationAssemblerService;
    @Mock private AdequacySettingsAssemblerService adequacySettingsAssemblerService;
    @Mock private NasFileService nasFileService;
    @Mock private AntaresDataManagerProperties properties;
    @Mock private TimeSeriesReader timeSeriesReader;

    private P2gGenerationAssemblerServiceImpl assembler;
    private final ObjectMapper mapper = new ObjectMapper();

    private static final Integer TRAJECTORY_ID = 1;
    private static final Integer STUDY_ID = 10;
    private final StudyEntity study = StudyEntity.builder().id(STUDY_ID).horizon("2026-2027").build();
    private final TrajectoryEntity capacityCostTrajectory = trajectory(TRAJECTORY_ID, "P2G_traj");
    private final TrajectoryEntity marketModulationTrajectory = trajectory(2, "FE60_liv_same");

    @BeforeEach
    void setUp() throws IOException {
        assembler = new P2gGenerationAssemblerServiceImpl(
                p2gCapacityRepository, p2gCostRepository, p2gParametersRepository, areaRepository, resGenerationAssemblerService,
                adequacySettingsAssemblerService, nasFileService, properties, timeSeriesReader);

        when(areaRepository.findAllByStudyId(STUDY_ID, TrajectoryType.AREA.name())).thenReturn(List.of(
                AreaEntity.builder().name("AT").build(),
                AreaEntity.builder().name("BE").build()
        ));
        lenient().doAnswer(inv -> new AdequacySettingsAssemblerServiceImpl()
                        .resolveMode(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2)))
                .when(adequacySettingsAssemblerService).resolveMode(any(), any(), any());

        when(properties.getNasDirectory()).thenReturn("/nas");
        when(properties.getTrajectoryFilePath()).thenReturn("input");
        when(properties.getP2gMarketModulationDirectory()).thenReturn("thermal/economic parameters/market_bid_marg_cost_modulation");
        when(properties.getThermalMeModulationOutputDirectory()).thenReturn("output/thermal_me");

        TimeSeriesMatrix modulationMatrix = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("H2", new double[]{0.67, 0.67}),
                new TimeSeriesMatrixColumn("Gaz", new double[]{0.81, 0.81})
        ));
        when(timeSeriesReader.readColumnFromCsv(any(), anyList())).thenReturn(modulationMatrix);
        when(nasFileService.saveMatrixToNas(eq(modulationMatrix), any(), any())).thenReturn("MB_MC_modulation_FE60_liv_same_2027.arrow");

        when(p2gCapacityRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                capacity("AT", 2.0, 100.0, 90.0, 50.0, 30.0, 20.0),
                capacity("BE", 1.0, 40.0, 35.0, null, 10.0, null)
        ));
        when(p2gCostRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                cost("Base", "H2", 78.0),
                cost("Marginal", "Gaz", 78.0),
                cost("Methanation", "H2", 78.0),
                cost("Asservi", "H2", 78.0)
        ));
        when(p2gParametersRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                P2GParametersEntity.builder().fcElectrolyseur(0.5).facteurSurdimensionEnr(1.2).partPvMix(0.9).build()
        ));
        when(resGenerationAssemblerService.assembleResProperties(study)).thenReturn(Map.of(
                AreaKey.of("AT"), Map.of(
                        "solar", new ResClusterGenerationDto(new ResClusterPropertiesDto(10.0, "solar_pv"), List.of(), null),
                        "wind", new ResClusterGenerationDto(new ResClusterPropertiesDto(10.0, "wind_onshore"), List.of(), null)
                )
        ));
    }

    @Test
    void assembleP2g_happyPath_shouldBuildCorrectDto() {
        P2gGenerationDTO dto = assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory);

        assertThat(dto.marketModulation()).isEqualTo("MB_MC_modulation_FE60_liv_same_2027.arrow");
        assertBaseCluster(dto);
        assertMargCluster(dto);
        assertMethanationCluster(dto);
        assertAsserviCluster(dto);
    }

    @Test
    void assembleP2g_shouldExcludeAreasOutsideStudyFromAllClustersAndResValidation() throws Exception {
        when(p2gCapacityRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                capacity("AT", 2.0, 100.0, 90.0, 50.0, 30.0, 20.0),
                capacity("FR", 1.0, 40.0, 35.0, 15.0, 10.0, 5.0)
        ));

        P2gGenerationDTO dto = assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory);

        assertThat(dto.base().properties().nominalCapacity()).isEqualTo(100.0);
        assertThat(dto.marg().properties().nominalCapacity()).isEqualTo(50.0);
        assertThat(dto.methanation().properties().nominalCapacity()).isEqualTo(30.0);
        assertThat(dto.asservi().properties().nominalCapacity()).isEqualTo(20.0);
        for (var cluster : List.of(dto.base(), dto.marg(), dto.methanation(), dto.asservi())) {
            assertThat(cluster.links()).containsOnlyKeys("AT");
        }
        JsonNode json = mapper.readTree(mapper.writeValueAsString(dto));
        for (String cluster : List.of("base", "marg", "methanation", "asservi")) {
            assertThat(json.path(cluster).path("links").has("FR")).isFalse();
            assertThat(json.path(cluster).path("links").has("AT")).isTrue();
        }
        verify(areaRepository).findAllByStudyId(STUDY_ID, TrajectoryType.AREA.name());
    }

    @Test
    void assembleP2g_shouldMatchAreaNamesIgnoringCaseAndPreserveLinkName() {
        when(areaRepository.findAllByStudyId(STUDY_ID, TrajectoryType.AREA.name())).thenReturn(List.of(
                AreaEntity.builder().name("at").build()
        ));
        when(p2gCapacityRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                capacity("At", 2.0, 100.0, 90.0, 50.0, 30.0, 20.0)
        ));

        P2gGenerationDTO dto = assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory);

        for (var cluster : List.of(dto.base(), dto.marg(), dto.methanation(), dto.asservi())) {
            assertThat(cluster.links()).containsOnlyKeys("At");
        }
    }

    @Test
    void assembleP2g_shouldOmitAllClustersWhenNoCapacityAreaBelongsToStudy() throws Exception {
        when(areaRepository.findAllByStudyId(STUDY_ID, TrajectoryType.AREA.name())).thenReturn(List.of(
                AreaEntity.builder().name("DEKF").build()
        ));

        P2gGenerationDTO dto = assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory);

        JsonNode json = mapper.readTree(mapper.writeValueAsString(dto));
        assertThat(json.size()).isEqualTo(1);
        assertThat(json.path("market_modulation").asText()).isEqualTo("MB_MC_modulation_FE60_liv_same_2027.arrow");
        verifyNoInteractions(resGenerationAssemblerService);
    }

    @Test
    void assembleP2g_shouldRetainZeroCapacityClustersAndDekfLinkInJson() throws Exception {
        when(areaRepository.findAllByStudyId(STUDY_ID, TrajectoryType.AREA.name())).thenReturn(List.of(
                AreaEntity.builder().name("DEKF").build()
        ));
        when(p2gCapacityRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                capacity("DEKF", 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
                capacity("AT", 2.0, 100.0, 90.0, 50.0, 30.0, 20.0)
        ));
        when(resGenerationAssemblerService.assembleResProperties(study)).thenReturn(Map.of(
                AreaKey.of("DEKF"), Map.of(
                        "solar", new ResClusterGenerationDto(new ResClusterPropertiesDto(10.0, "solar_pv"), List.of(), null),
                        "wind", new ResClusterGenerationDto(new ResClusterPropertiesDto(10.0, "wind_onshore"), List.of(), null)
                )
        ));

        P2gGenerationDTO dto = assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory);

        for (var cluster : List.of(dto.base(), dto.marg(), dto.methanation(), dto.asservi())) {
            assertThat(cluster.properties().nominalCapacity()).isZero();
            assertThat(cluster.links()).containsOnlyKeys("DEKF");
        }
        JsonNode json = mapper.readTree(mapper.writeValueAsString(dto));
        for (String cluster : List.of("base", "marg", "methanation", "asservi")) {
            JsonNode link = json.path(cluster).path("links").path("DEKF");
            assertThat(link.has("capacity")).isTrue();
            assertThat(link.path("capacity").doubleValue()).isZero();
        }
        JsonNode baseLink = json.path("base").path("links").path("DEKF");
        assertThat(baseLink.size()).isEqualTo(2);
        assertThat(baseLink.has("capacity")).isTrue();
        assertThat(baseLink.has("fatal_band")).isTrue();
        assertThat(baseLink.path("fatal_band").doubleValue()).isZero();
    }

    @Test
    void assembleP2g_shouldNotConvertNullCapacitiesToZeroInJson() throws Exception {
        when(p2gCapacityRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                capacity("AT", 0.0, 0.0, 0.0, null, null, null),
                capacity("BE", null, null, null, null, null, null)
        ));

        P2gGenerationDTO dto = assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory);

        JsonNode json = mapper.readTree(mapper.writeValueAsString(dto));
        assertThat(json.path("base").path("links").has("AT")).isTrue();
        assertThat(json.path("base").path("links").has("BE")).isFalse();
        assertThat(json.has("marg")).isFalse();
        assertThat(json.has("methanation")).isFalse();
        assertThat(json.has("asservi")).isFalse();
        verifyNoInteractions(resGenerationAssemblerService);
    }

    private static void assertBaseCluster(P2gGenerationDTO dto) {
        assertThat(dto.base().properties().nominalCapacity()).isEqualTo(140.0);
        assertThat(dto.base().properties().cost()).isEqualTo(78.0);
        assertThat(dto.base().properties().adequacyPatchMode()).isNull();
        assertThat(dto.base().modulation()).isEqualTo("H2");
        assertThat(dto.base().links()).hasSize(2);
        assertThat(dto.base().links().get("AT").capacity()).isEqualTo(90.0);
        assertThat(dto.base().links().get("AT").fatalBand()).isEqualTo(2.0);
        assertThat(dto.base().links().get("BE").capacity()).isEqualTo(35.0);
        assertThat(dto.base().links().get("BE").fatalBand()).isEqualTo(1.0);
        assertThat(dto.base().parameters()).isNull();
    }

    private static void assertMargCluster(P2gGenerationDTO dto) {
        assertThat(dto.marg().properties().nominalCapacity()).isEqualTo(50.0);
        assertThat(dto.marg().properties().adequacyPatchMode()).isNull();
        assertThat(dto.marg().modulation()).isEqualTo("Gaz");
        assertThat(dto.marg().links()).hasSize(1);
        assertThat(dto.marg().links().get("AT").capacity()).isEqualTo(50.0);
        assertThat(dto.marg().links()).doesNotContainKey("BE");
    }

    private static void assertMethanationCluster(P2gGenerationDTO dto) {
        assertThat(dto.methanation().properties().nominalCapacity()).isEqualTo(40.0);
        assertThat(dto.methanation().properties().adequacyPatchMode()).isNull();
        assertThat(dto.methanation().modulation()).isEqualTo("H2");
        assertThat(dto.methanation().links()).hasSize(2);
    }

    private static void assertAsserviCluster(P2gGenerationDTO dto) {
        assertThat(dto.asservi().properties().nominalCapacity()).isEqualTo(20.0);
        assertThat(dto.asservi().properties().adequacyPatchMode()).isNull();
        assertThat(dto.asservi().modulation()).isEqualTo("H2");
        assertThat(dto.asservi().links()).hasSize(1);
        assertThat(dto.asservi().links()).doesNotContainKey("BE");
        assertThat(dto.asservi().parameters().fcElectrolyseur()).isEqualTo(0.5);
        assertThat(dto.asservi().parameters().facteurSurdimensionEnr()).isEqualTo(1.2);
        assertThat(dto.asservi().links().get("AT").partPvMix()).isEqualTo(0.9);
    }

    @Test
    void assembleP2g_shouldNotCreateCluster_whenCapacityColumnIsAllNull() {
        when(p2gCapacityRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                capacity("AT", null, 100.0, 90.0, null, null, null),
                capacity("BE", null, 40.0, 35.0, null, null, null)
        ));

        P2gGenerationDTO dto = assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory);

        assertThat(dto.base()).isNotNull();
        assertThat(dto.marg()).isNull();
        assertThat(dto.methanation()).isNull();
        assertThat(dto.asservi()).isNull();
    }

    @Test
    void assembleP2g_shouldCreateLinkWithZeroCapacity() {
        when(p2gCapacityRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                capacity("AT", 2.0, 100.0, 90.0, 0.0, 30.0, 20.0),
                capacity("BE", 1.0, 40.0, 35.0, null, 10.0, null)
        ));

        P2gGenerationDTO dto = assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory);

        // Marg cluster should exist (AT has 0.0 value)
        assertThat(dto.marg()).isNotNull();
        // Only AT link should be present (BE has null margCapacity)
        assertThat(dto.marg().links()).hasSize(1);
        assertThat(dto.marg().links().get("AT").capacity()).isEqualTo(0.0);
        assertThat(dto.marg().links().get("BE")).isNull();
        // Nominal capacity includes the 0.0 from AT
        assertThat(dto.marg().properties().nominalCapacity()).isEqualTo(0.0);
    }

    @Test
    void assembleP2g_shouldSetAdequacyPatchMode_whenAdequacyTrajectoryLinkedAndZonesConfigured() {
        TrajectoryEntity adequacyTrajectory = trajectory(3, "adequacy_traj");
        when(adequacySettingsAssemblerService.findAdequacyTrajectory(study)).thenReturn(Optional.of(adequacyTrajectory));
        when(adequacySettingsAssemblerService.assembleAdequacyModeByArea(study)).thenReturn(Map.of(
                AreaKey.of("z_p2g_base"), "inside",
                AreaKey.of("z_p2g_marg"), "outside",
                AreaKey.of("z_p2g_methanation"), "virtual",
                AreaKey.of("z_p2g_asservi"), "inside"
        ));

        P2gGenerationDTO dto = assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory);

        assertThat(dto.base().properties().adequacyPatchMode()).isEqualTo("inside");
        assertThat(dto.marg().properties().adequacyPatchMode()).isEqualTo("outside");
        assertThat(dto.methanation().properties().adequacyPatchMode()).isEqualTo("virtual");
        assertThat(dto.asservi().properties().adequacyPatchMode()).isEqualTo("inside");
    }

    @Test
    void assembleP2g_shouldThrowBusinessException_whenAdequacyTrajectoryLinkedButZoneMissing() {
        TrajectoryEntity adequacyTrajectory = trajectory(3, "adequacy_traj");
        when(adequacySettingsAssemblerService.findAdequacyTrajectory(study)).thenReturn(Optional.of(adequacyTrajectory));
        when(adequacySettingsAssemblerService.assembleAdequacyModeByArea(study)).thenReturn(Map.of(
                AreaKey.of("z_p2g_marg"), "outside",
                AreaKey.of("z_p2g_methanation"), "virtual",
                AreaKey.of("z_p2g_asservi"), "inside"
        ));

        assertThatThrownBy(() -> assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getMessage()).contains("Area: {0} is not present in the list of areas for adequacy configuration");
                    assertThat(be.getErrorMessageArguments()).containsExactly("z_p2g_base", "adequacy_traj");
                });
    }

    @Test
    void assembleP2g_shouldThrowBusinessException_whenMarketModulationTrajectoryMissing() {
        assertThatThrownBy(() -> assembler.assembleP2g(study, capacityCostTrajectory, null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void assembleP2g_shouldThrowBusinessException_whenAsserviAreaHasNeitherSolarPvNorWindOnshore() {
        when(resGenerationAssemblerService.assembleResProperties(study)).thenReturn(Map.of(
                AreaKey.of("AT"), Map.of("solar", new ResClusterGenerationDto(new ResClusterPropertiesDto(0.0, "solar_pv"), List.of(), null))
        ));

        assertThatThrownBy(() -> assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getMessage()).isEqualTo("Impossible to allocate Part_PV_mix for area {0} because it includes neither onshore wind nor solar PV");
                    assertThat(be.getErrorMessageArguments()).containsExactly("AT");
                });
    }

    @ParameterizedTest(name = "solar_pv={0} MW, wind_onshore={1} MW -> part_pv_mix={2}")
    @CsvSource({
            "10.0,    , 1.0",
            "    , 10.0, 0.0",
            " 0.0, 10.0, 0.0"
    })
    void assembleP2g_shouldGiveWholeAsserviShareToTheOnlyInstalledTechnology(Double solarPv, Double windOnshore, double expected) {
        Map<String, ResClusterGenerationDto> resProps = new HashMap<>();
        if (solarPv != null) {
            resProps.put("solar", new ResClusterGenerationDto(new ResClusterPropertiesDto(solarPv, "solar_pv"), List.of(), null));
        }
        if (windOnshore != null) {
            resProps.put("wind", new ResClusterGenerationDto(new ResClusterPropertiesDto(windOnshore, "wind_onshore"), List.of(), null));
        }
        when(resGenerationAssemblerService.assembleResProperties(study)).thenReturn(Map.of(AreaKey.of("AT"), resProps));

        P2gGenerationDTO dto = assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory);

        assertThat(dto.asservi().links().get("AT").partPvMix()).isEqualTo(expected);
    }

    @Test
    void assembleP2g_shouldThrowTechnicalException_whenCostEntryMissingForType() {
        when(p2gCostRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                cost("Marginal", "Gaz", 78.0),
                cost("Methanation", "H2", 78.0),
                cost("Asservi", "H2", 78.0)
        ));

        assertThatThrownBy(() -> assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory))
                .isInstanceOf(TechnicalException.class)
                .satisfies(ex -> {
                    TechnicalException te = (TechnicalException) ex;
                    assertThat(te.getMessage()).contains("Missing P2G cost entry for type {0} in trajectory {1}");
                    assertThat(te.getErrorMessageArguments()).containsExactly("Base", "P2G_traj");
                });
    }

    @Test
    void assembleP2g_shouldThrowTechnicalException_whenDuplicateCostEntryForType() {
        when(p2gCostRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                cost("Base", "H2", 78.0),
                cost("Base", "H2", 80.0),
                cost("Marginal", "Gaz", 78.0),
                cost("Methanation", "H2", 78.0),
                cost("Asservi", "H2", 78.0)
        ));

        assertThatThrownBy(() -> assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory))
                .isInstanceOf(TechnicalException.class)
                .satisfies(ex -> {
                    TechnicalException te = (TechnicalException) ex;
                    assertThat(te.getMessage()).contains("Duplicate P2G cost entry found for type {0} in trajectory {1}");
                    assertThat(te.getErrorMessageArguments()).containsExactly("Base", "P2G_traj");
                });
    }

    @Test
    void assembleP2g_whenNoModulationSpecified_shouldNotGenerateArrow() {
        when(p2gCostRepository.findByTrajectoryId(TRAJECTORY_ID)).thenReturn(List.of(
                cost("Base", null, 78.0),
                cost("Marginal", "", 78.0),
                cost("Methanation", null, 78.0),
                cost("Asservi", null, 78.0)
        ));

        P2gGenerationDTO dto = assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory);

        assertThat(dto.marketModulation()).isNull();
    }

    @Test
    void assembleP2g_shouldThrowBusinessException_whenModulationColumnNotFound() throws Exception {
        when(timeSeriesReader.readColumnFromCsv(any(), anyList())).thenReturn(new TimeSeriesMatrix(List.of()));

        assertThatThrownBy(() -> assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getMessage()).contains("Column {0} not found in file {1} for P2G market modulation trajectory {2}");
                    assertThat(be.getErrorMessageArguments()).containsExactly("H2, Gaz", "MB_MC_modulation_FE60_liv_same_2027.csv", "FE60_liv_same");
                });
    }

    @Test
    void assembleP2g_shouldThrowTechnicalException_whenTimeSeriesReaderThrowsIOException() throws Exception {
        when(timeSeriesReader.readColumnFromCsv(any(), anyList())).thenThrow(new IOException("Disk error"));

        assertThatThrownBy(() -> assembler.assembleP2g(study, capacityCostTrajectory, marketModulationTrajectory))
                .isInstanceOf(TechnicalException.class)
                .satisfies(ex -> {
                    TechnicalException te = (TechnicalException) ex;
                    assertThat(te.getMessage()).contains("Failed to read and save P2G market modulation matrix");
                });
    }

    private static TrajectoryEntity trajectory(Integer id, String fileName) {
        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setId(id);
        trajectory.setFileName(fileName);
        return trajectory;
    }

    private static P2GCapacityEntity capacity(String area, Double fatalBand, Double baseEff, Double baseCapacity,
                                               Double margCapacity, Double methanationCapacity, Double asserviCapacity) {
        return P2GCapacityEntity.builder()
                .area(area)
                .baseFatalBand(fatalBand)
                .baseEff(baseEff)
                .baseCapacity(baseCapacity)
                .margCapacity(margCapacity)
                .methanationCapacity(methanationCapacity)
                .asserviCapacity(asserviCapacity)
                .build();
    }

    private static P2GCostEntity cost(String type, String modulation, Double costValue) {
        return P2GCostEntity.builder()
                .type(type)
                .modulation(modulation)
                .cost(costValue)
                .build();
    }
}
