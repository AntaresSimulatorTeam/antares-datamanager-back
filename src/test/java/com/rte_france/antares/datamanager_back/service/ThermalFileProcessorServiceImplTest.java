package com.rte_france.antares.datamanager_back.service;


import com.rte_france.antares.datamanager_back.dto.ThermalClusterCapacityDto;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.dto.UserInfoDto;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.*;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalClusterRefService;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalEconomicCostAndRateService;
import com.rte_france.antares.datamanager_back.service.thermal.impl.ThermalControlsServiceImpl;
import com.rte_france.antares.datamanager_back.service.thermal.impl.ThermalFileProcessorServiceImpl;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.Utils;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.ThermalCommonParamColumns;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static com.rte_france.antares.datamanager_back.util.AreaNaming.OTHERS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import static org.mockito.Mockito.*;

class ThermalFileProcessorServiceImplTest {
    private static final String HORIZON_SHEET = "2025";
    private static final String THERMAL_PARAMETERS_FILE_NAME = "thermal_common_parameters_test.xlsx";
    private static final String THERMAL_CAPACITY_FILE_NAME = "thermal_BE_PEMMDB23_26avril";
    private static final String TRAJECTORY_NAME = "trajectory_test";

    @Mock
    private TrajectoryRepository trajectoryRepository;

    @Mock
    private UserService userService;

    @Mock
    ThermalClusterRefRepository thermalClusterRefRepository;

    @InjectMocks
    private ThermalFileProcessorServiceImpl thermalFileProcessorService;

    @Mock
    private ThermalControlsServiceImpl thermalControlesService;

    @Mock
    private ThermalClusterRefService thermalClusterRefService;

    @Mock
    private ThermalEconomicCostAndRateService thermalEconomicCostAndRateService;

    @Mock
    private AreaRepository areaRepository;

    @Mock
    private StudyRepository studyRepository;

    @BeforeEach
     void setup() {
        MockitoAnnotations.openMocks(this);
    }

    private static byte[] generateCapacityExcelFile() throws IOException {
        try (var outputStream = new ByteArrayOutputStream();
             var workbook = new XSSFWorkbook()) {

            var sheet = workbook.createSheet("ThermalClusterCapacity");
            var headerRow = sheet.createRow(0);

            // Colonnes de l’année civile 2025 (janvier à décembre)
            String[] baseHeaders = {"ToUse", "Area", "Fuel", "Technology", "Cluster", "Category"};
            String[] horizonHeaders = new String[12];
            for (int i = 0; i < 12; i++) {
                horizonHeaders[i] = String.format("2025_%02d", i + 1);
            }
            String[] headers = new String[baseHeaders.length + horizonHeaders.length];
            System.arraycopy(baseHeaders, 0, headers, 0, baseHeaders.length);
            System.arraycopy(horizonHeaders, 0, headers, baseHeaders.length, horizonHeaders.length);

            for (var i = 0; i < headers.length; i++) {
                headerRow.createCell(i).setCellValue(headers[i]);
            }

            // Remplir les données avec des valeurs fictives pour chaque colonne
            Object[][] data = {
                    {0.0, "FR", "fuel","CCGT", "Cluster1", "power", 100.0, 120.0, 130.0, 140.0, 150.0, 160.0, 170.0, 180.0, 190.0, 200.0, 210.0, 220.0, 230.0},
                    {0.0, "FR", "fuel","CCGT", "Cluster1", "number", 100.0, 120.0, 130.0, 140.0, 150.0, 160.0, 170.0, 180.0, 190.0, 200.0, 210.0, 220.0, 230.0},
                    {1.0, "AT", "fuel","CCGT", "Cluster2", "number", 90.0, 110.0, 125.0, 135.0, 145.0, 155.0, 165.0, 175.0, 185.0, 195.0, 205.0, 215.0, 225.0}
            };

            for (var rowIndex = 0; rowIndex < data.length; rowIndex++) {
                var row = sheet.createRow(rowIndex + 1);
                for (var colIndex = 0; colIndex < data[rowIndex].length; colIndex++) {
                    if (data[rowIndex][colIndex] instanceof Number) {
                        row.createCell(colIndex).setCellValue(((Number) data[rowIndex][colIndex]).doubleValue());
                    } else {
                        row.createCell(colIndex).setCellValue(data[rowIndex][colIndex].toString());
                    }
                }
            }

            workbook.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private static byte[] generateCommonParametersExcelFile(String horizonSheetName) throws IOException {
        try (var outputStream = new ByteArrayOutputStream();
             var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet(horizonSheetName);
            createHeader(sheet);
            workbook.write(outputStream);
            return outputStream.toByteArray();
        }
    }


    public static Path mockExcelFile(Path tempDir, String fileName, ByteSupplier excelFileSupplier) throws IOException {
        var tempFile = tempDir.resolve(fileName);
        try (var outputStream = Files.newOutputStream(tempFile)) {
            outputStream.write(excelFileSupplier.get());
        }
        return tempFile;
    }

    @FunctionalInterface
    interface ByteSupplier {
        byte[] get() throws IOException;
    }

    @Test
    void processThermalCapacityFile_shouldThrowExceptionWhenTrajectorySaveFails() {
        Path mockPath = mock(Path.class);
        String horizon = "2025-2026";
        String area = "FR";
        ThermalClusterCapacityDto mockEntities = ThermalClusterCapacityDto.builder()
                .thermalClusterCapacities(List.of(ThermalClusterCapacityEntity.builder().build()))
                .warningMessage(WarningMessageEntity.builder().build())
                .build();

        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());
        when(trajectoryRepository.save(any())).thenThrow(new RuntimeException("Database error"));

        assertThrows(RuntimeException.class, () ->
                thermalFileProcessorService.processThermalCapacityFile(mockPath, horizon, mockEntities, TrajectoryType.THERMAL_CAPACITY, area, "CCGT")
        );
    }

    @Test
    void processThermalCapacityFile_whenTrajectoryExistsAndVersionIsValid(@TempDir Path tempDir) throws Exception {
        var tempFile = mockExcelFile(tempDir, THERMAL_CAPACITY_FILE_NAME, ThermalFileProcessorServiceImplTest::generateCapacityExcelFile);
        TrajectoryEntity trajectoryEntity = mock(TrajectoryEntity.class);
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(),any(), any())).thenReturn(Optional.of(trajectoryEntity));
        when(trajectoryRepository.save(any())).thenReturn(trajectoryEntity);
        when(thermalClusterRefService.findOrCreateThermalClusterRef(any(), any(), any()))
                .thenReturn(ThermalClusterRef.builder().name("Cluster1").thermalTechnology(ThermalTechnology.builder().name("CCGT").build()).build());
        when(areaRepository.findAllByStudyId(any(), any(String.class))).thenReturn(List.of(AreaEntity.builder().id(1).name("FR").build()));

        var horizon = "2025-2026";
        thermalFileProcessorService.processThermalCapacityFile(tempFile, horizon, thermalFileProcessorService.buildThermalClusterCapacityValuesList(tempFile, horizon, true,"FR","CCGT",1), TrajectoryType.THERMAL_CAPACITY,"FR", "CCGT");

