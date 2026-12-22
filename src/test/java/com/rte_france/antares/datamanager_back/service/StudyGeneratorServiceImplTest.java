package com.rte_france.antares.datamanager_back.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaClusterKey;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.ResClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.ResClusterPropertiesDto;
import com.rte_france.antares.datamanager_back.dto.ThermalClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.ThermalMEClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.StsGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.P2gGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.P2gClusterGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.P2gPropertiesGenerationDTO;
import com.rte_france.antares.datamanager_back.service.p2g.P2gGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.StudyRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.repository.model.settings.AdequacyModeEntity;
import com.rte_france.antares.datamanager_back.repository.model.settings.AdequacySettingsEntity;
import com.rte_france.antares.datamanager_back.service.common.impl.NasFileService;
import com.rte_france.antares.datamanager_back.service.dsr.DsrGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.service.hydro.HydroGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.service.misc.MiscGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.dto.NuclearBindingConstraintGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.NuclearTalonBindingConstraintGenerationDTO;
import com.rte_france.antares.datamanager_back.service.nuclear.NuclearAvailabilityAssemblerService;
import com.rte_france.antares.datamanager_back.service.nuclear.NuclearAvailabilityAssemblyResult;
import com.rte_france.antares.datamanager_back.service.nuclear.NuclearBindingConstraintAssemblerService;
import com.rte_france.antares.datamanager_back.service.adequacy.AdequacySettingsAssemblerService;
import com.rte_france.antares.datamanager_back.service.adequacy.impl.AdequacySettingsAssemblerServiceImpl;
import com.rte_france.antares.datamanager_back.service.multi_energy.MultiEnergyService;
import com.rte_france.antares.datamanager_back.service.multi_energy.impl.MultiEnergyServiceImpl;
import com.rte_france.antares.datamanager_back.service.study.impl.*;
import com.rte_france.antares.datamanager_back.service.thermal.AreaClusterRefKey;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalPropertiesAssemblerService;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalSpecificFileProcessorService;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.service.sts.StsGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.service.res.ResGenerationAssemblerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StudyGeneratorServiceImplTest {



    @Mock
    private NasFileService nasFileService;

    @Mock
    private UserService userService;
    @Mock
    private WebClient webClient;

    @Mock
    private WebClient.RequestBodyUriSpec requestBodyUriSpec;

    @Mock
    private WebClient.RequestHeadersSpec<?> requestHeadersSpec;

    @Mock
    private WebClient.ResponseSpec responseSpec;

    @Mock
    private AntaresDataManagerProperties antaresDataManagerProperties;

    @Mock
    private StudyRepository studyRepository;

    @Mock
    private TrajectoryRepository trajectoryRepository;

    @InjectMocks
    private StudyGeneratorServiceImpl studyGeneratorService;

    @Mock
    private SettingsToJsonService settingsToJsonService;

    @Mock
    private ScenarioBuilderToJsonService scenarioBuilderToJsonService;

    @Mock
    private MultiEnergyService multiEnergyService;

    @Mock
    private com.rte_france.antares.datamanager_back.service.study.impl.HydroMeToJsonService hydroMeToJsonService;

    @Mock
    private AdequacySettingsToJsonService adequacySettingsToJsonService;

    @Mock
    private LoadToJsonService loadToJsonService;

    @Mock
    private LinksToJsonService linksToJsonService;

    @Mock
    private StsToJsonService stsToJsonService;

    @Mock
    private ThermalToJsonService thermalToJsonService;

    @Mock
    private DsrToJsonService drsToJsonService;

    @Mock
    private MiscToJsonService miscToJsonService;

    @Mock
    private ResToJsonService resToJsonService;

    @Mock
    private HydroToJsonService hydroToJsonService;

    @Mock
    private AdequacySettingsAssemblerService adequacySettingsAssemblerService;

    @Mock
    private ThermalPropertiesAssemblerService thermalPropertiesAssemblerService;

    @Mock
    private StsGenerationAssemblerService stsPropertiesAssemblerService;

    @Mock
    private DsrGenerationAssemblerService dsrGenerationAssemblerService;

    @Mock
    private MiscGenerationAssemblerService miscGenerationAssemblerService;

    @Mock
    private ResGenerationAssemblerService resGenerationAssemblerService;

    @Mock
    private HydroGenerationAssemblerService hydroGenerationAssemblerService;

    @Mock
    private NuclearBindingConstraintAssemblerService nuclearBindingConstraintAssemblerService;

    @Mock
    private NuclearAvailabilityAssemblerService nuclearAvailabilityAssemblerService;

    @Mock
    private P2gGenerationAssemblerService p2gGenerationAssemblerService;

    @Mock
    private ThermalSpecificFileProcessorService thermalSpecificFileProcessorService;

    private final Set<TrajectoryEntity> trajectoryEntityList = new LinkedHashSet<>();

    private StudyEntity studyEntity;

    @BeforeEach
    void setUp() {

        // convert the injected instance into a spy so we can stub/verify its methods
        studyGeneratorService = spy(studyGeneratorService);

        studyEntity = StudyEntity.builder().id(1).name("studyTest").build();
        // Create LinkEntity with data
        LinkEntity linkEntity = LinkEntity.builder().name("FR-DE")
                .winterHpDirectMw(100.0)
                .winterHpIndirectMw(200.0)
                .winterHcDirectMw(300.0)
                .winterHcIndirectMw(400.0)
                .summerHpDirectMw(500.0)
                .summerHpIndirectMw(600.0)
                .summerHcDirectMw(700.0)
                .summerHcIndirectMw(800.0)
                .hurdleCost(0.1)
                .build();

        // Create TrajectoryEntity for links
        TrajectoryEntity trajectoryEntityLinks = TrajectoryEntity.builder().type("LINK").linkEntities(Collections.singletonList(linkEntity)).build();

        // Create AreaEntity and AreaConfigEntity
        AreaEntity areaEntity = AreaEntity.builder().name("DE").build();
        AreaConfigEntity areaConfigEntity = AreaConfigEntity.builder()
                .area(areaEntity)
                .unsuppliedEnergyCost(1000.0)
                .spilledEnergyCost(0.0)
                .build();

        // Create TrajectoryEntity for areas
        TrajectoryEntity trajectoryEntityAreas = TrajectoryEntity.builder().type("AREA").areaConfigEntities(Collections.singletonList(areaConfigEntity)).build();

        // Create Adequacy entities
        AdequacyModeEntity adequacyModeEntityDe = AdequacyModeEntity.builder()
                .area("DE")
                .mode("adequacy_patch")
                .build();
        AdequacyModeEntity adequacyModeEntityAt = AdequacyModeEntity.builder()
                .area("AT")
                .mode("adequacy_patch")
                .build();
        AdequacyModeEntity adequacyModeEntityFr = AdequacyModeEntity.builder()
                .area("FR")
                .mode("adequacy_patch")
                .build();

        AdequacySettingsEntity adequacySettingsEntity = AdequacySettingsEntity.builder()
                .includeAdqPatch(true)
                .priceTakingOrder("DENS")
                .thresholdInitiateCurtailmentSharingRule(0)
                .thresholdDisplayLocalMatchingRuleViolations(0)
                .thresholdCsrVariableBoundsRelaxation(0)
                .build();

        TrajectoryEntity trajectoryEntityAdequacy = TrajectoryEntity.builder()
                .type("ADEQUACY_PATCH")
                .fileName("adequacy_trajectory.xlsx")
                .adequacyModeEntities(List.of(adequacyModeEntityDe, adequacyModeEntityAt, adequacyModeEntityFr))
                .adequacySettingsEntities(Collections.singletonList(adequacySettingsEntity))
                .build();

        // Add trajectories to set
        trajectoryEntityList.add(trajectoryEntityLinks);
        trajectoryEntityList.add(trajectoryEntityAreas);
        trajectoryEntityList.add(trajectoryEntityAdequacy);

        // Create StudyEntity with trajectories
        StudyEntity studyEntity = StudyEntity.builder().name("studyTest").trajectories(trajectoryEntityList).build();

        // Mock studyRepository behavior
        lenient().when(studyRepository.findById(anyInt())).thenReturn(Optional.of(studyEntity));
        // Default STS assembler returns empty map to avoid NPE in tests not focused on STS
        lenient().when(stsPropertiesAssemblerService.assembleStsProperties(any())).thenReturn(Collections.emptyMap());
        //Default DSR assembler returns empty map to avoid NPE in tests not focused on DSR
        lenient().when(dsrGenerationAssemblerService.assembleDsrProperties(any())).thenReturn(Collections.emptyMap());
        lenient().when(resGenerationAssemblerService.assembleResProperties(any())).thenReturn(Collections.emptyMap());
        lenient().when(hydroGenerationAssemblerService.assembleHydroProperties(any())).thenReturn(Collections.emptyMap());
        // Default nuclear availability result is empty to avoid NPE in tests not focused on it
        lenient().when(nuclearAvailabilityAssemblerService.assembleNuclearAvailability(any(), anyMap()))
                .thenReturn(new NuclearAvailabilityAssemblyResult(Map.of(), Map.of()));

        // Delegate Adequacy Settings assembler to real implementation by default
        lenient().doAnswer(inv -> new AdequacySettingsAssemblerServiceImpl().assembleAdequacySettings(inv.getArgument(0)))
                .when(adequacySettingsAssemblerService).assembleAdequacySettings(any());
        lenient().doAnswer(inv -> new AdequacySettingsAssemblerServiceImpl().assembleAdequacyModeByArea(inv.getArgument(0)))
                .when(adequacySettingsAssemblerService).assembleAdequacyModeByArea(any());
        lenient().doAnswer(inv -> new AdequacySettingsAssemblerServiceImpl().findAdequacyTrajectory(inv.getArgument(0)))
                .when(adequacySettingsAssemblerService).findAdequacyTrajectory(any());
        lenient().doAnswer(inv -> new AdequacySettingsAssemblerServiceImpl()
                        .resolveMode(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2)))
                .when(adequacySettingsAssemblerService).resolveMode(any(), any(), any());

        // Delegate Adequacy Settings transformation to real implementation by default
        lenient().doAnswer(inv -> new AdequacySettingsToJsonService().buildAdequacySettingsMap(inv.getArgument(0)))
                .when(adequacySettingsToJsonService).buildAdequacySettingsMap(any());

        // Delegate links building to real implementation by default
        lenient().doAnswer(inv -> {
            new LinksToJsonService().buildLinksDataMap(inv.getArgument(0), inv.getArgument(1), studyEntity);
            return null;
        }).when(linksToJsonService).buildLinksDataMap(any(), any(), any());

        // Delegate STS building to real implementation by default
        lenient().doAnswer(inv -> new StsToJsonService().stsMapGenerator(inv.getArgument(0), inv.getArgument(1)))
                .when(stsToJsonService).stsMapGenerator(any(String.class), anyMap());
        // Delegate Thermal building to real implementation by default
        lenient().doAnswer(inv -> new ThermalToJsonService().thermalsMapGenerator(inv.getArgument(0)))
                .when(thermalToJsonService).thermalsMapGenerator(anyMap());
        lenient().doAnswer(inv -> new ThermalToJsonService().thermalsMapGenerator(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2)))
                .when(thermalToJsonService).thermalsMapGenerator(anyMap(), anyMap(), anyMap());
        lenient().doAnswer(inv -> new ThermalToJsonService().thermalsMeMapGenerator(inv.getArgument(0), inv.getArgument(1)))
                .when(thermalToJsonService).thermalsMeMapGenerator(any(String.class), anyMap());

        lenient().doAnswer(inv -> new DsrToJsonService().buildDsrDataMap(inv.getArgument(0), inv.getArgument(1)))
                .when(drsToJsonService).buildDsrDataMap(any(String.class),anyMap());

        lenient().doAnswer(inv -> new ResToJsonService().buildResDataMap(inv.getArgument(0), inv.getArgument(1)))
                .when(resToJsonService).buildResDataMap(any(String.class), anyMap());

        lenient().doAnswer(inv -> new ResToJsonService().buildResDataMap(inv.getArgument(0), inv.getArgument(1)))
                .when(hydroToJsonService).buildHydroDataMap(any(String.class), anyMap());

        lenient().doAnswer(inv -> {
            StudyEntity study = inv.getArgument(0);
            Object[] args = inv.getArguments();
            List<TrajectoryEntity> trajs = new ArrayList<>();
            for (int i = 1; i < args.length; i++) {
                Object arg = args[i];
                if (arg instanceof TrajectoryEntity[] array) {
                    trajs.addAll(Arrays.asList(array));
                } else if (arg instanceof TrajectoryEntity entity) {
                    trajs.add(entity);
                } else if (arg == null) {
                    trajs.add(null);
                }
            }
return new MultiEnergyServiceImpl(adequacySettingsAssemblerService, stsPropertiesAssemblerService,thermalPropertiesAssemblerService, loadToJsonService, stsToJsonService, thermalToJsonService, hydroMeToJsonService)
                    .buildMultiEnergyMapWithThermalClusterProps(
                            study, inv.getArgument(1), trajs.toArray(new TrajectoryEntity[0]));
        }).when(multiEnergyService).buildMultiEnergyMapWithThermalClusterProps(
                any(), any(), any(TrajectoryEntity[].class));
    }

    @Test
    void testBuildJsonForStudyGenerationResultOK() throws IOException {
        //Given
        ObjectMapper objectMapper = new ObjectMapper();
        Integer studyId = 1;

        // When
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        when(loadToJsonService.getListArrowLoadFilesByAreaFromStudy(any())).thenReturn(Collections.emptyMap());

        studyGeneratorService.buildJsonForStudyGeneration(studyId);

        // Then
        verify(nasFileService).saveFile(eq(studyId + ".json"), any(byte[].class), any(String.class));

        byte[] generatedJson = captureGeneratedJson(studyId);


        Map<String, Object> jsonMap = objectMapper.readValue(generatedJson, new TypeReference<>() {
        });


        assertNotNull(jsonMap);
        assertTrue(jsonMap.containsKey("studyTest"));

        Map<String, Object> studyMap = objectMapper.readValue(objectMapper.writeValueAsString(jsonMap.get("studyTest")), new TypeReference<>() {
        });

        assertNotNull(studyMap);
        assertTrue(studyMap.containsKey("version"));
        assertTrue(studyMap.containsKey("areas"));
        assertTrue(studyMap.containsKey("links"));
        assertEquals("9.3", studyMap.get("version"));
        assertNotNull(studyMap.get("settings"));

        Map<String, Object> adequacySettings = objectMapper.convertValue(studyMap.get("settings"), new TypeReference<>() {});
        Map<String, Object> adequacy = (Map<String, Object>) adequacySettings.get("adequacy");
        assertNotNull(adequacy);
        assertFalse(adequacy.containsKey("redispatch"), "redispatch should not be present in JSON if it is null in entity");

        Map<String, Object> areasMap = objectMapper.convertValue(studyMap.get("areas"), new TypeReference<>() {
        });
        assertNotNull(areasMap);
        assertTrue(areasMap.containsKey("DE"));

        Map<String, Object> deArea = objectMapper.convertValue(areasMap.get("DE"), new TypeReference<>() {});
        Map<String, Object> properties = objectMapper.convertValue(deArea.get("properties"), new TypeReference<>() {});
        assertEquals("1000.0", properties.get("energy_cost_unsupplied"));
        assertEquals("0.0", properties.get("energy_cost_spilled"));

        Map<String, Object> linksMap = objectMapper.convertValue(studyMap.get("links"), new TypeReference<>() {
        });
        assertNotNull(linksMap);
        assertTrue(linksMap.containsKey("FR/DE"));
    }

    @Test
    void testBuildJsonForStudyGenerationDoesNotThrowForPspTrajectories() {
        Integer studyId = 2;
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        TrajectoryEntity pspSeriesTrajectory = TrajectoryEntity.builder().type("HYDRO_PSP_SERIES").fileName("psp_series").build();
        TrajectoryEntity pspParametersTrajectory = TrajectoryEntity.builder().type("HYDRO_PSP_TECHNICAL_PARAMETERS").fileName("psp_params").build();
        StudyEntity pspStudy = StudyEntity.builder().id(studyId).name("studyPsp")
                .trajectories(Set.of(pspSeriesTrajectory, pspParametersTrajectory))
                .build();
        when(studyRepository.findById(studyId)).thenReturn(Optional.of(pspStudy));

        assertDoesNotThrow(() -> studyGeneratorService.buildJsonForStudyGeneration(studyId));
    }

    @ParameterizedTest
    @CsvSource({"true, true, true, true", "false, false, false, false",
            "true, true, false, false", "false, false, true, false",
            "true, false, false, true", "false, true, true, false",
            "true, true, false, true", "false, false, true, true"})
    void buildJsonForStudyGenerationIncludesAreaUi(boolean withCoordinates, boolean withRed,
                                                   boolean withGreen, boolean withBlue) throws IOException {
        AreaEntity area = trajectoryEntityList.stream()
                .filter(trajectory -> "AREA".equals(trajectory.getType()))
                .findFirst().orElseThrow().getAreaConfigEntities().getFirst().getArea();
        if (withCoordinates) {
            area.setX(12.7);
            area.setY(-34.7);
        }
        List<Integer> expectedColors = new ArrayList<>();
        if (withRed) {
            area.setR(255.0);
            expectedColors.add(255);
        }
        if (withGreen) {
            area.setG(128.0);
            expectedColors.add(128);
        }
        if (withBlue) {
            area.setB(0.0);
            expectedColors.add(0);
        }
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");
        when(loadToJsonService.getListArrowLoadFilesByAreaFromStudy(any())).thenReturn(Collections.emptyMap());

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var ui = new ObjectMapper().readTree(captureGeneratedJson(1))
                .path("studyTest").path("areas").path("DE").path("ui");
        assertThat(ui.isObject()).isTrue();
        if (withCoordinates) {
            assertThat(ui.path("x").isInt()).isTrue();
            assertThat(ui.path("x").intValue()).isEqualTo(12);
            assertThat(ui.path("y").isInt()).isTrue();
            assertThat(ui.path("y").intValue()).isEqualTo(-34);
        } else {
            assertThat(ui.has("x")).isFalse();
            assertThat(ui.has("y")).isFalse();
        }
        for (String property : List.of("r", "g", "b")) {
            assertThat(ui.has(property)).isFalse();
        }
        if (withRed && withGreen && withBlue) {
            var colors = ui.path("color_rgb");
            assertThat(colors.isArray()).isTrue();
            assertThat(colors.size()).isEqualTo(expectedColors.size());
            for (int i = 0; i < colors.size(); i++) {
                assertThat(colors.get(i).isInt()).isTrue();
                assertThat(colors.get(i).intValue()).isEqualTo(expectedColors.get(i));
            }
        } else {
            assertThat(ui.has("color_rgb")).isFalse();
        }
    }

    @Test
    void buildJsonForStudyGeneration_withOnlyReservoirLevels_shouldNotIncludeMeHydro() throws Exception {
        TrajectoryEntity reservoirLevels = TrajectoryEntity.builder()
                .type("HYDRO_RESERVOIR_LEVELS_ME")
                .fileName("reservoir_levels").checksum("abc123").build();
        StudyEntity study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(Set.of(reservoirLevels)).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyData = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        assertThat(studyData).doesNotContainKey("ME");
    }

    @Test
    void buildJsonForStudyGeneration_withCapacityAndReservoirLevels_shouldIncludeReservoirTsInMeHydro() throws Exception {
        TrajectoryEntity capacity = TrajectoryEntity.builder()
                .type("HYDRO_CAPACITY_ME").fileName("capacity").build();
        TrajectoryEntity reservoirLevels = TrajectoryEntity.builder()
                .type("HYDRO_RESERVOIR_LEVELS_ME")
                .fileName("reservoir_levels").checksum("abc123").build();
        StudyEntity study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(capacity, reservoirLevels))).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");
        when(hydroMeToJsonService.buildHydroMeMap(capacity, null, reservoirLevels, null, null))
                .thenReturn(Map.of("node_a", Map.of(
                        "properties", Map.of("reservoir_capacity", 5376),
                        "reservoir_ts", "node_a_reservoir_levels_abc123.arrow")));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyData = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> me = mapper.convertValue(studyData.get("ME"), new TypeReference<>() {});
        Map<String, Object> hydro = mapper.convertValue(me.get("hydro_me"), new TypeReference<>() {});
        assertThat(hydro).containsOnlyKeys("node_a")
                .containsEntry("node_a", Map.of(
                        "properties", Map.of("reservoir_capacity", 5376),
                        "reservoir_ts", "node_a_reservoir_levels_abc123.arrow"));
    }

    @Test
    void buildJsonForStudyGeneration_withCapacityAndHydroTimeSeries_shouldIncludeTimeseriesTsInMeHydro() throws Exception {
        TrajectoryEntity capacity = TrajectoryEntity.builder()
                .type("HYDRO_CAPACITY_ME").fileName("capacity").build();
        TrajectoryEntity timeSeries = TrajectoryEntity.builder()
                .type("HYDRO_TIME_SERIES_ME")
                .fileName("hydro_timeseries").checksum("def456").build();
        StudyEntity study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(capacity, timeSeries))).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");
        when(hydroMeToJsonService.buildHydroMeMap(capacity, null, null, timeSeries, null))
                .thenReturn(Map.of("node_a", Map.of(
                        "properties", Map.of("reservoir_capacity", 5376),
                        "timeseries_ts", Map.of(
                                "ror", "node_a_ror.def456.arrow",
                                "mod", "node_a_mod.def456.arrow"))));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyData = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> me = mapper.convertValue(studyData.get("ME"), new TypeReference<>() {});
        Map<String, Object> hydro = mapper.convertValue(me.get("hydro_me"), new TypeReference<>() {});
        assertThat(hydro).containsOnlyKeys("node_a")
                .containsEntry("node_a", Map.of(
                        "properties", Map.of("reservoir_capacity", 5376),
                        "timeseries_ts", Map.of(
                                "ror", "node_a_ror.def456.arrow",
                                "mod", "node_a_mod.def456.arrow")));
    }

    @Test
    void buildJsonForStudyGeneration_withOnlyHydroTimeSeries_shouldNotIncludeMeHydro() throws Exception {
        TrajectoryEntity timeSeries = TrajectoryEntity.builder()
                .type("HYDRO_TIME_SERIES_ME")
                .fileName("hydro_timeseries").checksum("def456").build();
        StudyEntity study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(Set.of(timeSeries)).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyData = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        assertThat(studyData).doesNotContainKey("ME");
    }

    @Test
    void buildJsonForStudyGeneration_withCapacityAndWaterValues_shouldAttachWaterValuesToNode() throws Exception {
        TrajectoryEntity capacity = TrajectoryEntity.builder()
                .type("HYDRO_CAPACITY_ME").fileName("capacity").build();
        TrajectoryEntity waterValues = TrajectoryEntity.builder()
                .type("HYDRO_WATER_VALUES_ME")
                .fileName("water_values").checksum("ghi789").build();
        StudyEntity study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(capacity, waterValues))).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");
        when(hydroMeToJsonService.buildHydroMeMap(capacity, null, null, null, waterValues))
                .thenReturn(Map.of("node_a", Map.of(
                        "properties", Map.of("reservoir_capacity", 5376),
                        "water_values_ts", "node_a_ghi789.arrow")));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyData = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> me = mapper.convertValue(studyData.get("ME"), new TypeReference<>() {});
        Map<String, Object> hydro = mapper.convertValue(me.get("hydro_me"), new TypeReference<>() {});
        assertThat(hydro).containsOnlyKeys("node_a")
                .containsEntry("node_a", Map.of(
                        "properties", Map.of("reservoir_capacity", 5376),
                        "water_values_ts", "node_a_ghi789.arrow"));
    }

    @Test
    void buildJsonForStudyGeneration_withOnlyWaterValues_shouldNotIncludeMeHydro() throws Exception {
        TrajectoryEntity waterValues = TrajectoryEntity.builder()
                .type("HYDRO_WATER_VALUES_ME")
                .fileName("water_values").checksum("ghi789").build();
        StudyEntity study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(Set.of(waterValues)).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyData = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        assertThat(studyData).doesNotContainKey("ME");
    }

    @Test
    void testBuildLinksDataMap() throws IOException {
        ObjectMapper objectMapper = new ObjectMapper();
        Integer studyId = 1;
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        // When
        studyGeneratorService.buildJsonForStudyGeneration(studyId);


        byte[] generatedJson = captureGeneratedJson(studyId);


        Map<String, Object> rootJsonMap = objectMapper.readValue(generatedJson, new TypeReference<>() {
        });


        Map<String, Object> studyData = objectMapper.convertValue(rootJsonMap.get("studyTest"), new TypeReference<>() {
        });
        assertThat(studyData).as("Check that json expected keys").containsKeys("areas", "links", "settings", "version");

        // Extract links data
        Map<String, Object> linksMap = objectMapper.convertValue(studyData.get("links"), new TypeReference<>() {
        });
        assertThat(linksMap).as("Check that the links map contains the link entry").hasSize(1).containsKey("FR/DE");

        // Validate the data for the "FR/DE" link.
        Map<String, Object> linkData = objectMapper.convertValue(linksMap.get("FR/DE"), new TypeReference<>() {
        });
        assertThat(linkData).as("Check that link data contains the correct winter and summer values")
                .containsEntry("winterHpDirectMw", 100.0).containsEntry("winterHpIndirectMw", 200.0)
                .containsEntry("winterHcDirectMw", 300.0).containsEntry("winterHcIndirectMw", 400.0)
                .containsEntry("summerHpDirectMw", 500.0).containsEntry("summerHpIndirectMw", 600.0)
                .containsEntry("summerHcDirectMw", 700.0).containsEntry("summerHcIndirectMw", 800.0)
                .containsEntry("hurdleCost", 0.1);
    }

    private byte[] captureGeneratedJson(Integer studyId) throws IOException {

        ArgumentCaptor<byte[]> captor = ArgumentCaptor.forClass(byte[].class);
        verify(nasFileService).saveFile(eq(studyId + ".json"), captor.capture(), any(String.class));

        return captor.getValue();
    }

    @Test
    void testBuildJsonForStudyGenerationThrowsExceptionWhenIOExceptionOccurs() throws TechnicalException, IOException {
        // Given
        Integer studyId = 1;
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        doThrow(new IOException("IO error")).when(nasFileService).saveFile(eq(studyId + ".json"), any(byte[].class), any(String.class));

        RuntimeException exception = assertThrows(RuntimeException.class, () -> studyGeneratorService.buildJsonForStudyGeneration(studyId));

        assertNotNull(exception);
        assertInstanceOf(TechnicalException.class, exception);
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeLoadFilesByArea_withOthersArea() throws Exception {
        // Prépare un TrajectoryEntity LOAD avec area OTHERS et deux fichiers
        LoadEntity load1 = LoadEntity.builder().fileName("load_fr_2030-2031.txt").build();
        LoadEntity load2 = LoadEntity.builder().fileName("load_de_2030-2031.txt").build();

        TrajectoryEntity loadTrajectory = TrajectoryEntity.builder().type("LOAD").area("OTHERS").build();
        loadTrajectory.addLoadEntity(load1);
        loadTrajectory.addLoadEntity(load2);

        AreaEntity areaEntityFR = AreaEntity.builder().name("FR").build();
        AreaEntity areaEntityDE = AreaEntity.builder().name("DE").build();
        AreaConfigEntity areaConfigFR = AreaConfigEntity.builder().area(areaEntityFR).build();
        AreaConfigEntity areaConfigDE = AreaConfigEntity.builder().area(areaEntityDE).build();

        TrajectoryEntity areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(Arrays.asList(areaConfigFR, areaConfigDE)).build();

        studyEntity.addTrajectoryEntity(loadTrajectory);
        studyEntity.addTrajectoryEntity(areaTrajectory);
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        when(studyRepository.findById(1)).thenReturn(Optional.of(studyEntity));

        when(loadToJsonService.getListArrowLoadFilesByAreaFromStudy(any())).thenReturn(Map.of(
                AreaKey.of("FR"), List.of("load_fr_2030-2031.txt"),
                AreaKey.of("DE"), List.of("load_de_2030-2031.txt")
        ));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        ArgumentCaptor<byte[]> captor = ArgumentCaptor.forClass(byte[].class);
        verify(nasFileService).saveFile(eq("1.json"), captor.capture(), any(String.class));

        ObjectMapper objectMapper = new ObjectMapper();
        Map<String, Object> jsonMap = objectMapper.readValue(captor.getValue(), new TypeReference<>() {
        });
        Map<String, Object> studyMap = objectMapper.convertValue(jsonMap.get("studyTest"), new TypeReference<>() {
        });
        Map<String, Object> areasMap = objectMapper.convertValue(studyMap.get("areas"), new TypeReference<>() {
        });

        // Vérifie que les fichiers LOAD sont bien associés à chaque area
        assertThat(areasMap.get("FR").toString()).contains("load_fr_2030-2031.txt");
        assertThat(areasMap.get("DE").toString()).contains("load_de_2030-2031.txt");
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeLoadFilesByArea_withExplicitArea() throws Exception {
        // Prépare un TrajectoryEntity LOAD avec area explicite
        LoadEntity load1 = LoadEntity.builder().fileName("load_fr_2030-2031.txt").build();

        TrajectoryEntity loadTrajectory = TrajectoryEntity.builder().type("LOAD").area("FR").loadEntities(Set.of(load1)).build();

        AreaEntity areaEntityFR = AreaEntity.builder().name("FR").build();
        AreaConfigEntity areaConfigFR = AreaConfigEntity.builder().area(areaEntityFR).build();

        TrajectoryEntity areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfigFR)).build();

        studyEntity.setTrajectories(new HashSet<>(Arrays.asList(loadTrajectory, areaTrajectory)));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");
        when(studyRepository.findById(1)).thenReturn(Optional.of(studyEntity));
        when(loadToJsonService.getListArrowLoadFilesByAreaFromStudy(any())).thenReturn(Map.of(
                AreaKey.of("FR"), List.of("load_fr_2030-2031.txt")
        ));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        ArgumentCaptor<byte[]> captor = ArgumentCaptor.forClass(byte[].class);
        verify(nasFileService).saveFile(eq("1.json"), captor.capture(), any(String.class));

        ObjectMapper objectMapper = new ObjectMapper();
        Map<String, Object> jsonMap = objectMapper.readValue(captor.getValue(), new TypeReference<>() {
        });
        Map<String, Object> studyMap = objectMapper.convertValue(jsonMap.get("studyTest"), new TypeReference<>() {
        });
        Map<String, Object> areasMap = objectMapper.convertValue(studyMap.get("areas"), new TypeReference<>() {
        });

        // Vérifie que le fichier LOAD est bien associé à l'area FR
        assertThat(areasMap.get("FR").toString()).contains("load_fr_2030-2031.txt");
    }

    @Test
    void buildJsonForStudyGeneration_shouldRegenerateArrowFileOnEveryCall_notReuseCachedOne() throws IOException {
        // Given
        var load = LoadEntity.builder().id(1).fileName("load_fr_2030-2031.txt").build();

        var loadTrajectory = TrajectoryEntity.builder().type("LOAD").area("OTHERS").fileName("BP23_A_Ref").build();
        loadTrajectory.addLoadEntity(load);

        var areaEntityFR = AreaEntity.builder().name("FR").build();
        var areaConfigFR = AreaConfigEntity.builder().area(areaEntityFR).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfigFR)).build();

        var study = StudyEntity.builder().id(1).name("studyTest").build();
        study.addTrajectoryEntity(loadTrajectory);
        study.addTrajectoryEntity(areaTrajectory);

        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/nas");
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getLoadDirectory()).thenReturn("load");
        when(antaresDataManagerProperties.getOutputLoadDirectory()).thenReturn("outload");
        doReturn("generated.arrow").when(nasFileService).readAndSaveMatrixToNas(any(), any(), any(), anyBoolean());
        // Delegate the mocked service call to real logic to trigger arrow generation
        doAnswer(inv -> new LoadToJsonService(nasFileService, antaresDataManagerProperties)
                .getListArrowLoadFilesByAreaFromStudy(inv.getArgument(0)))
                .when(loadToJsonService).getListArrowLoadFilesByAreaFromStudy(any());

        // When: reused load file
        studyGeneratorService.buildJsonForStudyGeneration(1);
        studyGeneratorService.buildJsonForStudyGeneration(1);

        // Then: each request must regenerate one .arrow
        verify(nasFileService, times(2)).readAndSaveMatrixToNas(any(), any(), any(), anyBoolean());
    }

    @Test
    void buildJsonForStudyGeneration_shouldGenerateArrowFileThroughRealLoadToJsonService_withExplicitArea() throws IOException {
        // Given
        var load = LoadEntity.builder().id(1).fileName("load_fr_2030-2031.txt").build();

        var loadTrajectory = TrajectoryEntity.builder().type("LOAD").area("FR").fileName("BP23_A_Ref").build();
        loadTrajectory.addLoadEntity(load);

        var areaEntityFR = AreaEntity.builder().name("FR").build();
        var areaConfigFR = AreaConfigEntity.builder().area(areaEntityFR).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfigFR)).build();

        var study = StudyEntity.builder().id(1).name("studyTest").build();
        study.addTrajectoryEntity(loadTrajectory);
        study.addTrajectoryEntity(areaTrajectory);

        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/nas");
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getLoadDirectory()).thenReturn("load");
        when(antaresDataManagerProperties.getOutputLoadDirectory()).thenReturn("outload");
        doReturn("generated.arrow").when(nasFileService).readAndSaveMatrixToNas(any(), any(), any(), anyBoolean());
        // Delegate the mocked service call to real logic to trigger the explicit-area branch
        doAnswer(inv -> new LoadToJsonService(nasFileService, antaresDataManagerProperties)
                .getListArrowLoadFilesByAreaFromStudy(inv.getArgument(0)))
                .when(loadToJsonService).getListArrowLoadFilesByAreaFromStudy(any());

        // When
        studyGeneratorService.buildJsonForStudyGeneration(1);

        // Then
        verify(nasFileService, times(1)).readAndSaveMatrixToNas(any(), any(), any(), anyBoolean());
    }

    @Test
    void buildJsonForStudyGeneration_shouldThrowBusinessErrorAreaNotPresentInAdequacyModeEntity() {
        var areaEntity = AreaEntity.builder().name("ZH").build();
        var areaConfig = AreaConfigEntity.builder()
                .area(areaEntity)
                .unsuppliedEnergyCost(3000.0)
                .spilledEnergyCost(0.0)
                .build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("ZH").build();

        AdequacyModeEntity adequacyModeEntityDe = AdequacyModeEntity.builder()
                .area("DE")
                .mode("adequacy_patch")
                .build();
        AdequacyModeEntity adequacyModeEntityAt = AdequacyModeEntity.builder()
                .area("AT")
                .mode("adequacy_patch")
                .build();
        AdequacyModeEntity adequacyModeEntityFr = AdequacyModeEntity.builder()
                .area("FR")
                .mode("adequacy_patch")
                .build();

        AdequacySettingsEntity adequacySettingsEntity = AdequacySettingsEntity.builder()
                .includeAdqPatch(true)
                .priceTakingOrder("DENS")
                .thresholdInitiateCurtailmentSharingRule(0)
                .thresholdDisplayLocalMatchingRuleViolations(0)
                .thresholdCsrVariableBoundsRelaxation(0)
                .build();

        TrajectoryEntity trajectoryEntityAdequacy = TrajectoryEntity.builder()
                .type("ADEQUACY_PATCH")
                .fileName("adequacy_trajectory.xlsx")
                .adequacyModeEntities(List.of(adequacyModeEntityDe, adequacyModeEntityAt, adequacyModeEntityFr))
                .adequacySettingsEntities(Collections.singletonList(adequacySettingsEntity))
                .build();

        var study = StudyEntity.builder().id(1).name("studyTest").trajectories(Set.of(areaTrajectory, trajectoryEntityAdequacy)).build();

        when(studyRepository.findById(13)).thenReturn(Optional.of(study));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> studyGeneratorService.buildJsonForStudyGeneration(13));

        assertTrue(exception.getMessage().contains("Area: {0} is not present in the list of areas for adequacy configuration"));
    }

    @Test
    void buildJsonForStudyGeneration_shouldSetAdequacyModeAcrossMultipleAreaTrajectories() throws Exception {
        var areaEntityFr = AreaEntity.builder().name("FR").build();
        var areaConfigFr = AreaConfigEntity.builder()
                .area(areaEntityFr)
                .unsuppliedEnergyCost(3000.0)
                .spilledEnergyCost(0.0)
                .build();
        var areaTrajectoryFr = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfigFr)).area("FR").build();

        var areaEntityDe = AreaEntity.builder().name("DE").build();
        var areaConfigDe = AreaConfigEntity.builder()
                .area(areaEntityDe)
                .unsuppliedEnergyCost(2000.0)
                .spilledEnergyCost(0.0)
                .build();
        var areaTrajectoryDe = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfigDe)).area("DE").build();

        AdequacyModeEntity adequacyModeEntityDe = AdequacyModeEntity.builder()
                .area("de")
                .mode("outside")
                .build();
        AdequacyModeEntity adequacyModeEntityFr = AdequacyModeEntity.builder()
                .area("fr")
                .mode("adequacy_patch")
                .build();

        AdequacySettingsEntity adequacySettingsEntity = AdequacySettingsEntity.builder()
                .includeAdqPatch(true)
                .build();

        TrajectoryEntity trajectoryEntityAdequacy = TrajectoryEntity.builder()
                .type("ADEQUACY_PATCH")
                .fileName("adequacy_trajectory.xlsx")
                .adequacyModeEntities(List.of(adequacyModeEntityDe, adequacyModeEntityFr))
                .adequacySettingsEntities(Collections.singletonList(adequacySettingsEntity))
                .build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(Set.of(areaTrajectoryFr, areaTrajectoryDe, trajectoryEntityAdequacy))
                .build();

        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        // When
        studyGeneratorService.buildJsonForStudyGeneration(1);

        // Then
        var captorValue = captureGeneratedJson(1);
        ObjectMapper objectMapper = new ObjectMapper();
        Map<String, Object> jsonMap = objectMapper.readValue(captorValue, new TypeReference<>() {});
        Map<String, Object> studyMap = objectMapper.convertValue(jsonMap.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> areasMap = objectMapper.convertValue(studyMap.get("areas"), new TypeReference<>() {});

        Map<String, Object> frArea = objectMapper.convertValue(areasMap.get("FR"), new TypeReference<>() {});
        Map<String, Object> frProperties = objectMapper.convertValue(frArea.get("properties"), new TypeReference<>() {});
        assertEquals("adequacy_patch", frProperties.get("adequacy_patch_mode"));
        Map<String, Object> deArea = objectMapper.convertValue(areasMap.get("DE"), new TypeReference<>() {});
        Map<String, Object> deProperties = objectMapper.convertValue(deArea.get("properties"), new TypeReference<>() {});
        assertThat(deProperties.get("adequacy_patch_mode")).isEqualTo("outside");
    }

    @Test
    void buildJsonForStudyGeneration_shouldSetAdequacyModeForVirtualYNucModulationArea() throws Exception {
        var areaEntityFr = AreaEntity.builder().name("FR").build();
        var areaConfigFr = AreaConfigEntity.builder()
                .area(areaEntityFr)
                .unsuppliedEnergyCost(3000.0)
                .spilledEnergyCost(0.0)
                .build();
        var areaTrajectoryFr = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfigFr)).area("FR").build();
        var nuclearModTraj = TrajectoryEntity.builder().type("NUCLEAR_FR_MODULATION").fileName("default_nuc").build();

        AdequacyModeEntity adequacyModeEntityFr = AdequacyModeEntity.builder()
                .area("fr")
                .mode("adequacy_patch")
                .build();
        AdequacyModeEntity adequacyModeEntityYNuc = AdequacyModeEntity.builder()
                .area("y_nuc_modulation")
                .mode("outside")
                .build();

        AdequacySettingsEntity adequacySettingsEntity = AdequacySettingsEntity.builder()
                .includeAdqPatch(true)
                .build();

        TrajectoryEntity trajectoryEntityAdequacy = TrajectoryEntity.builder()
                .type("ADEQUACY_PATCH")
                .fileName("adequacy_trajectory.xlsx")
                .adequacyModeEntities(List.of(adequacyModeEntityFr, adequacyModeEntityYNuc))
                .adequacySettingsEntities(Collections.singletonList(adequacySettingsEntity))
                .build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(Set.of(areaTrajectoryFr, nuclearModTraj, trajectoryEntityAdequacy))
                .build();

        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        var nuclearRef = ThermalClusterRef.builder().name("Nuclear_cp0").build();
        var dto = ThermalClusterGenerationDto.builder().efficiency(100.0).enabled(true).build();
        when(thermalPropertiesAssemblerService.assembleThermalForTrajectories(study)).thenReturn(Map.of(
                AreaClusterRefKey.of("fr", nuclearRef), dto
        ));
        when(nuclearBindingConstraintAssemblerService.assembleModulationBindingConstraints(any(), any(), any()))
                .thenReturn(new NuclearBindingConstraintGenerationDTO("scenarised200", 200,
                        List.of("fr_nuclear_cp0"), List.of(),
                        List.of("y_nuc_modulation_nuclear_cp0"), List.of()));

        // When
        studyGeneratorService.buildJsonForStudyGeneration(1);

        // Then
        var captorValue = captureGeneratedJson(1);
        ObjectMapper objectMapper = new ObjectMapper();
        Map<String, Object> jsonMap = objectMapper.readValue(captorValue, new TypeReference<>() {});
        Map<String, Object> studyMap = objectMapper.convertValue(jsonMap.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> areasMap = objectMapper.convertValue(studyMap.get("areas"), new TypeReference<>() {});

        Map<String, Object> yNucArea = objectMapper.convertValue(areasMap.get("y_nuc_modulation"), new TypeReference<>() {});
        Map<String, Object> yNucProperties = objectMapper.convertValue(yNucArea.get("properties"), new TypeReference<>() {});
        assertThat(yNucProperties.get("adequacy_patch_mode")).isEqualTo("outside");
    }

    @Test
    void buildJsonForStudyGeneration_shouldThrowBusinessErrorWhenYNucModulationMissingInAdequacyModeEntity() {
        var areaEntityFr = AreaEntity.builder().name("FR").build();
        var areaConfigFr = AreaConfigEntity.builder()
                .area(areaEntityFr)
                .unsuppliedEnergyCost(3000.0)
                .spilledEnergyCost(0.0)
                .build();
        var areaTrajectoryFr = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfigFr)).area("FR").build();
        var nuclearModTraj = TrajectoryEntity.builder().type("NUCLEAR_FR_MODULATION").fileName("default_nuc").build();

        AdequacyModeEntity adequacyModeEntityFr = AdequacyModeEntity.builder()
                .area("fr")
                .mode("adequacy_patch")
                .build();

        AdequacySettingsEntity adequacySettingsEntity = AdequacySettingsEntity.builder()
                .includeAdqPatch(true)
                .build();

        TrajectoryEntity trajectoryEntityAdequacy = TrajectoryEntity.builder()
                .type("ADEQUACY_PATCH")
                .fileName("adequacy_trajectory.xlsx")
                .adequacyModeEntities(List.of(adequacyModeEntityFr))
                .adequacySettingsEntities(Collections.singletonList(adequacySettingsEntity))
                .build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(Set.of(areaTrajectoryFr, nuclearModTraj, trajectoryEntityAdequacy))
                .build();

        when(studyRepository.findById(1)).thenReturn(Optional.of(study));

        var nuclearRef = ThermalClusterRef.builder().name("Nuclear_cp0").build();
        var dto = ThermalClusterGenerationDto.builder().efficiency(100.0).enabled(true).build();
        when(thermalPropertiesAssemblerService.assembleThermalForTrajectories(study)).thenReturn(Map.of(
                AreaClusterRefKey.of("fr", nuclearRef), dto
        ));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> studyGeneratorService.buildJsonForStudyGeneration(1));

        assertTrue(exception.getMessage().contains("Area: {0} is not present in the list of areas for adequacy configuration"));
    }


    @Test
    void callGenerateStudyService_shouldThrowTechnicalExceptionOnRuntimeException() {
        // Arrange
        int studyId = 42;
        String url = "http://localhost/generate_study/?study_id=42";
        when(antaresDataManagerProperties.getGeneratorHostUrl()).thenReturn("http://localhost");
        WebClient.RequestBodyUriSpec bodyUriSpec = mock(WebClient.RequestBodyUriSpec.class);

        when(webClient.post()).thenReturn(bodyUriSpec);
        when(bodyUriSpec.uri(url)).thenThrow(new RuntimeException("Connexion refusée"));

        // Act & Assert
        assertThatThrownBy(() -> studyGeneratorService.callGenerateStudyService(studyId)).isInstanceOf(TechnicalException.class).hasMessageContaining("Error while call Generate study from generator");
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeThermalsInAreas() throws Exception {
        // Given
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder()
                .area(areaEntity)
                .unsuppliedEnergyCost(3000.0)
                .spilledEnergyCost(0.0)
                .build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();

        var study = StudyEntity.builder().id(1).name("studyTest").trajectories(Set.of(areaTrajectory)).build();

        when(studyRepository.findById(1)).thenReturn(Optional.of(study));

        var dto = ThermalClusterGenerationDto.builder().efficiency(100.0).build();
        var ref = ThermalClusterRef.builder().name("Gas1").build();
        when(thermalPropertiesAssemblerService.assembleThermalForTrajectories(study)).thenReturn(Map.of(AreaClusterRefKey.of("FR", ref), dto));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        // When
        studyGeneratorService.buildJsonForStudyGeneration(1);

        // Then
        var captorValue = captureGeneratedJson(1);
        var objectMapper = new ObjectMapper();

        Map<String, Object> jsonMap = objectMapper.readValue(captorValue, new TypeReference<>() {
        });
        Map<String, Object> studyMap = objectMapper.convertValue(jsonMap.get("studyTest"), new TypeReference<>() {
        });
        assertThat(studyMap).containsKey("enable_random_ts");
        Map<String, Object> areasMap = objectMapper.convertValue(studyMap.get("areas"), new TypeReference<>() {
        });
        Map<String, Object> frArea = objectMapper.convertValue(areasMap.get("FR"), new TypeReference<>() {
        });

        assertThat(frArea).containsKey("thermals");

        Map<String, Object> thermals = objectMapper.convertValue(frArea.get("thermals"), new TypeReference<>() {
        });
        assertThat(thermals).containsKey("FR_Gas1");

        Map<String, Object> cluster = objectMapper.convertValue(thermals.get("FR_Gas1"), new TypeReference<>() {
        });
        assertThat(cluster).containsKeys("series", "data", "modulation", "properties");

        Map<String, Object> properties = objectMapper.convertValue(cluster.get("properties"), new TypeReference<>() {
        });
        assertAll(() -> assertThat(properties).containsKey("efficiency"), () -> assertThat(properties).doesNotContainKey("enabled"), // will be set to default in antares craft
                () -> assertThat(properties).doesNotContainKey("nominal_capacity"));
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeThermalsWhateverTheAreaCase() throws Exception {
        // Given: the thermal data spells the area "fr", the study area is "FR"
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder()
                .area(areaEntity)
                .unsuppliedEnergyCost(3000.0)
                .spilledEnergyCost(0.0)
                .build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();
        var study = StudyEntity.builder().id(1).name("studyTest").trajectories(Set.of(areaTrajectory)).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));

        var dto = ThermalClusterGenerationDto.builder().efficiency(100.0).build();
        var ref = ThermalClusterRef.builder().name("Gas1").build();
        when(thermalPropertiesAssemblerService.assembleThermalForTrajectories(study)).thenReturn(Map.of(AreaClusterRefKey.of("fr", ref), dto));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        // When
        studyGeneratorService.buildJsonForStudyGeneration(1);

        // Then
        var objectMapper = new ObjectMapper();
        Map<String, Object> jsonMap = objectMapper.readValue(captureGeneratedJson(1), new TypeReference<>() {
        });
        Map<String, Object> studyMap = objectMapper.convertValue(jsonMap.get("studyTest"), new TypeReference<>() {
        });
        Map<String, Object> areasMap = objectMapper.convertValue(studyMap.get("areas"), new TypeReference<>() {
        });
        Map<String, Object> frArea = objectMapper.convertValue(areasMap.get("FR"), new TypeReference<>() {
        });
        Map<String, Object> thermals = objectMapper.convertValue(frArea.get("thermals"), new TypeReference<>() {
        });
        assertThat(thermals).containsKey("FR_Gas1");
    }

    @Test
    void buildJsonForStudyGeneration_shouldNameAreaAndThermalClustersAsWrittenInTheAreaFile() throws Exception {
        // Given: the AREA file writes "DEkf", the thermal data writes "DEKF"
        var areaConfig = AreaConfigEntity.builder()
                .area(AreaEntity.builder().name("DEkf").build())
                .unsuppliedEnergyCost(3000.0)
                .spilledEnergyCost(0.0)
                .build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("DEkf").build();
        var study = StudyEntity.builder().id(1).name("studyTest").trajectories(Set.of(areaTrajectory)).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));

        var dto = ThermalClusterGenerationDto.builder().efficiency(100.0).build();
        var ref = ThermalClusterRef.builder().name("Gas1").build();
        when(thermalPropertiesAssemblerService.assembleThermalForTrajectories(study)).thenReturn(Map.of(AreaClusterRefKey.of("DEKF", ref), dto));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        // When
        studyGeneratorService.buildJsonForStudyGeneration(1);

        // Then
        var objectMapper = new ObjectMapper();
        Map<String, Object> jsonMap = objectMapper.readValue(captureGeneratedJson(1), new TypeReference<>() {
        });
        Map<String, Object> studyMap = objectMapper.convertValue(jsonMap.get("studyTest"), new TypeReference<>() {
        });
        Map<String, Object> areasMap = objectMapper.convertValue(studyMap.get("areas"), new TypeReference<>() {
        });
        assertThat(areasMap).containsOnlyKeys("DEkf");
        Map<String, Object> area = objectMapper.convertValue(areasMap.get("DEkf"), new TypeReference<>() {
        });
        Map<String, Object> thermals = objectMapper.convertValue(area.get("thermals"), new TypeReference<>() {
        });
        assertThat(thermals).containsOnlyKeys("DEkf_Gas1");
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeThermalsDataCorrectly() throws Exception {
        // Given
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder()
                .area(areaEntity)
                .unsuppliedEnergyCost(3000.0)
                .spilledEnergyCost(0.0)
                .build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();

        var study = StudyEntity.builder().id(1).name("studyTest").trajectories(Set.of(areaTrajectory)).build();

        when(studyRepository.findById(1)).thenReturn(Optional.of(study));

        var dto = ThermalClusterGenerationDto.builder()
                // PROPERTIES view fields
                .enabled(true).unitCount(5).nominalCapacity(150.0)

                // DATA view fields
                .foDuration(0.15).poDuration(BigDecimal.valueOf(0.20)).npoMaxWinter(0.30).npoMaxSummer(0.25).nbUnit(3).foMonthlyRate(List.of(BigDecimal.valueOf(1.0), BigDecimal.valueOf(2.0), BigDecimal.valueOf(3.0))).poMonthlyRate(List.of(BigDecimal.valueOf(4.0), BigDecimal.valueOf(5.0), BigDecimal.valueOf(6.0))).build();

        var ref = ThermalClusterRef.builder().name("Gas1").build();

        when(thermalPropertiesAssemblerService.assembleThermalForTrajectories(study)).thenReturn(Map.of(AreaClusterRefKey.of("FR", ref), dto));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        // When
        studyGeneratorService.buildJsonForStudyGeneration(1);

        // Then
        var jsonString = captureGeneratedJson(1);
        var mapper = new ObjectMapper();

        Map<String, Object> root = mapper.readValue(jsonString, new TypeReference<>() {
        });
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {
        });
        Map<String, Object> areas = mapper.convertValue(studyMap.get("areas"), new TypeReference<>() {
        });
        Map<String, Object> fr = mapper.convertValue(areas.get("FR"), new TypeReference<>() {
        });

        assertThat(fr).containsKey("thermals");

        Map<String, Object> thermals = mapper.convertValue(fr.get("thermals"), new TypeReference<>() {
        });
        assertThat(thermals).containsKey("FR_Gas1");

        Map<String, Object> cluster = mapper.convertValue(thermals.get("FR_Gas1"), new TypeReference<>() {
        });

        // Structural keys must exist
        assertThat(cluster).containsKeys("series", "modulation", "properties", "data");

        // --- PROPERTIES VIEW ---
        Map<String, Object> properties = mapper.convertValue(cluster.get("properties"), new TypeReference<>() {
        });

        assertThat(properties).containsKeys("enabled", "unit_count", "nominal_capacity").doesNotContainKeys("fo_duration", "po_duration", "po_monthly_rate", "fo_monthly_rate", "npo_max_winter", "npo_max_summer", "po_rate_default", "nb_unit", "forced_outage_monthly", "planned_outage_monthly");

        // --- DATA VIEW ---
        Map<String, Object> data = mapper.convertValue(cluster.get("data"), new TypeReference<>() {
        });

        assertThat(data).containsKeys("fo_duration", "po_duration", "npo_max_winter", "npo_max_summer", "nb_unit", "fo_monthly_rate", "po_monthly_rate").doesNotContainKeys("enabled", "unit_count", "nominal_capacity");

        // Check example values
        assertThat(data.get("fo_duration")).isEqualTo(0.15);
        assertThat(data.get("nb_unit")).isEqualTo(3);
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeStsInAreas() throws Exception {
        // Given: one area DE, and STS props for DE and another area to ensure filtering
        var deDto = StsGenerationDTO.builder()
                .enabled(true)
                .groupe("G1")
                .injection(10)
                .withdrawal(5)
                .storage(100.0)
                .efficiencyInjection(0.9)
                .efficiencyWithdrawal(80.0)
                .initialLevel(0.5)
                .initialLevelOptim(true)
                .build();
        var frDto = StsGenerationDTO.builder().enabled(false).groupe("IGN").build();
        Map<AreaClusterKey, StsGenerationDTO> stsProps = new LinkedHashMap<>();
        stsProps.put(AreaClusterKey.of("DE", "Storage1"), deDto.toBuilder().name("Storage1").build());
        stsProps.put(AreaClusterKey.of("FR", "Ignore"), frDto.toBuilder().name("Ignore").build());
        when(stsPropertiesAssemblerService.assembleStsProperties(any())).thenReturn(stsProps);
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        // When
        studyGeneratorService.buildJsonForStudyGeneration(1);

        // Then
        var json = captureGeneratedJson(1);
        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(json, new TypeReference<>() {});
        Map<String, Object> study = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> areas = mapper.convertValue(study.get("areas"), new TypeReference<>() {});
        Map<String, Object> de = mapper.convertValue(areas.get("DE"), new TypeReference<>() {});

        assertThat(de).containsKey("sts");
        Map<String, Object> sts = mapper.convertValue(de.get("sts"), new TypeReference<>() {});
        assertThat(sts)
                .containsKey("DE_Storage1")
                .doesNotContainKey("FR_Ignore");

        Map<String, Object> cluster = mapper.convertValue(sts.get("DE_Storage1"), new TypeReference<>() {});
        assertThat(cluster).containsKey("properties");
        Map<String, Object> props = mapper.convertValue(cluster.get("properties"), new TypeReference<>() {});
        assertThat(props)
                .containsEntry("enabled", true)
                .containsEntry("group", "G1")
                .containsEntry("injection_nominal_capacity", 10)
                .containsEntry("withdrawal_nominal_capacity", 5)
                .containsEntry("reservoir_capacity", 100.0)
                .containsEntry("efficiency", 0.9)
                .containsEntry("efficiency_withdrawal", 80.0)
                .containsEntry("initial_level", 0.5)
                .containsEntry("initial_level_optim", true);

        // series placeholder must exist
        assertThat(cluster).containsKey("series");
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeResInAreas() throws Exception {
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        var cluster = new ResClusterGenerationDto(new ResClusterPropertiesDto(1200.0, "wind_offshore"), List.of("fr_wind.arrow"), null);
        when(resGenerationAssemblerService.assembleResProperties(any())).thenReturn(Map.of(AreaKey.of("DE"), Map.of("wind_offshore", cluster)));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var json = captureGeneratedJson(1);
        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(json, new TypeReference<>() {});
        Map<String, Object> study = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> areas = mapper.convertValue(study.get("areas"), new TypeReference<>() {});
        Map<String, Object> deArea = mapper.convertValue(areas.get("DE"), new TypeReference<>() {});
        Map<String, Object> res = mapper.convertValue(deArea.get("res"), new TypeReference<>() {});

        assertThat(res).containsKey("wind_offshore");
    }

    @Test
    void buildJsonForStudyGeneration_shouldThrowTechnicalExceptionWhenStudyNotFound() {
        when(studyRepository.findById(777)).thenReturn(Optional.empty());

        TechnicalException exception = assertThrows(TechnicalException.class,
                () -> studyGeneratorService.buildJsonForStudyGeneration(777));

        assertTrue(exception.getMessage().contains("Study not found"));
    }

    @Test
    void buildJsonForStudyGeneration_shouldThrowBusinessExceptionWhenNoTrajectories() {
        StudyEntity emptyStudy = StudyEntity.builder().id(12).name("emptyStudy").trajectories(Collections.emptySet()).build();
        when(studyRepository.findById(12)).thenReturn(Optional.of(emptyStudy));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> studyGeneratorService.buildJsonForStudyGeneration(12));

        assertTrue(exception.getMessage().contains("No trajectories found"));
    }

    @Test
    void buildJsonForStudyGeneration_shouldThrowTechnicalExceptionForUnknownTrajectoryType() {
        StudyEntity study = StudyEntity.builder().id(13).name("studyUnknown").build();
        TrajectoryEntity unknownTrajectory = TrajectoryEntity.builder().type("UNKNOWN").fileName("unknown").build();
        study.setTrajectories(new LinkedHashSet<>(List.of(unknownTrajectory)));
        when(studyRepository.findById(13)).thenReturn(Optional.of(study));

        TechnicalException exception = assertThrows(TechnicalException.class,
                () -> studyGeneratorService.buildJsonForStudyGeneration(13));

        assertTrue(exception.getMessage().contains("Unhandled trajectory"));
    }

    @Test
    void callGenerateStudyService_shouldSucceedWhenGeneratorReturnsOk() {
        int studyId = 42;
        String url = "http://localhost/generate_study/?study_id=42";

        WebClient.RequestBodyUriSpec bodyUriSpec = mock(WebClient.RequestBodyUriSpec.class);
        WebClient.RequestBodySpec bodySpec = mock(WebClient.RequestBodySpec.class);

        when(antaresDataManagerProperties.getGeneratorHostUrl()).thenReturn("http://localhost");
        when(webClient.post()).thenReturn(bodyUriSpec);
        when(bodyUriSpec.uri(url)).thenReturn(bodySpec);
        when(bodySpec.exchangeToMono(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Function<ClientResponse, Mono<String>> handler = invocation.getArgument(0);
            ClientResponse response = mock(ClientResponse.class);
            when(response.statusCode()).thenReturn(HttpStatus.OK);
            when(response.bodyToMono(String.class)).thenReturn(Mono.just("ok"));
            return handler.apply(response);
        });

        assertDoesNotThrow(() -> studyGeneratorService.callGenerateStudyService(studyId));
    }

    @Test
    void callGenerateStudyService_shouldThrowBusinessExceptionWhenGeneratorReturnsNonOk() {
        int studyId = 55;
        String url = "http://localhost/generate_study/?study_id=55";

        WebClient.RequestBodyUriSpec bodyUriSpec = mock(WebClient.RequestBodyUriSpec.class);
        WebClient.RequestBodySpec bodySpec = mock(WebClient.RequestBodySpec.class);

        when(antaresDataManagerProperties.getGeneratorHostUrl()).thenReturn("http://localhost");
        when(webClient.post()).thenReturn(bodyUriSpec);
        when(bodyUriSpec.uri(url)).thenReturn(bodySpec);
        when(bodySpec.exchangeToMono(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Function<ClientResponse, Mono<String>> handler = invocation.getArgument(0);
            ClientResponse response = mock(ClientResponse.class);
            when(response.statusCode()).thenReturn(HttpStatus.BAD_REQUEST);
            when(response.bodyToMono(String.class)).thenReturn(Mono.just("{\"detail\":\"Internal Error: bad payload\"}"));
            return handler.apply(response);
        });

        BusinessException exception = assertThrows(BusinessException.class,
                () -> studyGeneratorService.callGenerateStudyService(studyId));
        assertFalse(exception.getMessage().contains("{\"detail\""));
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeYNucModulationArea_whenNuclearModulationTrajectoryPresent() throws Exception {
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();
        var nuclearModTraj = TrajectoryEntity.builder().type("NUCLEAR_FR_MODULATION").fileName("default_nuc").build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, nuclearModTraj)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        var nuclearRef = ThermalClusterRef.builder().name("Nuclear_cp0").build();
        var peakRef = ThermalClusterRef.builder().name("Nuclear_peak1").build();
        var dto = ThermalClusterGenerationDto.builder().efficiency(100.0).enabled(true).build();
        when(thermalPropertiesAssemblerService.assembleThermalForTrajectories(study)).thenReturn(Map.of(
                AreaClusterRefKey.of("fr", nuclearRef), dto,
                AreaClusterRefKey.of("fr", peakRef), dto
        ));
        when(nuclearBindingConstraintAssemblerService.assembleModulationBindingConstraints(any(), any(), any()))
                .thenReturn(new NuclearBindingConstraintGenerationDTO("scenarised200", 200,
                        List.of("fr_nuclear_cp0"), List.of("fr_nuclear_peak1"),
                        List.of("y_nuc_modulation_nuclear_cp0"), List.of()));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        Map<String, Object> bindingConstraints = mapper.convertValue(studyMap.get("binding_constraints"), new TypeReference<>() {});
        assertThat(bindingConstraints).containsKey("nuclear_modulation");

        Map<String, Object> areas = mapper.convertValue(studyMap.get("areas"), new TypeReference<>() {});
        assertThat(areas).containsKey("y_nuc_modulation");

        Map<String, Object> yNucArea = mapper.convertValue(areas.get("y_nuc_modulation"), new TypeReference<>() {});
        assertThat(yNucArea).containsKey("nuclear")
                .doesNotContainKeys("thermals", "loads", "hydro", "res", "sts", "dsr", "misc");

        Map<String, Object> nuclear = mapper.convertValue(yNucArea.get("nuclear"), new TypeReference<>() {});
        Map<String, Object> clusters = mapper.convertValue(nuclear.get("clusters"), new TypeReference<>() {});
        assertThat(clusters).containsKey("y_nuc_modulation_nuclear_cp0")
                .doesNotContainKey("y_nuc_modulation_nuclear_peak1");
    }

    @Test
    void buildJsonForStudyGeneration_shouldNotIncludeYNucModulationArea_whenNoNuclearModulationTrajectory() throws Exception {
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> areas = mapper.convertValue(studyMap.get("areas"), new TypeReference<>() {});

        assertThat(studyMap).doesNotContainKey("binding_constraints");
        assertThat(areas).doesNotContainKey("y_nuc_modulation");
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeP2g_whenP2gCapacityCostTrajectoryPresent() throws Exception {
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();
        var p2gCapacityCostTraj = TrajectoryEntity.builder().type("P2G_CAPACITY_COST").id(10).fileName("p2g_traj").build();
        var p2gMarketModulationTraj = TrajectoryEntity.builder().type("P2G_MARKET_MODULATION").id(11).fileName("FE60_liv_same").build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, p2gCapacityCostTraj, p2gMarketModulationTraj)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");
        when(thermalPropertiesAssemblerService.assembleThermalForTrajectories(study)).thenReturn(Collections.emptyMap());

        var p2gDto = new P2gGenerationDTO(
                "MB_MC_modulation_FE60_liv_same_2027.arrow",
                new P2gClusterGenerationDTO<>(new P2gPropertiesGenerationDTO(140.0, 78.0, "inside", "4000.0", "0.0"), "H2",
                        Map.of("AT", new P2gClusterGenerationDTO.BaseLink(90.0, 2.0)), null),
                new P2gClusterGenerationDTO<>(new P2gPropertiesGenerationDTO(50.0, 78.0, null, "4000.0", "0.0"), "Gaz",
                        Map.of("AT", new P2gClusterGenerationDTO.Link(50.0)), null),
                new P2gClusterGenerationDTO<>(new P2gPropertiesGenerationDTO(30.0, 78.0, "virtual", "4000.0", "0.0"), "H2",
                        Map.of("AT", new P2gClusterGenerationDTO.Link(30.0)), null),
                new P2gClusterGenerationDTO<>(new P2gPropertiesGenerationDTO(20.0, 78.0, "inside", "4000.0", "0.0"), "H2",
                        Map.of("AT", new P2gClusterGenerationDTO.AsserviLink(20.0, 0.9)),
                        new P2gClusterGenerationDTO.AsserviParameters(0.5, 1.2))
        );
        when(p2gGenerationAssemblerService.assembleP2g(study, p2gCapacityCostTraj, p2gMarketModulationTraj)).thenReturn(p2gDto);

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        assertThat(studyMap).containsKey("p2g");
        Map<String, Object> p2g = mapper.convertValue(studyMap.get("p2g"), new TypeReference<>() {});
        assertThat(p2g).containsKeys("market_modulation", "base", "marg", "methanation", "asservi").containsEntry("market_modulation", "MB_MC_modulation_FE60_liv_same_2027.arrow");

        Map<String, Object> base = mapper.convertValue(p2g.get("base"), new TypeReference<>() {});
        Map<String, Object> baseLinks = mapper.convertValue(base.get("links"), new TypeReference<>() {});
        Map<String, Object> baseAt = mapper.convertValue(baseLinks.get("AT"), new TypeReference<>() {});
        assertThat(baseAt).containsEntry("fatal_band", 2.0);
        Map<String, Object> baseProperties = mapper.convertValue(base.get("properties"), new TypeReference<>() {});
        assertThat(baseProperties).containsEntry("adequacy_patch_mode", "inside");

        Map<String, Object> marg = mapper.convertValue(p2g.get("marg"), new TypeReference<>() {});
        Map<String, Object> margLinks = mapper.convertValue(marg.get("links"), new TypeReference<>() {});
        Map<String, Object> margAt = mapper.convertValue(margLinks.get("AT"), new TypeReference<>() {});
        assertThat(margAt).doesNotContainKey("fatal_band");
        Map<String, Object> margProperties = mapper.convertValue(marg.get("properties"), new TypeReference<>() {});
        assertThat(margProperties).doesNotContainKey("adequacy_patch_mode");

        Map<String, Object> asservi = mapper.convertValue(p2g.get("asservi"), new TypeReference<>() {});
        assertThat(asservi).containsKey("parameters");
        assertThat(base).doesNotContainKey("parameters");
        Map<String, Object> asserviLinks = mapper.convertValue(asservi.get("links"), new TypeReference<>() {});
        Map<String, Object> asserviAt = mapper.convertValue(asserviLinks.get("AT"), new TypeReference<>() {});
        assertThat(asserviAt).containsEntry("part_pv_mix", 0.9);
    }

    @Test
    void buildJsonForStudyGeneration_shouldNotIncludeP2g_whenNoP2gTrajectory() throws Exception {
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        assertThat(studyMap).doesNotContainKey("p2g");
        verifyNoInteractions(p2gGenerationAssemblerService);
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeTalonBindingConstraint_whenNuclearTalonTrajectoryPresent() throws Exception {
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();
        var nuclearTalonTraj = TrajectoryEntity.builder().type("NUCLEAR_FR_TALON").fileName("default_talon").build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, nuclearTalonTraj)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        var nuclearRef = ThermalClusterRef.builder().name("Nuclear_cp0").build();
        var dto = ThermalClusterGenerationDto.builder().efficiency(100.0).enabled(true).build();
        when(thermalPropertiesAssemblerService.assembleThermalForTrajectories(study)).thenReturn(Map.of(
                AreaClusterRefKey.of("fr", nuclearRef), dto
        ));
        when(nuclearBindingConstraintAssemblerService.assembleTalonBindingConstraint(any(), any(), any()))
                .thenReturn(new NuclearTalonBindingConstraintGenerationDTO("scenarised200", 200,
                        List.of("fr_nuclear_cp0"), "talon_arrow.arrow"));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        Map<String, Object> bindingConstraints = mapper.convertValue(studyMap.get("binding_constraints"), new TypeReference<>() {});
        assertThat(bindingConstraints).containsKey("nuclear_talon");

        Map<String, Object> talon = mapper.convertValue(bindingConstraints.get("nuclear_talon"), new TypeReference<>() {});
        assertThat(talon)
                .containsEntry("group", "scenarised200")
                .containsEntry("series", "talon_arrow.arrow");

        Map<String, Object> areas = mapper.convertValue(studyMap.get("areas"), new TypeReference<>() {});
        assertThat(areas).doesNotContainKey("y_nuc_modulation");
    }

    @Test
    void buildJsonForStudyGeneration_shouldNotIncludeNuclearCLuster_whenClusterIsEnabled() throws Exception {
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();
        var nuclearModTraj = TrajectoryEntity.builder().type("NUCLEAR_FR_MODULATION").fileName("default_nuc").build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, nuclearModTraj)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        var nuclearCP0Ref = ThermalClusterRef.builder().name("Nuclear_cp0").build();
        var dtoCP0 = ThermalClusterGenerationDto.builder().efficiency(100.0).enabled(true).build();
        var nuclearEprRef = ThermalClusterRef.builder().name("Nuclear_epr1").build();
        var dtoEPR = ThermalClusterGenerationDto.builder().efficiency(100.0).enabled(false).build();
        when(thermalPropertiesAssemblerService.assembleThermalForTrajectories(study)).thenReturn(Map.of(
                AreaClusterRefKey.of("fr", nuclearCP0Ref), dtoCP0,
                AreaClusterRefKey.of("fr", nuclearEprRef), dtoEPR
        ));
        when(nuclearBindingConstraintAssemblerService.assembleModulationBindingConstraints(any(), any(), any()))
                .thenReturn(new NuclearBindingConstraintGenerationDTO("scenarised200", 200,
                        List.of("fr_nuclear_cp0"), List.of(), List.of(), List.of()));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        Map<String, Object> bindingConstraints = mapper.convertValue(studyMap.get("binding_constraints"), new TypeReference<>() {});
        assertThat(bindingConstraints).containsKey("nuclear_modulation");

        Map<String, Object> modulation = mapper.convertValue(bindingConstraints.get("nuclear_modulation"), new TypeReference<>() {});

        List<String> clusters = (List<String>) modulation.get("frStandardClusters");
        assertThat(clusters)
                .isNotEmpty()
                .doesNotContain("fr_nuclear_epr1");
    }

    @Test
    void buildJsonForStudyGeneration_shouldNotIncludeTalonBindingConstraint_whenNoNuclearTalonTrajectory() throws Exception {
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        assertThat(studyMap).doesNotContainKey("binding_constraints");
    }

    @Test
    void buildJsonForStudyGeneration_shouldApplyNuclearAvailabilitySeriesBeforeAreaJsonIsBuilt() throws Exception {
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();
        var ltTraj = TrajectoryEntity.builder().type("NUCLEAR_FR_TS_LONG_TERM").fileName("default_lt").build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, ltTraj)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        var nuclearRef = ThermalClusterRef.builder().name("Nuclear_cp0").build();
        var dto = ThermalClusterGenerationDto.builder().efficiency(100.0).build();
        AreaClusterRefKey clusterKey = AreaClusterRefKey.of("FR", nuclearRef);
        Map<AreaClusterRefKey, ThermalClusterGenerationDto> props = new LinkedHashMap<>();
        props.put(clusterKey, dto);
        when(thermalPropertiesAssemblerService.assembleThermalForTrajectories(study)).thenReturn(props);

        // Proves the availability result is computed and threaded through before area JSON is built.
        when(nuclearAvailabilityAssemblerService.assembleNuclearAvailability(any(), anyMap()))
                .thenReturn(new NuclearAvailabilityAssemblyResult(Map.of(clusterKey, "lt_availability.arrow"), Map.of()));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        // The study passed to the assembler must be the one whose trajectories include the LT trajectory.
        ArgumentCaptor<StudyEntity> studyCaptor = ArgumentCaptor.forClass(StudyEntity.class);
        verify(nuclearAvailabilityAssemblerService).assembleNuclearAvailability(studyCaptor.capture(), anyMap());
        assertThat(studyCaptor.getValue().getTrajectories()).contains(ltTraj);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> areas = mapper.convertValue(studyMap.get("areas"), new TypeReference<>() {});
        Map<String, Object> frArea = mapper.convertValue(areas.get("FR"), new TypeReference<>() {});
        Map<String, Object> nuclear = mapper.convertValue(frArea.get("nuclear"), new TypeReference<>() {});
        Map<String, Object> clusters = mapper.convertValue(nuclear.get("clusters"), new TypeReference<>() {});
        Map<String, Object> cluster = mapper.convertValue(clusters.get("FR_Nuclear_cp0"), new TypeReference<>() {});

        assertThat(cluster).containsEntry("series", "lt_availability.arrow");
    }

    @Test
    void callGenerateStudyService_shouldRethrowTechnicalExceptionWithoutWrapping() {
        int studyId = 66;
        String url = "http://localhost/generate_study/?study_id=66";

        TechnicalException technicalException = TechnicalException.builder().message("generator down").build();
        WebClient.RequestBodyUriSpec bodyUriSpec = mock(WebClient.RequestBodyUriSpec.class);

        when(antaresDataManagerProperties.getGeneratorHostUrl()).thenReturn("http://localhost");
        when(webClient.post()).thenReturn(bodyUriSpec);
        when(bodyUriSpec.uri(url)).thenThrow(technicalException);

        TechnicalException exception = assertThrows(TechnicalException.class,
                () -> studyGeneratorService.callGenerateStudyService(studyId));

        assertEquals("generator down", exception.getMessage());
    }

    @ParameterizedTest
    @CsvSource({
            "true, true, false",
            "true, false, false",
            "false, true, false",
            "false, false, false",
            "true, true, true",
            "true, false, true",
            "false, true, true",
            "false, false, true"
    })
    void buildJsonForStudyGeneration_shouldCombineIndependentSettingsContributions(
            boolean includeSettings, boolean includeAdequacy, boolean includeScenarioBuilder) throws Exception {
        Set<TrajectoryEntity> trajectories = new LinkedHashSet<>();
        var area = AreaEntity.builder().name("FR").build();
        trajectories.add(TrajectoryEntity.builder().type("AREA")
                .areaConfigEntities(List.of(AreaConfigEntity.builder().area(area)
                        .unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build()))
                .build());
        Map<String, Object> dedicatedSettings = Map.of(
                "general_parameters", Map.of("mode", "economy"),
                "optimization_parameters", Map.of("simplex_range", "week"),
                "advanced_parameters", Map.of("hydro_pricing_mode", "fast"),
                "seeds_parameters", Map.of("seed_tsnumbers", 123),
                "playlist_parameters", Map.of("1", 0.5, "3", 0));
        if (includeSettings) {
            trajectories.add(TrajectoryEntity.builder().id(20).type("SETTINGS").build());
            when(settingsToJsonService.buildSettingsMap(20)).thenReturn(dedicatedSettings);
        }
        if (includeAdequacy) {
            trajectories.add(TrajectoryEntity.builder().id(30).type("ADEQUACY_PATCH")
                    .adequacyModeEntities(List.of(AdequacyModeEntity.builder().area("FR").mode("inside").build()))
                    .adequacySettingsEntities(List.of(AdequacySettingsEntity.builder()
                            .includeAdqPatch(true).priceTakingOrder("DENS").build()))
                    .build());
        }
        Map<String, Object> scenarioBuilder = Map.of("thermal", List.of("nuclear@fr"));
        if (includeScenarioBuilder) {
            trajectories.add(TrajectoryEntity.builder().id(50).type("SCENARIO_BUILDER").build());
            when(scenarioBuilderToJsonService.buildScenarioBuilderMap(50)).thenReturn(scenarioBuilder);
        }
        var study = StudyEntity.builder().id(1).name("studyTest").trajectories(trajectories).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> settings = mapper.convertValue(studyMap.get("settings"), new TypeReference<>() {});
        Map<String, Object> expectedSettings = new LinkedHashMap<>();
        if (includeSettings) {
            expectedSettings.putAll(dedicatedSettings);
        }
        if (includeAdequacy) {
            expectedSettings.put("adequacy", Map.of("include_adq_patch", true, "price_taking_order", "DENS"));
        }
        if (includeScenarioBuilder) {
            expectedSettings.put("scenariobuilder", scenarioBuilder);
        }
        assertThat(settings).isEqualTo(expectedSettings);
    }

    @Test
    void buildJsonForStudyGeneration_shouldNotRequireThermalTypes_whenNoThermalTrajectoryPresent() {
        var areaTrajectory = TrajectoryEntity.builder().type("AREA")
                .areaConfigEntities(List.of(AreaConfigEntity.builder().area(AreaEntity.builder().name("FR").build())
                        .unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build()))
                .area("FR").build();
        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory))).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        assertDoesNotThrow(() -> studyGeneratorService.buildJsonForStudyGeneration(1));
    }

    @Test
    void buildJsonForStudyGeneration_shouldSucceed_whenAllThermalTypesPresent() {
        Set<TrajectoryEntity> trajectories = new LinkedHashSet<>();
        for (String type : List.of("THERMAL_CAPACITY", "THERMAL_TECHNICAL_SPECIFIC_PARAMETER",
                "THERMAL_TECHNICAL_MODULATION_PARAMETER", "THERMAL_TECHNICAL_COMMON_PARAMETER",
                "THERMAL_ECONOMIC_COST_PARAMETER", "THERMAL_ECONOMIC_PARAMETER")) {
            trajectories.add(TrajectoryEntity.builder().type(type).fileName(type.toLowerCase()).build());
        }
        var study = StudyEntity.builder().id(1).name("studyTest").trajectories(trajectories).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        assertDoesNotThrow(() -> studyGeneratorService.buildJsonForStudyGeneration(1));
    }

    @Test
    void buildJsonForStudyGeneration_shouldThrow_whenSomeThermalTypesMissing() {
        var thermalCapacity = TrajectoryEntity.builder().type("THERMAL_CAPACITY").fileName("thermal_capacity").build();
        var economicCost = TrajectoryEntity.builder().type("THERMAL_ECONOMIC_COST_PARAMETER").fileName("cost").build();
        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(thermalCapacity, economicCost))).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(thermalSpecificFileProcessorService.isParamModulationRequired(null, 1)).thenReturn(true);

        assertThatThrownBy(() -> studyGeneratorService.buildJsonForStudyGeneration(1))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("THERMAL_TECHNICAL_SPECIFIC_PARAMETER")
                .hasMessageContaining("THERMAL_TECHNICAL_MODULATION_PARAMETER")
                .hasMessageContaining("THERMAL_TECHNICAL_COMMON_PARAMETER")
                .hasMessageContaining("THERMAL_ECONOMIC_PARAMETER")
                .hasMessageNotContaining("THERMAL_CAPACITY,")
                .hasMessageNotContaining("THERMAL_ECONOMIC_COST_PARAMETER");
    }

    @Test
    void buildJsonForStudyGeneration_shouldNotRequireModulation_whenParamModulationNotRequired() {
        var thermalCapacity = TrajectoryEntity.builder().type("THERMAL_CAPACITY").fileName("thermal_capacity").build();
        var specific = TrajectoryEntity.builder().type("THERMAL_TECHNICAL_SPECIFIC_PARAMETER").fileName("specific").build();
        var common = TrajectoryEntity.builder().type("THERMAL_TECHNICAL_COMMON_PARAMETER").fileName("common").build();
        var economicCost = TrajectoryEntity.builder().type("THERMAL_ECONOMIC_COST_PARAMETER").fileName("cost").build();
        var economic = TrajectoryEntity.builder().type("THERMAL_ECONOMIC_PARAMETER").fileName("economic").build();
        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(thermalCapacity, specific, common, economicCost, economic))).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(thermalSpecificFileProcessorService.isParamModulationRequired(null, 1)).thenReturn(false);
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        assertDoesNotThrow(() -> studyGeneratorService.buildJsonForStudyGeneration(1));
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeScenarioBuilderInSettings_whenScenarioBuilderTrajectoryPresent() throws Exception {

        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();
        var scenarioBuilderTraj = TrajectoryEntity.builder().id(50).type("SCENARIO_BUILDER").fileName("sb_traj.xlsx").build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, scenarioBuilderTraj)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        Map<String, Object> sbMap = new LinkedHashMap<>();
        sbMap.put("climatic_data", List.of("load", "hydro", "wind_onshore@*"));
        sbMap.put("thermal", List.of("nuclear@fr"));
        when(scenarioBuilderToJsonService.buildScenarioBuilderMap(50)).thenReturn(sbMap);

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> settings = mapper.convertValue(studyMap.get("settings"), new TypeReference<>() {});

        assertThat(settings).containsKey("scenariobuilder");
        Map<String, Object> scenariobuilder = mapper.convertValue(settings.get("scenariobuilder"), new TypeReference<>() {});
        assertThat(scenariobuilder).containsEntry("climatic_data", List.of("load", "hydro", "wind_onshore@*"));
        assertThat(scenariobuilder).containsEntry("thermal", List.of("nuclear@fr"));
        verify(scenarioBuilderToJsonService, times(1)).buildScenarioBuilderMap(50);
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeScenarioBuilderWithDedicatedSettingsTrajectory() throws Exception {
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();
        var settingsTraj = TrajectoryEntity.builder().id(20).type("SETTINGS").fileName("settings.xlsx").build();
        var scenarioBuilderTraj = TrajectoryEntity.builder().id(50).type("SCENARIO_BUILDER").fileName("sb_traj.xlsx").build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, settingsTraj, scenarioBuilderTraj)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        Map<String, Object> settingsMap = new LinkedHashMap<>();
        settingsMap.put("general_parameters", Map.of("mode", "economy"));
        when(settingsToJsonService.buildSettingsMap(20)).thenReturn(settingsMap);

        Map<String, Object> sbMap = new LinkedHashMap<>();
        sbMap.put("links", List.of("nl/z_p2h_pachybride"));
        when(scenarioBuilderToJsonService.buildScenarioBuilderMap(50)).thenReturn(sbMap);

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> settings = mapper.convertValue(studyMap.get("settings"), new TypeReference<>() {});

        assertThat(settings).containsKey("general_parameters");
        assertThat(settings).containsKey("scenariobuilder");
        Map<String, Object> scenariobuilder = mapper.convertValue(settings.get("scenariobuilder"), new TypeReference<>() {});
        assertThat(scenariobuilder).containsEntry("links", List.of("nl/z_p2h_pachybride"));
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeMeSection_whenAreaMeTrajectoryPresent() throws Exception {
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();

        var areaMeEntity = AreaEntity.builder().name("area_me").build();
        var areaMeConfig = AreaConfigEntity.builder().area(areaMeEntity).unsuppliedEnergyCost(4000.0).spilledEnergyCost(200.0).build();
        var areaMeTrajectory = TrajectoryEntity.builder().type("AREA_ME").areaConfigEntities(List.of(areaMeConfig)).fileName("area_me.xlsx").build();

        AdequacyModeEntity adequacyModeAreaMe = AdequacyModeEntity.builder().area("area_me").mode("outside").build();
        TrajectoryEntity adequacyTrajectory = TrajectoryEntity.builder()
                .type("ADEQUACY_PATCH")
                .fileName("adq.xlsx")
                .adequacyModeEntities(List.of(adequacyModeAreaMe, AdequacyModeEntity.builder().area("FR").mode("inside").build()))
                .adequacySettingsEntities(Collections.emptyList())
                .build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, areaMeTrajectory, adequacyTrajectory)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        assertThat(studyMap).containsKey("ME");
        Map<String, Object> meMap = mapper.convertValue(studyMap.get("ME"), new TypeReference<>() {});
        assertThat(meMap).containsKey("area_me");

        Map<String, Object> meAreas = mapper.convertValue(meMap.get("area_me"), new TypeReference<>() {});
        assertThat(meAreas).containsKey("area_me");

        Map<String, Object> areaMeData = mapper.convertValue(meAreas.get("area_me"), new TypeReference<>() {});
        assertThat(areaMeData).containsEntry("ui", "AreaUI class as JSON");
        assertThat(areaMeData).containsKey("properties");

        Map<String, Object> properties = mapper.convertValue(areaMeData.get("properties"), new TypeReference<>() {});
        assertThat(properties)
                .containsEntry("energy_cost_unsupplied", 4000.0)
                .containsEntry("energy_cost_spilled", 200.0)
                .containsEntry("adequacy_patch_mode", "outside");
    }

    @ParameterizedTest
    @CsvSource({"late_area, true", "LATE_AREA, true", "missing_area, false"})
    void buildJsonForStudyGeneration_shouldCheckFinalMultiEnergyAreas(
            String configuredArea, boolean expectedSuccess) throws Exception {
        var areaMeTrajectory = TrajectoryEntity.builder().type("AREA_ME").build();
        var adequacyTrajectory = TrajectoryEntity.builder().type("ADEQUACY_PATCH")
                .fileName("adequacy.xlsx")
                .adequacyModeEntities(List.of(AdequacyModeEntity.builder()
                        .area(configuredArea).mode("outside").build()))
                .adequacySettingsEntities(List.of())
                .build();
        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaMeTrajectory, adequacyTrajectory))).build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        Map<String, Object> lateArea = new LinkedHashMap<>();
        lateArea.put("properties", new LinkedHashMap<>());
        doReturn(Map.of("area_me", Map.of("late_area", lateArea)))
                .when(multiEnergyService).buildMultiEnergyMapWithThermalClusterProps(
                        any(), any(), any(), any(), any(), any(), any(), any(),
                        any(), any(), any(), any(), any(), any(), any());

        if (!expectedSuccess) {
            BusinessException exception = assertThrows(BusinessException.class,
                    () -> studyGeneratorService.buildJsonForStudyGeneration(1));
            assertThat(exception.getErrorMessageArguments()).contains("late_area");
            verify(nasFileService, never()).saveFile(anyString(), any(byte[].class), any());
            return;
        }
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var json = new ObjectMapper().readTree(captureGeneratedJson(1));
        assertThat(json.path("studyTest").path("ME").path("area_me").path("late_area")
                .path("properties").path("adequacy_patch_mode").asText()).isEqualTo("outside");
    }

    @Test
    void buildJsonForStudyGeneration_shouldNotIncludeMeSection_whenAreaMeTrajectoryAbsent() throws Exception {
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        assertThat(studyMap).doesNotContainKey("ME");
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeBothAreaMeAndLinkMe_whenBothPresent() throws Exception {
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();

        var areaMeEntity = AreaEntity.builder().name("area_me").build();
        var areaMeConfig = AreaConfigEntity.builder().area(areaMeEntity).unsuppliedEnergyCost(4000.0).spilledEnergyCost(200.0).build();
        var areaMeTrajectory = TrajectoryEntity.builder().type("AREA_ME").areaConfigEntities(List.of(areaMeConfig)).fileName("area_me.xlsx").build();

        var linkMeEntity = LinkMeEntity.builder()
                .nodeFrom("ME")
                .nodeTo("FR")
                .directMw(1200.0)
                .indirectMw(1300.0)
                .hurdleCostsDirect(0.1)
                .hurdleCostsIndirect(0.3)
                .build();
        var linkMeTrajectory = TrajectoryEntity.builder()
                .type("LINK_ME")
                .fileName("link_me.xlsx")
                .linkMeEntities(List.of(linkMeEntity))
                .build();

        AdequacyModeEntity adequacyModeAreaMe = AdequacyModeEntity.builder().area("area_me").mode("outside").build();
        TrajectoryEntity adequacyTrajectory = TrajectoryEntity.builder()
                .type("ADEQUACY_PATCH")
                .fileName("adq.xlsx")
                .adequacyModeEntities(List.of(adequacyModeAreaMe, AdequacyModeEntity.builder().area("FR").mode("inside").build()))
                .adequacySettingsEntities(Collections.emptyList())
                .build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, areaMeTrajectory, linkMeTrajectory, adequacyTrajectory)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        assertThat(studyMap).containsKey("ME");
        Map<String, Object> meMap = mapper.convertValue(studyMap.get("ME"), new TypeReference<>() {});
        assertThat(meMap).containsKeys("area_me", "links_me");
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeLoadsInAreaMe_whenLoadsPresentForAreaMe() throws Exception {
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();

        var areaMeEntity = AreaEntity.builder().name("V_ME_H2_SHORT_FR").build();
        var areaMeConfig = AreaConfigEntity.builder().area(areaMeEntity).unsuppliedEnergyCost(5376.0).spilledEnergyCost(0.0).build();
        var areaMeTrajectory = TrajectoryEntity.builder().type("AREA_ME").areaConfigEntities(List.of(areaMeConfig)).fileName("area_me.xlsx").build();

        AdequacyModeEntity adequacyModeAreaMe = AdequacyModeEntity.builder().area("V_ME_H2_SHORT_FR").mode("inside").build();
        TrajectoryEntity adequacyTrajectory = TrajectoryEntity.builder()
                .type("ADEQUACY_PATCH")
                .fileName("adq.xlsx")
                .adequacyModeEntities(List.of(adequacyModeAreaMe, AdequacyModeEntity.builder().area("FR").mode("inside").build()))
                .adequacySettingsEntities(Collections.emptyList())
                .build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, areaMeTrajectory, adequacyTrajectory)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        when(loadToJsonService.getListArrowLoadMeFilesFromStudy(study)).thenReturn(
                Map.of(AreaKey.of("V_ME_H2_SHORT_FR"), List.of("load_V_ME_H2_SHORT_FR_2026-2027.txt.70bc925d-4887-463c-b9c6-2ac90ea44188.arrow"))
        );

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        assertThat(studyMap).containsKey("ME");
        Map<String, Object> meMap = mapper.convertValue(studyMap.get("ME"), new TypeReference<>() {});
        assertThat(meMap).containsKey("area_me").doesNotContainKey("loads_me");

        Map<String, Object> areaMe = mapper.convertValue(meMap.get("area_me"), new TypeReference<>() {});
        Map<String, Object> areaData = mapper.convertValue(areaMe.get("V_ME_H2_SHORT_FR"), new TypeReference<>() {});
        assertThat(areaData.get("loads")).isEqualTo(
                List.of("load_V_ME_H2_SHORT_FR_2026-2027.txt.70bc925d-4887-463c-b9c6-2ac90ea44188.arrow")
        );
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeLoadsInAreaMe_whenLoadMeTrajectoryAttachedToStudy() throws Exception {
        var areaEntity = AreaEntity.builder().name("FR").build();
        var areaConfig = AreaConfigEntity.builder().area(areaEntity).unsuppliedEnergyCost(3000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(areaConfig)).area("FR").build();

        var areaMeEntity = AreaEntity.builder().name("V_ME_H2_SHORT_FR").build();
        var areaMeConfig = AreaConfigEntity.builder().area(areaMeEntity).unsuppliedEnergyCost(5376.0).spilledEnergyCost(0.0).build();
        var areaMeTrajectory = TrajectoryEntity.builder().type("AREA_ME").areaConfigEntities(List.of(areaMeConfig)).fileName("area_me.xlsx").build();

        var loadMeEntity = LoadEntity.builder()
                .id(99)
                .fileName("load_v_me_h2_short_fr_2026-2027.csv")
                .area("V_ME_H2_SHORT_FR")
                .build();
        var loadMeTrajectory = TrajectoryEntity.builder()
                .type("LOAD_ME")
                .fileName("load_me_dataset")
                .loadEntities(Set.of(loadMeEntity))
                .build();

        AdequacyModeEntity adequacyModeAreaMe = AdequacyModeEntity.builder().area("V_ME_H2_SHORT_FR").mode("inside").build();
        TrajectoryEntity adequacyTrajectory = TrajectoryEntity.builder()
                .type("ADEQUACY_PATCH")
                .fileName("adq.xlsx")
                .adequacyModeEntities(List.of(adequacyModeAreaMe, AdequacyModeEntity.builder().area("FR").mode("inside").build()))
                .adequacySettingsEntities(Collections.emptyList())
                .build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, areaMeTrajectory, loadMeTrajectory, adequacyTrajectory)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        when(loadToJsonService.getListArrowLoadMeFilesFromStudy(study)).thenReturn(
                Map.of(AreaKey.of("V_ME_H2_SHORT_FR"), List.of("load_v_me_h2_short_fr_2026-2027.csv.uuid.arrow"))
        );

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        assertThat(studyMap).containsKey("ME");
        Map<String, Object> meMap = mapper.convertValue(studyMap.get("ME"), new TypeReference<>() {});
        assertThat(meMap).containsKey("area_me").doesNotContainKey("loads_me");

        Map<String, Object> areaMe = mapper.convertValue(meMap.get("area_me"), new TypeReference<>() {});
        Map<String, Object> areaData = mapper.convertValue(areaMe.get("V_ME_H2_SHORT_FR"), new TypeReference<>() {});
        assertThat(areaData.get("loads")).isEqualTo(
                List.of("load_v_me_h2_short_fr_2026-2027.csv.uuid.arrow")
        );
    }

    @Test
    void buildJsonForStudyGeneration_shouldKeepLoadsMeSeparateFromStandardAreas() throws Exception {
        var atEntity = AreaEntity.builder().name("AT").build();
        var atConfig = AreaConfigEntity.builder().area(atEntity).unsuppliedEnergyCost(4000.0).spilledEnergyCost(0.0).build();
        var beEntity = AreaEntity.builder().name("BE").build();
        var beConfig = AreaConfigEntity.builder().area(beEntity).unsuppliedEnergyCost(4000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(atConfig, beConfig)).build();

        var zP2gLongFrEntity = AreaEntity.builder().name("Z_P2G_LONG_FR").build();
        var zP2gLongFrConfig = AreaConfigEntity.builder().area(zP2gLongFrEntity).unsuppliedEnergyCost(0.0).spilledEnergyCost(0.0).build();
        var zMeConsoEntity = AreaEntity.builder().name("Z_ME_CONSOELEC").build();
        var zMeConsoConfig = AreaConfigEntity.builder().area(zMeConsoEntity).unsuppliedEnergyCost(0.0).spilledEnergyCost(0.0).build();
        var vMeH2LongIberEntity = AreaEntity.builder().name("V_ME_H2_LONG_IBER").build();
        var vMeH2LongIberConfig = AreaConfigEntity.builder().area(vMeH2LongIberEntity).unsuppliedEnergyCost(0.0).spilledEnergyCost(0.0).build();

        var areaMeTrajectory = TrajectoryEntity.builder()
                .type("AREA_ME")
                .areaConfigEntities(List.of(zP2gLongFrConfig, zMeConsoConfig, vMeH2LongIberConfig))
                .fileName("area_me.xlsx")
                .build();

        var loadMeTrajectory = TrajectoryEntity.builder()
                .type("LOAD_ME")
                .fileName("load_me_dataset")
                .loadEntities(Collections.emptySet())
                .build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, areaMeTrajectory, loadMeTrajectory)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        when(loadToJsonService.getListArrowLoadFilesByAreaFromStudy(study)).thenReturn(Collections.emptyMap());
        when(loadToJsonService.getListArrowLoadMeFilesFromStudy(study)).thenReturn(
                new LinkedHashMap<>(Map.of(
                        AreaKey.of("V_ME_H2_LONG_IBER"), List.of("load_v_me_h2_long_iber_2026-2027.csv.uuid3.arrow"),
                        AreaKey.of("Z_ME_CONSOELEC"), List.of("load_z_me_consoelec_2026-2027.csv.uuid4.arrow")
                ))
        );

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        Map<String, Object> areas = mapper.convertValue(studyMap.get("areas"), new TypeReference<>() {});
        assertThat(areas).containsKeys("AT", "BE");

        Map<String, Object> atArea = mapper.convertValue(areas.get("AT"), new TypeReference<>() {});
        assertThat(atArea.get("loads")).isEqualTo("No LOAD files for this area");

        Map<String, Object> beArea = mapper.convertValue(areas.get("BE"), new TypeReference<>() {});
        assertThat(beArea.get("loads")).isEqualTo("No LOAD files for this area");

        assertThat(studyMap).containsKey("ME");
        Map<String, Object> meMap = mapper.convertValue(studyMap.get("ME"), new TypeReference<>() {});
        assertThat(meMap).containsKey("area_me").doesNotContainKey("loads_me");

        Map<String, Object> areaMe = mapper.convertValue(meMap.get("area_me"), new TypeReference<>() {});
        assertThat(areaMe).containsKeys("Z_P2G_LONG_FR", "Z_ME_CONSOELEC", "V_ME_H2_LONG_IBER");

        Map<String, Object> zP2gLongFr = mapper.convertValue(areaMe.get("Z_P2G_LONG_FR"), new TypeReference<>() {});
        assertThat(zP2gLongFr.get("loads")).isEqualTo("No LOAD files for this area");

        Map<String, Object> zMeConso = mapper.convertValue(areaMe.get("Z_ME_CONSOELEC"), new TypeReference<>() {});
        assertThat(zMeConso.get("loads")).isEqualTo(List.of("load_z_me_consoelec_2026-2027.csv.uuid4.arrow"));

        Map<String, Object> vMeH2LongIber = mapper.convertValue(areaMe.get("V_ME_H2_LONG_IBER"), new TypeReference<>() {});
        assertThat(vMeH2LongIber.get("loads")).isEqualTo(List.of("load_v_me_h2_long_iber_2026-2027.csv.uuid3.arrow"));
    }

    @Test
    void buildJsonForStudyGeneration_shouldIncludeThermalsInAreaMe_whenThermalCapacityMeTrajectoryAttachedToStudy() throws Exception {
        var atEntity = AreaEntity.builder().name("AT").build();
        var atConfig = AreaConfigEntity.builder().area(atEntity).unsuppliedEnergyCost(4000.0).spilledEnergyCost(0.0).build();
        var areaTrajectory = TrajectoryEntity.builder().type("AREA").areaConfigEntities(List.of(atConfig)).build();

        var vMeH2ShortFrEntity = AreaEntity.builder().name("V_ME_H2_SHORT_FR").build();
        var vMeH2ShortFrConfig = AreaConfigEntity.builder().area(vMeH2ShortFrEntity).unsuppliedEnergyCost(0.0).spilledEnergyCost(0.0).build();
        var areaMeTrajectory = TrajectoryEntity.builder()
                .type("AREA_ME")
                .areaConfigEntities(List.of(vMeH2ShortFrConfig))
                .fileName("area_me.xlsx")
                .build();

        var thermalMeTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY_ME")
                .fileName("thermal_me.xlsx")
                .horizon("2026-2027")
                .build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaTrajectory, areaMeTrajectory, thermalMeTrajectory)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        var thermalMeDto = ThermalMEClusterGenerationDto.builder()
                .group("GAS")
                .enabled(true)
                .unitCount(1)
                .marginalCost(50.0)
                .nominalCapacity(100.0)
                .tsList(List.of("arrow_file_1.arrow"))
                .build();

        when(thermalPropertiesAssemblerService.assembleThermalMeProperties(thermalMeTrajectory))
                .thenReturn(Map.of(AreaClusterKey.of("V_ME_H2_SHORT_FR", "IMPORT_CANALISATION"), thermalMeDto.toBuilder().name("IMPORT_CANALISATION").build()));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});

        assertThat(studyMap).containsKey("ME");
        Map<String, Object> meMap = mapper.convertValue(studyMap.get("ME"), new TypeReference<>() {});
        assertThat(meMap).containsKey("area_me");

        Map<String, Object> areaMe = mapper.convertValue(meMap.get("area_me"), new TypeReference<>() {});
        assertThat(areaMe).containsKey("V_ME_H2_SHORT_FR");

        Map<String, Object> areaData = mapper.convertValue(areaMe.get("V_ME_H2_SHORT_FR"), new TypeReference<>() {});
        assertThat(areaData).containsKey("thermals_me");

        Map<String, Object> thermals = mapper.convertValue(areaData.get("thermals_me"), new TypeReference<>() {});
        assertThat(thermals).containsKey("V_ME_H2_SHORT_FR_IMPORT_CANALISATION");

        Map<String, Object> clusterData = mapper.convertValue(thermals.get("V_ME_H2_SHORT_FR_IMPORT_CANALISATION"), new TypeReference<>() {});
        assertThat(clusterData).containsKeys("properties", "modulation", "series");
        assertThat(clusterData.get("series")).isEqualTo(List.of("arrow_file_1.arrow"));

        Map<String, Object> properties = mapper.convertValue(clusterData.get("properties"), new TypeReference<>() {});
        assertThat(properties.get("group")).isEqualTo("GAS");
        assertThat(properties.get("enabled")).isEqualTo(true);
        assertThat(properties.get("unit_count")).isEqualTo(1);
        assertThat(properties.get("marginal_cost")).isEqualTo(50.0);
        assertThat(properties.get("nominal_capacity")).isEqualTo(100.0);
    }

    @Test
    void buildJsonForStudyGeneration_shouldDispatchThermalsPerArea_whenMultipleThermalMeClustersPresent() throws Exception {
        var area1 = AreaEntity.builder().name("AREA_ME_1").build();
        var area1Config = AreaConfigEntity.builder().area(area1).unsuppliedEnergyCost(0.0).spilledEnergyCost(0.0).build();
        var area2 = AreaEntity.builder().name("AREA_ME_2").build();
        var area2Config = AreaConfigEntity.builder().area(area2).unsuppliedEnergyCost(0.0).spilledEnergyCost(0.0).build();

        var areaMeTrajectory = TrajectoryEntity.builder()
                .type("AREA_ME")
                .areaConfigEntities(List.of(area1Config, area2Config))
                .fileName("area_me.xlsx")
                .build();

        var thermalMeTrajectory = TrajectoryEntity.builder()
                .type("THERMAL_CAPACITY_ME")
                .fileName("thermal_me.xlsx")
                .horizon("2030")
                .build();

        var study = StudyEntity.builder().id(1).name("studyTest")
                .trajectories(new LinkedHashSet<>(List.of(areaMeTrajectory, thermalMeTrajectory)))
                .build();
        when(studyRepository.findById(1)).thenReturn(Optional.of(study));
        when(antaresDataManagerProperties.getStudyJsonOutputDirectory()).thenReturn("output");

        var dto1 = ThermalMEClusterGenerationDto.builder()
                .group("GAS")
                .enabled(true)
                .tsList(List.of("ts1.arrow"))
                .build();
        var dto2 = ThermalMEClusterGenerationDto.builder()
                .group("OIL")
                .enabled(false)
                .tsList(List.of("ts2.arrow"))
                .build();

        when(thermalPropertiesAssemblerService.assembleThermalMeProperties(thermalMeTrajectory))
                .thenReturn(Map.of(
                        AreaClusterKey.of("AREA_ME_1", "CLUSTER_A"), dto1.toBuilder().name("CLUSTER_A").build(),
                        AreaClusterKey.of("AREA_ME_2", "CLUSTER_B"), dto2.toBuilder().name("CLUSTER_B").build()
                ));

        studyGeneratorService.buildJsonForStudyGeneration(1);

        var mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(captureGeneratedJson(1), new TypeReference<>() {});
        Map<String, Object> studyMap = mapper.convertValue(root.get("studyTest"), new TypeReference<>() {});
        Map<String, Object> meMap = mapper.convertValue(studyMap.get("ME"), new TypeReference<>() {});
        Map<String, Object> areaMe = mapper.convertValue(meMap.get("area_me"), new TypeReference<>() {});

        Map<String, Object> area1Data = mapper.convertValue(areaMe.get("AREA_ME_1"), new TypeReference<>() {});
        Map<String, Object> area1Thermals = mapper.convertValue(area1Data.get("thermals_me"), new TypeReference<>() {});
        assertThat(area1Thermals).containsKey("AREA_ME_1_CLUSTER_A").doesNotContainKey("AREA_ME_2_CLUSTER_B");

        Map<String, Object> area2Data = mapper.convertValue(areaMe.get("AREA_ME_2"), new TypeReference<>() {});
        Map<String, Object> area2Thermals = mapper.convertValue(area2Data.get("thermals_me"), new TypeReference<>() {});
        assertThat(area2Thermals).containsKey("AREA_ME_2_CLUSTER_B").doesNotContainKey("AREA_ME_1_CLUSTER_A");
    }
}
