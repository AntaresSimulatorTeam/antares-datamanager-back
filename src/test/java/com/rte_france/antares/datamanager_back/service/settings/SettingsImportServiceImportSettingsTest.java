package com.rte_france.antares.datamanager_back.service.settings;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.*;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SettingsImportServiceImportSettingsTest {

    @Mock
    private SettingsGeneralParametersRepository generalParametersRepository;

    @Mock
    private SettingsOptimizationParametersRepository optimizationParametersRepository;

    @Mock
    private SettingsAdvancedParametersRepository advancedParametersRepository;

    @Mock
    private SettingsSeedsParametersRepository seedsParametersRepository;

    @Mock
    private SettingsMcPlaylistRepository mcPlaylistRepository;

    @Mock
    private TrajectoryRepository trajectoryRepository;

    @Mock
    private AntaresDataManagerProperties antaresDataManagerProperties;

    private SettingsImportService service;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        service = new SettingsImportService(
                generalParametersRepository,
                optimizationParametersRepository,
                advancedParametersRepository,
                seedsParametersRepository,
                mcPlaylistRepository,
                trajectoryRepository,
                antaresDataManagerProperties,
                new PathSecurityUtil(antaresDataManagerProperties)
        );
    }

    // Helper method to create a test Excel file
    private File createTestExcelFile(Path directory) throws IOException {
        return createTestExcelFile(directory, "BP23_test.xlsx");
    }

    private File createTestExcelFile(Path directory, String fileName) throws IOException {
        return createTestExcelFile(directory, fileName, "Economy (linear relaxation)");
    }

    private File createTestExcelFile(Path directory, String fileName, String mode) throws IOException {
        Workbook workbook = new XSSFWorkbook();
        
        // Create General parameters sheet
        var sheet1 = workbook.createSheet("General");
        var row1 = sheet1.createRow(0);
        row1.createCell(0).setCellValue("Mode");
        row1.createCell(1).setCellValue(mode);
        var row1b = sheet1.createRow(1);
        row1b.createCell(0).setCellValue("Year");
        row1b.createCell(1).setCellValue("JAN - DEC");
        var row1c = sheet1.createRow(2);
        row1c.createCell(0).setCellValue("Week");
        row1c.createCell(1).setCellValue("MON - SUN");

        // Create Optimization preferences sheet
        var sheet2 = workbook.createSheet("Optimization");
        var row2 = sheet2.createRow(0);
        row2.createCell(0).setCellValue("simplex optimization range");
        row2.createCell(1).setCellValue("WeEk");
        var row2b = sheet2.createRow(1);
        row2b.createCell(0).setCellValue("transmission capacities");
        row2b.createCell(1).setCellValue("local-values");
        var row2c = sheet2.createRow(2);
        row2c.createCell(0).setCellValue("export mps");
        row2c.createCell(1).setCellValue("none");
        var row2d = sheet2.createRow(3);
        row2d.createCell(0).setCellValue("Unfeasible problem behavior");
        row2d.createCell(1).setCellValue("error-verbose");

        // Create Advanced parameters sheet
        var sheet3 = workbook.createSheet("Advanced parameters");
        var row3 = sheet3.createRow(0);
        row3.createCell(0).setCellValue("hydro heuristic policy");
        row3.createCell(1).setCellValue("accommodate rule curves");
        var row3b = sheet3.createRow(1);
        row3b.createCell(0).setCellValue("power fluctuations");
        row3b.createCell(1).setCellValue("free modulations");
        var row3c = sheet3.createRow(2);
        row3c.createCell(0).setCellValue("shedding policy");
        row3c.createCell(1).setCellValue("shave peaks");
        var row3d = sheet3.createRow(3);
        row3d.createCell(0).setCellValue("hydro pricing mode");
        row3d.createCell(1).setCellValue("Accurate");
        var row3e = sheet3.createRow(4);
        row3e.createCell(0).setCellValue("unit commitment mode");
        row3e.createCell(1).setCellValue("MILP");
        var row3f = sheet3.createRow(5);
        row3f.createCell(0).setCellValue("Simulation cores");
        row3f.createCell(1).setCellValue("Medium");
        var row3g = sheet3.createRow(6);
        row3g.createCell(0).setCellValue("renewable generation modeling");
        row3g.createCell(1).setCellValue("Clusters");

        File file = directory.resolve(fileName).toFile();
        try (FileOutputStream fos = new FileOutputStream(file)) {
            workbook.write(fos);
        }
        workbook.close();
        return file;
    }

    @Test
    void testImportSettingsSuccessfulFirstImport() throws IOException {
        // Arrange
        String trajectoryToUse = "BP23_test";
        String horizon = "2028-2029";
        Integer studyId = 1;
        String area = "FR";

        Path settingsDir = tempDir.resolve("trajectories/parameters/general_data");
        Files.createDirectories(settingsDir);
        createTestExcelFile(settingsDir);

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("parameters/general_data");

        TrajectoryEntity expectedTrajectory = TrajectoryEntity.builder()
                .id(1)
                .fileName(trajectoryToUse)
                .horizon(horizon)
                .area(area)
                .version(1)
                .type("SETTINGS")
                .build();

        when(trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(
                trajectoryToUse, "SETTINGS", horizon, area
        )).thenReturn(Optional.empty());

        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenReturn(expectedTrajectory);

        // Act
        TrajectoryEntity result = service.importSettings(trajectoryToUse, horizon, studyId, area);

        // Assert
        assertNotNull(result);
        assertEquals(1, result.getVersion());
        assertEquals(trajectoryToUse, result.getFileName());
        verify(trajectoryRepository).save(any(TrajectoryEntity.class));
        verify(generalParametersRepository).save(any());

        ArgumentCaptor<SettingsGeneralParametersEntity> generalCaptor = ArgumentCaptor.forClass(SettingsGeneralParametersEntity.class);
        verify(generalParametersRepository).save(generalCaptor.capture());
        assertEquals("expansion", generalCaptor.getValue().getMode());
        assertEquals("january", generalCaptor.getValue().getFirstMonthInYear());
        assertEquals("monday", generalCaptor.getValue().getFirstWeekDay());

        ArgumentCaptor<SettingsOptimizationParametersEntity> optimizationCaptor = ArgumentCaptor.forClass(SettingsOptimizationParametersEntity.class);
        verify(optimizationParametersRepository).save(optimizationCaptor.capture());
        assertEquals("local-values", optimizationCaptor.getValue().getTransmissionCapacities());
        assertEquals("week", optimizationCaptor.getValue().getSimplexRange());
        assertEquals("none", optimizationCaptor.getValue().getIncludeExportmps());
        assertEquals("error-verbose", optimizationCaptor.getValue().getIncludeUnfeasibleProblemBehavior());

        ArgumentCaptor<SettingsAdvancedParametersEntity> advancedCaptor = ArgumentCaptor.forClass(SettingsAdvancedParametersEntity.class);
        verify(advancedParametersRepository).save(advancedCaptor.capture());
        assertEquals("accommodate rule curves", advancedCaptor.getValue().getHydroHeuristicPolicy());
        assertEquals("free modulations", advancedCaptor.getValue().getPowerFluctuations());
        assertEquals("shave peaks", advancedCaptor.getValue().getSheddingPolicy());
        assertEquals("accurate", advancedCaptor.getValue().getHydroPricingMode());
        assertEquals("milp", advancedCaptor.getValue().getUnitCommitmentMode());
        assertEquals("medium", advancedCaptor.getValue().getNumberOfCoresMode());
        assertEquals("clusters", advancedCaptor.getValue().getRenewableGenerationModelling());
    }

    @Test
    void testImportSettingsWithInvalidValueThrowsException() throws IOException {
        String trajectoryToUse = "BP23_test";
        String horizon = "2028-2029";
        String area = "FR";

        Path settingsDir = tempDir.resolve("trajectories/parameters/general_data");
        Files.createDirectories(settingsDir);
        createTestExcelFile(settingsDir, "BP23_test.xlsx", "draft");

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("parameters/general_data");
        when(trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(
                trajectoryToUse, "SETTINGS", horizon, area
        )).thenReturn(Optional.empty());
        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenReturn(TrajectoryEntity.builder().id(1).build());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.importSettings(trajectoryToUse, horizon, 1, area));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        verify(generalParametersRepository, never()).save(any());
    }

    @ParameterizedTest
    @CsvSource({
            "Optimization, simplex optimization range, 'day, week'",
            "Advanced parameters, hydro pricing mode, 'accurate, fast'",
            "Advanced parameters, unit commitment mode, 'accurate, fast, milp'",
            "Advanced parameters, Simulation cores, 'high, low, maximum, medium, minimum'",
            "Advanced parameters, renewable generation modeling, 'aggregated, clusters'"
    })
    void testImportRejectsInvalidNewlyValidatedParameters(String sheetName, String parameter, String allowedValues)
            throws IOException {
        try (Workbook workbook = new XSSFWorkbook()) {
            var row = workbook.createSheet(sheetName).createRow(0);
            row.createCell(0).setCellValue(parameter);
            row.createCell(1).setCellValue("invalid");

            BusinessException exception = assertThrows(BusinessException.class, () -> {
                if ("Optimization".equals(sheetName)) {
                    service.importOptimizationParameters(workbook, new TrajectoryEntity(), Map.of());
                } else {
                    service.importAdvancedParameters(workbook, new TrajectoryEntity(), Map.of());
                }
            });

            assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
            assertEquals(List.of("invalid", parameter, allowedValues), exception.getErrorMessageArguments());
            verify(optimizationParametersRepository, never()).save(any());
            verify(advancedParametersRepository, never()).save(any());
        }
    }

    @Test
    void testImportMissingNewlyValidatedParametersAsEmptyStrings() throws IOException {
        try (Workbook workbook = new XSSFWorkbook()) {
            workbook.createSheet("Optimization");
            workbook.createSheet("Advanced parameters");

            service.importOptimizationParameters(workbook, new TrajectoryEntity(), Map.of());
            service.importAdvancedParameters(workbook, new TrajectoryEntity(), Map.of());

            ArgumentCaptor<SettingsOptimizationParametersEntity> optimizationCaptor =
                    ArgumentCaptor.forClass(SettingsOptimizationParametersEntity.class);
            verify(optimizationParametersRepository).save(optimizationCaptor.capture());
            assertEquals("", optimizationCaptor.getValue().getSimplexRange());

            ArgumentCaptor<SettingsAdvancedParametersEntity> advancedCaptor =
                    ArgumentCaptor.forClass(SettingsAdvancedParametersEntity.class);
            verify(advancedParametersRepository).save(advancedCaptor.capture());
            assertEquals("", advancedCaptor.getValue().getHydroPricingMode());
            assertEquals("", advancedCaptor.getValue().getUnitCommitmentMode());
            assertEquals("", advancedCaptor.getValue().getNumberOfCoresMode());
            assertEquals("", advancedCaptor.getValue().getRenewableGenerationModelling());
        }
    }

    @Test
    void testImportSettingsWithExistingTrajectoryNewVersion() throws IOException {
        // Arrange
        String trajectoryToUse = "BP23_test";
        String horizon = "2028-2029";
        Integer studyId = 1;
        String area = "FR";

        Path settingsDir = tempDir.resolve("trajectories/parameters/general_data");
        Files.createDirectories(settingsDir);
        createTestExcelFile(settingsDir);

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("parameters/general_data");

        // Existing trajectory with version 1 and different checksum
        TrajectoryEntity existingTrajectory = TrajectoryEntity.builder()
                .id(1)
                .fileName(trajectoryToUse)
                .horizon(horizon)
                .area(area)
                .version(1)
                .checksum("old_checksum")
                .type("SETTINGS")
                .build();

        TrajectoryEntity newTrajectory = TrajectoryEntity.builder()
                .id(2)
                .fileName(trajectoryToUse)
                .horizon(horizon)
                .area(area)
                .version(2)
                .type("SETTINGS")
                .build();

        when(trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(
                trajectoryToUse, "SETTINGS", horizon, area
        )).thenReturn(Optional.of(existingTrajectory));

        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenReturn(newTrajectory);

        // Act
        TrajectoryEntity result = service.importSettings(trajectoryToUse, horizon, studyId, area);

        // Assert
        assertNotNull(result);
        assertEquals(2, result.getVersion());
        verify(trajectoryRepository).save(any(TrajectoryEntity.class));
    }

    @Test
    void testImportSettingsDuplicateChecksumThrowsException() throws IOException {
        // Arrange
        String trajectoryToUse = "BP23_test";
        String horizon = "2028-2029";
        Integer studyId = 1;
        String area = "FR";

        Path settingsDir = tempDir.resolve("trajectories/parameters/general_data");
        Files.createDirectories(settingsDir);
        File excelFile = createTestExcelFile(settingsDir);

        // Calculate the same combined checksum the service will compute
        String fileChecksum;
        try (var fis = new java.io.FileInputStream(excelFile);
             Workbook wb = new XSSFWorkbook(fis)) {
            fileChecksum = service.calculateCombinedChecksum(service.calculateSheetChecksums(wb));
        }

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("parameters/general_data");

        // Existing trajectory with same checksum
        TrajectoryEntity existingTrajectory = TrajectoryEntity.builder()
                .id(1)
                .fileName(trajectoryToUse)
                .horizon(horizon)
                .area(area)
                .version(1)
                .checksum(fileChecksum)
                .type("SETTINGS")
                .build();

        when(trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(
                trajectoryToUse, "SETTINGS", horizon, area
        )).thenReturn(Optional.of(existingTrajectory));

        // Act & Assert
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            service.importSettings(trajectoryToUse, horizon, studyId, area);
        });

        assertTrue(exception.getMessage().contains("already processed with same checksum"));
    }

    @Test
    void testImportSettingsFolderNotFoundThrowsException() {
        // Arrange
        String trajectoryToUse = "BP23_test";
        String horizon = "2028-2029";
        Integer studyId = 1;
        String area = "FR";

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("nonexistent/directory");

        // Act & Assert
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            service.importSettings(trajectoryToUse, horizon, studyId, area);
        });

        assertTrue(exception.getMessage().contains("Trajectory settings folder not found"));
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
    }

    @Test
    void testImportSettingsFileNotFoundThrowsException() throws IOException {
        // Arrange
        String trajectoryToUse = "BP23_test";
        String horizon = "2028-2029";
        Integer studyId = 1;
        String area = "FR";

        Path settingsDir = tempDir.resolve("trajectories/parameters/general_data");
        Files.createDirectories(settingsDir);

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("parameters/general_data");

        // Act & Assert
        BusinessException exception = assertThrows(BusinessException.class, () -> {
            service.importSettings(trajectoryToUse, horizon, studyId, area);
        });

        assertTrue(exception.getMessage().contains("Settings file not found"));
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
    }

    @Test
    void testImportSettingsInvalidExcelFileThrowsException() throws IOException {
        // Arrange
        String trajectoryToUse = "BP23_test";
        String horizon = "2028-2029";
        Integer studyId = 1;
        String area = "FR";

        Path settingsDir = tempDir.resolve("trajectories/parameters/general_data");
        Files.createDirectories(settingsDir);

        // Create an invalid Excel file
        File invalidFile = settingsDir.resolve("BP23_test.xlsx").toFile();
        try (FileOutputStream fos = new FileOutputStream(invalidFile)) {
            fos.write("This is not a valid Excel file".getBytes());
        }

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("parameters/general_data");

        // Act & Assert
        assertThrows(Exception.class, () -> {
            service.importSettings(trajectoryToUse, horizon, studyId, area);
        });
    }

    @Test
    void testImportSettingsCallsAllImportMethods() throws IOException {
        // Arrange
        String trajectoryToUse = "BP23_test";
        String horizon = "2028-2029";
        Integer studyId = 1;
        String area = "FR";

        Path settingsDir = tempDir.resolve("trajectories/parameters/general_data");
        Files.createDirectories(settingsDir);
        createTestExcelFile(settingsDir);

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("parameters/general_data");

        TrajectoryEntity expectedTrajectory = TrajectoryEntity.builder()
                .id(1)
                .fileName(trajectoryToUse)
                .horizon(horizon)
                .area(area)
                .version(1)
                .type("SETTINGS")
                .build();

        when(trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(
                trajectoryToUse, "SETTINGS", horizon, area
        )).thenReturn(Optional.empty());

        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenReturn(expectedTrajectory);

        // Act
        TrajectoryEntity result = service.importSettings(trajectoryToUse, horizon, studyId, area);

        // Assert
        assertNotNull(result);
        
        // Verify all import methods are called
        verify(generalParametersRepository).save(any());
        verify(optimizationParametersRepository).save(any());
        verify(advancedParametersRepository).save(any());
        verify(seedsParametersRepository).save(any());
    }

    @Test
    void testImportSettingsReturnsSavedTrajectory() throws IOException {
        // Arrange
        String trajectoryToUse = "BP23_test";
        String horizon = "2028-2029";
        Integer studyId = 1;
        String area = "FR";

        Path settingsDir = tempDir.resolve("trajectories/parameters/general_data");
        Files.createDirectories(settingsDir);
        createTestExcelFile(settingsDir);

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("parameters/general_data");

        TrajectoryEntity expectedTrajectory = TrajectoryEntity.builder()
                .id(42)
                .fileName(trajectoryToUse)
                .horizon(horizon)
                .area(area)
                .version(1)
                .type("SETTINGS")
                .hasTimeSeries(false)
                .build();

        when(trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(
                trajectoryToUse, "SETTINGS", horizon, area
        )).thenReturn(Optional.empty());

        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenReturn(expectedTrajectory);

        // Act
        TrajectoryEntity result = service.importSettings(trajectoryToUse, horizon, studyId, area);

        // Assert
        assertNotNull(result);
        assertEquals(42, result.getId());
        assertEquals(trajectoryToUse, result.getFileName());
        assertEquals(horizon, result.getHorizon());
        assertEquals(area, result.getArea());
        assertEquals(1, result.getVersion());
        assertFalse(result.getHasTimeSeries());
    }

    @Test
    void testImportSettingsWithMultipleVersions() throws IOException {
        // Arrange
        String trajectoryToUse = "BP23_test";
        String horizon = "2028-2029";
        Integer studyId = 1;
        String area = "FR";

        Path settingsDir = tempDir.resolve("trajectories/parameters/general_data");
        Files.createDirectories(settingsDir);
        createTestExcelFile(settingsDir);

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("parameters/general_data");

        // Simulate 3 existing versions
        TrajectoryEntity existingTrajectory = TrajectoryEntity.builder()
                .id(3)
                .fileName(trajectoryToUse)
                .horizon(horizon)
                .area(area)
                .version(3)
                .checksum("old_checksum")
                .type("SETTINGS")
                .build();

        TrajectoryEntity newTrajectory = TrajectoryEntity.builder()
                .id(4)
                .fileName(trajectoryToUse)
                .horizon(horizon)
                .area(area)
                .version(4)
                .type("SETTINGS")
                .build();

        when(trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(
                trajectoryToUse, "SETTINGS", horizon, area
        )).thenReturn(Optional.of(existingTrajectory));

        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenReturn(newTrajectory);

        // Act
        TrajectoryEntity result = service.importSettings(trajectoryToUse, horizon, studyId, area);

        // Assert
        assertEquals(4, result.getVersion());
    }

    @Test
    void testImportSettingsPathNormalization() throws IOException {
        // Arrange
        String trajectoryToUse = "BP23_test";
        String horizon = "2028-2029";
        Integer studyId = 1;
        String area = "FR";

        Path settingsDir = tempDir.resolve("trajectories/parameters/general_data");
        Files.createDirectories(settingsDir);
        createTestExcelFile(settingsDir);

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("parameters/general_data");

        TrajectoryEntity expectedTrajectory = TrajectoryEntity.builder()
                .id(1)
                .fileName(trajectoryToUse)
                .horizon(horizon)
                .area(area)
                .version(1)
                .type("SETTINGS")
                .build();

        when(trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(
                trajectoryToUse, "SETTINGS", horizon, area
        )).thenReturn(Optional.empty());

        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenReturn(expectedTrajectory);

        // Act - should not throw any path normalization errors
        TrajectoryEntity result = service.importSettings(trajectoryToUse, horizon, studyId, area);

        // Assert
        assertNotNull(result);
        verify(trajectoryRepository).save(any(TrajectoryEntity.class));
    }

    @Test
    void testImportSettingsCaseInsensitiveSearch() throws IOException {
        // Arrange
        String trajectoryToUse = "BP23_TEST";
        String horizon = "2028-2029";
        Integer studyId = 1;
        String area = "fr";

        Path settingsDir = tempDir.resolve("trajectories/parameters/general_data");
        Files.createDirectories(settingsDir);
        createTestExcelFile(settingsDir, "BP23_TEST.xlsx");

        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(tempDir.toString());
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(antaresDataManagerProperties.getTrajectorySettingsDirectory()).thenReturn("parameters/general_data");

        TrajectoryEntity expectedTrajectory = TrajectoryEntity.builder()
                .id(1)
                .fileName(trajectoryToUse)
                .horizon(horizon)
                .area(area)
                .version(1)
                .type("SETTINGS")
                .build();

        // Verify case-insensitive search is called
        when(trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(
                trajectoryToUse, "SETTINGS", horizon, area
        )).thenReturn(Optional.empty());

        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenReturn(expectedTrajectory);

        // Act
        TrajectoryEntity result = service.importSettings(trajectoryToUse, horizon, studyId, area);

        // Assert
        assertNotNull(result);
        verify(trajectoryRepository).findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(
                trajectoryToUse, "SETTINGS", horizon, area
        );
    }
}