        verify(trajectoryRepository, times(1)).save(any());
    }

    @Test
    void processThermalCapacityFile_whenTrajectoryExistsAndVersionIsValidWithOtherArea(@TempDir Path tempDir) throws Exception {
        var tempFile = mockExcelFile(tempDir, THERMAL_CAPACITY_FILE_NAME, ThermalFileProcessorServiceImplTest::generateCapacityExcelFile);
        TrajectoryEntity trajectoryEntity = mock(TrajectoryEntity.class);
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(),any(), any())).thenReturn(Optional.of(trajectoryEntity));
        when(trajectoryRepository.save(any())).thenReturn(trajectoryEntity);
        when(thermalClusterRefService.findOrCreateThermalClusterRef(any(), any(), any()))
                .thenReturn(ThermalClusterRef.builder().name("Cluster1").thermalTechnology(ThermalTechnology.builder().name("CCGT").build()).build());
        when(areaRepository.findAllByStudyId(any(), any(String.class))).thenReturn(List.of(AreaEntity.builder().id(1).name("FR").build()));

        var horizon = "2025-2026";
        thermalFileProcessorService.processThermalCapacityFile(tempFile, horizon, thermalFileProcessorService.buildThermalClusterCapacityValuesList(tempFile, horizon, true,OTHERS,"CCGT",1), TrajectoryType.THERMAL_CAPACITY,"FR", "CCGT");

        verify(trajectoryRepository, times(1)).save(any());
    }
    @Test
    void saveThermalCapacitiesTrajectory() {
        // Given
        TrajectoryEntity trajectory = new TrajectoryEntity();
        ThermalClusterCapacityDto mockEntities = ThermalClusterCapacityDto.builder()
                .thermalClusterCapacities(List.of(ThermalClusterCapacityEntity.builder().build()))
                .warningMessage(WarningMessageEntity.builder().build())
                .build();
        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenReturn(trajectory);

        // When
        TrajectoryEntity result = thermalFileProcessorService.saveThermalCapacitiesTrajectory(trajectory, mockEntities, TrajectoryType.THERMAL_CAPACITY);

        // Then
        assertEquals(TrajectoryType.THERMAL_CAPACITY.name(), result.getType());
        verify(trajectoryRepository).save(any(TrajectoryEntity.class));
    }

    @Test
    void buildThermalClusterCapacityValuesList_shouldThrowTechnicalExceptionWhenIOExceptionOccurs(){
        Path mockPath = mock(Path.class);
        String horizon = "2025-2026";
        String area = "FR";
        String technology = "CCGT";
        when(areaRepository.findAllByStudyId(any(), any(String.class))).thenReturn(List.of(AreaEntity.builder().id(1).name("FR").build()));

        try (MockedStatic<Files> filesMock = mockStatic(Files.class)) {
            filesMock.when(() -> Files.newInputStream(mockPath)).thenThrow(new IOException("File read error"));
            assertThrows(TechnicalException.class, () ->
                    thermalFileProcessorService.buildThermalClusterCapacityValuesList(mockPath, horizon, true, area, technology,1));
        }
    }

    @Test
    void buildThermalClusterCapacityValuesList_shouldNotThrow_whenAllExpectedHorizonColumnsPresent_forOverlapYear(@TempDir Path tempDir) throws Exception {
        // Arrange
        String horizon = "2025-2026";
        boolean isCivilYear = false;

        Path file = tempDir.resolve("thermal_capacity_ok_columns.xlsx");
        try (var wb = new XSSFWorkbook()) {
            var sheet = wb.createSheet("ThermalClusterCapacity");
            var header = sheet.createRow(0);

            String[] baseHeaders = {"ToUse", "Area", "Fuel", "Technology", "Cluster", "Category"};
            for (int i = 0; i < baseHeaders.length; i++) {
                header.createCell(i).setCellValue(baseHeaders[i]);
            }

            // Toutes les colonnes attendues en année à cheval :
            // 2025_07..2025_12 + 2026_01..2026_06
            int col = baseHeaders.length;
            for (int m = 7; m <= 12; m++) {
                header.createCell(col++).setCellValue(String.format("%04d_%02d", 2025, m));
            }
            for (int m = 1; m <= 6; m++) {
                header.createCell(col++).setCellValue(String.format("%04d_%02d", 2026, m));
            }

            // ce qui évite d'avoir à construire des cellules et limite le test à la validation des colonnes.
            try (var fos = new FileOutputStream(file.toFile())) {
                wb.write(fos);
            }
        }

        // Stubs minimaux
        when(areaRepository.findAllByStudyId(any(), any(String.class))).thenReturn(List.of(
                AreaEntity.builder().id(1).name("FR").build()
        ));

        // Act + Assert
        assertDoesNotThrow(() ->
                thermalFileProcessorService.buildThermalClusterCapacityValuesList(
                        file, horizon, isCivilYear, "FR", "CCGT", 1
                )
        );
    }

    @Test
    void buildThermalClusterCapacityValuesList_shouldThrowBusinessExceptionWhenTechnologyIsMissing(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("thermal_capacity_missing_technology.xlsx");
        try (var wb = new XSSFWorkbook()) {
            var sheet = wb.createSheet("ThermalClusterCapacity");
            var header = sheet.createRow(0);

            String[] baseHeaders = {"ToUse", "Area", "Fuel", "Technology", "Cluster", "Category"};
            for (int i = 0; i < baseHeaders.length; i++) {
                header.createCell(i).setCellValue(baseHeaders[i]);
            }
            int col = baseHeaders.length;
            for (int m = 1; m <= 12; m++) {
                header.createCell(col++).setCellValue(String.format("%04d_%02d", 2025, m));
            }

            var row = sheet.createRow(1);
            row.createCell(0).setCellValue(1.0);
            row.createCell(1).setCellValue("FR");
            row.createCell(2).setCellValue("fuel");
            row.createCell(3).setBlank();
            row.createCell(4).setCellValue("Cluster1");
            row.createCell(5).setCellValue("power");
            for (int i = 6; i < 18; i++) {
                row.createCell(i).setCellValue(100.0 + i);
            }

            try (var fos = new FileOutputStream(file.toFile())) {
                wb.write(fos);
            }
        }

        BusinessException exception = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalClusterCapacityValuesList(file, "2025-2026", true, "FR", "CCGT", 1)
        );

        assertEquals("Node {0} must have a technology value in THERMAL Installed Power {1}", exception.getMessage());
        assertEquals(List.of("FR", "thermal_capacity_missing_technology.xlsx"), exception.getErrorMessageArguments());
    }


    @Test
    void isCellInHorizon_shouldReturnTrueWhenMonthIsInSecondHalfOfHorizonYear() {
        String monthYear = "2025_07";
        String horizon = "2025-2026";
        boolean isCivilYear = false;

        boolean result = thermalFileProcessorService.isCellInHorizon(monthYear, horizon, isCivilYear);

        assertTrue(result);
    }

    @Test
    void isCellInHorizon_shouldReturnTrueWhenMonthIsInFirstHalfOfNextYear() {
        String monthYear = "2026_03";
        String horizon = "2025-2026";
        boolean isCivilYear = false;

        boolean result = thermalFileProcessorService.isCellInHorizon(monthYear, horizon, isCivilYear);

        assertTrue(result);
    }

    @Test
    void isCellInHorizon_shouldReturnFalseWhenMonthIsBeforeJulyOfHorizonYear() {
        String monthYear = "2025_06";
        String horizon = "2025-2026";
        boolean isCivilYear = false;

        boolean result = thermalFileProcessorService.isCellInHorizon(monthYear, horizon, isCivilYear);

        assertFalse(result);
    }

    @Test
    void isCellInHorizon_shouldReturnFalseWhenMonthIsAfterJuneOfNextYear() {
        String monthYear = "2026_07";
        String horizon = "2025-2026";
        boolean isCivilYear = false;

        boolean result = thermalFileProcessorService.isCellInHorizon(monthYear, horizon, isCivilYear);

        assertFalse(result);
    }

    @Test
    void checkPowerAndNumberWithSameToUse_shouldThrowExceptionWhenInvalidGroupsExist() {
        List<ThermalClusterCapacityEntity> entities = List.of(
                ThermalClusterCapacityEntity.builder()
                        .area("FR")
                        .thermalClusterRef(ThermalClusterRef.builder().name("Cluster1").build())
                        .category(CategoryEnum.POWER)
                        .toUse(true)
                        .build(),
                ThermalClusterCapacityEntity.builder()
                        .area("FR")
                        .thermalClusterRef(ThermalClusterRef.builder().name("Cluster1").build())
                        .category(CategoryEnum.NUMBER)
                        .toUse(false)
                        .build()
        );

        BusinessException exception = assertThrows(BusinessException.class, () ->
                ThermalFileProcessorServiceImpl.checkPowerAndNumberWithSameToUse(entities, TRAJECTORY_NAME)
        );

        assertTrue(exception.getMessage().contains("must have same to_use value for power AND number category in THERMAL Installed Power"));
    }


    @Test
    void checkPowerAndNumberWithSameToUse_shouldThrowExceptionWhenInvalidClusterType() {
        ThermalTechnology thermalTechnologyPower = ThermalTechnology.builder().name("Nuclear").build();
        ThermalTechnology thermalTechnologyNumber = ThermalTechnology.builder().name("Coal").build();
        List<ThermalClusterCapacityEntity> entities = List.of(
                ThermalClusterCapacityEntity.builder()
                        .area("FR")
                        .category(CategoryEnum.POWER)
                        .toUse(true)
                        .thermalClusterRef(ThermalClusterRef.builder().name("Cluster2").thermalTechnology(thermalTechnologyPower).build())
                        .build(),
                ThermalClusterCapacityEntity.builder()
                        .area("FR")
                        .thermalClusterRef(ThermalClusterRef.builder().name("Cluster2").thermalTechnology(thermalTechnologyNumber).build())
                        .category(CategoryEnum.NUMBER)
                        .toUse(true)
                        .build()
        );

        BusinessException exception = assertThrows(BusinessException.class, () ->
                ThermalFileProcessorServiceImpl.checkPowerAndNumberWithSameToUse(entities, TRAJECTORY_NAME)
        );

        assertTrue(exception.getMessage().contains("must have same type value for power AND number category in THERMAL Installed Power"));
    }

    @Test
    void checkPowerAndNumberWithSameToUse_shouldNotThrowExceptionWhenAllGroupsAreValid() {
        List<ThermalClusterCapacityEntity> entities = List.of(
                ThermalClusterCapacityEntity.builder()
                        .area("FR")
                        .thermalClusterRef(ThermalClusterRef.builder().name("Cluster1").build())
                        .category(CategoryEnum.POWER)
                        .toUse(true)
                        .build(),
                ThermalClusterCapacityEntity.builder()
                        .area("FR")
                        .thermalClusterRef(ThermalClusterRef.builder().name("Cluster1").build())
                        .category(CategoryEnum.NUMBER)
                        .toUse(true)
                        .build()
        );

        assertDoesNotThrow(() ->
                ThermalFileProcessorServiceImpl.checkPowerAndNumberWithSameToUse(entities, TRAJECTORY_NAME)
        );
    }

    @Test
    void checkPowerAndNumberWithSameToUse_shouldGroupRowsOfTheSameAreaWhateverTheCase() {
        List<ThermalClusterCapacityEntity> entities = List.of(
                ThermalClusterCapacityEntity.builder()
                        .area("DEkf")
                        .thermalClusterRef(ThermalClusterRef.builder().name("Cluster1").build())
                        .category(CategoryEnum.POWER)
                        .toUse(true)
                        .build(),
                ThermalClusterCapacityEntity.builder()
                        .area("DEKF")
                        .thermalClusterRef(ThermalClusterRef.builder().name("Cluster1").build())
                        .category(CategoryEnum.NUMBER)
                        .toUse(true)
                        .build()
        );

        assertDoesNotThrow(() ->
                ThermalFileProcessorServiceImpl.checkPowerAndNumberWithSameToUse(entities, TRAJECTORY_NAME)
        );
    }

    @Test
    void checkPowerAndNumberWithSameToUse_shouldThrowExceptionWhenPowerCategoryIsMissing() {
        List<ThermalClusterCapacityEntity> entities = List.of(
                ThermalClusterCapacityEntity.builder()
                        .area("FR")
                        .thermalClusterRef(ThermalClusterRef.builder().name("Cluster1").build())
                        .category(CategoryEnum.NUMBER)
                        .toUse(true)
                        .build()
        );

        BusinessException exception = assertThrows(BusinessException.class, () ->
                ThermalFileProcessorServiceImpl.checkPowerAndNumberWithSameToUse(entities,TRAJECTORY_NAME)
        );

        assertTrue(exception.getMessage().contains("must have power AND number category in THERMAL Installed Power trajectory"));
    }

    @Test
    void checkPowerAndNumberWithSameToUse_shouldThrowExceptionWhenNumberCategoryIsMissing() {
        List<ThermalClusterCapacityEntity> entities = List.of(
                ThermalClusterCapacityEntity.builder()
                        .area("FR")
                        .thermalClusterRef(ThermalClusterRef.builder().name("Cluster1").build())
                        .category(CategoryEnum.POWER)
                        .toUse(true)
                        .build()
        );

        BusinessException exception = assertThrows(BusinessException.class, () ->
                ThermalFileProcessorServiceImpl.checkPowerAndNumberWithSameToUse(entities, TRAJECTORY_NAME)
        );

        assertTrue(exception.getMessage().contains("must have power AND number category in THERMAL Installed Power trajectory "));
    }

    @Test
    void checkPowerAndNumberWithSameToUse_shouldNotThrowExceptionWhenNoEntitiesExist() {
        List<ThermalClusterCapacityEntity> entities = List.of();

        assertDoesNotThrow(() ->
                ThermalFileProcessorServiceImpl.checkPowerAndNumberWithSameToUse(entities, TRAJECTORY_NAME)
        );
    }

    @Test
    void handleChecksumAndVersion_shouldThrowExceptionWhenChecksumMatchesExistingTrajectory() {
        ThermalClusterCapacityDto dto = new ThermalClusterCapacityDto();
        TrajectoryEntity existingTrajectory = new TrajectoryEntity();
        existingTrajectory.setChecksum("existingChecksum");
        Optional<TrajectoryEntity> existingTrajectoryOptional = Optional.of(existingTrajectory);
        String checksum = "existingChecksum";
        Path path = Path.of("testFile.xlsx");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.handleChecksumAndVersion(dto, existingTrajectoryOptional, checksum, path)
        );

        assertTrue(exception.getMessage().contains("File already processed with same content"));
    }

    @Test
    void handleChecksumAndVersion_shouldUpdateVersionWhenChecksumDiffersFromExistingTrajectory() {
        ThermalClusterCapacityDto dto = new ThermalClusterCapacityDto();
        TrajectoryEntity existingTrajectory = new TrajectoryEntity();
        existingTrajectory.setChecksum("existingChecksum");
        existingTrajectory.setVersion(2);
        Optional<TrajectoryEntity> existingTrajectoryOptional = Optional.of(existingTrajectory);
        String checksum = "newChecksum";
        Path path = Path.of("testFile.xlsx");

        thermalFileProcessorService.handleChecksumAndVersion(dto, existingTrajectoryOptional, checksum, path);

        assertEquals("newChecksum", dto.getChecksum());
        assertEquals(3, dto.getVersion());
    }

    @Test
    void handleChecksumAndVersion_shouldSetVersionToOneWhenNoExistingTrajectory() {
        ThermalClusterCapacityDto dto = new ThermalClusterCapacityDto();
        Optional<TrajectoryEntity> existingTrajectoryOptional = Optional.empty();
        String checksum = "newChecksum";
        Path path = Path.of("testFile.xlsx");

        thermalFileProcessorService.handleChecksumAndVersion(dto, existingTrajectoryOptional, checksum, path);

        assertEquals("newChecksum", dto.getChecksum());
        assertEquals(1, dto.getVersion());
    }

        @Test
        void buildWarningMessage_shouldReturnWarningWhenMissingAreasExist() {
            Path path = Path.of("testFile.xlsx");
            String area = "OTHERS";
            Integer studyId = 1;
            boolean isSpecificAreaFound = false;
            Set<String> listOfOtherArea = Set.of("FR", "DE");
            List<String> studyAreas = List.of("FR", "DE", "IT");

            when(studyRepository.findById(studyId)).thenReturn(Optional.of(StudyEntity.builder().id(studyId).build()));
            when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());

            WarningMessageEntity result = thermalFileProcessorService.buildWarningMessage(path, area, studyId, isSpecificAreaFound, listOfOtherArea, studyAreas);

            assertNotNull(result);
            assertTrue(result.getWarningContent().contains("The following areas are missing"));
            assertTrue(result.getWarningContent().contains("IT"));
            assertEquals(WarningLevel.WARNING_LEVEL, result.getWarningLevel());
            verify(studyRepository).findById(studyId);
        }

        @Test
        void buildWarningMessage_shouldNotReturnWarningWhenAllAreasArePresent() {
            Path path = Path.of("testFile.xlsx");
            String area = "OTHERS";
            Integer studyId = 1;
            boolean isSpecificAreaFound = false;
            Set<String> listOfOtherArea = Set.of("FR", "DE", "IT");
            List<String> studyAreas = List.of("FR", "DE", "IT");

            WarningMessageEntity result = thermalFileProcessorService.buildWarningMessage(path, area, studyId, isSpecificAreaFound, listOfOtherArea, studyAreas);

            assertNull(result);
            verifyNoInteractions(studyRepository);
        }

        @Test
        void buildWarningMessage_shouldThrowExceptionWhenStudyNotFound() {
            Path path = Path.of("testFile.xlsx");
            String area = "OTHERS";
            Integer studyId = 1;
            boolean isSpecificAreaFound = false;
            Set<String> listOfOtherArea = Set.of("FR", "DE");
            List<String> studyAreas = List.of("FR", "DE", "IT");

            when(studyRepository.findById(studyId)).thenReturn(Optional.empty());

            BusinessException exception = assertThrows(BusinessException.class, () ->
                    thermalFileProcessorService.buildWarningMessage(path, area, studyId, isSpecificAreaFound, listOfOtherArea, studyAreas)
            );

            assertTrue(exception.getMessage().contains("Study not found with id"));
            verify(studyRepository).findById(studyId);
        }

        @Test
        void buildWarningMessage_shouldThrowExceptionWhenSpecificAreaNotFound() {
            Path path = Path.of("testFile.xlsx");
            String area = "FR";
            Integer studyId = 1;
            boolean isSpecificAreaFound = false;
            Set<String> listOfOtherArea = Set.of();
            List<String> studyAreas = List.of("FR");

            BusinessException exception = assertThrows(BusinessException.class, () ->
                    thermalFileProcessorService.buildWarningMessage(path, area, studyId, isSpecificAreaFound, listOfOtherArea, studyAreas)
            );

            assertTrue(exception.getMessage().contains("No area of the AREA trajectory is present"));
            verifyNoInteractions(studyRepository);
        }

    @Test
    void processThermalCommonParameterFile_shouldSaveTrajectoryAndLinkEntities(@TempDir Path tempDir) throws Exception {
        String horizon = "2025"; // sheet name expected by checksum computation
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> generateCommonParametersExcelFile(horizon));

        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());

        ThermalCommonParameterEntity e = new ThermalCommonParameterEntity();
        ArgumentCaptor<TrajectoryEntity> captor = ArgumentCaptor.forClass(TrajectoryEntity.class);
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var result = thermalFileProcessorService.processThermalCommonParameterFile(file, horizon, List.of(e), TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER);

        verify(trajectoryRepository).save(captor.capture());
        TrajectoryEntity saved = captor.getValue();
        assertEquals(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name(), saved.getType());
        assertSame(saved, e.getTrajectory(), "Entity should be linked to saved trajectory");
        assertEquals(result.getType(), saved.getType());
        assertEquals("2024-2025", saved.getHorizon());
        assertEquals(file.getFileName().toString().replaceFirst("\\.xlsx$", ""), saved.getFileName());
    }

    @Test
    void processThermalCommonParameterFile_shouldBuildFromExistingVersion(@TempDir Path tempDir) throws Exception {
        String horizon = "2025";
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> generateCommonParametersExcelFile(horizon));

        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());

        TrajectoryEntity existing = new TrajectoryEntity();
        existing.setVersion(2);
        existing.setFileName("thermal_common_parameters_test");
        existing.setHorizon(horizon);
        existing.setType(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name());

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                "thermal_common_parameters_test",
                horizon,
                TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name()
        )).thenReturn(Optional.of(existing));

        TrajectoryEntity built = new TrajectoryEntity();
        when(trajectoryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        try (MockedStatic<Utils> utilsMock = mockStatic(Utils.class)) {
            utilsMock.when(() -> Utils.getFileNameWithoutExtensionAndWithoutPrefix(
                            any(String.class),
                            eq(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name())))
                    .thenReturn("thermal_common_parameters_test");

            utilsMock.when(() -> Utils.checkTrajectoryVersion(eq(file), eq(existing)))
                    .thenReturn(true);

            utilsMock.when(() -> Utils.buildTrajectory(
                            eq(file),
                            eq(existing.getVersion()),
                            eq(horizon),
                            eq("CF001"),
                            eq(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER),
                            isNull(),
                            isNull(),
                            isNull()
                    ))
                    .thenReturn(built);

            ThermalCommonParameterEntity e = new ThermalCommonParameterEntity();

            thermalFileProcessorService.processThermalCommonParameterFile(
                    file,
                    horizon,
                    List.of(e),
                    TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER
            );

            utilsMock.verify(() -> Utils.buildTrajectory(
                    eq(file),
                    eq(existing.getVersion()),
                    eq(horizon),
                    eq("CF001"),
                    eq(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER),
                    isNull(),
                    isNull(),
                    isNull()
            ), times(1));

            utilsMock.verify(() -> Utils.buildTrajectory(
                    eq(file),
                    eq(0),
                    any(String.class),
                    any(String.class),
                    any(),
                    any(),
                    any(),
                    any()
            ), never());

            verify(trajectoryRepository, times(1)).save(any(TrajectoryEntity.class));
        }
    }

    @Test
    void processThermalCommonParameterFile_shouldPropagateRepositoryException(@TempDir Path tempDir) throws Exception {
        String horizon = "2025";
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> generateCommonParametersExcelFile(horizon));
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());
        when(trajectoryRepository.save(any())).thenThrow(new RuntimeException("DB down"));

        assertThrows(RuntimeException.class, () ->
                thermalFileProcessorService.processThermalCommonParameterFile(file, horizon, List.of(new ThermalCommonParameterEntity()), TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER)
        );
    }

    @Test
    void buildThermalCommonParameterValuesList_shouldParseRowsAfterHeader(@TempDir Path tempDir) throws Exception {
        Integer studyId = 1;
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> {
            try (var contentStream = new ByteArrayOutputStream(); var wb = new XSSFWorkbook()) {
                var sheet = wb.createSheet(HORIZON_SHEET);
                // Crée le header (ligne 0) avec toutes les cellules nécessaires
                createHeader(sheet);
                // Crée les 4 lignes ignorées
                // Crée la ligne de données à parser
                var row = sheet.createRow(5);
                row.createCell(0).setCellValue("pemmdb_name");
                row.createCell(1).setCellValue("ClusterA");
                row.createCell(2).setCellValue(1.0);
                row.createCell(3).setCellValue("GAS");
                row.createCell(4).setCellValue("CCGT");
                row.createCell(5).setCellValue("40-60");
                row.createCell(6).setCellValue(0.55);
                row.createCell(7).setCellValue(370.0);
                row.createCell(8).setCellValue(2.3);
                row.createCell(9).setCellValue(4.0);
                row.createCell(10).setCellValue(3.0);
                row.createCell(11).setCellValue(10.0);
                row.createCell(12).setCellValue(100.0);
                row.createCell(13).setCellValue(12.0);
                row.createCell(14).setCellValue(120.0);
                row.createCell(15).setCellValue(8.0);
                row.createCell(16).setCellValue(80.0);
                row.createCell(17).setCellValue(2.0);
                row.createCell(18).setCellValue(5.0);
                row.createCell(19).setCellValue(1.123456789);
                row.createCell(20).setCellValue(0.02123456789);
                row.createCell(21).setCellValue(0.05123456789);
                row.createCell(22).setCellValue(3.0);
                row.createCell(23).setCellValue(1.0);
                row.createCell(24).setCellValue(15.0);
                row.createCell(25).setCellValue(20.0);
                row.createCell(26).setCellValue(21.0);
                row.createCell(27).setCellValue(0.0);
                row.createCell(28).setCellValue(1.0);
                wb.write(contentStream);
                return contentStream.toByteArray();
            }
        });

        when(trajectoryRepository.findAllByStudyIdAndHorizonAndTypeOrderByVersionDesc(any(), any(), any())).thenReturn(List.of(TrajectoryEntity.builder().build()));
        when(thermalClusterRefRepository.findAll()).thenReturn(List.of());
        when(thermalClusterRefService.findOrCreateThermalClusterRef(any(), any(), any()))
                .thenReturn(ThermalClusterRef.builder().name("ClusterA").thermalTechnology(ThermalTechnology.builder().name("CCGT").build()).build());

        var list = thermalFileProcessorService.buildThermalCommonParameterValuesList(file, HORIZON_SHEET, studyId);
        assertEquals(1, list.size());
        ThermalCommonParameterEntity e = list.get(0);
        assertNotNull(e.getThermalClusterRef());
        assertEquals("ClusterA", e.getThermalClusterRef().getName());
        assertEquals(0.55, e.getEfficiencyDefault());
        assertEquals(370.0, e.getCo2());
        assertEquals(0, new BigDecimal("1.123456789").compareTo(e.getShutdownTime()));
        assertEquals(0, new BigDecimal("0.02123456789").compareTo(e.getStartupTime()));
        assertEquals(0, new BigDecimal("0.05123456789").compareTo(e.getFoRateDefault()));
    }

    private static void createHeader(XSSFSheet sheet) {
        var header = sheet.createRow(4);
        var allColumnNames = ThermalCommonParamColumns.getAllColumnNames();
        for (int i = 0; i < allColumnNames.size(); i++) {
            header.createCell(i).setCellValue(allColumnNames.get(i));
        }
    }


    @Test
    void buildThermalCommonParameterValuesList_shouldThrowTechnicalExceptionWhenHorizonSheetMissing(@TempDir Path tempDir) throws Exception {
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> generateCommonParametersExcelFile("OTHER_SHEET"));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalCommonParameterValuesList(file, HORIZON_SHEET,1)
        );
        assertTrue(ex.getMessage().contains("Missing suitable sheet for horizon"));
    }

    @Test
    void buildThermalCommonParameterValuesList_shouldThrowBusinessExceptionWhenNoDataFound(@TempDir Path tempDir) throws Exception {
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> generateCommonParametersExcelFile(HORIZON_SHEET));
        when(trajectoryRepository.findAllByStudyIdAndHorizonAndTypeOrderByVersionDesc(any(), any(), any())).thenReturn(List.of(
                TrajectoryEntity.builder().thermalClusterCapacities(List.of(
                        ThermalClusterCapacityEntity.builder()
                                .thermalClusterRef(ThermalClusterRef.builder().name("ClusterA").build())
                                .build()
                )).build()
        ));

        BusinessException exception = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalCommonParameterValuesList(file, HORIZON_SHEET, 1)
        );

        assertTrue(exception.getMessage().contains("No data found from line 6 in Common Param trajectory"));
    }

    @Test
    void buildThermalCommonParameterValuesList_shouldThrowBusinessExceptionWhenClustersAreMissing(@TempDir Path tempDir) throws Exception {
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> {
            try (var contentStream = new ByteArrayOutputStream(); var wb = new XSSFWorkbook()) {
                var sheet = wb.createSheet(HORIZON_SHEET);
                createHeader(sheet);
                var row = sheet.createRow(5);
                row.createCell(0).setCellValue("pemmdb name");
                row.createCell(1).setCellValue("ClusterA");
                row.createCell(4).setCellValue("CCGT");
                wb.write(contentStream);
                return contentStream.toByteArray();
            }
        });

        when(trajectoryRepository.findAllByStudyIdAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(List.of(TrajectoryEntity.builder().thermalClusterCapacities(List.of(
                        ThermalClusterCapacityEntity.builder()
                                .thermalClusterRef(ThermalClusterRef.builder().name("ClusterB").build())
                                .build()
                )).build()));

        // 👉 Mock du service pour qu’il jette la bonne exception
        doThrow(BusinessException.builder()
                .message("Clusters : ClusterB are not in Common trajectory")
                .build())
                .when(thermalControlesService)
                .checkMissingClusters(any(), any(), any(), eq(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER), isNull());

        BusinessException exception = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalCommonParameterValuesList(file, HORIZON_SHEET, 1)
        );

        assertEquals("Clusters : ClusterB are not in Common trajectory", exception.getMessage());
    }


    @Test
    void buildThermalCommonParameterValuesList_shouldReturnThermalParametersWhenAllClustersArePresent(@TempDir Path tempDir) throws Exception {
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> {
            try (var contentStream = new ByteArrayOutputStream(); var wb = new XSSFWorkbook()) {
                var sheet = wb.createSheet(HORIZON_SHEET);
                createHeader(sheet);
                var row = sheet.createRow(5);
                row.createCell(0).setCellValue("pemmdb_name");
                row.createCell(1).setCellValue("ClusterA");
                row.createCell(4).setCellValue("CCGT");
                wb.write(contentStream);
                return contentStream.toByteArray();
            }
        });

        when(trajectoryRepository.findAllByStudyIdAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(List.of(TrajectoryEntity.builder().thermalClusterCapacities(List.of(
                        ThermalClusterCapacityEntity.builder()
                                .thermalClusterRef(ThermalClusterRef.builder().name("ClusterA").build())
                                .build()
                )).build()));

        var result = thermalFileProcessorService.buildThermalCommonParameterValuesList(file, HORIZON_SHEET, 1);

        assertEquals(1, result.size());
    }

    @Test
    void buildThermalCommonParameterValuesList_shouldThrowBusinessExceptionWhenNoDataFoundAndRowsExist(@TempDir Path tempDir) throws Exception {
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> {
            try (var contentStream = new ByteArrayOutputStream(); var wb = new XSSFWorkbook()) {
                var sheet = wb.createSheet(HORIZON_SHEET);
                createHeader(sheet);
                // Ajouter des lignes vides après l'en-tête
                for (int i = 5; i < 10; i++) {
                    sheet.createRow(i);
                }
                wb.write(contentStream);
                return contentStream.toByteArray();
            }
        });

        BusinessException exception = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalCommonParameterValuesList(file, HORIZON_SHEET, 1)
        );

        assertTrue(exception.getMessage().contains("No data found from line 6 in Common Param trajectory"));
    }

    @Test
    void buildThermalCommonParameterValuesList_shouldNotThrowExceptionWhenNoRowsExistAfterHeader(@TempDir Path tempDir) throws Exception {
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> {
            try (var contentStream = new ByteArrayOutputStream(); var wb = new XSSFWorkbook()) {
                var sheet = wb.createSheet(HORIZON_SHEET);
                createHeader(sheet);
                wb.write(contentStream);
                return contentStream.toByteArray();
            }
        });

        BusinessException exception = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalCommonParameterValuesList(file, HORIZON_SHEET, 1)
        );

        assertTrue(exception.getMessage().contains("No data found from line 6 in Common Param trajectory"));

    }

    @Test
    void buildThermalCommonParameterValuesList_shouldSkipRowsWithNullClusterName(@TempDir Path tempDir) throws Exception {
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> {
            try (var contentStream = new ByteArrayOutputStream(); var wb = new XSSFWorkbook()) {
                var sheet = wb.createSheet(HORIZON_SHEET);
                createHeader(sheet);
                var row = sheet.createRow(5);
                row.createCell(1).setBlank(); // Null cluster name
                wb.write(contentStream);
                return contentStream.toByteArray();
            }
        });

        BusinessException exception = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalCommonParameterValuesList(file, HORIZON_SHEET, 1)
        );

        assertTrue(exception.getMessage().contains("No data found from line 6 in Common Param trajectory"));

    }

    @Test
    void buildThermalCommonParameterValuesList_shouldSkipRowsWithEmptyClusterName(@TempDir Path tempDir) throws Exception {
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> {
            try (var contentStream = new ByteArrayOutputStream(); var wb = new XSSFWorkbook()) {
                var sheet = wb.createSheet(HORIZON_SHEET);
                createHeader(sheet);
                var row = sheet.createRow(5);
                row.createCell(1).setCellValue(""); // Empty cluster name
                wb.write(contentStream);
                return contentStream.toByteArray();
            }
        });

        BusinessException exception = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalCommonParameterValuesList(file, HORIZON_SHEET, 1)
        );

        assertTrue(exception.getMessage().contains("No data found from line 6 in Common Param trajectory"));
    }

    @Test
    void processThermalEconomicCostsAndRatesFile_shouldCreateNewTrajectoryWhenNoExisting() throws IOException {
        // Arrange
        Path path = Paths.get("thermal_costs_rates_test.xlsx");
        String horizon = "2025";
        List<ThermalCostTypeEntity> costs = Collections.emptyList();
        List<ThermalCostsRateEntity> rates = Collections.emptyList();

        // No existing trajectory
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(String.class), eq(horizon), eq(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name())))
                .thenReturn(Optional.empty());

        // User info
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("NNI_USER").build());

        TrajectoryEntity builtTrajectory = TrajectoryEntity.builder().fileName("thermal_costs_rates_test").version(1).horizon(horizon).createdBy("NNI_USER").build();
        TrajectoryEntity savedTrajectory = builtTrajectory.toBuilder().type(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name()).build();

        // Mock static Utils.buildTrajectory
        try (MockedStatic<Utils> utilsMock = mockStatic(Utils.class)) {
            utilsMock.when(() -> Utils.getFileNameWithoutExtensionAndWithoutPrefix(any(String.class), any(String.class)))
                    .thenAnswer(inv -> {
                        String fileName = inv.getArgument(0);
                        // simulate Utils: return name without extension
                        int dot = fileName.lastIndexOf('.');
                        return dot > 0 ? fileName.substring(0, dot) : fileName;
                    });

            utilsMock.when(() -> Utils.buildTrajectory(eq(path), eq(0), eq(horizon), eq("NNI_USER"), eq(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER), isNull(), isNull(), isNull()))
                    .thenReturn(builtTrajectory);

            // Delegate save method returns final trajectory
            when(thermalEconomicCostAndRateService.saveThermalEconomicCostAndRateTrajectory(eq(builtTrajectory), eq(costs), eq(rates), eq(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER)))
                    .thenReturn(savedTrajectory);

            // Act
            TrajectoryEntity result = thermalFileProcessorService.processThermalEconomicCostsAndRatesFile(path, horizon, costs, rates, TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER);

            // Assert
            assertSame(savedTrajectory, result);
            utilsMock.verify(() -> Utils.buildTrajectory(eq(path), eq(0), eq(horizon), eq("NNI_USER"), eq(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER), isNull(), isNull(), isNull()), times(1));
            verify(thermalEconomicCostAndRateService, times(1)).saveThermalEconomicCostAndRateTrajectory(builtTrajectory, costs, rates, TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER);
        }
    }

    @Test
    void processThermalEconomicCostsAndRatesFile_shouldIncrementVersionWhenExistingWithDifferentContent() throws IOException {
        // Arrange
        Path path = Paths.get("thermal_costs_rates_existing.xlsx");
        String horizon = "2030";

        TrajectoryEntity existing = TrajectoryEntity.builder().fileName("thermal_costs_rates_existing").version(3).checksum("111").build();
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(String.class), eq(horizon), eq(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name())))
                .thenReturn(Optional.of(existing));

        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("NNI2").build());

        TrajectoryEntity builtTrajectory = TrajectoryEntity.builder().fileName("thermal_costs_rates_existing").version(4).horizon(horizon).createdBy("NNI2").build();
        TrajectoryEntity savedTrajectory = builtTrajectory.toBuilder().type(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name()).build();

        List<ThermalCostTypeEntity> costs = Collections.emptyList();
        List<ThermalCostsRateEntity> rates = Collections.emptyList();

        try (MockedStatic<Utils> utilsMock = mockStatic(Utils.class)) {
            // Static name helper not strictly needed in this branch, but keep consistent
            utilsMock.when(() -> Utils.getFileNameWithoutExtensionAndWithoutPrefix(any(String.class), any(String.class)))
                    .thenAnswer(inv -> {
                        String fileName = inv.getArgument(0);
                        int dot = fileName.lastIndexOf('.');
                        return dot > 0 ? fileName.substring(0, dot) : fileName;
                    });

            // Simulate Utils.checkTrajectoryVersion => true (same identifiers but different content)
            utilsMock.when(() -> Utils.checkTrajectoryVersion(eq(path), eq(existing))).thenReturn(true);

            // Since existingOpt.present && checkTrajectoryVersion true => buildTrajectory called with existing version
            utilsMock.when(() -> Utils.buildTrajectory(eq(path), eq(existing.getVersion()), eq(horizon), eq("NNI2"),
                            eq(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER), isNull(), isNull(), isNull()))
                    .thenReturn(builtTrajectory);

            when(thermalEconomicCostAndRateService.saveThermalEconomicCostAndRateTrajectory(eq(builtTrajectory), eq(costs), eq(rates), eq(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER)))
                    .thenReturn(savedTrajectory);

            // Act
            TrajectoryEntity result = thermalFileProcessorService.processThermalEconomicCostsAndRatesFile(path, horizon, costs, rates, TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER);

            // Assert
            assertSame(savedTrajectory, result);
            utilsMock.verify(() -> Utils.buildTrajectory(eq(path), eq(existing.getVersion()), eq(horizon), eq("NNI2"), eq(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER), isNull(), isNull(), isNull()), times(1));
            verify(thermalEconomicCostAndRateService, times(1)).saveThermalEconomicCostAndRateTrajectory(builtTrajectory, costs, rates, TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER);
        }
    }

    @Test
    void processThermalEconomicCostsAndRatesFile_shouldThrowAlreadyProcessedFileException_whenSameChecksumAsLastVersion() {
        // Arrange
        Path path = Paths.get("thermal_costs_rates_existing.xlsx");
        String horizon = "2030";

        List<ThermalCostTypeEntity> costs = Collections.emptyList();
        List<ThermalCostsRateEntity> rates = Collections.emptyList();

        String mockedChecksum = "SAME_CHECKSUM";

        TrajectoryEntity existing = TrajectoryEntity.builder()
                .fileName("thermal_costs_rates_existing")
                .version(3)
                .checksum(mockedChecksum)
                .build();

        try (MockedStatic<Utils> utilsMock = mockStatic(Utils.class)) {
            utilsMock.when(() -> Utils.getFileNameWithoutExtensionAndWithoutPrefix(any(String.class), any(String.class)))
                    .thenReturn("thermal_costs_rates_existing");

            utilsMock.when(() -> Utils.calculateThermalCostTrajectoryChecksum(eq(costs), eq(rates)))
                    .thenReturn(mockedChecksum);

            when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                    "thermal_costs_rates_existing",
                    horizon,
                    TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name()
            )).thenReturn(Optional.of(existing));

            // Act
            BusinessException ex = assertThrows(
                    BusinessException.class,
                    () -> thermalFileProcessorService.processThermalEconomicCostsAndRatesFile(
                            path, horizon, costs, rates, TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER
                    )
            );

            // Assert
            assertEquals(HttpStatus.BAD_REQUEST, ex.getHttpStatus());
            assertEquals("File already processed with same content {0}", ex.getMessage());
            assertTrue(ex.getErrorMessageArguments().contains(path.getFileName().toString()));

            verify(thermalEconomicCostAndRateService, never())
                    .saveThermalEconomicCostAndRateTrajectory(any(), anyList(), anyList(), any());
        }
    }

    @Test
    void getTechnologiesFromCostsAndCo2_shouldReturnDistinctTechnologies() {
        when(trajectoryRepository.findByTypeAndStudyId(any(),any())).thenReturn(List.of(TrajectoryEntity.builder()
                .type(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name())
                .thermalEconomicCo2s(List.of(
                        ThermalEconomicCo2Entity.builder().fuel("CCGT").build(),
                        ThermalEconomicCo2Entity.builder().fuel("Nuclear").build()
                ))
                .thermalCosts(List.of(ThermalCostEntity.builder().thermalType(ThermalCostTypeEntity.builder().fuel("GAS").build()).build()))
        .build()));
        Set<String> result = thermalFileProcessorService.getTechnologiesFromCostsAndCo2(1);
        assertEquals(3, result.size());

    }

    @Test
    void buildThermalCommonParameterValuesList_shouldThrowTechnicalException_whenIOExceptionOccurs() {
        // Arrange
        Path mockPath = mock(Path.class);
        String horizon = "2025";
        Integer studyId = 1;

        try (MockedStatic<Files> filesMock = mockStatic(Files.class)) {
            filesMock.when(() -> Files.newInputStream(mockPath))
                    .thenThrow(new IOException("File read error"));

            // Act + Assert
            assertThrows(TechnicalException.class, () ->
                    thermalFileProcessorService.buildThermalCommonParameterValuesList(mockPath, horizon, studyId)
            );

            // Optionnel : s'assurer qu'on n'essaie pas de contrôler des clusters si on n'a même pas pu lire le fichier
            verifyNoInteractions(thermalControlesService);
        }
    }

    @ParameterizedTest
    @MethodSource("provideBooleanKeywordsWithExpectedResult")
    void buildThermalClusterCapacityValuesList_shouldParseToUseKeywords(
            String keyword, boolean expectedToUse, @TempDir Path tempDir) throws Exception {

        Path file = tempDir.resolve("thermal_capacity_to_use.xlsx");
        try (var wb = new XSSFWorkbook(); var fos = new FileOutputStream(file.toFile())) {
            var sheet = wb.createSheet("ThermalClusterCapacity");
            String[] headers = {"ToUse", "Area", "Fuel", "Technology", "Cluster", "Category",
                    "2025_01", "2025_02", "2025_03", "2025_04", "2025_05", "2025_06",
                    "2025_07", "2025_08", "2025_09", "2025_10", "2025_11", "2025_12"};
            var header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);

            int rowNum = 1;
            for (String category : List.of("power", "number")) {
                var row = sheet.createRow(rowNum++);
                String[] base = {keyword, "FR", "fuel", "CCGT", "Cluster1", category};
                for (int i = 0; i < base.length; i++) row.createCell(i).setCellValue(base[i]);
                for (int c = 6; c < headers.length; c++) row.createCell(c).setCellValue(100.0);
            }
            wb.write(fos);
        }

        when(areaRepository.findAllByStudyId(any(), any(String.class)))
                .thenReturn(List.of(AreaEntity.builder().id(1).name("FR").build()));
        when(thermalClusterRefService.findOrCreateThermalClusterRef(any(), any(), any()))
                .thenReturn(ThermalClusterRef.builder().name("Cluster1")
                        .thermalTechnology(ThermalTechnology.builder().name("CCGT").build()).build());

        var result = thermalFileProcessorService
                .buildThermalClusterCapacityValuesList(file, "2025-2026", true, "FR", "CCGT", 1)
                .getThermalClusterCapacities();

        assertEquals(expectedToUse ? 24 : 0, result.size(), "keyword: " + keyword);
    }

    static Stream<Arguments> provideBooleanKeywordsWithExpectedResult() {
        return TestConstants.booleanKeywords();
    }

    private Path capacityFileWithCell(Path tempDir, String category, Consumer<Cell> cellSetter) throws IOException {
        Path file = tempDir.resolve("thermal_capacity_value.xlsx");
        try (var wb = new XSSFWorkbook(); var fos = new FileOutputStream(file.toFile())) {
            var sheet = wb.createSheet("ThermalClusterCapacity");
            String[] headers = {"ToUse", "Area", "Fuel", "Technology", "Cluster", "Category",
                    "2025_01", "2025_02", "2025_03", "2025_04", "2025_05", "2025_06",
                    "2025_07", "2025_08", "2025_09", "2025_10", "2025_11", "2025_12"};
            var header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);

            var row = sheet.createRow(1);
            row.createCell(0).setCellValue(true);
            row.createCell(1).setCellValue("FR");
            row.createCell(2).setCellValue("fuel");
            row.createCell(3).setCellValue("CCGT");
            row.createCell(4).setCellValue("Cluster1");
            row.createCell(5).setCellValue(category);
            for (int c = 6; c < headers.length; c++) row.createCell(c).setCellValue(100.0);
            cellSetter.accept(row.getCell(6));
            wb.write(fos);
        }
        return file;
    }

    @Test
    void capacityValue_shouldThrowWhenCellIsBlank(@TempDir Path tempDir) throws Exception {
        Path file = capacityFileWithCell(tempDir, "power", Cell::setBlank);

        BusinessException exception = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalClusterCapacityValuesList(file, "2025-2026", true, "FR", "CCGT", 1));

        assertAll(
                () -> assertTrue(exception.getMessage().contains("Null value not allowed for column {0}")),
                () -> assertTrue(exception.getErrorMessageArguments().contains("6"))
        );
    }

    @Test
    void capacityValue_shouldThrowWhenStringIsNotNumeric(@TempDir Path tempDir) throws Exception {
        Path file = capacityFileWithCell(tempDir, "power", cell -> cell.setCellValue("abc"));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalClusterCapacityValuesList(file, "2025-2026", true, "FR", "CCGT", 1));

        assertTrue(ex.getMessage().contains("must be numeric"));
    }

    @Test
    void capacityValue_shouldThrowWhenFormulaResultIsNotNumeric(@TempDir Path tempDir) throws Exception {
        Path file = capacityFileWithCell(tempDir, "power", cell -> cell.setCellFormula("\"abc\""));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalClusterCapacityValuesList(file, "2025-2026", true, "FR", "CCGT", 1));

        assertTrue(ex.getMessage().contains("must be formula"));
    }

    @Test
    void capacityValue_shouldUseNumericFormulaResultsForPowerAndNumber(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("thermal_capacity_numeric_formulas.xlsx");
        try (var wb = new XSSFWorkbook(); var fos = new FileOutputStream(file.toFile())) {
            var sheet = wb.createSheet("ThermalClusterCapacity");
            String[] headers = {"ToUse", "Area", "Fuel", "Technology", "Cluster", "Category",
                    "2025_01", "2025_02", "2025_03", "2025_04", "2025_05", "2025_06",
                    "2025_07", "2025_08", "2025_09", "2025_10", "2025_11", "2025_12"};
            var header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);

            for (int rowNum = 1; rowNum <= 2; rowNum++) {
                var row = sheet.createRow(rowNum);
                row.createCell(0).setCellValue(true);
                row.createCell(1).setCellValue("FR");
                row.createCell(2).setCellValue("fuel");
                row.createCell(3).setCellValue("CCGT");
                row.createCell(4).setCellValue("Cluster1");
                row.createCell(5).setCellValue(rowNum == 1 ? "power" : "number");
                for (int col = 6; col < headers.length; col++) row.createCell(col).setCellValue(1.0);
            }
            sheet.getRow(1).getCell(6).setCellFormula("100+50");
            sheet.getRow(2).getCell(6).setCellFormula("G2/10");
            wb.write(fos);
        }

        when(areaRepository.findAllByStudyId(any(), any(String.class)))
                .thenReturn(List.of(AreaEntity.builder().id(1).name("FR").build()));
        when(thermalClusterRefService.findOrCreateThermalClusterRef(any(), any(), any()))
                .thenReturn(ThermalClusterRef.builder().name("Cluster1")
                        .thermalTechnology(ThermalTechnology.builder().name("CCGT").build()).build());

        var capacities = thermalFileProcessorService
                .buildThermalClusterCapacityValuesList(file, "2025-2026", true, "FR", "CCGT", 1)
                .getThermalClusterCapacities();

        assertEquals(150.0, capacities.stream()
                .filter(capacity -> capacity.getCategory() == CategoryEnum.POWER && capacity.getMonthYear().equals("2025_01"))
                .findFirst().orElseThrow().getValue());
        assertEquals(15.0, capacities.stream()
                .filter(capacity -> capacity.getCategory() == CategoryEnum.NUMBER && capacity.getMonthYear().equals("2025_01"))
                .findFirst().orElseThrow().getValue());
    }

    @Test
    void capacityValue_shouldThrowWhenNumberCategoryIsNegative(@TempDir Path tempDir) throws Exception {
        Path file = capacityFileWithCell(tempDir, "number", cell -> cell.setCellValue(-1.0));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalClusterCapacityValuesList(file, "2025-2026", true, "FR", "CCGT", 1));

        assertTrue(ex.getMessage().contains("NUMBER values do not be < 0"));
    }

    @Test
    void buildThermalCommonParameterValuesList_shouldThrowWhenHeaderColumnIsMisplaced(@TempDir Path tempDir) throws Exception {
        Path file = mockExcelFile(tempDir, THERMAL_PARAMETERS_FILE_NAME, () -> {
            try (var out = new ByteArrayOutputStream(); var wb = new XSSFWorkbook()) {
                wb.createSheet(HORIZON_SHEET).createRow(4).createCell(0).setCellValue("wrong_column");
                wb.write(out);
                return out.toByteArray();
            }
        });

        BusinessException ex = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalCommonParameterValuesList(file, HORIZON_SHEET, 1));

        assertTrue(ex.getMessage().contains("is missing or misplaced in the Common Parameters file"));
    }

    @Test
    void buildThermalClusterCapacityValuesList_shouldThrowWhenHeaderColumnIsMisplaced(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("thermal_capacity_bad_header.xlsx");
        try (var wb = new XSSFWorkbook(); var fos = new FileOutputStream(file.toFile())) {
            var header = wb.createSheet("ThermalClusterCapacity").createRow(0);
            String[] headers = {"Wrong", "Area", "Fuel", "Technology", "Cluster", "Category"};
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            wb.write(fos);
        }

        BusinessException ex = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalClusterCapacityValuesList(file, "2025-2026", true, "FR", "CCGT", 1));

        assertTrue(ex.getMessage().contains("is missing or misplaced in the file"));
    }

    @Test
    void buildThermalClusterCapacityValuesList_shouldThrowWhenHorizonColumnIsMissing(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("thermal_capacity_missing_month.xlsx");
        try (var wb = new XSSFWorkbook(); var fos = new FileOutputStream(file.toFile())) {
            var header = wb.createSheet("ThermalClusterCapacity").createRow(0);
            String[] baseHeaders = {"ToUse", "Area", "Fuel", "Technology", "Cluster", "Category"};
            for (int i = 0; i < baseHeaders.length; i++) header.createCell(i).setCellValue(baseHeaders[i]);
            for (int m = 1; m <= 11; m++) {
                header.createCell(baseHeaders.length + m - 1).setCellValue(String.format("2025_%02d", m));
            }
            wb.write(fos);
        }

        BusinessException ex = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalClusterCapacityValuesList(file, "2025-2026", true, "FR", "CCGT", 1));

        assertTrue(ex.getMessage().contains("The columns representing the horizon"));
    }

    @Test
    void capacityValue_shouldThrowWhenStringIsNaN(@TempDir Path tempDir) throws Exception {
        Path file = capacityFileWithCell(tempDir, "power", cell -> cell.setCellValue("NaN"));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalClusterCapacityValuesList(file, "2025-2026", true, "FR", "CCGT", 1));

        assertTrue(ex.getMessage().contains("must be numeric"));
    }

    @Test
    void readToUse_shouldThrowWhenToUseIsNotBoolean(@TempDir Path tempDir) throws Exception {
        Path file = capacityFileWithCell(tempDir, "power", cell -> cell.getRow().getCell(0).setCellValue("abc"));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                thermalFileProcessorService.buildThermalClusterCapacityValuesList(file, "2025-2026", true, "FR", "CCGT", 1));

        assertTrue(ex.getMessage().contains("Waiting for boolean value(s)"));
    }
}
