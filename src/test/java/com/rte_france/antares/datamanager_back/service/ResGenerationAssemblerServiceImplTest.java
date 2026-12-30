package com.rte_france.antares.datamanager_back.service;

import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.ResClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.ResClusterPropertiesDto;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.common.impl.NasFileService;
import com.rte_france.antares.datamanager_back.service.res.impl.ResGenerationAssemblerServiceImpl;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ResGenerationAssemblerServiceImplTest {

    private static final String OUTPUT_DIR = "output";
    private static final String DEFAULT_TRAJECTORY = "BP23";

    @TempDir
    Path tempDir;

    private NasFileService nasFileService;
    private ResGenerationAssemblerServiceImpl service;

    @BeforeEach
    void setUp() {
        AntaresDataManagerProperties properties = new AntaresDataManagerProperties();
        properties.nasDirectory = tempDir.toString();
        properties.trajectoryFilePath = "INPUT";
        properties.resLoadDirectory = "RES/load";
        properties.outputLoadDirectory = OUTPUT_DIR;
        properties.resTsOutputDirectory = OUTPUT_DIR;

        nasFileService = mock(NasFileService.class);
        service = new ResGenerationAssemblerServiceImpl(nasFileService, properties, new PathSecurityUtil(properties));
    }

    @Nested
    class BasicOrchestration {
        @Test
        void shouldHandleEmptyScenarios() {
            StudyEntity study = StudyEntity.builder().id(1).trajectories(null).build();
            assertTrue(service.assembleResProperties(study).isEmpty());

            study.setTrajectories(new LinkedHashSet<>(List.of(createTrajectory(TrajectoryType.RES_LOAD, "BP23"))));
            assertTrue(service.assembleResProperties(study).isEmpty());
        }

        @Test
        void shouldThrowOnUnsupportedGroup() {
            StudyEntity study = createStudy(createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "invalid", 100)));
            assertThrows(BusinessException.class, () -> service.assembleResProperties(study));
        }
    }

    @Nested
    class SeriesHorizonFiltering {
        @ParameterizedTest
        @CsvSource({
                "FR01_utility, csv, 2030-2031",
                "DE, txt, 2030-2031",
                "FR01_utility, xlsx, 2031-2032",
                "DE, csv, 2031-2032"
        })
        void shouldOnlyCollectFilesWithTrajectoryHorizon(String areaAndTechnology, String extension, String horizon) throws IOException {
            String prefix = "wind_onshore/wind_onshore/wind_onshore_" + areaAndTechnology;
            String expectedPath = prefix + "_" + horizon.replace('-', '_') + "." + extension;
            preparePhysicalFile(DEFAULT_TRAJECTORY, expectedPath);
            preparePhysicalFile(DEFAULT_TRAJECTORY, prefix + "_2029_2030." + extension);
            preparePhysicalFile(DEFAULT_TRAJECTORY, prefix + "_2030." + extension);
            preparePhysicalFile(DEFAULT_TRAJECTORY, prefix + "." + extension);
            preparePhysicalFile(DEFAULT_TRAJECTORY, prefix + "_" + horizon.replace('-', '_') + "_backup." + extension);
            TrajectoryEntity trajectory = createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY);
            trajectory.setHorizon(horizon);

            StudyEntity study = createStudy(trajectory);
            study.setHorizon(horizon);
            List<?> refs = ReflectionTestUtils.invokeMethod(service, "collectResLoadSeriesRefs", study);

            assertNotNull(refs);
            assertEquals(1, refs.size());
            assertEquals(tempDir.resolve("INPUT/RES/load").resolve(DEFAULT_TRAJECTORY).resolve(expectedPath),
                    ReflectionTestUtils.getField(refs.getFirst(), "filePath"));
        }

        @ParameterizedTest
        @CsvSource(value = {"NULL", "''"}, nullValues = "NULL")
        void shouldPreserveFileCollectionWhenTrajectoryHasNoHorizon(String horizon) throws IOException {
            String prefix = "wind_onshore/wind_onshore/wind_onshore_DE";
            preparePhysicalFile(DEFAULT_TRAJECTORY, prefix + "_2030_2031.csv");
            preparePhysicalFile(DEFAULT_TRAJECTORY, prefix + "_2031_2032.csv");
            TrajectoryEntity trajectory = createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY);
            trajectory.setHorizon(horizon);

            StudyEntity study = createStudy(trajectory);
            study.setHorizon(horizon);
            List<?> refs = ReflectionTestUtils.invokeMethod(service, "collectResLoadSeriesRefs", study);

            assertNotNull(refs);
            assertEquals(2, refs.size());
        }
    }

    @Nested
    class NonFrResolution {
        @ParameterizedTest
        @CsvSource({
                "wind_onshore/wind_onshore/wind_onshore_DE_2030_2031.csv, DE, wind onshore, wind_onshore",
                "solar_pv/solar_pv/solar_pv_IT_utility_2030_2031.txt, IT, solar pv, solar_pv",
                "wind_offshore/wind_offshore/wind_offshore_UK_2030_2031.xlsx, UK, wind offshore, wind_offshore"
        })
        void shouldResolveVariousFormats(String fileName, String area, String group, String expectedKey) throws IOException {
            preparePhysicalFile(DEFAULT_TRAJECTORY, fileName);
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean())).thenReturn(fileName + ".arrow");

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity(area, group, 100))
            );

            var payload = getGroupPayload(service.assembleResProperties(study), area, expectedKey);
            assertEquals(List.of(fileName + ".arrow"), payload.series());
        }

        @Test
        void shouldHandleStyleBAndHorizonLogic() throws IOException {
            // Single trailing year should NOT be stripped as horizon pair
            String fileName = "solar_pv/solar_pv/solar_pv_DE_2030.csv";
            preparePhysicalFile(DEFAULT_TRAJECTORY, fileName);
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean())).thenReturn("styleB.arrow");

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "solar pv", 500))
            );

            var res = service.assembleResProperties(study);
            assertNotNull(res.get(AreaKey.of("DE")).get("solar_pv"));
        }

        @Test
        void shouldFailOnAmbiguousSeries() throws IOException {
            // Both files parse to the same (DE, wind_onshore, wind_onshore) -> conflict
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_onshore/wind_onshore/wind_onshore_DE_v1_2030_2031.csv");
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_onshore/wind_onshore/wind_onshore_DE_v2_2030_2031.csv");

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100))
            );

            assertThrows(BusinessException.class, () -> service.assembleResProperties(study));
        }

        @ParameterizedTest
        @CsvSource({
                "2030-2031, 2031-2032",
                "2031-2032, 2030-2031"
        })
        void shouldOnlyResolveLoadTrajectoriesForStudyHorizon(String studyHorizon, String otherHorizon) throws IOException {
            String seriesPath = "wind_onshore/wind_onshore/wind_onshore_DE_" + studyHorizon.replace('-', '_') + ".csv";
            preparePhysicalFile("CURRENT_HORIZON", seriesPath);
            preparePhysicalFile("OTHER_HORIZON", seriesPath);
            Path expectedFile = tempDir.resolve("INPUT/RES/load/CURRENT_HORIZON").resolve(seriesPath);
            when(nasFileService.readAndSaveMatrixToNas(eq(expectedFile), eq(OUTPUT_DIR), any(), anyBoolean()))
                    .thenReturn("current_horizon.arrow");

            TrajectoryEntity current = createTrajectory(TrajectoryType.RES_LOAD, "CURRENT_HORIZON");
            current.setHorizon(studyHorizon);
            TrajectoryEntity other = createTrajectory(TrajectoryType.RES_LOAD, "OTHER_HORIZON");
            other.setHorizon(otherHorizon);
            TrajectoryEntity missingDirectory = createTrajectory(TrajectoryType.RES_LOAD, "non_existent_folder");
            missingDirectory.setHorizon(otherHorizon);
            TrajectoryEntity missingHorizon = createTrajectory(TrajectoryType.RES_LOAD, "missing_horizon_folder");

            StudyEntity study = createStudy(
                    other, missingDirectory, missingHorizon, current,
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100))
            );
            study.setHorizon(studyHorizon);

            var payload = getGroupPayload(service.assembleResProperties(study), "DE", "wind_onshore");

            assertEquals(List.of("current_horizon.arrow"), payload.series());
            verify(nasFileService).readAndSaveMatrixToNas(eq(expectedFile), eq(OUTPUT_DIR), any(), anyBoolean());
            verifyNoMoreInteractions(nasFileService);
        }

        @Test
        void shouldFailOnConflictingTrajectoriesForSameHorizon() throws IOException {
            String seriesPath = "wind_onshore/wind_onshore/wind_onshore_DE_2030_2031.csv";
            preparePhysicalFile("FIRST", seriesPath);
            preparePhysicalFile("SECOND", seriesPath);
            TrajectoryEntity first = createTrajectory(TrajectoryType.RES_LOAD, "FIRST");
            first.setHorizon("2030-2031");
            TrajectoryEntity second = createTrajectory(TrajectoryType.RES_LOAD, "SECOND");
            second.setHorizon("2030-2031");
            StudyEntity study = createStudy(
                    first, second,
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100))
            );
            study.setHorizon("2030-2031");

            BusinessException exception = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));

            assertTrue(exception.getMessage().contains("Multiple load-factor series found"));
            verifyNoInteractions(nasFileService);
        }

        @Test
        void shouldReturnEmptyParsedKeyWhenFrTechTokensAreEmpty() throws IOException {
            // File 1: Malformed FR series name
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_onshore/wind_onshore/wind_onshore_FR01_2030_2031.csv");

            // File 2: A valid series for DE must be present, otherwise resolveIndexedSingleSeries throws
            String validFile = "wind_onshore/wind_onshore/wind_onshore_DE_2030_2031.csv";
            preparePhysicalFile(DEFAULT_TRAJECTORY, validFile);
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean())).thenReturn("valid_de.arrow");

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100))
            );

            // assembleResProperties should succeed by ignoring the malformed file and using the valid one.
            assertDoesNotThrow(() -> service.assembleResProperties(study));
            verify(nasFileService, times(1)).readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean());
        }

        @Test
        void shouldNotRequireSeriesWhenCapacityIsZero() {
            StudyEntity study = createStudy(createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 0)));

            var payload = assertDoesNotThrow(() -> getGroupPayload(service.assembleResProperties(study), "DE", "wind onshore"));

            assertEquals(new ResClusterGenerationDto(new ResClusterPropertiesDto(0.0, "wind_onshore"), List.of(), null), payload);
            verifyNoInteractions(nasFileService);
        }

        @Test
        void shouldStillFailWhenCapacityIsPositiveAndSeriesIsMissing() {
            StudyEntity study = createStudy(createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100)));

            BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));

            assertTrue(ex.getMessage().contains("No load-factor series found"));
        }

        @Test
        void shouldSkipMalformedGlobalFrSeriesAndProcessValidOnes() throws IOException {
            // FR instead of FR01, FR02, ..
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_offshore/wind_offshore/wind_offshore_FR_2030_2031.csv");

            // File 2: A valid series for wind_onshore DE
            String validFile = "wind_onshore/wind_onshore/wind_onshore_DE_2030_2031.csv";
            preparePhysicalFile(DEFAULT_TRAJECTORY, validFile);
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean())).thenReturn("valid_de.arrow");

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100))
            );

            assertDoesNotThrow(() -> service.assembleResProperties(study));
            verify(nasFileService, times(1)).readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean());
        }
    }

    @Nested
    class FrenchAggregation {
        @Test
        void shouldHandleValidationBoundaries() {
            // Success: Power is 0, skip validation
            StudyEntity study0 = createStudy(createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 0)));
            assertDoesNotThrow(() -> service.assembleResProperties(study0));

            // Failure: Power > 0, but no zonal data
            StudyEntity studyNoZonal = createStudy(createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 100)));
            BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(studyNoZonal));
            assertTrue(ex.getMessage().contains("zonal distribution"));
        }

        @ParameterizedTest
        @CsvSource({"-0.1", "1.5"}) // Negative or invalid raw weight
        void shouldFailOnInvalidWeights(double weight) {
            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 100)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", weight))
            );
            // weight 1.5 is valid (divided by 100), but negative is not.
            if (weight < 0) assertThrows(BusinessException.class, () -> service.assembleResProperties(study));
        }

        @Test
        void shouldFailOnMissingTechMapping() {
            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 100)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", 100))
            );
            BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));
            assertTrue(ex.getMessage().contains("technology mapping"));
        }

        @Test
        void shouldFailWhenZonalCoefficientsSumAboveOne() {
            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 100)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", 60)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR02", 50))
            );
            BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));
            assertTrue(ex.getMessage().contains("zonal distribution"));
        }

        @Test
        void shouldFailWhenTechnologyCoefficientsSumAboveOne() throws IOException {
            preparePhysicalFile(DEFAULT_TRAJECTORY, "solar_pv/solar_pv/solar_pv_FR01_utility_2030_2031.csv");
            preparePhysicalFile(DEFAULT_TRAJECTORY, "solar_pv/solar_pv/solar_pv_FR01_premium_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean())).thenReturn("fr_solar.arrow");

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 1000)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", 100)),
                    createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION,
                            createTech("FR", "solar pv", "FR01", "solar_pv_utility", 70.0)),
                    createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION,
                            createTech("FR", "solar pv", "FR01", "solar_pv_premium", 40.0))
            );
            BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));
            assertTrue(ex.getMessage().contains("technology distribution"));
        }

        @Test
        void shouldAcceptTechnologyWeightsSummingToOneWithoutRoundingThem() throws IOException {
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean())).thenReturn("fr_solar.arrow");
            double techWeight = 1d / 3;
            List<TrajectoryEntity> trajectories = new ArrayList<>(List.of(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 1000)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", 1.0))));
            for (String tech : List.of("utility", "rooftop", "tracking")) {
                preparePhysicalFile(DEFAULT_TRAJECTORY, "solar_pv/solar_pv/solar_pv_FR01_" + tech + "_2030_2031.csv");
                trajectories.add(createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION,
                        createTech("FR", "solar pv", "FR01", tech, techWeight)));
            }

            var dto = getGroupPayload(service.assembleResProperties(createStudy(trajectories.toArray(TrajectoryEntity[]::new))), "FR", "solar_pv");

            assertEquals(techWeight, dto.frAggregation().techWeightsByZone().get("FR01").get("utility"));
        }

        @Test
        void shouldAcceptSumOffByDoubleNoiseOnly() throws IOException {
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean())).thenReturn("fr_solar.arrow");
            List<TrajectoryEntity> trajectories = new ArrayList<>(List.of(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 1000)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", 100))));
            // In this order, 0.3 + 0.6 + 0.1 is 0.9999999999999999 in double
            for (var tech : List.of(Map.entry("utility", 30d), Map.entry("rooftop", 60d), Map.entry("tracking", 10d))) {
                preparePhysicalFile(DEFAULT_TRAJECTORY, "solar_pv/solar_pv/solar_pv_FR01_" + tech.getKey() + "_2030_2031.csv");
                trajectories.add(createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION,
                        createTech("FR", "solar pv", "FR01", tech.getKey(), tech.getValue())));
            }

            assertDoesNotThrow(() -> service.assembleResProperties(createStudy(trajectories.toArray(TrajectoryEntity[]::new))));
        }

        @ParameterizedTest
        @CsvSource({"99.99, 99.99%", "100.5, 100.5%"})
        void shouldRejectZonalSumNotExactlyHundredAndShowItsValue(double zonalPercent, String displayedSum) {
            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 100)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", zonalPercent))
            );

            BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));
            assertTrue(ex.getMessage().contains("zonal distribution"));
            assertEquals(List.of("solar_pv", displayedSum), ex.getErrorMessageArguments());
        }

        @Test
        void shouldCoverFrTechLoopAndCandidateKeys() throws IOException {
            String fileName = "solar_pv/solar_pv/solar_pv_FR01_utility_2030_2031.csv";
            preparePhysicalFile(DEFAULT_TRAJECTORY, fileName);
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean())).thenReturn("fr_solar.arrow");

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 1000)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", 100)),
                    // Tech name "solar_pv_utility" starts with group prefix "solar_pv_"
                    createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION,
                            createTech("FR", "solar pv", "FR01", "solar_pv_utility", 100.0))
            );

            var result = service.assembleResProperties(study);
            assertNotNull(result.get(AreaKey.of("FR")).get("solar_pv"));
        }

        @Test
        void shouldCoverZeroWeightBranchesInFrLoop() throws IOException {
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_offshore/wind_offshore/wind_offshore_FR02_techb_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean())).thenReturn("fr02_wind.arrow");

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "wind offshore", 1000)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "wind offshore", "FR01", 0.0)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "wind offshore", "FR02", 100.0)),
                    createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION,
                            createTech("FR", "wind offshore", "FR01", "techA", 100.0)),
                    createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION,
                            createTech("FR", "wind offshore", "FR02", "techb", 100.0))
            );

            var result = service.assembleResProperties(study);
            var dto = getGroupPayload(result, "FR", "wind_offshore");

            // zone_weights contains FR01 with 0.0, so tech_weights_by_zone must exclude that zone (FR02 stays)
            assertNotNull(dto.frAggregation());
            assertFalse(dto.frAggregation().techWeightsByZone().containsKey("FR01"));
            assertTrue(dto.frAggregation().techWeightsByZone().containsKey("FR02"));
        }
    }

    @Nested
    class FrenchAggregationWithoutExpectedSeries {
        @Test
        void shouldNotRequireSeriesWhenCapacityIsZero() {
            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 0)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", 100)),
                    createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION, createTech("FR", "solar pv", "FR01", "utility", 100.0))
            );

            var dto = assertDoesNotThrow(() -> getGroupPayload(service.assembleResProperties(study), "FR", "solar pv"));

            assertTrue(dto.frAggregation().seriesByZoneAndTech().isEmpty());
            verifyNoInteractions(nasFileService);
        }

        @Test
        void shouldNotRequireSeriesForTechnologyAtZeroPercent() throws IOException {
            preparePhysicalFile(DEFAULT_TRAJECTORY, "solar_pv/solar_pv/solar_pv_FR01_utility_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean())).thenReturn("fr_solar.arrow");

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 1000)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", 100)),
                    createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION, createTech("FR", "solar pv", "FR01", "utility", 100.0)),
                    createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION, createTech("FR", "solar pv", "FR01", "rooftop", 0.0))
            );

            var aggregation = assertDoesNotThrow(() -> getGroupPayload(service.assembleResProperties(study), "FR", "solar pv")).frAggregation();

            assertEquals(0.0, aggregation.techWeightsByZone().get("FR01").get("rooftop"));
            assertEquals(Map.of("utility", "fr_solar.arrow"), aggregation.seriesByZoneAndTech().get("FR01"));
        }

        @Test
        void shouldStillFailWhenPositiveTechnologyHasNoSeries() {
            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 1000)),
                    createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", 100)),
                    createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION, createTech("FR", "solar pv", "FR01", "utility", 100.0))
            );

            BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));

            assertTrue(ex.getMessage().contains("No load-factor series found"));
        }
    }

    @Nested
    class FileSystemSafety {
        @Test
        void shouldIgnoreOldAndLockFiles() throws IOException {
            preparePhysicalFile(DEFAULT_TRAJECTORY, "old/wind_DE_onshore_2030_2031.csv");
            preparePhysicalFile(DEFAULT_TRAJECTORY, ".~lock.wind_DE_onshore.csv");
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_onshore/wind_onshore/wind_onshore_DE_2030_2031.csv");

            when(nasFileService.readAndSaveMatrixToNas(any(), any(), any(), anyBoolean())).thenReturn("valid.arrow");

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100))
            );

            service.assembleResProperties(study);
            verify(nasFileService, times(1)).readAndSaveMatrixToNas(any(), any(), any(), anyBoolean());
        }

        @Test
        void shouldHandleTechnicalFailures() throws IOException {
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_onshore/wind_onshore/wind_onshore_DE_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), any(), any(), anyBoolean())).thenThrow(new IOException("NAS Down"));

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100))
            );

            assertThrows(TechnicalException.class, () -> service.assembleResProperties(study));
        }

        @Test
        void shouldThrowWhenTrajectoryDirectoryDoesNotExist() {
            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, "non_existent_folder"),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100))
            );

            BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));
            assertTrue(ex.getMessage().contains("Invalid RES load trajectory path"));
        }
    }

    private void preparePhysicalFile(String traj, String path) throws IOException {
        Path p = tempDir.resolve("INPUT/RES/load").resolve(traj).resolve(path);
        Files.createDirectories(p.getParent());
        Files.writeString(p, "v\n1");
    }

    private StudyEntity createStudy(TrajectoryEntity... t) {
        StudyEntity s = StudyEntity.builder().id(1).build();
        s.setTrajectories(new LinkedHashSet<>(Arrays.asList(t)));
        return s;
    }

    private TrajectoryEntity createTrajectory(TrajectoryType type, Object content) {
        TrajectoryEntity t = TrajectoryEntity.builder().type(type.name()).fileName(DEFAULT_TRAJECTORY).build();
        switch (content) {
            case String s -> t.setFileName(s);
            case ResClusterCapacityEntity e -> t.setResClusterCapacityEntities(List.of(e));
            case ResZonalDistributionEntity e -> t.setResZonalDistributionCapacityEntities(List.of(e));
            case ResTechnologyDistributionEntity e -> t.setResTechnologyDistributionCapacityEntities(List.of(e));
            default -> { /* nothing */ }
        }
        return t;
    }

    private ResClusterCapacityEntity createCapacity(String a, String g, double c) {
        return createCapacity(a, g, g.replace(" ", "_"), c);
    }

    private ResClusterCapacityEntity createCapacity(String a, String g, String cluster, double c) {
        return ResClusterCapacityEntity.builder().toUse(true).area(a).groupe(g).cluster(cluster).capacityByYear(BigDecimal.valueOf(c)).build();
    }

    private ResZonalDistributionEntity createZonal(String a, String g, String z, double w) {
        return ResZonalDistributionEntity.builder().area(a).groupe(g).pecdZone(z).capacityByYear(BigDecimal.valueOf(w)).build();
    }

    private ResTechnologyDistributionEntity createTech(String a, String g, String z, String tech, double w) {
        return createTech(a, g, g.replace(" ", "_"), z, tech, w);
    }

    private ResTechnologyDistributionEntity createTech(String a, String g, String cluster, String z, String tech, double w) {
        return ResTechnologyDistributionEntity.builder().area(a).groupe(g).cluster(cluster).pecdZone(z)
                .pecdTechnology(tech).capacityByYear(w).build();
    }

    @Nested
    class TechnoTrajectoryPriority {

        @Test
        void shouldNotSumCapacityWhenTechnoTrajectoryCoversGroup() throws IOException {
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_onshore/wind_onshore/wind_onshore_DE_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean()))
                    .thenReturn("de_wind.arrow");

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100)),
                    createTechnoTrajectory(TrajectoryType.RES_CAPACITY, "wind_onshore", createCapacity("DE", "wind onshore", 300))
            );

            var expected = new ResClusterGenerationDto(new ResClusterPropertiesDto(300.0, "wind_onshore"), List.of("de_wind.arrow"), null);
            assertEquals(expected, service.assembleResProperties(study).get(AreaKey.of("DE")).get("wind_onshore"),
                    "Area techno capacity should replace area capacity, not sum");
        }

        @Test
        void shouldFallBackToAreaForGroupsNotCoveredByTechnoTrajectory() throws IOException {
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_onshore/wind_onshore/wind_onshore_DE_2030_2031.csv");
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_offshore/wind_offshore/wind_offshore_DE_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean()))
                    .thenReturn("de.arrow");

            TrajectoryEntity areaCapTraj = TrajectoryEntity.builder()
                    .type(TrajectoryType.RES_CAPACITY.name()).fileName(DEFAULT_TRAJECTORY).build();
            areaCapTraj.setResClusterCapacityEntities(List.of(
                    createCapacity("DE", "wind onshore", 100),
                    createCapacity("DE", "wind offshore", 200)
            ));

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    areaCapTraj,
                    createTechnoTrajectory(TrajectoryType.RES_CAPACITY, "wind_onshore", createCapacity("DE", "wind onshore", 300))
            );

            var result = service.assembleResProperties(study).get(AreaKey.of("DE"));
            assertEquals(new ResClusterGenerationDto(new ResClusterPropertiesDto(300.0, "wind_onshore"), List.of("de.arrow"), null),
                    result.get("wind_onshore"), "Area techno should have priority");
            assertEquals(new ResClusterGenerationDto(new ResClusterPropertiesDto(200.0, "wind_offshore"), List.of("de.arrow"), null),
                    result.get("wind_offshore"), "Empty area techno should fall back to area");
        }

        @Test
        void shouldKeepGroupsSeparateWhenClusterNameIsSharedAcrossGroups() throws IOException {
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_onshore/SHARED/SHARED_DE_2030_2031.csv");
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_offshore/SHARED/SHARED_DE_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean()))
                    .thenReturn("de.arrow");

            TrajectoryEntity areaCapTraj = TrajectoryEntity.builder()
                    .type(TrajectoryType.RES_CAPACITY.name()).fileName(DEFAULT_TRAJECTORY).build();
            areaCapTraj.setResClusterCapacityEntities(List.of(
                    createCapacity("DE", "wind onshore", "SHARED", 100),
                    createCapacity("DE", "wind offshore", "SHARED", 200)
            ));

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    areaCapTraj
            );

            var result = service.assembleResProperties(study).get(AreaKey.of("DE"));

            assertEquals(2, result.size(), "Same cluster name in two different groups must make two different entrsies");
            assertEquals(new ResClusterGenerationDto(new ResClusterPropertiesDto(100.0, "wind_onshore"), List.of("de.arrow"), null),
                    result.get("SHARED_wind_onshore"), "Onshore capacity must not be summed with offshore's");
            assertEquals(new ResClusterGenerationDto(new ResClusterPropertiesDto(200.0, "wind_offshore"), List.of("de.arrow"), null),
                    result.get("SHARED_wind_offshore"), "Offshore capacity must not be summed with onshore's");
        }

        @Test
        void shouldNotProduceDuplicateWhenSameFileLinkedToMultipleAreas() throws IOException {
            preparePhysicalFile("BIG_FILE", "wind_onshore/wind_onshore/wind_onshore_BE_2030_2031.csv");
            preparePhysicalFile("BIG_FILE", "wind_onshore/wind_onshore/wind_onshore_ES_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean()))
                    .thenAnswer(inv -> {
                        Path p = inv.getArgument(0);
                        return p != null && p.toString().contains("_BE_") ? "be_wind.arrow" : "es_wind.arrow";
                    });

            TrajectoryEntity lfBe = TrajectoryEntity.builder()
                    .type(TrajectoryType.RES_LOAD.name()).fileName("BIG_FILE").build();
            lfBe.setArea("BE");
            TrajectoryEntity lfEs = TrajectoryEntity.builder()
                    .type(TrajectoryType.RES_LOAD.name()).fileName("BIG_FILE").build();
            lfEs.setArea("ES");

            StudyEntity study = createStudy(
                    lfBe, lfEs,
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("BE", "wind onshore", 100)),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("ES", "wind onshore", 200))
            );

            var result = service.assembleResProperties(study);
            assertDoesNotThrow(() -> service.assembleResProperties(study),
                    "Same file linked to multiple areas must not throw duplicate error");
            assertEquals(List.of("be_wind.arrow"), result.get(AreaKey.of("BE")).get("wind_onshore").series(),
                    "BE should get only its own series");
            assertEquals(List.of("es_wind.arrow"), result.get(AreaKey.of("ES")).get("wind_onshore").series(),
                    "ES should get only its own series");
        }

        @Test
        void shouldScopeAreaTechnoLinkToLinkedGroup() throws IOException {
            preparePhysicalFile("TECHNO_FILE", "wind_onshore/wind_onshore/wind_onshore_BE_2030_2031.csv");
            preparePhysicalFile("TECHNO_FILE", "wind_offshore/wind_offshore/wind_offshore_BE_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean()))
                    .thenReturn("be_onshore.arrow");

            TrajectoryEntity lfTechno = TrajectoryEntity.builder()
                    .type(TrajectoryType.RES_LOAD.name()).fileName("TECHNO_FILE").build();
            lfTechno.setArea("BE");
            lfTechno.setTechnology("wind_onshore");

            StudyEntity study = createStudy(
                    lfTechno,
                    createTechnoTrajectory(TrajectoryType.RES_CAPACITY, "wind_onshore", createCapacity("BE", "wind onshore", 100))
            );

            var result = service.assembleResProperties(study);
            assertEquals(List.of("be_onshore.arrow"), result.get(AreaKey.of("BE")).get("wind_onshore").series(),
                    "Area-techno link scoped to wind_onshore should resolve its series");
            verify(nasFileService, times(1)).readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean());
        }

        @Test
        void shouldNotDuplicateWhenSameFilesLinkedForMultipleAreasAndAreaTechno() throws IOException {
            // TST_FILE: area-level, covers AT and BE (both wind_offshore series in the same directory)
            preparePhysicalFile("TST_FILE", "wind_offshore/wind_offshore/wind_offshore_AT_TST_2030_2031.csv");
            preparePhysicalFile("TST_FILE", "wind_offshore/wind_offshore/wind_offshore_BE_TST_2030_2031.csv");
            // AT2_FILE: area-techno, also covers AT and BE (wind_offshore)
            preparePhysicalFile("AT2_FILE", "wind_offshore/wind_offshore/wind_offshore_AT_AT2_2030_2031.csv");
            preparePhysicalFile("AT2_FILE", "wind_offshore/wind_offshore/wind_offshore_BE_AT2_2030_2031.csv");

            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean()))
                    .thenAnswer(inv -> ((Path) inv.getArgument(0)).getFileName().toString().replace(".csv", ".arrow"));

            TrajectoryEntity lfAt = TrajectoryEntity.builder().type(TrajectoryType.RES_LOAD.name()).fileName("TST_FILE").build();
            lfAt.setArea("AT");
            TrajectoryEntity lfBe = TrajectoryEntity.builder().type(TrajectoryType.RES_LOAD.name()).fileName("TST_FILE").build();
            lfBe.setArea("BE");
            TrajectoryEntity lfAtTechno = TrajectoryEntity.builder().type(TrajectoryType.RES_LOAD.name()).fileName("AT2_FILE").build();
            lfAtTechno.setArea("AT");
            lfAtTechno.setTechnology("wind_offshore");
            TrajectoryEntity lfBeTechno = TrajectoryEntity.builder().type(TrajectoryType.RES_LOAD.name()).fileName("AT2_FILE").build();
            lfBeTechno.setArea("BE");
            lfBeTechno.setTechnology("wind_offshore");

            StudyEntity study = createStudy(
                    lfAt, lfBe, lfAtTechno, lfBeTechno,
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("AT", "wind offshore", 100)),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("BE", "wind offshore", 200))
            );

            var result = assertDoesNotThrow(() -> service.assembleResProperties(study),
                    "Area-level file linked to multiple areas + area-techno file must not throw a duplicate error");
            assertEquals(List.of("wind_offshore_AT_AT2_2030_2031.arrow"), result.get(AreaKey.of("AT")).get("wind_offshore").series(),
                    "AT should use the area-techno series");
            assertEquals(List.of("wind_offshore_BE_AT2_2030_2031.arrow"), result.get(AreaKey.of("BE")).get("wind_offshore").series(),
                    "BE should use the area-techno series");
        }

        @Test
        void shouldFallBackToOthersWhenNoSpecificAreaSeriesLinked() throws IOException {
            preparePhysicalFile("OTHERS_FILE", "wind_offshore/wind_offshore/wind_offshore_DE_off_2030_2031.csv");
            preparePhysicalFile("OTHERS_FILE", "wind_offshore/wind_offshore/wind_offshore_BE_off_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean()))
                    .thenAnswer(inv -> ((Path) inv.getArgument(0)).getFileName().toString().replace(".csv", ".arrow"));

            TrajectoryEntity othersLf = TrajectoryEntity.builder()
                    .type(TrajectoryType.RES_LOAD.name()).fileName("OTHERS_FILE").build();
            othersLf.setArea("OTHERS");

            StudyEntity study = createStudy(
                    othersLf,
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind offshore", 100)),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("BE", "wind offshore", 200))
            );

            var result = assertDoesNotThrow(() -> service.assembleResProperties(study),
                    "OTHERS should provide series for areas with no specific trajectory linked");
            assertEquals(List.of("wind_offshore_DE_off_2030_2031.arrow"), result.get(AreaKey.of("DE")).get("wind_offshore").series());
            assertEquals(List.of("wind_offshore_BE_off_2030_2031.arrow"), result.get(AreaKey.of("BE")).get("wind_offshore").series());
        }

        @Test
        void shouldPreferSpecificAreaSeriesOverOthers() throws IOException {
            preparePhysicalFile("OTHERS_FILE", "wind_offshore/wind_offshore/wind_offshore_DE_others_2030_2031.csv");
            preparePhysicalFile("SPECIFIC_FILE", "wind_offshore/wind_offshore/wind_offshore_DE_specific_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean()))
                    .thenAnswer(inv -> ((Path) inv.getArgument(0)).getFileName().toString().replace(".csv", ".arrow"));

            TrajectoryEntity othersLf = TrajectoryEntity.builder()
                    .type(TrajectoryType.RES_LOAD.name()).fileName("OTHERS_FILE").build();
            othersLf.setArea("OTHERS");
            TrajectoryEntity specificLf = TrajectoryEntity.builder()
                    .type(TrajectoryType.RES_LOAD.name()).fileName("SPECIFIC_FILE").build();
            specificLf.setArea("DE");

            StudyEntity study = createStudy(
                    othersLf, specificLf,
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind offshore", 100))
            );

            var result = assertDoesNotThrow(() -> service.assembleResProperties(study),
                    "Specific area link should have priority over OTHERS");
            assertEquals(List.of("wind_offshore_DE_specific_2030_2031.arrow"),
                    result.get(AreaKey.of("DE")).get("wind_offshore").series(), "Specific area series must take priority over OTHERS");
        }

        @Test
        void shouldPreferTechnoLfSeriesOverAreaLfSeriesForSameGroup() throws IOException {
            preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_onshore/wind_onshore/wind_onshore_DE_2030_2031.csv");
            preparePhysicalFile("LF_techno", "wind_onshore/wind_onshore/wind_onshore_DE_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean()))
                    .thenAnswer(invocation -> {
                        Path file = invocation.getArgument(0);
                        return file.toString().contains("LF_techno") ? "techno_series.arrow" : "area_series.arrow";
                    });

            TrajectoryEntity technoLfTraj = TrajectoryEntity.builder()
                    .type(TrajectoryType.RES_LOAD.name())
                    .fileName("LF_techno")
                    .technology("wind_onshore")
                    .build();

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    technoLfTraj,
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100))
            );

            var expected = new ResClusterGenerationDto(new ResClusterPropertiesDto(100.0, "wind_onshore"), List.of("techno_series.arrow"), null);
            assertEquals(expected, service.assembleResProperties(study).get(AreaKey.of("DE")).get("wind_onshore"),
                    "Area techno LF series should take priority over only area LF series");
        }

        @Test
        void shouldProduceSeparateJsonEntryPerCluster() throws IOException {
            // Each cluster has its own subfolder and its own series file
            preparePhysicalFile(DEFAULT_TRAJECTORY, "solar_pv/cluster_A/cluster_A_DE_2030_2031.csv");
            preparePhysicalFile(DEFAULT_TRAJECTORY, "solar_pv/cluster_B/cluster_B_DE_2030_2031.csv");
            when(nasFileService.readAndSaveMatrixToNas(any(), eq(OUTPUT_DIR), any(), anyBoolean())).thenReturn("de_solar.arrow");

            TrajectoryEntity capTraj = TrajectoryEntity.builder()
                    .type(TrajectoryType.RES_CAPACITY.name()).fileName(DEFAULT_TRAJECTORY).build();
            capTraj.setResClusterCapacityEntities(List.of(
                    createCapacity("DE", "solar pv", "cluster_A", 100),
                    createCapacity("DE", "solar pv", "cluster_B", 200)
            ));

            StudyEntity study = createStudy(createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY), capTraj);

            var deResult = service.assembleResProperties(study).get(AreaKey.of("DE"));

            assertNotNull(deResult.get("cluster_A"), "cluster_A must be a separate JSON entry");
            assertNotNull(deResult.get("cluster_B"), "cluster_B must be a separate JSON entry");
            assertNull(deResult.get("solar_pv"), "group name must not appear as output key");
            assertEquals(100.0, deResult.get("cluster_A").properties().capacity());
            assertEquals(200.0, deResult.get("cluster_B").properties().capacity());
            assertEquals("solar_pv", deResult.get("cluster_A").properties().group());
            assertEquals("solar_pv", deResult.get("cluster_B").properties().group());
            assertEquals(List.of("de_solar.arrow"), deResult.get("cluster_A").series());
            assertEquals(List.of("de_solar.arrow"), deResult.get("cluster_B").series());
        }
    }

    private TrajectoryEntity createTechnoTrajectory(TrajectoryType type, String technology, Object content) {
        TrajectoryEntity t = createTrajectory(type, content);
        t.setTechnology(technology);
        return t;
    }

    private ResClusterGenerationDto getGroupPayload(Map<AreaKey, Map<String, ResClusterGenerationDto>> res, String a, String g) {
        return res.get(AreaKey.of(a)).get(g.replace(" ", "_"));
    }

    @Test
    void shouldThrowWhenNoLoadFactorSeriesForAreaAndGroup() {
        StudyEntity study = createStudy(
                createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100))
        );

        BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));
        assertTrue(ex.getMessage().contains("No load-factor series found for area"));
    }

    @Test
    void shouldThrowWhenNoLoadFactorSeriesForFrZoneAndTech() {
        StudyEntity study = createStudy(
                createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 100)),
                createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "FR01", 100)),
                createTrajectory(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION,
                        createTech("FR", "solar pv", "FR01", "utility", 100))
        );

        BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));
        assertTrue(ex.getMessage().contains("No load-factor series found for FR zone"));
    }

    @Test
    void shouldThrowTechnicalExceptionWhenWalkingLoadTrajectoryFails() throws IOException {
        preparePhysicalFile(DEFAULT_TRAJECTORY, "wind_onshore/wind_onshore/wind_onshore_DE_2030_2031.csv");

        try (var filesMock = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            filesMock.when(() -> Files.walk(any(Path.class))).thenThrow(new IOException("walk failed"));

            StudyEntity study = createStudy(
                    createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                    createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100))
            );

            TechnicalException ex = assertThrows(TechnicalException.class, () -> service.assembleResProperties(study));
            assertTrue(ex.getMessage().startsWith("Could not list RES load trajectory files for "));
        }
    }

    @Test
    void shouldThrowWhenLoadTrajectoryPathIsRejected() {
        PathSecurityUtil pathSecurityUtil = mock(PathSecurityUtil.class);
        BusinessException cause = BusinessException.builder().message("rejected").build();
        when(pathSecurityUtil.resolveSafePath(any(Path.class), anyString())).thenThrow(cause);
        ReflectionTestUtils.setField(service, "pathSecurityUtil", pathSecurityUtil);
        StudyEntity study = createStudy(
                createTrajectory(TrajectoryType.RES_LOAD, DEFAULT_TRAJECTORY),
                createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("DE", "wind onshore", 100)));

        TechnicalException ex = assertThrows(TechnicalException.class, () -> service.assembleResProperties(study));

        assertEquals("Invalid RES load trajectory path: BP23", ex.getMessage());
    }

    @Test
    void shouldThrowWhenFrZoneKeyIsInvalid() {
        StudyEntity study = createStudy(
                createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 100)),
                createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, createZonal("FR", "solar pv", "XX01", 100)));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));

        assertEquals("Invalid FR zone key: XX01", ex.getMessage());
    }

    @Test
    void shouldThrowWhenZonalWeightIsMissing() {
        ResZonalDistributionEntity zonal = ResZonalDistributionEntity.builder()
                .area("FR").groupe("solar pv").pecdZone("FR01").build();
        StudyEntity study = createStudy(
                createTrajectory(TrajectoryType.RES_CAPACITY, createCapacity("FR", "solar pv", 100)),
                createTrajectory(TrajectoryType.RES_ZONAL_DISTRIBUTION, zonal));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.assembleResProperties(study));

        assertEquals("Missing RES {0} weight for {1}/{2}", ex.getMessage());
    }
}