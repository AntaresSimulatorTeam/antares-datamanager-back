package com.rte_france.antares.datamanager_back.service;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.StsConstraintParameterDTO;
import com.rte_france.antares.datamanager_back.dto.StsGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.WarningRepository;
import com.rte_france.antares.datamanager_back.repository.model.StConstraintsHoursEntity;
import com.rte_france.antares.datamanager_back.repository.model.StConstraintsParameterEntity;
import com.rte_france.antares.datamanager_back.repository.model.StStorageEntity;
import com.rte_france.antares.datamanager_back.repository.model.StudyEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.repository.model.WarningCode;
import com.rte_france.antares.datamanager_back.repository.model.WarningLevel;
import com.rte_france.antares.datamanager_back.repository.model.WarningMessageEntity;
import com.rte_france.antares.datamanager_back.service.common.impl.NasFileService;
import com.rte_france.antares.datamanager_back.service.sts.impl.StsPropertiesAssemblerServiceImpl;
import com.rte_france.antares.datamanager_back.service.sts.StsTsFile;
import com.rte_france.antares.datamanager_back.service.study.impl.StsToJsonService;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaClusterKey;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesMatrix;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesMatrixColumn;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesReader;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesWriter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;


import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.*;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class StsPropertiesAssemblerServiceImplTest {

    @Mock
    private AntaresDataManagerProperties antaresDataManagerProperties;
    @Mock
    private NasFileService nasFileService;
    @Mock
    private TimeSeriesWriter timeSeriesWriter;
    @Mock
    private TimeSeriesReader timeSeriesReader;
    @Mock
    private AreaRepository areaRepository;
    @TempDir
    Path tempDir;

    @InjectMocks
    private StsPropertiesAssemblerServiceImpl stsPropertiesAssemblerService;

    private AutoCloseable mocks;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getStsDirectory()).thenReturn("sts");
        ReflectionTestUtils.setField(stsPropertiesAssemblerService, "antaresDataManagerProperties", antaresDataManagerProperties);
        ReflectionTestUtils.setField(stsPropertiesAssemblerService, "nasFileService", nasFileService);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    void assembleStsProperties_ShouldReturnMappedProperties() {
        // Given
        StStorageEntity stStorage1 = StStorageEntity.builder()
                .allowOverflow(false)
                .area("FR")
                .name("Storage1")
                .groupe("Group1")
                .injection(new BigDecimal("10.5"))
                .withdrawal(new BigDecimal("5.2"))
                .storage(new BigDecimal("100.0"))
                .efficiencyInjection(new BigDecimal("0.9"))
                .efficiencyWithdrawal(new java.math.BigDecimal("0.2")) // StStorageEntity has Integer for efficiencyWithdrawal
                .initialLevel(new BigDecimal("0.5"))
                .initialLevelOptim(true)
                .enabled(true)
                .tsPath(null)
                .build();

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .stStorageEntities(List.of(stStorage1))
                .build();

        StudyEntity study = StudyEntity.builder()
                .trajectories(Set.of(trajectory))
                .build();

        // When
        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        // Then
        assertEquals(1, result.size());
        assertTrue(result.containsKey(AreaClusterKey.of("FR", "Storage1")));
        StsGenerationDTO dto = result.get(AreaClusterKey.of("FR", "Storage1"));
        assertEquals(true, dto.getEnabled());
        assertEquals("Group1", dto.getGroupe());
        assertEquals(10, dto.getInjection());
        assertEquals(5, dto.getWithdrawal());
        assertEquals(100.0, dto.getStorage());
        assertEquals(0.9, dto.getEfficiencyInjection());
        assertEquals(0.2, dto.getEfficiencyWithdrawal());
        assertEquals(0.5, dto.getInitialLevel());
        assertEquals(true, dto.getInitialLevelOptim());
    }

    @Test
    void assembleStsMeProperties_ShouldReturnEmptyMapWhenTrajectoryIsNull() {
        Map<AreaClusterKey, StsGenerationDTO> result =
                stsPropertiesAssemblerService.assembleStsMeProperties(null, null);

        assertThat(result).isEmpty();
    }

    @Test
    void assembleStsProperties_ShouldIncludeStoredOverflowValuesInJson() {
        StStorageEntity allowed = StStorageEntity.builder()
                .area("FR").name("allowed").storage(BigDecimal.ONE).allowOverflow(true).build();
        StStorageEntity disallowed = StStorageEntity.builder()
                .area("FR").name("disallowed").storage(BigDecimal.ONE).allowOverflow(false).build();
        TrajectoryEntity trajectory = TrajectoryEntity.builder().type(TrajectoryType.STS.name())
                .stStorageEntities(List.of(allowed, disallowed)).build();
        StudyEntity study = StudyEntity.builder().trajectories(Set.of(trajectory)).build();

        Map<AreaClusterKey, StsGenerationDTO> assembled = stsPropertiesAssemblerService.assembleStsProperties(study);
        Map<String, Object> json = new StsToJsonService().stsMapGenerator("FR", assembled);

        assertThat(((Map<?, ?>) ((Map<?, ?>) json.get("FR_allowed")).get("properties")).get("allow_overflow"))
                .isEqualTo(true);
        assertThat(((Map<?, ?>) ((Map<?, ?>) json.get("FR_disallowed")).get("properties")).get("allow_overflow"))
                .isEqualTo(false);
    }

    @Test
    void assembleStsProperties_ShouldRejectNullOverflowBeforeGeneratingFiles() {
        StStorageEntity storage = StStorageEntity.builder()
                .area("FR").name("battery").storage(BigDecimal.ONE)
                .constraintsFlag(true).tsPath("missing").build();
        TrajectoryEntity trajectory = TrajectoryEntity.builder().type(TrajectoryType.STS.name())
                .stStorageEntities(List.of(storage)).build();
        StudyEntity study = StudyEntity.builder().trajectories(Set.of(trajectory)).build();

        assertThatThrownBy(() -> stsPropertiesAssemblerService.assembleStsProperties(study))
                .isInstanceOfSatisfying(BusinessException.class, exception -> {
                    assertThat(exception.getMessage()).contains("Allow_overflow");
                    assertThat(exception.getErrorMessageArguments()).containsExactly("FR", "battery");
                    assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                });
        verifyNoInteractions(timeSeriesReader, nasFileService);
    }

    @Test
    void assembleStsMeProperties_ShouldIgnoreOverflowAndOmitItFromJson() {
        StStorageEntity storage = StStorageEntity.builder()
                .area("FR").name("battery").storage(BigDecimal.ONE).build();
        TrajectoryEntity trajectory = TrajectoryEntity.builder().type(TrajectoryType.STS_ME.name())
                .stStorageEntities(List.of(storage)).build();
        StudyEntity study = StudyEntity.builder().trajectories(Set.of(trajectory)).build();

        Map<AreaClusterKey, StsGenerationDTO> assembled = stsPropertiesAssemblerService.assembleStsMeProperties(study, trajectory);
        Map<String, Object> json = new StsToJsonService().stsMeMapGenerator("FR", assembled);

        assertFalse(((Map<?, ?>) ((Map<?, ?>) json.get("FR_battery")).get("properties"))
                .containsKey("allow_overflow"));
    }

    @Test
    void assembleStsProperties_ShouldHandleMultipleTrajectoriesAndAreas() {
        // Given
        StStorageEntity stStorage1 = StStorageEntity.builder()
                .allowOverflow(false)
                .area("fr")
                .name("S1")
                .enabled(true)
                .injection(BigDecimal.ONE)
                .tsPath("")
                .build();
        TrajectoryEntity traj1 = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .stStorageEntities(List.of(stStorage1))
                .build();

        StStorageEntity stStorage2 = StStorageEntity.builder()
                .allowOverflow(false)
                .area("be")
                .name("S2")
                .enabled(false)
                .withdrawal(BigDecimal.ONE)
                .tsPath("")
                .build();
        TrajectoryEntity traj2 = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .stStorageEntities(List.of(stStorage2))
                .build();

        StudyEntity study = StudyEntity.builder()
                .trajectories(Set.of(traj1, traj2))
                .build();

        // When
        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        // Then
        assertEquals(2, result.size());
        assertTrue(result.containsKey(AreaClusterKey.of("FR", "S1")));
        assertTrue(result.containsKey(AreaClusterKey.of("BE", "S2")));
        assertEquals(true, result.get(AreaClusterKey.of("FR", "S1")).getEnabled());
        assertEquals(false, result.get(AreaClusterKey.of("BE", "S2")).getEnabled());
    }

    @Test
    void assembleStsProperties_ShouldSkipNonStsTrajectories() {
        // Given
        TrajectoryEntity traj1 = TrajectoryEntity.builder()
                .type(TrajectoryType.AREA.name())
                .stStorageEntities(List.of(StStorageEntity.builder().area("FR").name("S1").build()))
                .build();

        StudyEntity study = StudyEntity.builder()
                .trajectories(Set.of(traj1))
                .build();

        // When
        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        // Then
        assertTrue(result.isEmpty());
    }

    @Test
    void assembleStsProperties_ShouldHandleNullFields() {
        // Given
        StStorageEntity stStorage = StStorageEntity.builder()
                .allowOverflow(false)
                .area("FR")
                .name("S1")
                .storage(BigDecimal.TEN)
                .tsPath(null)
                .build();
        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .stStorageEntities(List.of(stStorage))
                .build();
        StudyEntity study = StudyEntity.builder()
                .trajectories(Set.of(trajectory))
                .build();

        // When
        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        // Then
        StsGenerationDTO dto = result.get(AreaClusterKey.of("FR", "S1"));
        assertEquals(false, dto.getEnabled());
        assertEquals(0, dto.getInjection());
        assertEquals(0, dto.getWithdrawal());
        assertEquals(false, dto.getInitialLevelOptim());
    }

    @Test
    void assembleStsProperties_ShouldExcludeClustersWithZeroTotalCapacity() {
        // Given
        StStorageEntity stStorageZero = StStorageEntity.builder()
                .area("FR")
                .name("ZeroCapacity")
                .injection(BigDecimal.ZERO)
                .withdrawal(BigDecimal.ZERO)
                .storage(BigDecimal.ZERO)
                .tsPath("")
                .build();

        StStorageEntity stStoragePartial = StStorageEntity.builder()
                .allowOverflow(false)
                .area("FR")
                .name("PartialCapacity")
                .injection(BigDecimal.ZERO)
                .withdrawal(new BigDecimal("1.0"))
                .storage(BigDecimal.ZERO)
                .tsPath("")
                .build();

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .stStorageEntities(List.of(stStorageZero, stStoragePartial))
                .build();

        StudyEntity study = StudyEntity.builder()
                .trajectories(Set.of(trajectory))
                .build();

        // When
        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        // Then
        assertEquals(1, result.size());
        assertTrue(result.containsKey(AreaClusterKey.of("FR", "PartialCapacity")));
        assertFalse(result.containsKey(AreaClusterKey.of("FR", "ZeroCapacity")));
    }

    @Test
    void shouldReturnEmptyListWhenEntityIsNull() {
        List<String> result = stsPropertiesAssemblerService.createMatrixStsTsFiles(null, "2030");

        assertTrue(result.isEmpty());
    }

    @Test
    void shouldReturnEmptyListWhenTsPathIsBlank() {
        StStorageEntity entity = new StStorageEntity();
        entity.setTsPath("   ");

        List<String> result = stsPropertiesAssemblerService.createMatrixStsTsFiles(entity, "2030");
        assertTrue(result.isEmpty());
    }

    @Test
    void shouldSaveAllFilesWhenAllRequiredFilesExist() throws Exception {
        // given
        StStorageEntity entity = new StStorageEntity();
        entity.setTsPath(tempDir.toString());
        String horizon = "2030";

        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1, 2, 3});

        for (StsTsFile file : StsTsFile.requiredFiles()) {
            Files.createFile(file.resolve(tempDir));
        }
        when(nasFileService.readMatrix(any(Path.class), eq(horizon), any(), any())).thenReturn(mock(TimeSeriesMatrix.class));
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("/output"))).thenReturn("saved.csv");

        // when
        List<String> result = stsPropertiesAssemblerService.createMatrixStsTsFiles(entity, horizon);

        // then
        assertEquals(5, result.size());
    }

    @Test
    void shouldGeneratePresentOptionalSeriesFiles() throws Exception {
        for (StsTsFile file : StsTsFile.requiredFiles()) {
            Files.createFile(file.resolve(tempDir));
        }
        Files.createFile(tempDir.resolve("COST.xlsx"));
        Files.createFile(tempDir.resolve("variation_cost.xlsx"));
        StStorageEntity entity = StStorageEntity.builder()
                .tsPath(tempDir.toString()).build();
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        when(nasFileService.readMatrix(any(Path.class), eq("2030"), any(), any()))
                .thenReturn(mock(TimeSeriesMatrix.class));
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("output")))
                .thenAnswer(invocation -> invocation.getArgument(1) + ".arrow");

        assertThat(stsPropertiesAssemblerService.createMatrixStsTsFiles(entity, "2030"))
                .containsExactly("inflows.xlsx.arrow", "lower_curve.xlsx.arrow", "Pmax_injection.xlsx.arrow",
                        "Pmax_soutirage.xlsx.arrow", "upper_curve.xlsx.arrow", "COST.xlsx.arrow",
                        "variation_cost.xlsx.arrow");
    }

    @Test
    void shouldRejectAmbiguousOptionalSeriesNamesBeforeReadingFiles() throws Exception {
        Files.createFile(tempDir.resolve("cost.xlsx"));
        Files.createFile(tempDir.resolve("COST.xlsx"));
        StStorageEntity entity = StStorageEntity.builder()
                .tsPath(tempDir.toString()).build();

        assertThatThrownBy(() -> stsPropertiesAssemblerService.createMatrixStsTsFiles(entity, "2030"))
                .isInstanceOfSatisfying(BusinessException.class, exception -> {
                    assertThat(exception.getMessage()).isEqualTo("Invalid or ambiguous optional STS series file {0} in {1}");
                    assertThat(exception.getErrorMessageArguments()).containsExactly("cost.xlsx", tempDir.toString());
                    assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                });
        verifyNoInteractions(timeSeriesReader, nasFileService);
    }

    @Test
    void shouldFindMeTrajectoryInStudyWhenNotExplicitlyProvided() {
        StStorageEntity storage = StStorageEntity.builder()
                .area("fr").name("battery").storage(BigDecimal.ONE).build();
        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS_ME.name()).stStorageEntities(List.of(storage)).build();
        StudyEntity study = StudyEntity.builder().horizon("2029-2030").trajectories(Set.of(trajectory)).build();

        assertThat(stsPropertiesAssemblerService.assembleStsMeProperties(study, null)).containsKey(AreaClusterKey.of("FR", "battery"));
        assertThat(storage.getTrajectory()).isSameAs(trajectory);
    }

    @Test
    void shouldThrowBusinessExceptionWhenARequiredFileIsMissing() throws Exception {
        // given
        StStorageEntity entity = new StStorageEntity();
        entity.setTsPath(tempDir.toString());

        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");

        // create all files except one
        StsTsFile missing = StsTsFile.INFLOWS;

        for (StsTsFile file : StsTsFile.values()) {
            if (file != missing) {
                Files.createFile(file.resolve(tempDir));
            }
        }

        // when / then
        assertThatThrownBy(() -> stsPropertiesAssemblerService.createMatrixStsTsFiles(entity, "2030"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getMessage()).contains("Required STS series file not found");
                    assertThat(be.getErrorMessageArguments()).contains(missing.resolve(tempDir).toString());
                });

        verifyNoInteractions(nasFileService);
    }

    @Test
    void shouldThrowBusinessExceptionOnIOException() throws Exception {
        // given
        StStorageEntity entity = new StStorageEntity();
        entity.setTsPath(tempDir.toString());

        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");

        for (StsTsFile file : StsTsFile.values()) {
            Files.createFile(file.resolve(tempDir));
        }

        when(nasFileService.readMatrix(any(Path.class), any(), any(), any()))
                .thenThrow(new RuntimeException("NAS error"));

        // when / then
        assertThatThrownBy(() -> stsPropertiesAssemblerService.createMatrixStsTsFiles(entity, "2030"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("NAS error");
    }

    @Test
    void shouldPropagateBusinessExceptionWhenSheetNotFound() throws Exception {
        // given — use a path with /series/<trajectory>/<cluster>/<area> to get a meaningful display path
        Path seriesDir = tempDir.resolve("series").resolve("example_FR_AFL-Test").resolve("battery_2h").resolve("FR");
        Files.createDirectories(seriesDir);
        StStorageEntity entity = new StStorageEntity();
        entity.setTsPath(seriesDir.toString());
        entity.setGroupe("battery");
        String horizon = "2030";

        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");

        for (StsTsFile file : StsTsFile.values()) {
            Files.createFile(file.resolve(seriesDir));
        }

        BusinessException originalEx = BusinessException.builder()
                .message("Horizon {0} does not exist in file: {1}")
                .errorMessageArguments(List.of(horizon, "inflows.xlsx"))
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();

        when(nasFileService.readMatrix(any(Path.class), eq(horizon), any(), any())).thenThrow(originalEx);

        BusinessException exception = assertThrows(BusinessException.class, () -> stsPropertiesAssemblerService.createMatrixStsTsFiles(entity, horizon));

        assertAll(
                () -> assertEquals("{0} for series in {1} for STS {2}", exception.getMessage()),
                () -> assertTrue(exception.getErrorMessageArguments().contains("Horizon {0} does not exist in file: {1}")),
                () -> assertTrue(exception.getErrorMessageArguments().contains("example_FR_AFL-Test/battery_2h/FR")),
                () -> assertTrue(exception.getErrorMessageArguments().contains("battery")),
                () -> assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus())
        );

    }

    @Test
    void assembleStsProperties_ShouldPopulateConstraintParameters() throws Exception {
        // Given — constraint xlsx file must exist so buildStorageConstraintsContext doesn't skip it
        Path stsDir = tempDir.resolve("trajectories").resolve("sts");
        Files.createDirectories(stsDir);
        Files.createFile(stsDir.resolve("Additional-constraints.xlsx"));

        StConstraintsHoursEntity hour1 = StConstraintsHoursEntity.builder()
                .occurrence(1).startHour(8).endHour(20).build();
        StConstraintsHoursEntity hour2 = StConstraintsHoursEntity.builder()
                .occurrence(2).startHour(0).endHour(6).build();

        StConstraintsParameterEntity param = StConstraintsParameterEntity.builder()
                .name("daily_min_ev_fr")
                .zone("FR")
                .variable("injection")
                .operator("greater")
                .enabled(true)
                .hours(List.of(hour1, hour2))
                .build();

        StStorageEntity storage = StStorageEntity.builder()
                .allowOverflow(false)
                .id(1)
                .area("FR")
                .name("ev_FR")
                .injection(new BigDecimal("100"))
                .constraintsFlag(true)
                .constraintsPath("Additional-constraints.xlsx")
                .parameters(List.of(param))
                .tsPath(null)
                .build();

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .area("FR")
                .stStorageEntities(List.of(storage))
                .build();

        StudyEntity study = StudyEntity.builder()
                .trajectories(Set.of(trajectory))
                .build();

        // Mock constraints file processing: return a matrix with one column matching the param name
        TimeSeriesMatrix matrix = new TimeSeriesMatrix(
                List.of(new TimeSeriesMatrixColumn("daily_min_ev_fr", new double[]{1.0})));
        when(timeSeriesReader.readSelectedColumnsFromXlsx(any(Path.class), any(), any())).thenReturn(matrix);
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        when(nasFileService.saveMatrixBytesToNas(any(), eq("daily_min_ev_fr.csv"), any()))
                .thenReturn("daily_min_ev_fr.csv.abc123.arrow");

        // When
        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        // Then
        StsGenerationDTO dto = result.get(AreaClusterKey.of("FR", "ev_FR"));
        assertNotNull(dto.getConstraintParameters());
        assertEquals(1, dto.getConstraintParameters().size());

        StsConstraintParameterDTO constraintParam = dto.getConstraintParameters().get("daily_min_ev_fr");
        assertNotNull(constraintParam);
        assertEquals("injection", constraintParam.getVariable());
        assertEquals("greater", constraintParam.getOperator());
        assertEquals("true", constraintParam.getEnabled());
        assertEquals(
                List.of(
                        List.of(8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20),
                        List.of(0, 1, 2, 3, 4, 5, 6)
                ),
                constraintParam.getHours()
        );
    }

    @Test
    void assembleStsProperties_ShouldHaveNullConstraintParametersWhenConstraintsFlagFalse() {
        // Given — constraintsFlag not set: entity is eligible (non-zero capacity) but has no constraints
        StStorageEntity storage = StStorageEntity.builder()
                .allowOverflow(false)
                .id(1)
                .area("FR")
                .name("S1")
                .injection(new BigDecimal("100"))
                .constraintsFlag(false)
                .parameters(null)
                .tsPath(null)
                .build();

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .stStorageEntities(List.of(storage))
                .build();

        StudyEntity study = StudyEntity.builder()
                .trajectories(Set.of(trajectory))
                .build();

        // When
        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        // Then
        assertNull(result.get(AreaClusterKey.of("FR", "S1")).getConstraintParameters());
    }

    @Test
    void assembleStsProperties_ShouldPopulateConstraintParameters_WhenNameHasNoAreaSuffix() throws Exception {
        // Reproduces the bug: param name "daily_min" has no "_fr" suffix, but zone="FR" → must still be included
        Path stsDir = tempDir.resolve("trajectories").resolve("sts");
        Files.createDirectories(stsDir);
        Files.createFile(stsDir.resolve("Additional-constraints.xlsx"));

        StConstraintsParameterEntity param = StConstraintsParameterEntity.builder()
                .name("daily_min")      // no area suffix — this is the key difference
                .zone("FR")             // zone is the actual area identifier
                .variable("injection")
                .operator("greater")
                .enabled(true)
                .hours(List.of(StConstraintsHoursEntity.builder().occurrence(1).startHour(8).endHour(20).build()))
                .build();

        StStorageEntity storage = StStorageEntity.builder()
                .allowOverflow(false)
                .id(1)
                .area("FR")
                .name("ev_FR")
                .injection(new BigDecimal("100"))
                .constraintsFlag(true)
                .constraintsPath("Additional-constraints.xlsx")
                .parameters(List.of(param))
                .tsPath(null)
                .build();

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .area("FR")
                .stStorageEntities(List.of(storage))
                .build();

        StudyEntity study = StudyEntity.builder()
                .trajectories(Set.of(trajectory))
                .build();

        TimeSeriesMatrix matrix = new TimeSeriesMatrix(
                List.of(new TimeSeriesMatrixColumn("daily_min", new double[]{1.0})));
        when(timeSeriesReader.readSelectedColumnsFromXlsx(any(Path.class), any(), any())).thenReturn(matrix);
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        when(nasFileService.saveMatrixBytesToNas(any(), any(), any())).thenReturn("daily_min.csv.abc.arrow");

        // When
        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        // Then
        StsGenerationDTO dto = result.get(AreaClusterKey.of("FR", "ev_FR"));
        assertNotNull(dto.getConstraintParameters(), "constraintParameters must not be null even when name has no area suffix");
        StsConstraintParameterDTO constraintParam = dto.getConstraintParameters().get("daily_min");
        assertNotNull(constraintParam);
        assertEquals("injection", constraintParam.getVariable());
        assertEquals(
                List.of(List.of(8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20)),
                constraintParam.getHours()
        );
    }

    @Test
    void assembleStsProperties_ShouldMapMultipleConstraintParameters() throws Exception {
        // Given
        Path stsDir = tempDir.resolve("trajectories").resolve("sts");
        Files.createDirectories(stsDir);
        Files.createFile(stsDir.resolve("Additional-constraints.xlsx"));

        StConstraintsParameterEntity param1 = StConstraintsParameterEntity.builder()
                .name("daily_min_be")
                .zone("BE")
                .variable("injection")
                .operator("greater")
                .enabled(true)
                .hours(List.of(
                        StConstraintsHoursEntity.builder().occurrence(1).startHour(0).endHour(8).build()
                ))
                .build();

        StConstraintsParameterEntity param2 = StConstraintsParameterEntity.builder()
                .name("night_min_be")
                .zone("BE")
                .variable("withdrawal")
                .operator("less")
                .enabled(false)
                .hours(List.of())
                .build();

        StStorageEntity storage = StStorageEntity.builder()
                .allowOverflow(false)
                .id(2)
                .area("BE")
                .name("bat")
                .withdrawal(new BigDecimal("50"))
                .constraintsFlag(true)
                .constraintsPath("Additional-constraints.xlsx")
                .parameters(List.of(param1, param2))
                .tsPath(null)
                .build();

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .area("BE")
                .stStorageEntities(List.of(storage))
                .build();

        StudyEntity study = StudyEntity.builder()
                .trajectories(Set.of(trajectory))
                .build();

        TimeSeriesMatrix matrix = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("daily_min_be", new double[]{1.0}),
                new TimeSeriesMatrixColumn("night_min_be", new double[]{2.0})
        ));
        when(timeSeriesReader.readSelectedColumnsFromXlsx(any(Path.class), any(), any())).thenReturn(matrix);
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        when(nasFileService.saveMatrixBytesToNas(any(), eq("daily_min_be.csv"), any()))
                .thenReturn("daKeep first-match semantics (equivalent to previous stream().findFirst()).ily_min_be.csv.abc.arrow");
        when(nasFileService.saveMatrixBytesToNas(any(), eq("night_min_be.csv"), any()))
                .thenReturn("night_min_be.csv.def.arrow");

        // When
        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        // Then
        Map<String, StsConstraintParameterDTO> params = result.get(AreaClusterKey.of("BE", "bat")).getConstraintParameters();
        assertNotNull(params);
        assertEquals(2, params.size());
        assertEquals("injection", params.get("daily_min_be").getVariable());
        assertEquals("greater", params.get("daily_min_be").getOperator());
        assertEquals(List.of(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8)), params.get("daily_min_be").getHours());
        assertEquals("withdrawal", params.get("night_min_be").getVariable());
        assertEquals("false", params.get("night_min_be").getEnabled());
        assertNull(params.get("night_min_be").getHours());
    }

    @Test
    void assembleStsProperties_ShouldReadSeriesFilesOnceForSharedTsPathAcrossEntities() throws Exception {
        Path sharedTsDir = tempDir.resolve("shared-ts");
        Files.createDirectories(sharedTsDir);
        for (StsTsFile file : StsTsFile.requiredFiles()) {
            Files.createFile(file.resolve(sharedTsDir));
        }

        String horizon = "2029-2030";
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        when(nasFileService.readMatrix(any(Path.class), eq(horizon), any(), any())).thenReturn(mock(TimeSeriesMatrix.class));
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("/output"))).thenReturn("saved.arrow");

        StStorageEntity first = StStorageEntity.builder()
                .allowOverflow(false)
                .area("FR")
                .name("S1")
                .injection(BigDecimal.ONE)
                .tsPath(sharedTsDir.toString())
                .build();
        StStorageEntity second = StStorageEntity.builder()
                .allowOverflow(false)
                .area("FR")
                .name("S2")
                .injection(BigDecimal.ONE)
                .tsPath(sharedTsDir.toString())
                .build();

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .stStorageEntities(List.of(first, second))
                .build();

        StudyEntity study = StudyEntity.builder()
                .horizon(horizon)
                .trajectories(Set.of(trajectory))
                .build();

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        assertEquals(2, result.size());
        verify(nasFileService, times(StsTsFile.requiredFiles().size())).readMatrix(any(Path.class), eq(horizon), any(), any());
        verify(timeSeriesWriter, times(StsTsFile.requiredFiles().size())).writeToByteArray(any());
        verify(nasFileService, times(StsTsFile.requiredFiles().size()))
                .saveMatrixBytesToNas(any(), any(), eq("/output"));
        assertThat(result.get(AreaClusterKey.of("FR", "S1")).getStsTsList())
                .containsExactlyElementsOf(result.get(AreaClusterKey.of("FR", "S2")).getStsTsList());
        assertThat(result.get(AreaClusterKey.of("FR", "S1")).getStsTsList())
                .isNotSameAs(result.get(AreaClusterKey.of("FR", "S2")).getStsTsList());
    }

    @Test
    void createMatrixStsTsFiles_ShouldProcessFourFilesConcurrentlyAndPreserveOrder() throws Exception {
        for (StsTsFile file : StsTsFile.requiredFiles()) {
            Files.createFile(file.resolve(tempDir));
        }
        Thread caller = Thread.currentThread();
        StStorageEntity storage = spy(StStorageEntity.builder().tsPath(tempDir.toString()).build());
        doAnswer(invocation -> {
            assertThat(Thread.currentThread()).isSameAs(caller);
            return null;
        }).when(storage).getTrajectory();
        doAnswer(invocation -> {
            assertThat(Thread.currentThread()).isSameAs(caller);
            return "battery";
        }).when(storage).getGroupe();

        CountDownLatch started = new CountDownLatch(4);
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maxActive = new AtomicInteger();
        TimeSeriesMatrix matrix = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("series", new double[]{1.0})));
        when(nasFileService.readMatrix(any(Path.class), eq("2030"), eq("STS"), eq("battery")))
                .thenAnswer(invocation -> {
                    int count = active.incrementAndGet();
                    maxActive.accumulateAndGet(count, Math::max);
                    started.countDown();
                    try {
                        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
                        return matrix;
                    } finally {
                        active.decrementAndGet();
                    }
                });
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(matrix)).thenReturn(new byte[]{1});
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("/output")))
                .thenAnswer(invocation -> invocation.getArgument(1) + ".arrow");

        List<String> result = stsPropertiesAssemblerService.createMatrixStsTsFiles(storage, "2030");

        assertThat(maxActive.get()).isEqualTo(4);
        assertThat(result).containsExactly(
                "inflows.xlsx.arrow",
                "lower_curve.xlsx.arrow",
                "Pmax_injection.xlsx.arrow",
                "Pmax_soutirage.xlsx.arrow",
                "upper_curve.xlsx.arrow");
    }

    @Test
    void createMatrixStsTsFiles_ShouldNotReuseFilesAcrossCallsOrHorizons() throws Exception {
        for (StsTsFile file : StsTsFile.requiredFiles()) {
            Files.createFile(file.resolve(tempDir));
        }
        StStorageEntity storage = StStorageEntity.builder().tsPath(tempDir.toString()).build();
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(nasFileService.readMatrix(any(Path.class), any(), any(), any()))
                .thenReturn(new TimeSeriesMatrix(List.of()));
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        AtomicInteger sequence = new AtomicInteger();
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("/output")))
                .thenAnswer(invocation -> "series-" + sequence.incrementAndGet() + ".arrow");

        List<String> first = stsPropertiesAssemblerService.createMatrixStsTsFiles(storage, "2030");
        List<String> second = stsPropertiesAssemblerService.createMatrixStsTsFiles(storage, "2040");

        assertThat(first).hasSize(5).doesNotContainAnyElementsOf(second);
        assertThat(second).hasSize(5);
        verify(nasFileService, times(5)).readMatrix(any(Path.class), eq("2030"), any(), any());
        verify(nasFileService, times(5)).readMatrix(any(Path.class), eq("2040"), any(), any());
        verify(nasFileService, times(10)).saveMatrixBytesToNas(any(), any(), eq("/output"));
    }

    @Test
    void createMatrixStsTsFiles_ShouldPropagateWriteFailure() throws Exception {
        for (StsTsFile file : StsTsFile.requiredFiles()) {
            Files.createFile(file.resolve(tempDir));
        }
        StStorageEntity storage = StStorageEntity.builder().tsPath(tempDir.toString()).build();
        when(nasFileService.readMatrix(any(Path.class), any(), any(), any()))
                .thenReturn(new TimeSeriesMatrix(List.of()));
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        when(nasFileService.saveMatrixBytesToNas(any(), any(), any()))
                .thenThrow(new java.io.IOException("NAS write failed"));

        assertThatThrownBy(() -> stsPropertiesAssemblerService.createMatrixStsTsFiles(storage, "2030"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("NAS write failed")
                .satisfies(error -> assertThat(((BusinessException) error).getHttpStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void assembleStsProperties_ShouldWriteOneRealArrowFilePerSharedInput() throws Exception {
        Path seriesDir = Files.createDirectory(tempDir.resolve("series"));
        for (StsTsFile file : StsTsFile.requiredFiles()) {
            Files.createFile(file.resolve(seriesDir));
        }
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("output");
        TimeSeriesMatrix matrix = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("series", new double[]{1.0, 2.0, 3.0})));
        when(timeSeriesReader.readFromXlsx(any(), eq("2030"), eq(true))).thenReturn(matrix);
        NasFileService realNas = new NasFileService(
                timeSeriesReader, new TimeSeriesWriter(), antaresDataManagerProperties);
        StsPropertiesAssemblerServiceImpl assembler = new StsPropertiesAssemblerServiceImpl(
                antaresDataManagerProperties, realNas, timeSeriesReader, areaRepository);
        StStorageEntity first = StStorageEntity.builder()
                .allowOverflow(false)
                .area("FR").name("S1").injection(BigDecimal.ONE).tsPath(seriesDir.toString()).build();
        StStorageEntity second = StStorageEntity.builder()
                .allowOverflow(false)
                .area("FR").name("S2").injection(BigDecimal.ONE).tsPath(seriesDir.toString()).build();
        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type("STS").stStorageEntities(List.of(first, second)).build();
        StudyEntity study = StudyEntity.builder().horizon("2030").trajectories(Set.of(trajectory)).build();

        Map<AreaClusterKey, StsGenerationDTO> result = assembler.assembleStsProperties(study);

        List<String> files = result.get(AreaClusterKey.of("FR", "S1")).getStsTsList();
        assertThat(files).hasSize(5).doesNotHaveDuplicates();
        assertThat(result.get(AreaClusterKey.of("FR", "S2")).getStsTsList()).containsExactlyElementsOf(files);
        for (String file : files) {
            assertThat(tempDir.resolve("output").resolve(file)).isRegularFile().hasExtension("arrow");
            assertThat(Files.size(tempDir.resolve("output").resolve(file))).isPositive();
        }
        try (var outputFiles = Files.list(tempDir.resolve("output"))) {
            assertThat(outputFiles.count()).isEqualTo(5);
        }
    }

    @Test
    void assembleStsProperties_ShouldSkipConstraintContextWhenFileDoesNotExist() {
        StConstraintsParameterEntity param = StConstraintsParameterEntity.builder()
                .name("daily_min_fr")
                .zone("FR")
                .variable("injection")
                .operator(">")
                .enabled(true)
                .build();

        StStorageEntity storage = StStorageEntity.builder()
                .allowOverflow(false)
                .id(11)
                .area("FR")
                .name("S1")
                .injection(BigDecimal.ONE)
                .constraintsFlag(true)
                .constraintsPath("missing/Additional-constraints.xlsx")
                .parameters(List.of(param))
                .tsPath(null)
                .build();

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .area("FR")
                .stStorageEntities(List.of(storage))
                .build();

        StudyEntity study = StudyEntity.builder()
                .horizon("2029-2030")
                .trajectories(Set.of(trajectory))
                .build();

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        assertNull(result.get(AreaClusterKey.of("FR", "S1")).getConstraintParameters());
        assertTrue(result.get(AreaClusterKey.of("FR", "S1")).getStsConstraintsSeriesList().isEmpty());
    }

    @Test
    void mapConstraintParametersFromContext_ShouldIgnoreNullNameNullZoneAndMismatchedZone() {
        StConstraintsParameterEntity nullName = StConstraintsParameterEntity.builder()
                .name(null)
                .zone("FR")
                .build();
        StConstraintsParameterEntity nullZone = StConstraintsParameterEntity.builder()
                .name("daily_min")
                .zone(null)
                .build();
        StConstraintsParameterEntity wrongZone = StConstraintsParameterEntity.builder()
                .name("daily_max")
                .zone("IT")
                .build();

        StStorageEntity storage = StStorageEntity.builder()
                .id(99)
                .parameters(List.of(nullName, nullZone, wrongZone))
                .build();

        StsPropertiesAssemblerServiceImpl.StorageConstraintsContext context =
                new StsPropertiesAssemblerServiceImpl.StorageConstraintsContext(
                        storage,
                        tempDir.resolve("Additional-constraints.xlsx"),
                        Set.of("daily_min", "daily_max"),
                        "FR"
                );

        Map<String, StsConstraintParameterDTO> result =
                ReflectionTestUtils.invokeMethod(
                        stsPropertiesAssemblerService,
                        "mapConstraintParametersFromContext",
                        context,
                        Set.of("FR")
                );

        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void expandHoursPerOccurrence_ShouldThrowBusinessExceptionWhenOccurrenceOrRangeIsNull() {
        StConstraintsParameterEntity param = StConstraintsParameterEntity.builder()
                .name("daily_min_v1g_fr")
                .hours(List.of(
                        StConstraintsHoursEntity.builder()
                                .occurrence(null)
                                .startHour(1)
                                .endHour(24)
                                .build()
                ))
                .build();

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                stsPropertiesAssemblerService,
                "expandHoursPerOccurrence",
                param
        )).isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getMessage()).isEqualTo("Invalid hours for constraint {0}: occurrence/start/end must be set");
                    assertThat(be.getErrorMessageArguments()).containsExactly("daily_min_v1g_fr");
                });
    }

    @Test
    void expandHoursPerOccurrence_ShouldThrowBusinessExceptionWhenStartIsGreaterThanEnd() {
        StConstraintsParameterEntity param = StConstraintsParameterEntity.builder()
                .name("daily_min_v1g_fr")
                .hours(List.of(
                        StConstraintsHoursEntity.builder()
                                .occurrence(1)
                                .startHour(48)
                                .endHour(25)
                                .build()
                ))
                .build();

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                stsPropertiesAssemblerService,
                "expandHoursPerOccurrence",
                param
        )).isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(be.getMessage()).isEqualTo("Invalid hours for constraint {0}: start must be <= end");
                    assertThat(be.getErrorMessageArguments()).containsExactly("daily_min_v1g_fr");
                });
    }

    @Test
    void assembleStsProperties_ShouldReadConstraintsWorkbookOnceWhenContextsShareSameFile() throws Exception {
        Path stsDir = tempDir.resolve("trajectories").resolve("sts");
        Files.createDirectories(stsDir);
        Path constraintsFile = stsDir.resolve("Additional-constraints.xlsx");
        Files.createFile(constraintsFile);

        StConstraintsParameterEntity frParam = StConstraintsParameterEntity.builder()
                .name("daily_min_fr")
                .zone("FR")
                .variable("injection")
                .operator(">")
                .enabled(true)
                .build();
        StConstraintsParameterEntity beParam = StConstraintsParameterEntity.builder()
                .name("daily_min_be")
                .zone("BE")
                .variable("withdrawal")
                .operator("<")
                .enabled(true)
                .build();

        StStorageEntity frStorage = StStorageEntity.builder()
                .allowOverflow(false)
                .id(21)
                .area("FR")
                .name("S_FR")
                .injection(BigDecimal.ONE)
                .constraintsFlag(true)
                .constraintsPath("Additional-constraints.xlsx")
                .parameters(List.of(frParam))
                .build();

        StStorageEntity beStorage = StStorageEntity.builder()
                .allowOverflow(false)
                .id(22)
                .area("BE")
                .name("S_BE")
                .injection(BigDecimal.ONE)
                .constraintsFlag(true)
                .constraintsPath("Additional-constraints.xlsx")
                .parameters(List.of(beParam))
                .build();

        TrajectoryEntity frTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .area("FR")
                .stStorageEntities(List.of(frStorage))
                .build();
        TrajectoryEntity beTrajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .area("BE")
                .stStorageEntities(List.of(beStorage))
                .build();

        StudyEntity study = StudyEntity.builder()
                .horizon("2029-2030")
                .trajectories(Set.of(frTrajectory, beTrajectory))
                .build();

        TimeSeriesMatrix matrix = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("daily_min_fr", new double[]{1.0}),
                new TimeSeriesMatrixColumn("daily_min_be", new double[]{2.0})
        ));

        when(timeSeriesReader.readSelectedColumnsFromXlsx(eq(constraintsFile), eq("2029-2030"), any())).thenReturn(matrix);
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("/output"))).thenReturn("saved.arrow");

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        assertEquals(2, result.size());
        verify(timeSeriesReader, times(1)).readSelectedColumnsFromXlsx(eq(constraintsFile), eq("2029-2030"), any());
        verify(nasFileService, times(2)).saveMatrixBytesToNas(any(), any(), eq("/output"));
    }

    @Test
    void assembleStsProperties_ShouldDeduplicateConstraintSeriesWhenContextsOverlapSameArea() throws Exception {
        Path stsDir = tempDir.resolve("trajectories").resolve("sts");
        Files.createDirectories(stsDir);
        Path constraintsFile = stsDir.resolve("Additional-constraints.xlsx");
        Files.createFile(constraintsFile);

        StConstraintsParameterEntity param1 = StConstraintsParameterEntity.builder()
                .name("night_min_v2g_fr")
                .zone("FR")
                .variable("injection")
                .operator(">")
                .enabled(true)
                .build();

        StConstraintsParameterEntity param2 = StConstraintsParameterEntity.builder()
                .name("night_min_v2g_fr")
                .zone("FR")
                .variable("injection")
                .operator(">")
                .enabled(true)
                .build();

        StStorageEntity firstStorage = StStorageEntity.builder()
                .allowOverflow(false)
                .id(101)
                .area("FR")
                .name("ve_lourds")
                .injection(BigDecimal.ONE)
                .constraintsFlag(true)
                .constraintsPath("Additional-constraints.xlsx")
                .parameters(List.of(param1))
                .build();

        StStorageEntity secondStorage = StStorageEntity.builder()
                .allowOverflow(false)
                .id(102)
                .area("FR")
                .name("v1g")
                .injection(BigDecimal.ONE)
                .constraintsFlag(true)
                .constraintsPath("Additional-constraints.xlsx")
                .parameters(List.of(param2))
                .build();

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .area("FR")
                .stStorageEntities(List.of(firstStorage, secondStorage))
                .build();

        StudyEntity study = StudyEntity.builder()
                .horizon("2029-2030")
                .trajectories(Set.of(trajectory))
                .build();

        TimeSeriesMatrix matrix = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("night_min_v2g_FR", new double[]{1.0})
        ));

        when(timeSeriesReader.readSelectedColumnsFromXlsx(eq(constraintsFile), eq("2029-2030"), any())).thenReturn(matrix);
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        when(nasFileService.saveMatrixBytesToNas(any(), eq("night_min_v2g_FR.csv"), eq("/output")))
                .thenReturn("night_min_v2g_FR.csv.uuid.arrow");

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        assertEquals(List.of("night_min_v2g_FR.csv.uuid.arrow"), result.get(AreaClusterKey.of("FR", "ve_lourds")).getStsConstraintsSeriesList());
        assertEquals(List.of("night_min_v2g_FR.csv.uuid.arrow"), result.get(AreaClusterKey.of("FR", "v1g")).getStsConstraintsSeriesList());
        verify(nasFileService, times(1)).saveMatrixBytesToNas(any(), eq("night_min_v2g_FR.csv"), eq("/output"));
    }

    @Test
    void assembleStsProperties_ShouldAssignDifferentConstraintsToDifferentClustersInSameArea() throws Exception {
        Path stsDir = tempDir.resolve("trajectories").resolve("sts");
        Files.createDirectories(stsDir);
        Path constraintsFile = stsDir.resolve("Multiple-constraints.xlsx");
        Files.createFile(constraintsFile);

        StConstraintsParameterEntity paramFr1 = StConstraintsParameterEntity.builder()
                .name("daily_min_fr_1_fr")
                .zone("FR")
                .variable("injection")
                .operator(">")
                .enabled(true)
                .build();

        StConstraintsParameterEntity paramFr2 = StConstraintsParameterEntity.builder()
                .name("daily_min_fr_2_fr")
                .zone("FR")
                .variable("injection")
                .operator(">")
                .enabled(true)
                .build();

        StStorageEntity storage1 = StStorageEntity.builder()
                .allowOverflow(false)
                .id(201)
                .area("FR")
                .name("cluster_1")
                .injection(BigDecimal.ONE)
                .constraintsFlag(true)
                .constraintsPath("Multiple-constraints.xlsx")
                .parameters(List.of(paramFr1))
                .build();

        StStorageEntity storage2 = StStorageEntity.builder()
                .allowOverflow(false)
                .id(202)
                .area("FR")
                .name("cluster_2")
                .injection(BigDecimal.ONE)
                .constraintsFlag(true)
                .constraintsPath("Multiple-constraints.xlsx")
                .parameters(List.of(paramFr2))
                .build();

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS.name())
                .area("FR")
                .stStorageEntities(List.of(storage1, storage2))
                .build();

        StudyEntity study = StudyEntity.builder()
                .horizon("2029-2030")
                .trajectories(Set.of(trajectory))
                .build();

        TimeSeriesMatrix matrix = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("daily_min_fr_1_FR", new double[]{10.0}),
                new TimeSeriesMatrixColumn("daily_min_fr_2_FR", new double[]{20.0})
        ));

        when(timeSeriesReader.readSelectedColumnsFromXlsx(eq(constraintsFile), eq("2029-2030"), any())).thenReturn(matrix);
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        when(nasFileService.saveMatrixBytesToNas(any(), eq("daily_min_fr_1_FR.csv"), eq("/output")))
                .thenReturn("file1.arrow");
        when(nasFileService.saveMatrixBytesToNas(any(), eq("daily_min_fr_2_FR.csv"), eq("/output")))
                .thenReturn("file2.arrow");

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        assertEquals(2, result.size());
        assertThat(result.get(AreaClusterKey.of("FR", "cluster_1")).getStsConstraintsSeriesList()).containsExactly("file1.arrow");
        assertThat(result.get(AreaClusterKey.of("FR", "cluster_2")).getStsConstraintsSeriesList()).containsExactly("file2.arrow");
    }

    @Test
    void assembleStsMeProperties_ShouldExtractMatchingColumnsAndSaveArrowFiles() throws Exception {
        Path tsDir = tempDir.resolve("sts_me_series");
        Files.createDirectories(tsDir);
        for (StsTsFile file : StsTsFile.requiredFiles(TrajectoryType.STS_ME)) {
            Files.createFile(tsDir.resolve(file.fileName()));
        }

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS_ME.name())
                .build();

        StStorageEntity stStorage = StStorageEntity.builder()
                .area("v_me_h2_short_fr")
                .name("st_storage")
                .groupe("other1")
                .injection(new BigDecimal("245"))
                .withdrawal(new BigDecimal("571"))
                .storage(new BigDecimal("5710"))
                .efficiencyInjection(new BigDecimal("0.999"))
                .efficiencyWithdrawal(new BigDecimal("0.999"))
                .initialLevel(new BigDecimal("0.5"))
                .initialLevelOptim(false)
                .enabled(true)
                .tsPath(tsDir.toString())
                .trajectory(trajectory)
                .build();

        trajectory.setStStorageEntities(List.of(stStorage));

        StudyEntity study = StudyEntity.builder()
                .horizon("2029-2030")
                .trajectories(Set.of(trajectory))
                .build();

        TimeSeriesMatrix matrix = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("other_area.other_name", new double[]{9.0}),
                new TimeSeriesMatrixColumn("v_me_h2_short_fr.st_storage", new double[]{1.0, 2.0, 3.0})
        ));

        when(timeSeriesReader.readSelectedColumnsFromXlsx(any(Path.class), eq("2030"), any()))
                .thenReturn(matrix);
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any(TimeSeriesMatrix.class))).thenAnswer(inv -> {
            TimeSeriesMatrix m = inv.getArgument(0);
            assertThat(m.columns()).hasSize(1);
            assertThat(m.columns().getFirst().name()).isEqualTo("v_me_h2_short_fr.st_storage");
            return new byte[]{1, 2, 3};
        });
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("/output")))
                .thenAnswer(inv -> inv.getArgument(1) + ".uuid.arrow");

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsMeProperties(study, trajectory);

        assertThat(result).containsKey(AreaClusterKey.of("V_ME_H2_SHORT_FR", "st_storage"));
        StsGenerationDTO dto = result.get(AreaClusterKey.of("V_ME_H2_SHORT_FR", "st_storage"));
        assertThat(dto.getStsTsList()).containsExactly(
                "lower_curve.xlsx.uuid.arrow",
                "Pmax_injection.xlsx.uuid.arrow",
                "Pmax_soutirage.xlsx.uuid.arrow",
                "upper_curve.xlsx.uuid.arrow"
        );
        // efficiency_withdrawal not needed for ME
        assertThat(dto.getEfficiencyWithdrawal()).isNull();
    }

    @Test
    void assembleStsMeProperties_ShouldUseDefaultTimeSeriesWhenRequiredColumnMissing() throws Exception {
        Path tsDir = tempDir.resolve("sts_me_series_missing");
        Files.createDirectories(tsDir);
        for (StsTsFile file : StsTsFile.requiredFiles(TrajectoryType.STS_ME)) {
            Files.createFile(tsDir.resolve(file.fileName()));
        }

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .id(10)
                .type(TrajectoryType.STS_ME.name())
                .build();

        StStorageEntity stStorage = StStorageEntity.builder()
                .area("v_me_h2_short_fr")
                .name("st_storage")
                .groupe("other1")
                .injection(new BigDecimal("245"))
                .tsPath(tsDir.toString())
                .trajectory(trajectory)
                .build();

        trajectory.setStStorageEntities(List.of(stStorage));

        StudyEntity study = StudyEntity.builder()
                .id(1)
                .horizon("2029-2030")
                .trajectories(Set.of(trajectory))
                .build();

        TimeSeriesMatrix matrixWithoutMatchingColumn = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("other_area.other_name", new double[]{9.0})
        ));

        when(timeSeriesReader.readSelectedColumnsFromXlsx(any(Path.class), eq("2030"), any()))
                .thenReturn(matrixWithoutMatchingColumn);
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsMeProperties(study, trajectory);

        assertThat(result).containsKey(AreaClusterKey.of("V_ME_H2_SHORT_FR", "st_storage"));
        StsGenerationDTO dto = result.get(AreaClusterKey.of("V_ME_H2_SHORT_FR", "st_storage"));
        assertThat(dto.getStsTsList()).isEmpty();
    }

    @Test
    void assembleStsMeProperties_PartialMissingColumns_ShouldSaveExtracted() throws Exception {
        Path tsDir = tempDir.resolve("sts_me_series_partial");
        Files.createDirectories(tsDir);
        for (StsTsFile file : StsTsFile.requiredFiles(TrajectoryType.STS_ME)) {
            Files.createFile(tsDir.resolve(file.fileName()));
        }

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .id(20)
                .type(TrajectoryType.STS_ME.name())
                .build();

        StStorageEntity stStorage = StStorageEntity.builder()
                .area("v_me_h2_short_fr")
                .name("st_storage")
                .groupe("other1")
                .injection(new BigDecimal("245"))
                .tsPath(tsDir.toString())
                .trajectory(trajectory)
                .build();

        trajectory.setStStorageEntities(List.of(stStorage));

        StudyEntity study = StudyEntity.builder()
                .id(2)
                .horizon("2029-2030")
                .trajectories(Set.of(trajectory))
                .build();

        TimeSeriesMatrix matrixWithMatch = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("v_me_h2_short_fr.st_storage", new double[]{1.0, 2.0})
        ));
        TimeSeriesMatrix matrixWithoutMatch = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("other_area.other_name", new double[]{9.0})
        ));

        // Return matrix without match only for upper_curve.xlsx
        when(timeSeriesReader.readSelectedColumnsFromXlsx(eq(tsDir.resolve("upper_curve.xlsx")), eq("2030"), any()))
                .thenReturn(matrixWithoutMatch);
        when(timeSeriesReader.readSelectedColumnsFromXlsx(argThat(p -> p != null && !p.endsWith("upper_curve.xlsx")), eq("2030"), any()))
                .thenReturn(matrixWithMatch);

        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any(TimeSeriesMatrix.class))).thenReturn(new byte[]{1});
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("/output")))
                .thenAnswer(inv -> inv.getArgument(1) + ".uuid.arrow");

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsMeProperties(study, trajectory);

        assertThat(result).containsKey(AreaClusterKey.of("V_ME_H2_SHORT_FR", "st_storage"));
        StsGenerationDTO dto = result.get(AreaClusterKey.of("V_ME_H2_SHORT_FR", "st_storage"));
        assertThat(dto.getStsTsList()).containsExactly(
                "lower_curve.xlsx.uuid.arrow",
                "Pmax_injection.xlsx.uuid.arrow",
                "Pmax_soutirage.xlsx.uuid.arrow"
        );
    }

    @Test
    void assembleStsMeProperties_MultipleClustersInSameTrajectory_ShouldExtractRespectiveColumns() throws Exception {
        Path tsDir = tempDir.resolve("sts_me_series_multiple");
        Files.createDirectories(tsDir);
        for (StsTsFile file : StsTsFile.requiredFiles(TrajectoryType.STS_ME)) {
            Files.createFile(tsDir.resolve(file.fileName()));
        }

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type(TrajectoryType.STS_ME.name())
                .build();

        StStorageEntity stStorage1 = StStorageEntity.builder()
                .area("v_me_h2_short_fr")
                .name("st_storage1")
                .groupe("group1")
                .injection(new BigDecimal("100"))
                .tsPath(tsDir.toString())
                .trajectory(trajectory)
                .build();

        StStorageEntity stStorage2 = StStorageEntity.builder()
                .area("v_me_power_fr")
                .name("st_storage2")
                .groupe("group2")
                .injection(new BigDecimal("200"))
                .tsPath(tsDir.toString())
                .trajectory(trajectory)
                .build();

        trajectory.setStStorageEntities(List.of(stStorage1, stStorage2));

        StudyEntity study = StudyEntity.builder()
                .horizon("2029-2030")
                .trajectories(Set.of(trajectory))
                .build();

        TimeSeriesMatrix matrix = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("v_me_h2_short_fr.st_storage1", new double[]{1.0}),
                new TimeSeriesMatrixColumn("V_ME_POWER_FR.st_storage2", new double[]{2.0})
        ));

        when(timeSeriesReader.readSelectedColumnsFromXlsx(any(Path.class), eq("2030"), any()))
                .thenReturn(matrix);
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any(TimeSeriesMatrix.class))).thenAnswer(inv -> {
            TimeSeriesMatrix m = inv.getArgument(0);
            assertThat(m.columns()).hasSize(1);
            return new byte[]{1};
        });
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("/output")))
                .thenAnswer(inv -> inv.getArgument(1) + ".uuid.arrow");

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsMeProperties(study, trajectory);

        assertThat(result).containsKeys(AreaClusterKey.of("V_ME_H2_SHORT_FR", "st_storage1"), AreaClusterKey.of("V_ME_POWER_FR", "st_storage2"));
        assertThat(result.get(AreaClusterKey.of("V_ME_H2_SHORT_FR", "st_storage1")).getStsTsList()).hasSize(4);
        assertThat(result.get(AreaClusterKey.of("V_ME_POWER_FR", "st_storage2")).getStsTsList()).hasSize(4);
        verify(timeSeriesReader, times(4)).readSelectedColumnsFromXlsx(any(Path.class), eq("2030"), any());
        ArgumentCaptor<TimeSeriesMatrix> matrices = ArgumentCaptor.forClass(TimeSeriesMatrix.class);
        verify(timeSeriesWriter, times(8)).writeToByteArray(matrices.capture());
        assertThat(matrices.getAllValues().stream().map(m -> m.columns().getFirst().values()[0]).toList())
                .containsExactlyInAnyOrder(1.0, 1.0, 1.0, 1.0, 2.0, 2.0, 2.0, 2.0);
    }

    @Test
    void assembleStsMeProperties_ShouldSaveSharedColumnOnceIgnoringCaseAndKeepFirstMatch() throws Exception {
        for (StsTsFile file : StsTsFile.requiredFiles(TrajectoryType.STS_ME)) {
            Files.createFile(file.resolve(tempDir));
        }
        StStorageEntity first = StStorageEntity.builder()
                .area("FR").name("storage").injection(BigDecimal.ONE).tsPath(tempDir.toString()).build();
        StStorageEntity second = StStorageEntity.builder()
                .area("fr").name("STORAGE").injection(BigDecimal.ONE).tsPath(tempDir.toString()).build();
        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .type("STS_ME").stStorageEntities(List.of(first, second)).build();
        StudyEntity study = StudyEntity.builder().horizon("2029-2030").trajectories(Set.of(trajectory)).build();
        TimeSeriesMatrix matrix = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn(" fr.Storage ", new double[]{1.0}),
                new TimeSeriesMatrixColumn("FR.STORAGE", new double[]{2.0})));
        when(timeSeriesReader.readSelectedColumnsFromXlsx(any(Path.class), eq("2030"), any())).thenReturn(matrix);
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenAnswer(invocation -> {
            TimeSeriesMatrix selected = invocation.getArgument(0);
            assertThat(selected.columns()).hasSize(1);
            assertThat(selected.columns().getFirst().name()).isEqualTo(" fr.Storage ");
            assertThat(selected.columns().getFirst().values()).containsExactly(1.0);
            return new byte[]{1};
        });
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("output")))
                .thenAnswer(invocation -> invocation.getArgument(1) + ".arrow");

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsMeProperties(study, trajectory);

                // Clusters differing only by case are the same cluster (AW)
        assertThat(result).containsOnlyKeys(AreaClusterKey.of("FR", "storage"));
        assertThat(result.get(AreaClusterKey.of("FR", "storage")).getName()).isEqualTo("storage");
        assertThat(result.get(AreaClusterKey.of("FR", "storage")).getStsTsList()).hasSize(4);
        verify(timeSeriesWriter, times(4)).writeToByteArray(any());
        verify(nasFileService, times(4)).saveMatrixBytesToNas(any(), any(), eq("output"));
    }

    @Test
    void assembleStsProperties_ShouldGiveConstraintColumnToTheLongestMatchingArea() throws Exception {
        Path stsDir = tempDir.resolve("trajectories").resolve("sts");
        Files.createDirectories(stsDir);
        Path constraintsFile = stsDir.resolve("Additional-constraints.xlsx");
        Files.createFile(constraintsFile);

        StStorageEntity beStorage = constrainedStorage(31, "BE", "S_A", "daily_be");
        StStorageEntity xBeStorage = constrainedStorage(32, "X_BE", "S_B", "daily_x_be");
        StudyEntity study = StudyEntity.builder()
                .horizon("2029-2030")
                .trajectories(Set.of(
                        TrajectoryEntity.builder().type(TrajectoryType.STS.name()).area("BE").stStorageEntities(List.of(beStorage)).build(),
                        TrajectoryEntity.builder().type(TrajectoryType.STS.name()).area("X_BE").stStorageEntities(List.of(xBeStorage)).build()))
                .build();

        TimeSeriesMatrix matrix = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn("daily_be", new double[]{1.0}),
                new TimeSeriesMatrixColumn("daily_x_be", new double[]{2.0})));
        when(timeSeriesReader.readSelectedColumnsFromXlsx(eq(constraintsFile), eq("2029-2030"), any())).thenReturn(matrix);
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("/output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("/output"))).thenAnswer(invocation -> invocation.getArgument(1));

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        assertEquals(List.of("daily_be.csv"), result.get(AreaClusterKey.of("BE", "S_A")).getStsConstraintsSeriesList());
        assertEquals(List.of("daily_x_be.csv"), result.get(AreaClusterKey.of("X_BE", "S_B")).getStsConstraintsSeriesList());
    }

    @Test
    void assembleStsProperties_ShouldSkipClusterWithBlankName() {
        StStorageEntity blankName = StStorageEntity.builder()
                .allowOverflow(false).area("FR").name("  ").injection(BigDecimal.ONE).build();
        StStorageEntity valid = StStorageEntity.builder()
                .allowOverflow(false).area("FR").name("S1").injection(BigDecimal.ONE).build();
        TrajectoryEntity trajectory = TrajectoryEntity.builder().type(TrajectoryType.STS.name())
                .stStorageEntities(List.of(blankName, valid)).build();
        StudyEntity study = StudyEntity.builder().trajectories(Set.of(trajectory)).build();

        assertThat(stsPropertiesAssemblerService.assembleStsProperties(study)).containsOnlyKeys(AreaClusterKey.of("FR", "S1"));
    }

    @Test
    void assembleStsProperties_ShouldPreferSpecificOverOthersForSameTechnologyAndArea() {
        StudyEntity study = studyWith(
                stsTrajectory("battery", "FR", storage("FR", "specific")),
                stsTrajectory("battery", "OTHERS", storage("FR", "others"), storage("DE", "others")));

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        assertThat(result).containsOnlyKeys(AreaClusterKey.of("FR", "specific"), AreaClusterKey.of("DE", "others"));
    }

    @Test
    void assembleStsProperties_ShouldKeepOthersAreaCoveredByAnotherTechnology() {
        StudyEntity study = studyWith(
                stsTrajectory("battery", "FR", storage("FR", "specific")),
                stsTrajectory("dsr", "OTHERS", storage("FR", "others")));

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        assertThat(result).containsOnlyKeys(AreaClusterKey.of("FR", "specific"), AreaClusterKey.of("FR", "others"));
    }

    @Test
    void assembleStsProperties_ShouldMatchSpecificAndOthersIgnoringCase() {
        StudyEntity study = studyWith(
                stsTrajectory("Battery", "fr", storage("fr", "specific")),
                stsTrajectory("battery", "others", storage("FR", "others")));

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        assertThat(result).containsOnlyKeys(AreaClusterKey.of("FR", "specific"));
    }

    @Test
    void assembleStsProperties_ShouldNotGenerateConstraintsOfSkippedOthersStorage() throws Exception {
        Path stsDir = tempDir.resolve("trajectories").resolve("sts");
        Files.createDirectories(stsDir);
        Files.createFile(stsDir.resolve("Additional-constraints.xlsx"));
        // Same cluster name as the specific one, so its constraints would land on the specific cluster
        StStorageEntity skippedOthers = constrainedStorage(41, "FR", "cluster", "daily_cluster_fr");
        StudyEntity study = studyWith(
                stsTrajectory("battery", "FR", storage("FR", "cluster")),
                stsTrajectory("battery", "OTHERS", skippedOthers));

        Map<AreaClusterKey, StsGenerationDTO> result = stsPropertiesAssemblerService.assembleStsProperties(study);

        assertThat(result).containsOnlyKeys(AreaClusterKey.of("FR", "cluster"));
        assertThat(result.get(AreaClusterKey.of("FR", "cluster")).getStsConstraintsSeriesList()).isEmpty();
        assertThat(result.get(AreaClusterKey.of("FR", "cluster")).getConstraintParameters()).isNull();
        verifyNoInteractions(timeSeriesReader);
    }

    private static StStorageEntity storage(String area, String name) {
        return StStorageEntity.builder().allowOverflow(false).area(area).name(name).injection(BigDecimal.ONE).build();
    }

    private static TrajectoryEntity stsTrajectory(String technology, String area, StStorageEntity... storages) {
        return TrajectoryEntity.builder().type(TrajectoryType.STS.name()).technology(technology).area(area)
                .stStorageEntities(List.of(storages)).build();
    }

    private static StudyEntity studyWith(TrajectoryEntity... trajectories) {
        return StudyEntity.builder().horizon("2029-2030").trajectories(Set.of(trajectories)).build();
    }

    private static StStorageEntity constrainedStorage(int id, String area, String name, String parameter) {
        StConstraintsParameterEntity param = StConstraintsParameterEntity.builder()
                .name(parameter).zone(area).variable("injection").operator(">").enabled(true).build();
        return StStorageEntity.builder()
                .allowOverflow(false)
                .id(id)
                .area(area)
                .name(name)
                .injection(BigDecimal.ONE)
                .constraintsFlag(true)
                .constraintsPath("Additional-constraints.xlsx")
                .parameters(List.of(param))
                .build();
    }

    private StStorageEntity storageWithRequiredSeriesFiles() throws Exception {
        for (StsTsFile file : StsTsFile.requiredFiles()) {
            Files.createFile(file.resolve(tempDir));
        }
        return StStorageEntity.builder().tsPath(tempDir.toString()).build();
    }

    @Test
    void createMatrixStsTsFiles_ShouldThrowTechnicalExceptionWhenListingSeriesDirectoryFails() throws Exception {
        StStorageEntity entity = storageWithRequiredSeriesFiles();

        try (var filesMock = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            filesMock.when(() -> Files.list(tempDir)).thenThrow(new IOException("list failed"));

            assertThatThrownBy(() -> stsPropertiesAssemblerService.createMatrixStsTsFiles(entity, "2030"))
                    .isInstanceOf(TechnicalException.class);
        }
    }

    @Test
    void createMatrixStsTsFiles_ShouldThrowBusinessExceptionWhenSaveSeriesMatrixFailsWithUncheckedIOException() throws Exception {
        StStorageEntity entity = storageWithRequiredSeriesFiles();
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(nasFileService.readMatrix(any(Path.class), eq("2030"), any(), any()))
                .thenReturn(mock(TimeSeriesMatrix.class));
        when(timeSeriesWriter.writeToByteArray(any()))
                .thenThrow(new UncheckedIOException(new IOException("unchecked write error")));

        assertThatThrownBy(() -> stsPropertiesAssemblerService.createMatrixStsTsFiles(entity, "2030"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("unchecked write error");
    }

    @Test
    void createMatrixStsTsFiles_ShouldThrowBusinessExceptionWhenSaveSeriesMatrixFailsWithIOException() throws Exception {
        StStorageEntity entity = storageWithRequiredSeriesFiles();
        when(antaresDataManagerProperties.getStsTsOutputDirectory()).thenReturn("output");
        when(nasFileService.getWriter()).thenReturn(timeSeriesWriter);
        when(nasFileService.readMatrix(any(Path.class), eq("2030"), any(), any()))
                .thenReturn(mock(TimeSeriesMatrix.class));
        when(timeSeriesWriter.writeToByteArray(any())).thenReturn(new byte[]{1});
        when(nasFileService.saveMatrixBytesToNas(any(), any(), eq("output")))
                .thenThrow(new IOException("nas write error"));

        assertThatThrownBy(() -> stsPropertiesAssemblerService.createMatrixStsTsFiles(entity, "2030"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("nas write error");
    }

    @Test
    void createMatrixStsTsFiles_ShouldRethrowErrorFromSeriesWorker() throws Exception {
        StStorageEntity entity = storageWithRequiredSeriesFiles();
        when(nasFileService.readMatrix(any(Path.class), eq("2030"), any(), any()))
                .thenThrow(new AssertionError("fatal"));

        assertThatThrownBy(() -> stsPropertiesAssemblerService.createMatrixStsTsFiles(entity, "2030"))
                .isInstanceOf(AssertionError.class)
                .hasMessage("fatal");
    }
}
