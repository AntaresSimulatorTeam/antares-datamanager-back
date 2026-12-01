package com.rte_france.antares.datamanager_back.util;

import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.model.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;

import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.List;

import static com.rte_france.antares.datamanager_back.util.TrajectoryPrefixes.RES_CAPACITY_PREFIX;
import static com.rte_france.antares.datamanager_back.util.TrajectoryPrefixes.RES_TECHNOLOGY_DISTRIBUTION_PREFIX;
import static com.rte_france.antares.datamanager_back.util.excel_file_validators.ExcelCommonValidator.checkNumericDataCMorMR;
import static org.assertj.core.api.AssertionsForClassTypes.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThat;

class UtilsTest {
    @TempDir
    Path tempDir;

    @Test
    void getFileChecksum_returnsCorrectChecksum() throws IOException {
        String filePath = "src/test/resources/area/testFile.xlsx";
        String expectedChecksum = "13ed437c4399e34b32b1ba34374179bec3e4e6792048ba0dce5560563107e616"; // pre-calculated checksum for "hello" text

        String actualChecksum = Utils.computeSheetChecksum(filePath, "2030-2031");

        assertEquals(expectedChecksum, actualChecksum);
    }

    @Test
    void getFileChecksum_throwsExceptionForNonExistentFile() {
        String filePath = "src/test/resources/area/nonExistentFile.txt";

        assertThrows(IOException.class, () -> Utils.computeSheetChecksum(filePath, "Sheet1"));
    }


    @Test
    void isSameFileWithSameContent_returnsTrueForIdenticalFile() throws IOException {
        Path path = Path.of("src/test/resources/area/testFile.xlsx");
        TrajectoryEntity trajectoryEntity = new TrajectoryEntity();
        trajectoryEntity.setHorizon("2030-2031");
        trajectoryEntity.setFileName("testFile");
        trajectoryEntity.setFileSize(Files.size(path));
        trajectoryEntity.setType("AREA");
        trajectoryEntity.setChecksum(Utils.computeSheetChecksum(path.toString(), "2030-2031"));

        boolean isSameFileWithSameContent = Utils.isSameFileWithSameContent(path, trajectoryEntity);

        assertTrue(isSameFileWithSameContent);
    }

    @Test
    void isSameFileWithSameContent_returnsFalseForDifferentFile() throws IOException {
        Path path = Path.of("src/test/resources/area/testFile.xlsx");
        TrajectoryEntity trajectoryEntity = new TrajectoryEntity();
        trajectoryEntity.setFileName("differentFile");
        trajectoryEntity.setFileSize(Files.size(path));
        trajectoryEntity.setType("LOAD");
        trajectoryEntity.setChecksum(Utils.computeSheetChecksum(path.toString(), "2030-2031"));

        boolean isSameFileWithSameContent = Utils.isSameFileWithSameContent(path, trajectoryEntity);

        assertFalse(isSameFileWithSameContent);
    }

    @Test
    void isSameFileWithDifferentContent_returnsTrueForDifferentContent() throws IOException {
        Path path = Path.of("src/test/resources/area/testFile.xlsx");
        TrajectoryEntity trajectoryEntity = new TrajectoryEntity();
        trajectoryEntity.setHorizon("2030-2031");
        trajectoryEntity.setFileName("testFile");
        trajectoryEntity.setFileSize(Files.size(path));
        trajectoryEntity.setChecksum("differentChecksum");
        trajectoryEntity.setType("AREA");

        boolean isSameFileWithDifferentContent = Utils.isSameFileWithDifferentContent(path, trajectoryEntity);

        assertTrue(isSameFileWithDifferentContent);
    }

    @Test
    void isSameFileWithDifferentContent_returnsFalseForIdenticalFile() throws IOException {
        Path path = Path.of("src/test/resources/area/testFile.xlsx");
        TrajectoryEntity trajectoryEntity = new TrajectoryEntity();
        trajectoryEntity.setHorizon("2030-2031");
        trajectoryEntity.setFileName("testFile");
        trajectoryEntity.setFileSize(Files.size(path));
        trajectoryEntity.setChecksum(Utils.computeSheetChecksum(path.toString(), "2030-2031"));
        trajectoryEntity.setType("AREA");
        boolean isSameFileWithDifferentContent = Utils.isSameFileWithDifferentContent(path, trajectoryEntity);

        assertFalse(isSameFileWithDifferentContent);
    }

    @Test
    void parseToLocalDateTime_validDate() {
        var validDate = "2023-10-15T10:15:30";
        var expectedDate = LocalDateTime.of(2023, 10, 15, 10, 15, 30);

        var actualDate = Utils.parseToLocalDateTime(validDate);

        assertEquals(expectedDate, actualDate);
    }

    @Test
    void parseToLocalDateTime_invalidDate() {
        var invalidDate = "2023-10-15 10:15:30";

        assertThrows(TechnicalException.class, () -> Utils.parseToLocalDateTime(invalidDate));
    }

    @Test
    void checkTrajectoryVersion_sameContent() throws IOException {
        Path  filePath = Path.of("src/test/resources/area/testFile.xlsx");
        String sheetName = "2030-2031";
        var trajectoryEntity = new TrajectoryEntity();
        trajectoryEntity.setFileName("testFile");
        trajectoryEntity.setFileSize(Files.size(filePath));
        trajectoryEntity.setHorizon(sheetName);
        trajectoryEntity.setChecksum(Utils.computeSheetChecksum(filePath.toString(), "2030-2031"));
        trajectoryEntity.setType("AREA");

        assertThrows(BusinessException.class, () -> Utils.checkTrajectoryVersion(filePath, trajectoryEntity));
    }

    @Test
    void checkTrajectoryVersion_differentContent() throws Exception {
        String filePath = "src/test/resources/area/testFile.xlsx";
        String sheetName = "2030-2031";

        var trajectoryEntity = new TrajectoryEntity();
        trajectoryEntity.setFileName("testFile");
        trajectoryEntity.setFileSize(Files.size(Path.of(filePath)));
        trajectoryEntity.setChecksum("differentChecksum");
        trajectoryEntity.setHorizon(sheetName);
        trajectoryEntity.setType("AREA");

        assertTrue(Utils.checkTrajectoryVersion(Path.of(filePath), trajectoryEntity));
    }

    @Test
    void checkTrajectoryVersion_newFile() throws Exception {
        var tempFile = Files.createFile(tempDir.resolve("testFile.xlsx"));
        Files.writeString(tempFile, "test content");
        var trajectoryEntity = new TrajectoryEntity();
        trajectoryEntity.setFileName("newFile");
        trajectoryEntity.setFileSize(0L);
        trajectoryEntity.setChecksum("newChecksum");
        trajectoryEntity.setType(TrajectoryType.AREA.name());

        assertFalse(Utils.checkTrajectoryVersion(tempFile, trajectoryEntity));
    }

    @Test
    void ensureExtension_addsExtensionIfMissing() {
        var filePath = tempDir.resolve("testFile");
        var result = Utils.ensureExtension(filePath, () -> "txt");

        assertEquals(filePath + ".txt", result.toString());
    }

    @Test
    void ensureExtension_doesNotAddExtensionIfPresent() {
        var filePath = tempDir.resolve("testFile.txt");
        var result = Utils.ensureExtension(filePath, () -> "txt");

        assertEquals(filePath.toString(), result.toString());
    }

    @Test
    void ensureExtension_handlesNullPath() {
        assertThrows(NullPointerException.class, () -> Utils.ensureExtension(null, () -> "txt"));
    }

    @Test
    void ensureExtension_handlesNullSupplier() {
        var filePath = tempDir.resolve("testFile");
        assertThrows(NullPointerException.class, () -> Utils.ensureExtension(filePath, null));
    }

    @Test
    void ensureExtension_handlesEmptyExtension() {
        var filePath = tempDir.resolve("testFile");
        var result = Utils.ensureExtension(filePath, () -> "");

        assertEquals(filePath + ".", result.toString());
    }

    @org.junit.jupiter.api.Test
    void computeSheetChecksum_returnsCorrectChecksumForValidSheet() throws IOException {
        String filePath = "src/test/resources/area/testFile.xlsx";
        String sheetName = "2030-2031";
        String expectedChecksum = "13ed437c4399e34b32b1ba34374179bec3e4e6792048ba0dce5560563107e616";

        String actualChecksum = Utils.computeSheetChecksum(filePath, sheetName);

        assertEquals(expectedChecksum, actualChecksum);
    }

    @Test
    void checkIfHorizonExist_shouldThrowBusinessException_whenHorizonDoesNotExist() throws IOException {
        // Given
        var tempFile = Files.createFile(tempDir.resolve("testFile.xlsx"));
        try (var workbook = new XSSFWorkbook()) {
            workbook.createSheet("2040-2041");
            try (var fos = new FileOutputStream(tempFile.toFile())) {
                workbook.write(fos);
            }
        }

        String horizon = "H1";
        String trajectoryType = TrajectoryType.AREA.name();

        // When & Then
        BusinessException exception = assertThrows(BusinessException.class,
                () -> Utils.checkIfHorizonExist(tempFile, horizon, trajectoryType));

        assertAll(
                () -> assertEquals("Horizon {0} does not exist in the {1} trajectory",
                        exception.getMessage()),
                () -> assertEquals(List.of(horizon, trajectoryType),
                        exception.getErrorMessageArguments()),
                () -> assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus())

        );
    }

    @Test
    void checkIfHorizonExist_shouldThrowBusinessException_whenHorizonDoesNotExist_withAREA_ME() throws IOException {
        // Given
        var tempFile = Files.createFile(tempDir.resolve("testFile.xlsx"));
        try (var workbook = new XSSFWorkbook()) {
            workbook.createSheet("2040");
            try (var fos = new FileOutputStream(tempFile.toFile())) {
                workbook.write(fos);
            }
        }

        String horizon = "2030-2031";
        String trajectoryType = TrajectoryType.AREA_ME.name();

        // When & Then
        BusinessException exception = assertThrows(BusinessException.class,
                () -> Utils.checkIfHorizonExist(tempFile, horizon, trajectoryType));

        assertAll(
                () -> assertEquals("Horizon {0} does not exist in the {1} trajectory",
                        exception.getMessage()),
                () -> assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus())

        );
    }

    @Test
    void computeLinkChecksum_changesWhenParametersSheetChanges() throws IOException {

        var horizon = "2030-2031";
        TrajectoryEntity trajectoryEntity = TrajectoryEntity.builder().horizon(horizon).type(TrajectoryType.LINK.name()).build();

        var f1 = tempDir.resolve("links_v1.xlsx");
        var f2 = tempDir.resolve("links_v2.xlsx");

        try (var wb = new XSSFWorkbook()) {
            var sh = wb.createSheet(horizon);
            sh.createRow(0).createCell(0).setCellValue("Name");
            sh.getRow(0).createCell(1).setCellValue("Val");
            sh.createRow(1).createCell(0).setCellValue("A-B");
            sh.getRow(1).createCell(1).setCellValue(1);
            var p = wb.createSheet("parameters");
            var hdr = p.createRow(0); hdr.createCell(0).setCellValue("Param"); hdr.createCell(1).setCellValue(horizon);
            var r1 = p.createRow(1); r1.createCell(0).setCellValue("Hurdle Cost"); r1.createCell(1).setCellValue(10);
            try (var fos = new FileOutputStream(f1.toFile())) {
                wb.write(fos);
            }
        }

        // with different hurdle cost
        try (var wb = new XSSFWorkbook()) {
            var sh = wb.createSheet(horizon);
            sh.createRow(0).createCell(0).setCellValue("Name");
            sh.getRow(0).createCell(1).setCellValue("Val");
            sh.createRow(1).createCell(0).setCellValue("A-B");
            sh.getRow(1).createCell(1).setCellValue(1);
            var p = wb.createSheet("parameters");
            var hdr = p.createRow(0); hdr.createCell(0).setCellValue("Param"); hdr.createCell(1).setCellValue(horizon);
            var r1 = p.createRow(1); r1.createCell(0).setCellValue("Hurdle Cost"); r1.createCell(1).setCellValue(20);
            try (var fos = new FileOutputStream(f2.toFile())) {
                wb.write(fos);
            }
        }

        var c1 = Utils.computeChecksumByType(f1, TrajectoryType.LINK, horizon, null);
        var c2 = Utils.computeChecksumByType(f2, TrajectoryType.LINK, horizon, null);

        assertNotEquals(c1, c2, "Changing parameters for the horizon should change the checksum");
    }

    @Test
    void isSameTrajectory_returnsTrue_whenFilenameAndMtimeMatch() throws Exception {
        Path file = tempDir.resolve("test.xlsx");
        Files.writeString(file, "test content");

        var fileMtime = Files.getLastModifiedTime(file)
                .toInstant()
                .atZone(ZoneId.systemDefault())
                .toLocalDateTime()
                .truncatedTo(ChronoUnit.SECONDS);

        var te = new com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity();
        te.setType(com.rte_france.antares.datamanager_back.dto.TrajectoryType.LOAD.name());
        te.setFileName("test");
        te.setLastModificationContentDate(fileMtime);

        assertTrue(Utils.isSameTrajectory(file, te));
    }

    @Test
    void isSameTrajectory_returnsFalse_whenMtimeOrFilenameDiffer() throws Exception {
        Path file = tempDir.resolve("test.xlsx");
        Files.writeString(file, "test content");

        var fileMtime = Files.getLastModifiedTime(file)
                .toInstant()
                .atZone(ZoneId.systemDefault())
                .toLocalDateTime()
                .truncatedTo(ChronoUnit.SECONDS);

        var teDifferentMtime = new com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity();
        teDifferentMtime.setType(com.rte_france.antares.datamanager_back.dto.TrajectoryType.LOAD.name());
        teDifferentMtime.setFileName("test");
        teDifferentMtime.setLastModificationContentDate(fileMtime.minusSeconds(5));
        assertFalse(Utils.isSameTrajectory(file, teDifferentMtime));

        var teDifferentName = new com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity();
        teDifferentName.setType(com.rte_france.antares.datamanager_back.dto.TrajectoryType.LOAD.name());
        teDifferentName.setFileName("othertest");
        teDifferentName.setLastModificationContentDate(fileMtime);
        assertFalse(Utils.isSameTrajectory(file, teDifferentName));
    }

    @Test
    void computeSheetChecksum_throwsTechnicalException_whenSheetMissing() throws Exception {
        Path file = tempDir.resolve("test_missing_sheet.xlsx");
        try (var wb = new XSSFWorkbook()) {
            wb.createSheet("2040-2041");
            try (var fos = new FileOutputStream(file.toFile())) {
                wb.write(fos);
            }
        }

        TechnicalException ex = assertThrows(
                TechnicalException.class,
                () -> Utils.computeSheetChecksum(file.toString(), "2030-2031")
        );

        assertEquals("Feuille '{0}' non trouvée dans le fichier : {1}", ex.getMessage(), "Unexpected exception message: " + ex.getMessage());
        assertEquals(List.of("2030-2031", file.toString()), ex.getErrorMessageArguments());
    }

    @Test
    void computeChecksumByType_throwsTechnicalException_whenParametersHeaderMissing_forLink() throws Exception {
        String horizon = "2030-2031";
        Path file = tempDir.resolve("links_no_header.xlsx");

        try (var wb = new XSSFWorkbook()) {
            var sh = wb.createSheet(horizon);
            sh.createRow(0).createCell(0).setCellValue("Name");
            wb.createSheet("parameters");
            try (var fos = new FileOutputStream(file.toFile())) { wb.write(fos); }
        }

        TechnicalException ex = assertThrows(
                TechnicalException.class,
                () -> Utils.computeChecksumByType(file, TrajectoryType.LINK, horizon, null)
        );

        assertEquals("Header row missing in sheet '{0}'", ex.getMessage(), "Unexpected exception message: " + ex.getMessage());
        assertEquals(List.of("parameters"), ex.getErrorMessageArguments());
    }
    @Test
    void getFileNameWithoutExtensionAndWithoutPrefix_areaType_stripsPrefixAndExtension() {
        String name = Utils.getFileNameWithoutExtensionAndWithoutPrefix("areas_BP_2020-2021.xlsx", TrajectoryType.AREA.name());
        assertEquals("BP_2020-2021", name);
    }

    @Test
    void getFileNameWithoutExtensionAndWithoutPrefix_linkType_stripsPrefixAndExtension() {
        String name = Utils.getFileNameWithoutExtensionAndWithoutPrefix("links_scenario.xlsx", TrajectoryType.LINK.name());
        assertEquals("scenario", name);
    }

    @Test
    void getFileNameWithoutExtensionAndWithoutPrefix_thermalCapacityType_stripsPrefixAndExtension() {
        String name = Utils.getFileNameWithoutExtensionAndWithoutPrefix("thermal_capacity.xlsx", TrajectoryType.THERMAL_CAPACITY.name());
        assertEquals("capacity", name);
    }

    @Test
    void getFileNameWithoutExtensionAndWithoutPrefix_thermalCommonParamType_stripsPrefixAndExtensionAndKeepsInnerDots() {
        String name = Utils.getFileNameWithoutExtensionAndWithoutPrefix("common_param_ALF34.xlsx", TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name());
        assertEquals("ALF34", name);
    }

    @Test
    void getFileNameWithoutExtensionAndWithoutPrefix_thermalEconomicCostParamType_stripsPrefixAndExtensionAndKeepsInnerDots() {
        String name = Utils.getFileNameWithoutExtensionAndWithoutPrefix("costs_ALF34.xlsx", TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name());
        assertEquals("ALF34", name);
    }

    @Test
    void getFileNameWithoutExtensionAndWithoutPrefix_thermalDsrClusterType_stripsPrefixAndExtensionAndKeepsInnerDots() {
        String name = Utils.getFileNameWithoutExtensionAndWithoutPrefix("cluster_DSR_ALF34.xlsx", TrajectoryType.DSR.name());
        assertEquals("ALF34", name);
    }

    @Test
    void getFileNameWithoutExtensionAndWithoutPrefix_shouldTechnicalException_fileNameIsBlank() {
        assertThrows(NullPointerException.class, () -> Utils.getFileNameWithoutExtensionAndWithoutPrefix(null, TrajectoryType.DSR.name()));
    }

    @Test void testValidDateFormat() {
        assertTrue(Utils.hasValidDateFormat("2024-01-15T12:30:45"));
    }

    @Test void testInvalidDateFormat() {
        assertFalse(Utils.hasValidDateFormat("2024/01/15 12:30:45"));
    }

    @Test void testInvalidValue() {
        assertFalse(Utils.hasValidDateFormat("not-a-date"));
    }

    @Test
    void testExtractValidStsPath() {
        String msg = "Error: INPUT/ABC12345 for something failed";
        assertEquals("ABC12345", Utils.extractStsPathFromErrorMessage(msg));
    }

    @Test
    void testExtractValidStsPathAtEnd() {
        String msg = "Failure at INPUT/XYZ789";
        assertEquals("XYZ789", Utils.extractStsPathFromErrorMessage(msg));
    }

    @Test
    void testCaseInsensitive() {
        String msg = "warning: input/PathToFile for processing";
        assertEquals("PathToFile", Utils.extractStsPathFromErrorMessage(msg));
    }

    @Test
    void testNoMatchReturnsOriginalMessage() {
        String msg = "No INPUT path found here";
        assertEquals(msg, Utils.extractStsPathFromErrorMessage(msg));
    }

    @Test
    void testNullReturnsNull() {
        assertNull(Utils.extractStsPathFromErrorMessage(null));
    }

    @Test
    void checkParamModulationTrajectoryVersion_shouldReturnFalseWhenNewListIsEmpty() {
        List<ThermalModulationParameterEntity> newList = List.of();
        TrajectoryEntity existingTrajectory = TrajectoryEntity.builder()
                .thermalModulationParameters(List.of(
                        ThermalModulationParameterEntity.builder().tsName("CM_1").checksum("checksum1").build(),
                        ThermalModulationParameterEntity.builder().tsName("MR_1").checksum("checksum2").build()
                ))
                .build();

        boolean result = Utils.checkParamModulationTrajectoryVersion(newList, existingTrajectory);

        assertFalse(result);
    }

    @Test
    void checkParamModulationTrajectoryVersion_shouldReturnFalseWhenExistingListIsEmpty() {
        List<ThermalModulationParameterEntity> newList = List.of(
                ThermalModulationParameterEntity.builder().tsName("CM_1").checksum("checksum1").build(),
                ThermalModulationParameterEntity.builder().tsName("MR_1").checksum("checksum2").build()
        );
        TrajectoryEntity existingTrajectory = TrajectoryEntity.builder()
                .thermalModulationParameters(List.of())
                .build();

        boolean result = Utils.checkParamModulationTrajectoryVersion(newList, existingTrajectory);

        assertFalse(result);
    }

    @Test
    void checkParamModulationTrajectoryVersion_shouldThrowExceptionWhenChecksumsMatch() {
        List<ThermalModulationParameterEntity> newList = List.of(
                ThermalModulationParameterEntity.builder().tsName("CM_1").checksum("checksum1").build(),
                ThermalModulationParameterEntity.builder().tsName("MR_1").checksum("checksum2").build()
        );
        TrajectoryEntity existingTrajectory = TrajectoryEntity.builder().fileName("testFile")
                .thermalModulationParameters(List.of(
                        ThermalModulationParameterEntity.builder().tsName("CM_1").checksum("checksum1").build(),
                        ThermalModulationParameterEntity.builder().tsName("MR_1").checksum("checksum2").build()
                ))
                .build();

        BusinessException exception = assertThrows(BusinessException.class, () ->
                Utils.checkParamModulationTrajectoryVersion(newList, existingTrajectory)
        );

        assertTrue(exception.getMessage().contains("File already processed with same content"));
    }

    @Test
    void shouldPassForNumericValuesWithCommaDecimal() throws IOException {
        Path file = tempDir.resolve("CM_valid_2050.csv");
        String content = """
                DATE_HEURE,heure,ClusterA,ClusterB
                01/01/2028 00:00,1,0,0,320,5
                01/01/2028 01:00,2,0,0,5,1,5
                01/01/2028 02:00,3,0,320684683,0,320750352
                """.replace(",", "."); // optional, if using . decimals instead

        Files.writeString(file, content, StandardCharsets.UTF_8);

        assertDoesNotThrow(() ->
                checkNumericDataCMorMR(file, "T1", "CM")
        );
    }

    @Test
    void shouldThrowWhenNonNumericValueFound() throws IOException {
        Path file = tempDir.resolve("MR_invalid_2050.csv");
        String content = """
                DATE_HEURE,heure,ClusterX,ClusterY
                01/01/2028 00:00,1,abc,123
                01/01/2028 01:00,2,3,4
                """;

        Files.writeString(file, content, StandardCharsets.UTF_8);

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> checkNumericDataCMorMR(file, "T2", "MR")
        );

        assertTrue(ex.getMessage().contains("Values for cluster ClusterX are not numeric"));
        assertTrue(ex.getMessage().contains("THERMAL Must Run trajectory T2"));
    }

    @Test
    void shouldIgnoreBlanks() throws IOException {
        Path file = tempDir.resolve("CM_empty_2050.csv");
        String content = """
                DATE_HEURE,heure,ClusterA,ClusterB
                01/01/2028 00:00,1,,123
                01/01/2028 01:00,2,0,0
                """;

        Files.writeString(file, content, StandardCharsets.UTF_8);

        assertDoesNotThrow(() ->

                checkNumericDataCMorMR(file, "T3", "CM")
        );
    }

    @Test
    void calculateThermalCostTrajectoryChecksum_shouldReturnCorrectChecksumForValidInputs() {
        List<ThermalCostTypeEntity> thermalCostsType = List.of(
                ThermalCostTypeEntity.builder()
                        .country("FR")
                        .fuel("Gas")
                        .comment("Comment")
                        .unit("MWh")
                        .modulation("Modulation")
                        .ratioNcvHcv(100d)
                        .thermalCostEntities(List.of(
                                ThermalCostEntity.builder().cost(BigDecimal.valueOf(100d)).year(2022).build(),
                                ThermalCostEntity.builder().cost(BigDecimal.valueOf(200d)).year(2023).build()
                        ))
                        .build()
        );

        List<ThermalCostsRateEntity> thermalRates = List.of(
                ThermalCostsRateEntity.builder().rateType("Rate1").value(BigDecimal.valueOf(1.5)).year(2022).build(),
                ThermalCostsRateEntity.builder().rateType("Rate2").value(BigDecimal.valueOf(2.5)).year(2023).build()
        );

        String checksum = Utils.calculateThermalCostTrajectoryChecksum(thermalCostsType, thermalRates);

        assertNotNull(checksum);
        assertFalse(checksum.isEmpty());
    }

    @Test
    void calculateThermalCostTrajectoryChecksum_shouldReturnEmptyChecksumForNullInputs() {
        String checksum = Utils.calculateThermalCostTrajectoryChecksum(null, null);

        assertNotNull(checksum);
        assertEquals(Integer.toHexString("".hashCode()), checksum);
    }

    @Test
    void calculateThermalCostTrajectoryChecksum_shouldHandleEmptyListsGracefully() {
        List<ThermalCostTypeEntity> thermalCostsType = List.of();
        List<ThermalCostsRateEntity> thermalRates = List.of();

        String checksum = Utils.calculateThermalCostTrajectoryChecksum(thermalCostsType, thermalRates);

        assertNotNull(checksum);
        assertEquals(Integer.toHexString("".hashCode()), checksum);
    }

    @Test
    void calculateThermalCostTrajectoryChecksum_shouldReturnSameChecksumForIdenticalInputs() {
        List<ThermalCostTypeEntity> thermalCostsType = List.of(
                ThermalCostTypeEntity.builder()
                        .country("FR")
                        .fuel("Gas")
                        .thermalCostEntities(List.of(
                                ThermalCostEntity.builder().cost(BigDecimal.valueOf(100d)).year(2022).build()
                        ))
                        .build()
        );

        List<ThermalCostsRateEntity> thermalRates = List.of(
                ThermalCostsRateEntity.builder().rateType("Rate1").value(BigDecimal.valueOf(1.5)).year(2022).build()
        );

        String checksum1 = Utils.calculateThermalCostTrajectoryChecksum(thermalCostsType, thermalRates);
        String checksum2 = Utils.calculateThermalCostTrajectoryChecksum(thermalCostsType, thermalRates);

        assertEquals(checksum1, checksum2);
    }

        @Test
        void testNullCell() {
            assertFalse(Utils.isNumericCell(null));
        }

        @Test
        void testBlankCell() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.BLANK);

            assertFalse(Utils.isNumericCell(cell));
        }

        @Test
        void testNumericCell() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.NUMERIC);

            assertTrue(Utils.isNumericCell(cell));
        }

        @Test
        void testFormulaNumericResult() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(cell.getCachedFormulaResultType()).thenReturn(CellType.NUMERIC);

            assertTrue(Utils.isNumericCell(cell));
        }

        @Test
        void testFormulaNonNumericResult() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(cell.getCachedFormulaResultType()).thenReturn(CellType.STRING);
            when(cell.getStringCellValue()).thenReturn("abc");

            assertFalse(Utils.isNumericCell(cell));
        }

        @Test
        void testFormulaStringNumericResult() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(cell.getCachedFormulaResultType()).thenReturn(CellType.STRING);
            when(cell.getStringCellValue()).thenReturn(" 123.45 ");

            assertTrue(Utils.isNumericCellAndNotBlank(cell));
        }

    @Test
    void testBlanckCellResult() {
        Cell cell = mock(Cell.class);
        when(cell.getCellType()).thenReturn(CellType.BLANK);

        assertFalse(Utils.isNumericCellAndNotBlank(cell));
    }

        @Test
        void testFormulaStringEmptyResult() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(cell.getCachedFormulaResultType()).thenReturn(CellType.STRING);
            when(cell.getStringCellValue()).thenReturn("   ");

            assertFalse(Utils.isNumericCell(cell));
        }

        @Test
        void testFormulaBlankResult() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(cell.getCachedFormulaResultType()).thenReturn(CellType.BLANK);

            assertFalse(Utils.isNumericCell(cell));
        }

        @Test
        void testStringNumeric() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.STRING);
            when(cell.getStringCellValue()).thenReturn(" 123.45 ");

            assertTrue(Utils.isNumericCell(cell));
        }

        @Test
        void testStringEmpty() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.STRING);
            when(cell.getStringCellValue()).thenReturn("   ");

            assertFalse(Utils.isNumericCell(cell));
        }

        @Test
        void testStringNonNumeric() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.STRING);
            when(cell.getStringCellValue()).thenReturn("abc");

            assertFalse(Utils.isNumericCell(cell));
        }

        @Test
        void testOtherType() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.BOOLEAN);

            assertFalse(Utils.isNumericCell(cell));
        }

        @Test
        void testIsNumericCellWithFormula_NullCell() {
            assertFalse(Utils.isNumericCellWithFormula(null, null));
        }

        @Test
        void testIsNumericCellWithFormula_BlankCell() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.BLANK);

            assertFalse(Utils.isNumericCellWithFormula(cell, null));
        }

        @Test
        void testIsNumericCellWithFormula_NumericCell() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.NUMERIC);

            assertTrue(Utils.isNumericCellWithFormula(cell, null));
        }

        @Test
        void testIsNumericCellWithFormula_StringNumeric() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.STRING);
            when(cell.getStringCellValue()).thenReturn(" 123.45 ");

            assertTrue(Utils.isNumericCellWithFormula(cell, null));
        }

        @Test
        void testIsNumericCellWithFormula_StringEmpty() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.STRING);
            when(cell.getStringCellValue()).thenReturn("   ");

            assertFalse(Utils.isNumericCellWithFormula(cell, null));
        }

        @Test
        void testIsNumericCellWithFormula_StringNonNumeric() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.STRING);
            when(cell.getStringCellValue()).thenReturn("BE");

            assertFalse(Utils.isNumericCellWithFormula(cell, null));
        }

        @Test
        void testIsNumericCellWithFormula_FormulaNumericResult() {
            Cell cell = mock(Cell.class);
            FormulaEvaluator evaluator = mock(FormulaEvaluator.class);
            CellValue cellValue = new CellValue(42.0);

            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(evaluator.evaluate(cell)).thenReturn(cellValue);

            assertTrue(Utils.isNumericCellWithFormula(cell, evaluator));
        }

        @Test
        void testIsNumericCellWithFormula_FormulaStringNumericResult() {
            Cell cell = mock(Cell.class);
            FormulaEvaluator evaluator = mock(FormulaEvaluator.class);
            CellValue cellValue = new CellValue("42.5");

            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(evaluator.evaluate(cell)).thenReturn(cellValue);

            assertTrue(Utils.isNumericCellWithFormula(cell, evaluator));
        }

        @Test
        void testIsNumericCellWithFormula_FormulaStringEmptyResult() {
            Cell cell = mock(Cell.class);
            FormulaEvaluator evaluator = mock(FormulaEvaluator.class);
            CellValue cellValue = new CellValue("   ");

            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(evaluator.evaluate(cell)).thenReturn(cellValue);

            assertFalse(Utils.isNumericCellWithFormula(cell, evaluator));
        }

        @Test
        void testIsNumericCellWithFormula_FormulaStringNonNumericResult() {
            Cell cell = mock(Cell.class);
            FormulaEvaluator evaluator = mock(FormulaEvaluator.class);
            CellValue cellValue = new CellValue("BE");

            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(evaluator.evaluate(cell)).thenReturn(cellValue);

            assertFalse(Utils.isNumericCellWithFormula(cell, evaluator));
        }

        @Test
        void testIsNumericCellWithFormula_FormulaEvaluatorThrowsException() {
            Cell cell = mock(Cell.class);
            FormulaEvaluator evaluator = mock(FormulaEvaluator.class);

            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(evaluator.evaluate(cell)).thenThrow(new RuntimeException("Evaluation error"));

            assertFalse(Utils.isNumericCellWithFormula(cell, evaluator));
        }

        @Test
        void testIsNumericCellWithFormula_FormulaEvaluatorNull_FallbackWorkbook() {
            Workbook workbook = new XSSFWorkbook();
            Sheet sheet = workbook.createSheet("TestSheet");
            Row row = sheet.createRow(0);
            Cell cell = row.createCell(0);
            cell.setCellFormula("10+20");

            assertTrue(Utils.isNumericCellWithFormula(cell, null));
        }

        @Test
        void testIsNumericCellWithFormula_FormulaEvaluatorNull_FallbackWorkbookNonNumeric() {
            Workbook workbook = new XSSFWorkbook();
            Sheet sheet = workbook.createSheet("TestSheet");
            Row row = sheet.createRow(0);
            Cell cell = row.createCell(0);
            cell.setCellFormula("\"BE\"");

            assertFalse(Utils.isNumericCellWithFormula(cell, null));
        }

        @Test
        void testIsNumericCellWithFormula_FormulaCachedNumericResult() {
            Cell cell = mock(Cell.class);
            FormulaEvaluator evaluator = mock(FormulaEvaluator.class);

            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(evaluator.evaluate(cell)).thenReturn(null);
            when(cell.getCachedFormulaResultType()).thenReturn(CellType.NUMERIC);

            assertTrue(Utils.isNumericCellWithFormula(cell, evaluator));
        }

        @Test
        void testIsNumericCellWithFormula_FormulaCachedStringNumericResult() {
            Cell cell = mock(Cell.class);
            FormulaEvaluator evaluator = mock(FormulaEvaluator.class);

            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(evaluator.evaluate(cell)).thenReturn(null);
            when(cell.getCachedFormulaResultType()).thenReturn(CellType.STRING);
            when(cell.getStringCellValue()).thenReturn(" 99.9 ");

            assertTrue(Utils.isNumericCellWithFormula(cell, evaluator));
        }

        @Test
        void testIsNumericCellWithFormula_FormulaCachedStringNonNumericResult() {
            Cell cell = mock(Cell.class);
            FormulaEvaluator evaluator = mock(FormulaEvaluator.class);

            when(cell.getCellType()).thenReturn(CellType.FORMULA);
            when(evaluator.evaluate(cell)).thenReturn(null);
            when(cell.getCachedFormulaResultType()).thenReturn(CellType.STRING);
            when(cell.getStringCellValue()).thenReturn("BE");

            assertFalse(Utils.isNumericCellWithFormula(cell, evaluator));
        }

        @Test
        void testIsNumericCellWithFormula_OtherType() {
            Cell cell = mock(Cell.class);
            when(cell.getCellType()).thenReturn(CellType.BOOLEAN);

            assertFalse(Utils.isNumericCellWithFormula(cell, null));
        }

    @Test
    void testHeaderRowNullThrowsAllMissing() {
        Sheet sheet = mock(Sheet.class);
        when(sheet.getRow(0)).thenReturn(null);

        String[] expected = {"A", "B", "C"};

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> Utils.checkMissingColumns(sheet, expected, "T1", TrajectoryType.STS)
        );
        
        assertTrue(ex.getMessage().contains("Missing columns"));
    }

    @Test
    void testAllColumnsPresent() {
        Sheet sheet = mock(Sheet.class);
        Row row = mock(Row.class);

        when(sheet.getRow(0)).thenReturn(row);
        when(row.getLastCellNum()).thenReturn((short) 3);

        Cell c1 = mock(Cell.class);
        Cell c2 = mock(Cell.class);
        Cell c3 = mock(Cell.class);

        when(row.getCell(0)).thenReturn(c1);
        when(row.getCell(1)).thenReturn(c2);
        when(row.getCell(2)).thenReturn(c3);

        when(c1.toString()).thenReturn("A");
        when(c2.toString()).thenReturn("B");
        when(c3.toString()).thenReturn("C");

        assertDoesNotThrow(() ->
                Utils.checkMissingColumns(sheet, new String[]{"A", "B", "C"}, "T1", TrajectoryType.STS)
        );
    }

    @Test
    void testMissingOneColumn() {
        Sheet sheet = mock(Sheet.class);
        Row row = mock(Row.class);

        when(sheet.getRow(0)).thenReturn(row);
        when(row.getLastCellNum()).thenReturn((short) 2);

        Cell c1 = mock(Cell.class);
        Cell c2 = mock(Cell.class);

        when(row.getCell(0)).thenReturn(c1);
        when(row.getCell(1)).thenReturn(c2);

        when(c1.toString()).thenReturn("A");
        when(c2.toString()).thenReturn("B");

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> Utils.checkMissingColumns(sheet, new String[]{"A", "B", "C"}, "T1", TrajectoryType.DSR)
        );

        assertTrue(ex.getMessage().contains("Missing columns"));
    }

    @Test
    void testCaseInsensitiveMatching() {
        Sheet sheet = mock(Sheet.class);
        Row row = mock(Row.class);

        when(sheet.getRow(0)).thenReturn(row);
        when(row.getLastCellNum()).thenReturn((short) 2);

        Cell c1 = mock(Cell.class);
        Cell c2 = mock(Cell.class);

        when(row.getCell(0)).thenReturn(c1);
        when(row.getCell(1)).thenReturn(c2);

        when(c1.toString()).thenReturn("  a  ");
        when(c2.toString()).thenReturn("B ");

        assertDoesNotThrow(() ->
                Utils.checkMissingColumns(sheet, new String[]{"A", "b"}, "T1", TrajectoryType.STS)
        );
    }

    @Test
    void testEmptyCellsIgnored() {
        Sheet sheet = mock(Sheet.class);
        Row row = mock(Row.class);

        when(sheet.getRow(0)).thenReturn(row);
        when(row.getLastCellNum()).thenReturn((short) 3);

        Cell c1 = mock(Cell.class);
        Cell c2 = mock(Cell.class);
        Cell c3 = mock(Cell.class);

        when(row.getCell(0)).thenReturn(c1);
        when(row.getCell(1)).thenReturn(c2);
        when(row.getCell(2)).thenReturn(c3);

        when(c1.toString()).thenReturn("A");
        when(c2.toString()).thenReturn("   "); // vide → ignoré
        when(c3.toString()).thenReturn("");

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> Utils.checkMissingColumns(sheet, new String[]{"A", "B"}, "T1", TrajectoryType.STS)
        );

        assertTrue(ex.getMessage().contains("Missing columns"));
    }

    @Test
    void testNullCellsIgnored() {
        Sheet sheet = mock(Sheet.class);
        Row row = mock(Row.class);

        when(sheet.getRow(0)).thenReturn(row);
        when(row.getLastCellNum()).thenReturn((short) 2);

        Cell c1 = mock(Cell.class);

        when(row.getCell(0)).thenReturn(c1);
        when(row.getCell(1)).thenReturn(null); // null → ignoré

        when(c1.toString()).thenReturn("A");

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> Utils.checkMissingColumns(sheet, new String[]{"A", "B"}, "T1", TrajectoryType.DSR)
        );

        assertTrue(ex.getMessage().contains("Missing columns"));
    }

    @Test
    void getRequiredSheet_shouldReturnSheet_whenSheetExists() {
        Workbook workbook = mock(Workbook.class);
        Sheet sheet = mock(Sheet.class);
        Path path = Path.of("trajectory.xlsx");

        when(workbook.getNumberOfSheets()).thenReturn(1);
        when(workbook.getSheet("H1")).thenReturn(sheet);

        Sheet result = Utils.getRequiredSheet(workbook, "H1", path.toString(), null);

        assertSame(sheet, result);
    }

    @Test
    void getRequiredSheet_shouldThrowBusinessException_whenSheetDoesNotExist() {
        Workbook workbook = mock(Workbook.class);
        Path path = Path.of("trajectory.xlsx");

        when(workbook.getNumberOfSheets()).thenReturn(1);
        when(workbook.getSheet("H1")).thenReturn(null);

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> Utils.getRequiredSheet(workbook, "H1", path.toString(), "DSR")
        );

        assertEquals( List.of("H1", "DSR cluster", "trajectory.xlsx"), ex.getErrorMessageArguments() );
    }

    @Test
    void getRequiredSheet_shouldThrowBusinessException_whenWorkbookIsEmpty() {
        Workbook workbook = mock(Workbook.class);
        Path path = Path.of("trajectory.xlsx");

        when(workbook.getNumberOfSheets()).thenReturn(0);

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> Utils.getRequiredSheet(workbook, "H1", path.toString(), "DSR")
        );

        assertEquals( List.of("H1", "DSR cluster", "trajectory.xlsx"), ex.getErrorMessageArguments() );
    }

    @Test
    void getRequiredSheet_shouldIncludeArgumentsInException() {
        Workbook workbook = mock(Workbook.class);
        Path path = Path.of("trajectory.xlsx");

        when(workbook.getNumberOfSheets()).thenReturn(1);
        when(workbook.getSheet("H1")).thenReturn(null);

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> Utils.getRequiredSheet(workbook, "H1", path.toString(), "DSR")
        );

        assertEquals(List.of("H1", "DSR cluster", "trajectory.xlsx"), ex.getErrorMessageArguments());
    }

    @Test
    void getRequiredSheet_shouldThrow_whenHorizonIsEmpty() {
        Workbook workbook = mock(Workbook.class);
        Path path = Path.of("trajectory.xlsx");

        when(workbook.getNumberOfSheets()).thenReturn(1);
        when(workbook.getSheet("")).thenReturn(null);

        assertThrows(BusinessException.class,
                () -> Utils.getRequiredSheet(workbook, "", path.toString(), "DSR"));
    }

    @Test
    void getRequiredSheet_shouldUseFileNameInErrorMessage() {
        Workbook workbook = mock(Workbook.class);
        Path path = Path.of("/tmp/trajectory.xlsx");

        when(workbook.getNumberOfSheets()).thenReturn(1);
        when(workbook.getSheet("H1")).thenReturn(null);

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> Utils.getRequiredSheet(workbook, "H1", path.getFileName().toString(), TrajectoryType.DSR_CAPACITY_MODULATION.name())
        );

        assertEquals(List.of("H1", "DSR capacity modulation", "trajectory.xlsx"), ex.getErrorMessageArguments());
    }

    @Test
    void getRequiredSheet_shouldUsePspLabelForPspSeries() {
        Workbook workbook = mock(Workbook.class);
        Path path = Path.of("trajectory.xlsx");
        String pathAsString = path.toString();

        when(workbook.getNumberOfSheets()).thenReturn(1);
        when(workbook.getSheet("H1")).thenReturn(null);

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> Utils.getRequiredSheet(workbook, "H1", pathAsString, TrajectoryType.HYDRO_PSP_SERIES.name())
        );

        assertEquals(List.of("H1", "PSP_Virtual Series", "trajectory.xlsx", "for maxpower file"), ex.getErrorMessageArguments());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "solar",
            "  ",
            "SOLAR"
    })
    void shouldNotThrowWhenTechnologyIsPresent(String technologyParam) {
        // Given
        List<String> fileTechnologies = List.of("solar", "wind");

        // When / Then
        assertDoesNotThrow(() ->
                Utils.validateTechnologyPresence(
                        technologyParam,
                        fileTechnologies,
                        TrajectoryType.RES_CAPACITY,
                        "file.xlsx",
                        "AT"
                )
        );
    }

    @Test
    void shouldThrowWhenTechnologyIsMissing() {
        // Given
        String technologyParam = "hydro";
        List<String> fileTechnologies = List.of("solar", "wind");

        // When / Then
        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> Utils.validateTechnologyPresence(
                        technologyParam,
                        fileTechnologies,
                        TrajectoryType.RES_CAPACITY,
                        "file.xlsx",
                        "AT"
                )
        );

        assertThat(ex.getMessage())
                .contains("Selected technology")
                .contains("is not present in the 'node' column");
    }

    @Test
    void shouldFindFilesWithPrefixAtDepth1() throws IOException {
        // Given
        Path file1 = Files.createFile(tempDir.resolve("prefix_test.xlsx"));
        Files.createFile(tempDir.resolve("other.xlsx"));

        // When
        List<Path> result = Utils.findFilesFromDepthWithPrefix(tempDir, "prefix", 1, null);

        // Then
        assertThat(result)
                .containsExactly(file1)
                .hasSize(1);
    }

    @Test
    void shouldFindFilesInSubdirectoriesWithinDepth() throws IOException {
        // Given
        Path subDir = Files.createDirectory(tempDir.resolve("sub"));
        Path file1 = Files.createFile(subDir.resolve("prefix_data.xlsx"));

        // When
        List<Path> result = Utils.findFilesFromDepthWithPrefix(tempDir, "prefix", 2, null);

        // Then
        assertThat(result)
                .containsExactly(file1)
                .hasSize(1);
    }

    @Test
    void shouldFindFilesWithTechnologyInSubdirectoriesWithinDepth() throws IOException {
        // Given
        Path subDir = Files.createDirectory(tempDir.resolve("sub"));
        Files.createFile(subDir.resolve("prefix_data.xlsx"));
        Path file2 = Files.createFile(subDir.resolve("prefix_solar.xlsx"));

        // When
        List<Path> result = Utils.findFilesFromDepthWithPrefix(tempDir, "prefix", 2, "solar");

        // Then
        assertThat(result)
                .containsExactly(file2)
                .hasSize(1);
    }

    @Test
    void shouldNotFindFilesDeeperThanAllowedDepth() throws IOException {
        // Given
        Path subDir = Files.createDirectory(tempDir.resolve("sub"));
        Path deepDir = Files.createDirectory(subDir.resolve("deep"));
        Files.createFile(deepDir.resolve("prefix_hidden.xlsx"));

        // When & Then : Vérifie que IOException est levée si aucun fichier trouvé
        assertThatThrownBy(() -> Utils.findFilesFromDepthWithPrefix(tempDir, "prefix", 1, null))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("No files found matching criteria in directory: " + tempDir);
    }

    @Test
    void shouldIgnoreFilesWithWrongExtension() throws IOException {
        // Given
        Files.createFile(tempDir.resolve("prefix_test.txt"));
        Files.createFile(tempDir.resolve("prefix_test.csv"));

        // When & Then : Vérifie que IOException est levée si aucun fichier trouvé
        assertThatThrownBy(() -> Utils.findFilesFromDepthWithPrefix(tempDir, "prefix", 1, null))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("No files found matching criteria in directory: " + tempDir);
    }

    @Test
    void shouldIgnoreFilesWithWrongPrefix() throws IOException {
        // Given
        Files.createFile(tempDir.resolve("wrongprefix.xlsx"));

        // When & Then : Vérifie que IOException est levée si aucun fichier trouvé
        assertThatThrownBy(() -> Utils.findFilesFromDepthWithPrefix(tempDir, "prefix", 1, null))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("No files found matching criteria in directory: " + tempDir);
    }

    @Test
    void shouldBeCaseInsensitiveOnPrefix() throws IOException {
        // Given
        Path file = Files.createFile(tempDir.resolve("Prefix_Upper.xlsx"));

        // When
        List<Path> result = Utils.findFilesFromDepthWithPrefix(tempDir, "prefix", 1, null);

        // Then
        assertThat(result)
                .containsExactly(file)
                .hasSize(1);
    }

        @Test
        void shouldReturn1WhenOnlyFirstCellIsFilled() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row row = sheet.createRow(0);

            row.createCell(0).setCellValue("A");

            int result = Utils.getRealLastColumn(row);

            assertThat(result).isEqualTo(1);
        }

        @Test
        void shouldReturn3WhenLastNonBlankCellIsAtIndex2() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row row = sheet.createRow(0);

            row.createCell(0).setCellValue("A");
            row.createCell(1).setBlank();
            row.createCell(2).setCellValue("C");

            int result = Utils.getRealLastColumn(row);

            assertThat(result).isEqualTo(3);
        }

        @Test
        void shouldIgnoreTrailingBlankCells() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row row = sheet.createRow(0);

            row.createCell(0).setCellValue("A");
            row.createCell(1).setCellValue("B");
            row.createCell(2).setBlank();
            row.createCell(3).setBlank();

            int result = Utils.getRealLastColumn(row);

            assertThat(result).isEqualTo(2);
        }

        @Test
        void shouldReturn0WhenAllCellsAreBlank() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row row = sheet.createRow(0);

            row.createCell(0).setBlank();
            row.createCell(1).setBlank();

            int result = Utils.getRealLastColumn(row);

            assertThat(result).isZero();
        }

        @Test
        void shouldReturn0WhenRowHasNoCells() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row row = sheet.createRow(0);

            int result = Utils.getRealLastColumn(row);

            assertThat(result).isZero();
        }

        @Test
        void shouldHandleMixedTypesCorrectly() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row row = sheet.createRow(0);

            row.createCell(0).setCellValue(42);
            row.createCell(1).setCellValue(true);
            row.createCell(2).setBlank();
            row.createCell(3).setCellValue("text");

            int result = Utils.getRealLastColumn(row);

            assertThat(result).isEqualTo(4);
        }

        @Test
        void shouldReturnColumnIndexWhenStringMatches() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row header = sheet.createRow(0);

            header.createCell(5).setCellValue("2025");
            header.createCell(6).setCellValue("2030");

            int result = Utils.getYearColIndex(5,7, header, "2030", -1);

            assertThat(result).isEqualTo(6);
        }

        @Test
        void shouldReturnColumnIndexWhenNumericMatches() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row header = sheet.createRow(0);

            header.createCell(5).setCellValue(2025);
            header.createCell(6).setCellValue(2030);

            int result = Utils.getYearColIndex(5,7, header, "2025", -1);

            assertThat(result).isEqualTo(5);
        }

        @Test
        void shouldReturnColumnIndexWhenFormulaEvaluatesToNumeric() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row header = sheet.createRow(0);

            Cell cell = header.createCell(5);
            cell.setCellFormula("2000+25"); // = 2025

            FormulaEvaluator evaluator = wb.getCreationHelper().createFormulaEvaluator();
            evaluator.evaluateFormulaCell(cell);

            int result = Utils.getYearColIndex(5,6, header, "2025", -1);

            assertThat(result).isEqualTo(5);
        }

        @Test
        void shouldReturnDefaultValueWhenNoMatchFound() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row header = sheet.createRow(0);

            header.createCell(5).setCellValue("2025");
            header.createCell(6).setCellValue("2030");

            int result = Utils.getYearColIndex(5,7, header, "2040", -1);

            assertThat(result).isEqualTo(-1);
        }

        @Test
        void shouldSkipBlankCells() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row header = sheet.createRow(0);

            header.createCell(5).setBlank();
            header.createCell(6).setCellValue("2030");

            int result = Utils.getYearColIndex(5,7, header, "2030", -1);

            assertThat(result).isEqualTo(6);
        }

        @Test
        void shouldHandleFormulaReturningString() {
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row header = sheet.createRow(0);

            Cell cell = header.createCell(5);
            cell.setCellFormula("\"2025\""); // formule renvoyant une STRING

            FormulaEvaluator evaluator = wb.getCreationHelper().createFormulaEvaluator();
            evaluator.evaluateFormulaCell(cell);

            int result = Utils.getYearColIndex(5,6, header, "2025", -1);

            assertThat(result).isEqualTo(5);
        }

        @Test
        void validatePrefixIfNeeded_shouldNotThrowWhenAreaIsFR() {
            // Given
            String areaParam = "FR";
            String trajectory = "whatever.xlsx";

            // When / Then
            assertThatNoException()
                    .isThrownBy(() -> Utils.validatePrefixIfNeeded(areaParam, trajectory, TrajectoryType.RES_CAPACITY, RES_CAPACITY_PREFIX));
        }

        @Test
        void validatePrefixIfNeeded_shouldThrowWhenPrefixDoesNotMatch() {
            // Given
            String areaParam = "ES";
            String trajectory = "wrongprefix_2025.xlsx";

            // When
            BusinessException ex = catchThrowableOfType(
                    () -> Utils.validatePrefixIfNeeded(areaParam, trajectory, TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION, RES_TECHNOLOGY_DISTRIBUTION_PREFIX),
                    BusinessException.class
            );

            // Then
            assertThat(ex).isNotNull();
            assertThat(ex.getMessage())
                    .contains("must start with");
        }

        @Test
        void validatePrefixIfNeeded_shouldThrowWhenAreaIsNotFRAndPrefixMissing() {
            // Given
            String areaParam = "BE";
            String trajectory = "capacity_2030.xlsx";

            // When
            BusinessException ex = catchThrowableOfType(
                    () -> Utils.validatePrefixIfNeeded(areaParam, trajectory, TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION, RES_TECHNOLOGY_DISTRIBUTION_PREFIX),
                    BusinessException.class
            );

            // Then
            assertThat(ex).isNotNull();
            assertThat(ex.getErrorMessageArguments())
                    .containsExactly(RES_TECHNOLOGY_DISTRIBUTION_PREFIX);
        }



    @Test
    void getFirstSheetOrThrow_shouldReturnFirstSheetWhenWorkbookHasSheets() {
        // Given
        Workbook wb = new XSSFWorkbook();
        Sheet expectedSheet = wb.createSheet("FirstSheet");
        Path filePath = Path.of("test.xlsx");

        // When
        Sheet result = Utils.getSheetOrThrow(wb, filePath, 0);

        // Then
        assertThat(result).isSameAs(expectedSheet);
    }

    @Test
    void getFirstSheetOrThrow_shouldThrowWhenWorkbookHasNoSheets() {
        // Given
        Workbook wb = new XSSFWorkbook(); // no sheet created
        Path filePath = Path.of("empty.xlsx");

        // When
        BusinessException ex = catchThrowableOfType(
                () -> Utils.getSheetOrThrow(wb, filePath, 0),
                BusinessException.class
        );

        // Then
        assertThat(ex).isNotNull();
        assertThat(ex.getMessage())
                .contains("InstalledRes file has no sheet")
                .contains("empty.xlsx");
        assertThat(ex.getHttpStatus().value()).isEqualTo(400);
    }

    @Test
    void getFirstSheetOrThrow_shouldIncludeFileNameInErrorMessage() {
        // Given
        Workbook wb = new XSSFWorkbook();
        Path filePath = Path.of("myTrajectory.xlsx");

        // When
        BusinessException ex = catchThrowableOfType(
                () -> Utils.getSheetOrThrow(wb, filePath, 0),
                BusinessException.class
        );

        // Then
        assertThat(ex.getMessage()).contains("myTrajectory.xlsx");
    }

        @Test
        void shouldReturnHeaderWhenRow0Exists() {
            // Given
            XSSFWorkbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row expectedHeader = sheet.createRow(0);
            Path filePath = Path.of("test.xlsx");

            // When
            Row result = Utils.getHeaderOrThrow(sheet, filePath, TrajectoryType.RES_CAPACITY);

            // Then
            assertThat(result).isSameAs(expectedHeader);
        }

        @Test
        void shouldThrowWhenHeaderIsMissing() {
            // Given
            XSSFWorkbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet(); // no row created
            Path filePath = Path.of("missingHeader.xlsx");

            // When
            BusinessException ex = catchThrowableOfType(
                    () -> Utils.getHeaderOrThrow(sheet, filePath, TrajectoryType.RES_CAPACITY),
                    BusinessException.class
            );

            // Then
            assertThat(ex).isNotNull();
            assertThat(ex.getMessage())
                    .contains("Missing header");
            assertThat(ex.getHttpStatus().value()).isEqualTo(400);
        }

        @Test
        void shouldIncludeFileNameInErrorMessage() {
            // Given
            XSSFWorkbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Path filePath = Path.of("headerFile.xlsx");

            // When
            BusinessException ex = catchThrowableOfType(
                    () -> Utils.getHeaderOrThrow(sheet, filePath, TrajectoryType.RES_CAPACITY),
                    BusinessException.class
            );

            // Then
            assertThat(ex).isNotNull();
            assertThat(ex.getErrorMessageArguments())
                    .contains("RES Installed power", filePath.getFileName().toString());
            assertThat(ex.getMessage()).isEqualTo("Missing header in {0} file: {1}");
        }

    @Test
    void shouldNotThrowWhenHeaderIsValidAndColumnsPresent() {
        try (MockedStatic<Utils> utilities = Mockito.mockStatic(Utils.class, Mockito.CALLS_REAL_METHODS)) {

            // Given
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row header = sheet.createRow(0);

            // simulate 6 columns minimum
            header.createCell(0).setCellValue("A");
            header.createCell(1).setCellValue("B");
            header.createCell(2).setCellValue("C");
            header.createCell(3).setCellValue("D");
            header.createCell(4).setCellValue("E");
            header.createCell(5).setCellValue("F");

            String[] required = {"A", "B"};

            // Mock checkMissingColumns to do nothing
            utilities.when(() -> Utils.checkMissingColumns(
                    Mockito.eq(sheet),
                    Mockito.eq(required),
                    Mockito.any(String.class),
                    Mockito.any()
            )).thenAnswer(inv -> null);

            // When / Then
            assertThatNoException()
                    .isThrownBy(() -> Utils.validateHeaderColumns(header, sheet, required, "trajectory", TrajectoryType.DSR));
        }
    }

    @Test
    void shouldThrowWhenHeaderHasLessThanSixColumns() {
        Workbook wb = new XSSFWorkbook();
        Sheet sheet = wb.createSheet();
        Row header = sheet.createRow(0);

        // Only 3 columns
        header.createCell(0).setCellValue("A");
        header.createCell(1).setCellValue("B");
        header.createCell(2).setCellValue("C");

        String[] required = {"A", "B", "C", "D", "E"};

        BusinessException ex = catchThrowableOfType(
                () -> Utils.validateHeaderColumns(header, sheet, required, "trajectory", TrajectoryType.DSR),
                BusinessException.class
        );

        assertThat(ex).isNotNull();
        assertThat(ex.getMessage()).contains("{0} trajectory header is invalid");
        assertThat(ex.getHttpStatus().value()).isEqualTo(400);
    }

    @Test
    void shouldThrowWhenRequiredColumnsAreMissing() {
        try (MockedStatic<Utils> utilities = Mockito.mockStatic(Utils.class, Mockito.CALLS_REAL_METHODS)) {

            // Given
            Workbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row header = sheet.createRow(0);

            // 6 colonnes valides
            for (int i = 0; i < 6; i++) {
                header.createCell(i).setCellValue("X");
            }

            String[] required = {"col1", "col2"};

            // Mock checkMissingColumns to throw
            utilities.when(() -> Utils.checkMissingColumns(
                    Mockito.eq(sheet),
                    Mockito.eq(required),
                    Mockito.any(String.class),
                    Mockito.any()
            )).thenThrow(
                    BusinessException.builder()
                            .message("Missing columns")
                            .httpStatus(HttpStatus.BAD_REQUEST)
                            .build()
            );

            // When
            BusinessException ex = catchThrowableOfType(
                    () -> Utils.validateHeaderColumns(header, sheet, required, "trajectory", TrajectoryType.STS),
                    BusinessException.class
            );

            // Then
            assertThat(ex).isNotNull();
            assertThat(ex.getMessage()).contains("Missing columns");
        }
    }

    @Test
    void shouldReturnYearColumnIndexWhenFound() {
        try (MockedStatic<Utils> utilities = Mockito.mockStatic(Utils.class, Mockito.CALLS_REAL_METHODS)) {

            // Given
            XSSFWorkbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row header = sheet.createRow(0);

            // Mock getRealLastColumn
            utilities.when(() -> Utils.getRealLastColumn(header))
                    .thenReturn(10);

            // Mock getYearColIndex
            utilities.when(() -> Utils.getYearColIndex(5,10, header, "2030", -1))
                    .thenReturn(7);

            // When
            int result = Utils.resolveYearColumnIndex(header, "2025-2030", TrajectoryType.DSR, "trajectory", 5,false);

            // Then
            assertThat(result).isEqualTo(7);
        }
    }

    @Test
    void shouldThrowWhenYearColumnNotFound() {
        try (MockedStatic<Utils> utilities = Mockito.mockStatic(Utils.class, Mockito.CALLS_REAL_METHODS)) {

            // Given
            XSSFWorkbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row header = sheet.createRow(0);

            utilities.when(() -> Utils.getRealLastColumn(header))
                    .thenReturn(10);

            utilities.when(() -> Utils.getYearColIndex(5,10, header, "2030", -1))
                    .thenReturn(-1);

            // When
            BusinessException ex = catchThrowableOfType(
                    () -> Utils.resolveYearColumnIndex(header, "2025-2030", TrajectoryType.DSR, "trajectory",5,false),
                    BusinessException.class
            );

            // Then
            assertThat(ex).isNotNull();
            assertThat(ex.getMessage())
                    .contains("Horizon {0} does not exist");
            assertThat(ex.getHttpStatus().value()).isEqualTo(400);
        }
    }

    @Test
    void shouldExtractHorizonYearCorrectly() {
        try (MockedStatic<Utils> utilities = Mockito.mockStatic(Utils.class, Mockito.CALLS_REAL_METHODS)) {

            // Given
            XSSFWorkbook wb = new XSSFWorkbook();
            Sheet sheet = wb.createSheet();
            Row header = sheet.createRow(0);

            utilities.when(() -> Utils.getRealLastColumn(header))
                    .thenReturn(10);

            // We check that the method extracts "2035" from "2020-2035"
            utilities.when(() -> Utils.getYearColIndex(5,10, header, "2035", -1))
                    .thenReturn(4);

            // When
            int result = Utils.resolveYearColumnIndex(header, "2020-2035", TrajectoryType.DSR, "trajectory", 5,false);

            // Then
            assertThat(result).isEqualTo(4);
        }
    }

    @Test
    void calculateDirectoryChecksum_returnsSameChecksumForSameContentRegardlessOfCreationOrder(@TempDir Path testDir) throws IOException {
        Path dirA = testDir.resolve("a");
        Path dirB = testDir.resolve("b");
        Files.createDirectories(dirA);
        Files.createDirectories(dirB);

        Files.writeString(dirA.resolve("z.csv"), "alpha");
        Files.writeString(dirA.resolve("a.csv"), "beta");

        Files.writeString(dirB.resolve("a.csv"), "beta");
        Files.writeString(dirB.resolve("z.csv"), "alpha");

        String checksumA = Utils.calculateDirectoryChecksum(dirA);
        String checksumB = Utils.calculateDirectoryChecksum(dirB);

        assertEquals(checksumA, checksumB);
    }

    @Test
    void calculateDirectoryChecksum_throwsTechnicalExceptionWhenDirectoryIsNull() {
        assertThatThrownBy(() -> Utils.calculateDirectoryChecksum(null))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("directory path is null");
    }

    @Test
    void calculateDirectoryChecksum_throwsTechnicalExceptionWhenPathIsNotDirectory(@TempDir Path testDir) throws IOException {
        Path filePath = testDir.resolve("not_a_directory.txt");
        Files.writeString(filePath, "content");

        assertThatThrownBy(() -> Utils.calculateDirectoryChecksum(filePath))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("directory does not exist or is not a directory");
    }

    @Test
    void calculateDirectoryChecksum_throwsTechnicalExceptionWhenFileResolvesOutsideBaseDirectory(@TempDir Path testDir) throws IOException {
        Path baseDir = testDir.resolve("base");
        Path outsideFile = testDir.resolve("outside.txt");
        Files.createDirectories(baseDir);
        Files.writeString(outsideFile, "outside");

        Path linkPath = baseDir.resolve("escape.txt");
        try {
            Files.createSymbolicLink(linkPath, outsideFile);
        } catch (UnsupportedOperationException | SecurityException e) {
            return;
        }

        assertThatThrownBy(() -> Utils.calculateDirectoryChecksum(baseDir))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("outside of the allowed directory");
    }

    @Test
    void calculateFlowbasedFilesChecksum_tracksLinksSheetChangesInWorkbook(@TempDir Path directory) throws IOException {
        Files.writeString(directory.resolve("IdTypDays.csv"), "1;2;Winter");
        Files.writeString(directory.resolve("areas_necessary.xlsx"), "areas\nFR");
        Path file = directory.resolve("Flowbased_nodes_links.xlsx");
        try (var workbook = new XSSFWorkbook()) {
            workbook.createSheet("nodes").createRow(0).createCell(0).setCellValue("z_fr_de");
            workbook.createSheet("links").createRow(0).createCell(0).setCellValue("FR-DE");
            try (var output = Files.newOutputStream(file)) {
                workbook.write(output);
            }
            String original = Utils.calculateFlowbasedFilesChecksum(directory);
            assertEquals(original, Utils.calculateFlowbasedFilesChecksum(directory));

            workbook.getSheet("links").getRow(0).getCell(0).setCellValue("DE-FR");
            try (var output = Files.newOutputStream(file)) {
                workbook.write(output);
            }

            assertNotEquals(original, Utils.calculateFlowbasedFilesChecksum(directory));
        }
    }

    @Test
    void calculateFlowbasedFilesChecksum_tracksOnlyWeightChangeInAhcWorkbook(@TempDir Path directory) throws IOException {
        Files.writeString(directory.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
        Files.writeString(directory.resolve("IdTypDays.csv"), "1;2;Winter");
        Files.writeString(directory.resolve("areas_necessary.xlsx"), "areas\nFR");
        Path file = Files.createDirectory(directory.resolve("restriction_ahc")).resolve("contrainte_restriction_ahc.xlsx");
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("listLinks");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("listLinks1");
            header.createCell(1).setCellValue("poids");
            var row = sheet.createRow(1);
            row.createCell(0).setCellValue("ch-fr");
            row.createCell(1).setCellValue(-1);
            try (var output = Files.newOutputStream(file)) {
                workbook.write(output);
            }
            String original = Utils.calculateFlowbasedFilesChecksum(directory);

            row.getCell(1).setCellValue(0.5);
            try (var output = Files.newOutputStream(file)) {
                workbook.write(output);
            }

            assertNotEquals(original, Utils.calculateFlowbasedFilesChecksum(directory));
        }
    }

    @Test
    void calculateFlowbasedFilesChecksum_returnsSameChecksumForSameContent(@TempDir Path testDir) throws IOException {
        Path dir = testDir.resolve("flowbased");
        Files.createDirectories(dir);

        Files.writeString(dir.resolve("correspondance_links_weights.csv"), "link1,0.5\nlink2,0.3");
        Files.writeString(dir.resolve("Flowbased_nodes_links.xlsx"), "node1,link1");
        Files.writeString(dir.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(dir.resolve("areas_necessary.xlsx"), "areas\nFR");

        String checksum = Utils.calculateFlowbasedFilesChecksum(dir);

        assertNotNull(checksum);
        assertTrue(checksum.length() > 0);
    }

    @Test
    void calculateFlowbasedFilesChecksum_returnsDifferentChecksumForDifferentContent(@TempDir Path testDir) throws IOException {
        Path dir1 = testDir.resolve("flowbased1");
        Path dir2 = testDir.resolve("flowbased2");
        Files.createDirectories(dir1);
        Files.createDirectories(dir2);

        Files.writeString(dir1.resolve("Flowbased_nodes_links.xlsx"), "node1,link1");
        Files.writeString(dir1.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(dir1.resolve("areas_necessary.xlsx"), "areas\nFR");
        
        Files.writeString(dir2.resolve("Flowbased_nodes_links.xlsx"), "node2,link1");
        Files.writeString(dir2.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(dir2.resolve("areas_necessary.xlsx"), "areas\nFR");

        String checksum1 = Utils.calculateFlowbasedFilesChecksum(dir1);
        String checksum2 = Utils.calculateFlowbasedFilesChecksum(dir2);

        assertNotEquals(checksum1, checksum2);
    }

    @Test
    void calculateFlowbasedFilesChecksum_throwsTechnicalExceptionWhenFileIsMissing(@TempDir Path testDir) throws IOException {
        Path dir = testDir.resolve("flowbased");
        Files.createDirectories(dir);

        Files.writeString(dir.resolve("correspondance_links_weights.csv"), "link1,0.5");
        Files.writeString(dir.resolve("Flowbased_nodes_links.xlsx"), "node1,link1");
        // Missing IdTypDays.csv

        assertThatThrownBy(() -> Utils.calculateFlowbasedFilesChecksum(dir))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("required file not found");
    }

    @Test
    void calculateFlowbasedFilesChecksum_throwsTechnicalExceptionWhenDirectoryIsNull() {
        assertThatThrownBy(() -> Utils.calculateFlowbasedFilesChecksum(null))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("directory path is null");
    }

    @Test
    void calculateFlowbasedFilesChecksum_throwsTechnicalExceptionWhenPathIsNotDirectory(@TempDir Path testDir) throws IOException {
        Path filePath = testDir.resolve("not_a_directory.txt");
        Files.writeString(filePath, "content");

        assertThatThrownBy(() -> Utils.calculateFlowbasedFilesChecksum(filePath))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("directory does not exist or is not a directory");
    }

    @Test
    void calculateFlowbasedFilesChecksum_isSame_WhenFilesHaveSameContentButDifferentOrder(@TempDir Path testDir) throws IOException {
        Path dir1 = testDir.resolve("flowbased1");
        Path dir2 = testDir.resolve("flowbased2");
        Files.createDirectories(dir1);
        Files.createDirectories(dir2);

        String content1 = "link1,0.5";
        String content2 = "node1,link1";
        String content3 = "1,2,Winter";

        Files.writeString(dir1.resolve("correspondance_links_weights.csv"), content1);
        Files.writeString(dir1.resolve("Flowbased_nodes_links.xlsx"), content2);
        Files.writeString(dir1.resolve("IdTypDays.csv"), content3);
        Files.writeString(dir1.resolve("areas_necessary.xlsx"), "areas\nFR");

        Files.writeString(dir2.resolve("correspondance_links_weights.csv"), content1);
        Files.writeString(dir2.resolve("Flowbased_nodes_links.xlsx"), content2);
        Files.writeString(dir2.resolve("IdTypDays.csv"), content3);
        Files.writeString(dir2.resolve("areas_necessary.xlsx"), "areas\nFR");

        String checksum1 = Utils.calculateFlowbasedFilesChecksum(dir1);
        String checksum2 = Utils.calculateFlowbasedFilesChecksum(dir2);

        assertEquals(checksum1, checksum2);
    }

    @Test
    void calculateFlowbasedFilesChecksum_changesWhenAreasNecessaryChanges(@TempDir Path testDir) throws IOException {
        Path dir1 = testDir.resolve("flowbased1");
        Path dir2 = testDir.resolve("flowbased2");
        Files.createDirectories(dir1);
        Files.createDirectories(dir2);

        for (Path dir : List.of(dir1, dir2)) {
            Files.writeString(dir.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
            Files.writeString(dir.resolve("IdTypDays.csv"), "1,2,Winter");
        }
        Files.writeString(dir1.resolve("areas_necessary.xlsx"), "areas\nFR");
        Files.writeString(dir2.resolve("areas_necessary.xlsx"), "areas\nNL");

        assertNotEquals(Utils.calculateFlowbasedFilesChecksum(dir1), Utils.calculateFlowbasedFilesChecksum(dir2));
    }

    @Test
    void calculateFlowbasedFilesChecksum_tracksOptionalRestrictionsLifecycle(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
        Files.writeString(directory.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(directory.resolve("areas_necessary.xlsx"), "areas\nFR");
        String withoutRestrictions = Utils.calculateFlowbasedFilesChecksum(directory);
        var previousDigest = java.security.MessageDigest.getInstance("SHA-256");
        for (String name : List.of("Flowbased_nodes_links.xlsx", "IdTypDays.csv", "areas_necessary.xlsx")) {
            previousDigest.update(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            previousDigest.update(Files.readAllBytes(directory.resolve(name)));
        }
        assertEquals(java.util.HexFormat.of().formatHex(previousDigest.digest()), withoutRestrictions);

        Path restrictions = Files.createDirectory(directory.resolve("restriction_ahc"))
                .resolve("contrainte_restriction_ahc.xlsx");
        Files.writeString(restrictions, "first workbook content");
        String firstImport = Utils.calculateFlowbasedFilesChecksum(directory);
        assertNotEquals(withoutRestrictions, firstImport);
        assertEquals(firstImport, Utils.calculateFlowbasedFilesChecksum(directory));

        Files.writeString(restrictions, "changed workbook content");
        assertNotEquals(firstImport, Utils.calculateFlowbasedFilesChecksum(directory));

        Files.delete(restrictions);
        assertEquals(withoutRestrictions, Utils.calculateFlowbasedFilesChecksum(directory));
    }

    @Test
    void calculateFlowbasedFilesChecksum_preservesWorkbookOnlyChecksumCompatibility(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
        Files.writeString(directory.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(directory.resolve("areas_necessary.xlsx"), "areas\nFR");
        String workbookContents = "workbook content";
        Files.createDirectories(directory.resolve("restriction_ahc"));
        Files.writeString(directory.resolve("restriction_ahc/contrainte_restriction_ahc.xlsx"), workbookContents);

        var legacyDigest = java.security.MessageDigest.getInstance("SHA-256");
        for (String name : List.of("Flowbased_nodes_links.xlsx", "IdTypDays.csv", "areas_necessary.xlsx")) {
            legacyDigest.update(name.getBytes(StandardCharsets.UTF_8));
            legacyDigest.update(Files.readAllBytes(directory.resolve(name)));
        }
        legacyDigest.update("restriction_ahc/contrainte_restriction_ahc.xlsx".getBytes(StandardCharsets.UTF_8));
        legacyDigest.update(workbookContents.getBytes(StandardCharsets.UTF_8));

        assertEquals(java.util.HexFormat.of().formatHex(legacyDigest.digest()),
                Utils.calculateFlowbasedFilesChecksum(directory));
    }

    @Test
    void calculateFlowbasedFilesChecksum_tracksNestedRestrictionFileLifecycle(@TempDir Path directory) throws IOException {
        Files.writeString(directory.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
        Files.writeString(directory.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(directory.resolve("areas_necessary.xlsx"), "areas\nFR");
        Path restrictions = Files.createDirectories(directory.resolve("restriction_ahc/ts"));
        String withoutRestrictions = Utils.calculateFlowbasedFilesChecksum(directory);

        Path series = Files.writeString(restrictions.resolve("series.txt"), "initial series");
        String first = Utils.calculateFlowbasedFilesChecksum(directory);
        assertNotEquals(withoutRestrictions, first);
        assertEquals(first, Utils.calculateFlowbasedFilesChecksum(directory));

        Files.writeString(series, "changed series");
        String changed = Utils.calculateFlowbasedFilesChecksum(directory);
        assertNotEquals(first, changed);

        Path added = Files.writeString(restrictions.resolve("added.txt"), "additional series");
        String withAddedFile = Utils.calculateFlowbasedFilesChecksum(directory);
        assertNotEquals(changed, withAddedFile);

        Path renamed = restrictions.resolve("renamed.txt");
        Files.move(added, renamed);
        String withRenamedFile = Utils.calculateFlowbasedFilesChecksum(directory);
        assertNotEquals(withAddedFile, withRenamedFile);

        Files.delete(renamed);
        assertNotEquals(withRenamedFile, Utils.calculateFlowbasedFilesChecksum(directory));
    }

    @Test
    void calculateFlowbasedFilesChecksum_sortsNestedRestrictionPathsIndependentlyOfCreationOrder(@TempDir Path directory) throws IOException {
        Path first = Files.createDirectory(directory.resolve("first"));
        Path second = Files.createDirectory(directory.resolve("second"));
        for (Path trajectory : List.of(first, second)) {
            Files.writeString(trajectory.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
            Files.writeString(trajectory.resolve("IdTypDays.csv"), "1,2,Winter");
            Files.writeString(trajectory.resolve("areas_necessary.xlsx"), "areas\nFR");
        }

        Path firstRestrictions = Files.createDirectories(first.resolve("restriction_ahc/ts"));
        Files.writeString(firstRestrictions.resolve("z.txt"), "last");
        Files.writeString(firstRestrictions.resolve("a.txt"), "first");
        Path secondRestrictions = Files.createDirectories(second.resolve("restriction_ahc/ts"));
        Files.writeString(secondRestrictions.resolve("a.txt"), "first");
        Files.writeString(secondRestrictions.resolve("z.txt"), "last");

        assertEquals(Utils.calculateFlowbasedFilesChecksum(first), Utils.calculateFlowbasedFilesChecksum(second));
    }

    @Test
    void calculateFlowbasedFilesChecksum_emptyRestrictionsFolderDoesNotChangeChecksum(@TempDir Path directory) throws IOException {
        Files.writeString(directory.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
        Files.writeString(directory.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(directory.resolve("areas_necessary.xlsx"), "areas\nFR");
        String withoutRestrictions = Utils.calculateFlowbasedFilesChecksum(directory);

        Files.createDirectory(directory.resolve("restriction_ahc"));

        assertEquals(withoutRestrictions, Utils.calculateFlowbasedFilesChecksum(directory));
    }

    @Test
    void calculateFlowbasedFilesChecksum_rejectsEscapingSymlinkInNestedRestrictions(@TempDir Path directory) throws IOException {
        Path trajectory = Files.createDirectory(directory.resolve("trajectory"));
        Files.writeString(trajectory.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
        Files.writeString(trajectory.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(trajectory.resolve("areas_necessary.xlsx"), "areas\nFR");
        Path nested = Files.createDirectories(trajectory.resolve("restriction_ahc/ts"));
        Path outside = Files.writeString(directory.resolve("outside.txt"), "outside");
        Files.createSymbolicLink(nested.resolve("outside.txt"), outside);

        assertThatThrownBy(() -> Utils.calculateFlowbasedFilesChecksum(trajectory))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("outside of the allowed directory");
    }

    @Test
    void calculateFlowbasedFilesChecksum_rejectsEscapingDirectorySymlinkInRestrictions(@TempDir Path directory) throws IOException {
        Path trajectory = Files.createDirectory(directory.resolve("trajectory"));
        Files.writeString(trajectory.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
        Files.writeString(trajectory.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(trajectory.resolve("areas_necessary.xlsx"), "areas\nFR");
        Path restrictions = Files.createDirectory(trajectory.resolve("restriction_ahc"));
        Path outside = Files.createDirectory(directory.resolve("outside"));
        Files.writeString(outside.resolve("file.txt"), "outside");
        Files.createSymbolicLink(restrictions.resolve("linked"), outside);

        assertThatThrownBy(() -> Utils.calculateFlowbasedFilesChecksum(trajectory))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("outside of the allowed directory");
    }

    @Test
    void calculateFlowbasedFilesChecksum_rejectsDirectorySymlinkInRestrictions(@TempDir Path directory) throws IOException {
        Path trajectory = Files.createDirectory(directory.resolve("trajectory"));
        Files.writeString(trajectory.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
        Files.writeString(trajectory.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(trajectory.resolve("areas_necessary.xlsx"), "areas\nFR");
        Path restrictions = Files.createDirectory(trajectory.resolve("restriction_ahc"));
        Path targetDirectory = Files.createDirectory(trajectory.resolve("other"));
        Files.writeString(targetDirectory.resolve("hidden.txt"), "hidden");
        Files.createSymbolicLink(restrictions.resolve("linked"), targetDirectory);

        assertThatThrownBy(() -> Utils.calculateFlowbasedFilesChecksum(trajectory))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("directory symbolic links are not allowed");
    }

    @Test
    void calculateFlowbasedFilesChecksum_rejectsEscapingRestrictionsSymlink(@TempDir Path directory) throws IOException {
        Path trajectory = Files.createDirectory(directory.resolve("trajectory"));
        Files.writeString(trajectory.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
        Files.writeString(trajectory.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(trajectory.resolve("areas_necessary.xlsx"), "areas\nFR");
        Path restrictionsDirectory = Files.createDirectory(trajectory.resolve("restriction_ahc"));
        Path outside = Files.writeString(directory.resolve("outside.xlsx"), "outside");
        Files.createSymbolicLink(restrictionsDirectory.resolve("contrainte_restriction_ahc.xlsx"), outside);

        assertThatThrownBy(() -> Utils.calculateFlowbasedFilesChecksum(trajectory))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("outside of the allowed directory");
    }

    @Test
    void calculateDirectoryChecksumWithSpecificSheets_returnsSameChecksumForSameContent(@TempDir Path testDir) throws IOException {
        Path dir = testDir.resolve("p2g");
        Files.createDirectories(dir);

        Path capFile = dir.resolve("p2g_P2G_capacity.xlsx");
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet pSheet = wb.createSheet("parameters");
            Row r0 = pSheet.createRow(0);
            r0.createCell(0).setCellValue("FC_electrolyseur");
            Sheet hSheet = wb.createSheet("2025-2026");
            Row hr0 = hSheet.createRow(0);
            hr0.createCell(0).setCellValue("area");
            try (var out = Files.newOutputStream(capFile)) {
                wb.write(out);
            }
        }

        Path costsFile = dir.resolve("p2g_P2G_costs.xlsx");
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet cSheet = wb.createSheet("costs");
            Row r0 = cSheet.createRow(0);
            r0.createCell(0).setCellValue("type P2G");
            try (var out = Files.newOutputStream(costsFile)) {
                wb.write(out);
            }
        }

        Map<String, List<String>> filesWithSheets = Map.of(
                "p2g_P2G_capacity.xlsx", List.of("parameters", "2025-2026"),
                "p2g_P2G_costs.xlsx", List.of("costs")
        );

        String checksum1 = Utils.calculateDirectoryChecksumWithSpecificSheets(dir, filesWithSheets);
        String checksum2 = Utils.calculateDirectoryChecksumWithSpecificSheets(dir, filesWithSheets);

        assertNotNull(checksum1);
        assertEquals(checksum1, checksum2);
    }

    @Test
    void calculateDirectoryChecksumWithSpecificSheets_returnsDifferentChecksumForDifferentSheetContent(@TempDir Path testDir) throws IOException {
        Path dir1 = testDir.resolve("p2g1");
        Path dir2 = testDir.resolve("p2g2");
        Files.createDirectories(dir1);
        Files.createDirectories(dir2);

        // Create p2g1_P2G_costs.xlsx
        Path costsFile1 = dir1.resolve("p2g1_P2G_costs.xlsx");
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet cSheet = wb.createSheet("costs");
            Row r0 = cSheet.createRow(0);
            r0.createCell(0).setCellValue("type P2G");
            try (var out = Files.newOutputStream(costsFile1)) {
                wb.write(out);
            }
        }

        // Create p2g2_P2G_costs.xlsx
        Path costsFile2 = dir2.resolve("p2g2_P2G_costs.xlsx");
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet cSheet = wb.createSheet("costs");
            Row r0 = cSheet.createRow(0);
            r0.createCell(0).setCellValue("type P2G");
            try (var out = Files.newOutputStream(costsFile2)) {
                wb.write(out);
            }
        }

        try (Workbook wb = new XSSFWorkbook()) {
            Sheet pSheet = wb.createSheet("parameters");
            pSheet.createRow(0).createCell(0).setCellValue("Val1");
            wb.createSheet("2025-2026");
            try (var out = Files.newOutputStream(dir1.resolve("p2g1_P2G_capacity.xlsx"))) {
                wb.write(out);
            }
        }

        try (Workbook wb = new XSSFWorkbook()) {
            Sheet pSheet = wb.createSheet("parameters");
            pSheet.createRow(0).createCell(0).setCellValue("Val2");
            wb.createSheet("2025-2026");
            try (var out = Files.newOutputStream(dir2.resolve("p2g2_P2G_capacity.xlsx"))) {
                wb.write(out);
            }
        }

        Map<String, List<String>> filesWithSheets1 = Map.of(
                "p2g1_P2G_capacity.xlsx", List.of("parameters", "2025-2026"),
                "p2g1_P2G_costs.xlsx", List.of("costs")
        );

        Map<String, List<String>> filesWithSheets2 = Map.of(
                "p2g2_P2G_capacity.xlsx", List.of("parameters", "2025-2026"),
                "p2g2_P2G_costs.xlsx", List.of("costs")
        );

        String checksum1 = Utils.calculateDirectoryChecksumWithSpecificSheets(dir1, filesWithSheets1);
        String checksum2 = Utils.calculateDirectoryChecksumWithSpecificSheets(dir2, filesWithSheets2);

        assertNotEquals(checksum1, checksum2);
    }

    @Test
    void calculateDirectoryChecksumWithSpecificSheets_ignoresUnspecifiedSheetsModifications(@TempDir Path testDir) throws IOException {
        Path dir = testDir.resolve("p2g");
        Files.createDirectories(dir);

        // Same parameters and 2025-2026 sheets
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet pSheet = wb.createSheet("parameters");
            pSheet.createRow(0).createCell(0).setCellValue("ValSame");
            wb.createSheet("2025-2026");
            Sheet other = wb.createSheet("other_sheet");
            other.createRow(0).createCell(0).setCellValue("Extra1");
            try (var out = Files.newOutputStream(dir.resolve("p2g_P2G_capacity.xlsx"))) {
                wb.write(out);
            }
        }

        Map<String, List<String>> filesWithSheets = Map.of(
                "p2g_P2G_capacity.xlsx", List.of("parameters", "2025-2026")
        );

        String checksum1 = Utils.calculateDirectoryChecksumWithSpecificSheets(dir, filesWithSheets);
        
        // Now modify the unspecified sheet (other_sheet)
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet pSheet = wb.createSheet("parameters");
            pSheet.createRow(0).createCell(0).setCellValue("ValSame");
            wb.createSheet("2025-2026");
            Sheet other = wb.createSheet("other_sheet");
            other.createRow(0).createCell(0).setCellValue("Extra2");  // Different value
            try (var out = Files.newOutputStream(dir.resolve("p2g_P2G_capacity.xlsx"))) {
                wb.write(out);
            }
        }
        
        String checksum2 = Utils.calculateDirectoryChecksumWithSpecificSheets(dir, filesWithSheets);

        assertEquals(checksum1, checksum2);
    }

    @Test
    void calculateDirectoryChecksumWithSpecificSheets_hashesWholeFileWhenNoSheetsSpecified(@TempDir Path testDir) throws IOException {
        Path dir = testDir.resolve("files");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("data.csv"), "col1,col2\n1,2");

        Map<String, List<String>> filesWithSheets = Map.of(
                "data.csv", Collections.emptyList()
        );

        String checksum = Utils.calculateDirectoryChecksumWithSpecificSheets(dir, filesWithSheets);
        assertNotNull(checksum);
        assertFalse(checksum.isEmpty());
    }

    @Test
    void calculateDirectoryChecksumWithSpecificSheets_throwsTechnicalExceptionWhenDirectoryIsNull() {
        assertThatThrownBy(() -> Utils.calculateDirectoryChecksumWithSpecificSheets(null, Map.of("file.xlsx", List.of("Sheet1"))))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("directory path is null");
    }

    @Test
    void calculateDirectoryChecksumWithSpecificSheets_throwsTechnicalExceptionWhenPathIsNotDirectory(@TempDir Path testDir) throws IOException {
        Path file = testDir.resolve("test.txt");
        Files.writeString(file, "test");
        assertThatThrownBy(() -> Utils.calculateDirectoryChecksumWithSpecificSheets(file, Map.of("file.xlsx", List.of("Sheet1"))))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("directory does not exist or is not a directory");
    }

    @Test
    void calculateDirectoryChecksumWithSpecificSheets_throwsTechnicalExceptionWhenMapIsNull(@TempDir Path testDir) {
        assertThatThrownBy(() -> Utils.calculateDirectoryChecksumWithSpecificSheets(testDir, null))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("files map is null or empty");
    }

    @Test
    void calculateDirectoryChecksumWithSpecificSheets_throwsTechnicalExceptionWhenMapIsEmpty(@TempDir Path testDir) {
        assertThatThrownBy(() -> Utils.calculateDirectoryChecksumWithSpecificSheets(testDir, Collections.emptyMap()))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("files map is null or empty");
    }

    @Test
    void calculateDirectoryChecksumWithSpecificSheets_throwsTechnicalExceptionWhenFileIsMissing(@TempDir Path testDir) {
        Map<String, List<String>> filesWithSheets = Map.of(
                "missing.xlsx", List.of("Sheet1")
        );

        assertThatThrownBy(() -> Utils.calculateDirectoryChecksumWithSpecificSheets(testDir, filesWithSheets))
                .isInstanceOf(TechnicalException.class)
                .hasMessageContaining("required file not found");
    }

    @Test
    void calculateDirectoryChecksumWithSpecificSheets_throwsTechnicalExceptionWhenRequiredSheetIsMissing(@TempDir Path testDir) throws IOException {
        Path file = testDir.resolve("file.xlsx");
        try (Workbook wb = new XSSFWorkbook()) {
            wb.createSheet("ExistingSheet");
            try (var out = Files.newOutputStream(file)) {
                wb.write(out);
            }
        }

        Map<String, List<String>> filesWithSheets = Map.of(
                "file.xlsx", List.of("MissingSheet")
        );

        assertThatThrownBy(() -> Utils.calculateDirectoryChecksumWithSpecificSheets(testDir, filesWithSheets))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("{0} tab does not exist in the {1} trajectory {2}");
    }

    @Test
    void getFileChecksum_throwsTechnicalExceptionWhenFileNotFound() {
        String missing = tempDir.resolve("missing.xlsx").toString();
        assertThrows(TechnicalException.class, () -> Utils.getFileChecksum(missing));
    }

    @Test
    void getFileNameWithoutExtensionAndWithoutPrefix_throwsTechnicalExceptionWhenBlank() {
        String type = TrajectoryType.AREA.name();
        assertThrows(TechnicalException.class, () -> Utils.getFileNameWithoutExtensionAndWithoutPrefix("  ", type));
    }

    @Test
    void checkIfHorizonExist_throwsTechnicalExceptionWhenFileNotFound() {
        Path missing = tempDir.resolve("missing.xlsx");
        String type = TrajectoryType.AREA.name();
        assertThrows(TechnicalException.class, () -> Utils.checkIfHorizonExist(missing, "2030-2031", type));
    }

    @Test
    void throwTechnicalException_throwsTechnicalException() {
        IOException cause = new IOException("boom");
        assertThrows(TechnicalException.class, () -> Utils.throwTechnicalException(cause));
    }

    @Test
    void findHorizonSheetOrThrow_throwsBusinessExceptionWhenSheetMissing() {
        Workbook workbook = mock(Workbook.class);
        assertThrows(BusinessException.class, () -> Utils.findHorizonSheetOrThrow(workbook, "2030-2031"));
    }

    @Test
    void findChildDirectoryIgnoreCase_throwsBusinessExceptionWhenDirectoryNotFound() {
        assertThrows(BusinessException.class, () -> Utils.findChildDirectoryIgnoreCase(tempDir, "missing"));
    }

    @Test
    void throwAlreadyProcessedFileException_throwsBusinessException() {
        Path path = Path.of("file.xlsx");
        assertThrows(BusinessException.class, () -> Utils.throwAlreadyProcessedFileException(path));
    }

    @Test
    void validateTrajectoryAreasPresence_throwsBusinessExceptionWhenNoAreaInFile() {
        List<String> studyAreas = List.of("FR");
        List<String> fileAreas = List.of("BE");
        assertThrows(BusinessException.class, () -> Utils.validateTrajectoryAreasPresence(studyAreas, fileAreas, TrajectoryType.RES_CAPACITY, "trajectory"));
    }

    @Test
    void validateSelectedAreaPresence_throwsBusinessExceptionWhenAreaNotInFile() {
        List<String> fileAreas = List.of("FR");
        assertThrows(BusinessException.class, () -> Utils.validateSelectedAreaPresence("BE", fileAreas, TrajectoryType.RES_CAPACITY, "trajectory"));
    }

    @Test
    void validateSelectedOthersAreaPresence_throwsBusinessExceptionWhenAreaNotInFile() {
        List<String> areasToCompare = List.of("BE");
        List<String> fileAreas = List.of("FR");
        assertThrows(BusinessException.class, () -> Utils.validateSelectedOthersAreaPresence(areasToCompare, fileAreas, TrajectoryType.RES_CAPACITY, "trajectory"));
    }

    @Test
    void findFilesFromDepthWithPrefix_throwsBusinessExceptionWhenDirectoryIsNull() {
        assertThrows(BusinessException.class, () -> Utils.findFilesFromDepthWithPrefix(null, "prefix", 1, null));
    }

    @Test
    void validateInvalidCombos_throwsBusinessExceptionWhenCombosNotEmpty() {
        Set<String> invalidCombos = Set.of("n1/g1");
        assertThrows(BusinessException.class, () -> Utils.validateInvalidCombos(invalidCombos, "trajectory", TrajectoryType.RES_CAPACITY));
    }

    @Test
    void validateEmptyRows_throwsBusinessExceptionWhenAllRowsEmpty() {
        assertThrows(BusinessException.class, () -> Utils.validateEmptyRows(true, TrajectoryType.RES_CAPACITY, "trajectory"));
    }

    @Test
    void validateDataPresence_throwsBusinessExceptionWhenOnlyHeader() {
        assertThrows(BusinessException.class, () -> Utils.validateDataPresence(true, "file.xlsx", "2030-2031"));
    }

    @Test
    void validateAndResolveTrajectoryPath_throwsBusinessExceptionWhenPathTraversal() {
        assertThrows(BusinessException.class, () -> Utils.validateAndResolveTrajectoryPath(tempDir, "../outside.xlsx"));
    }

    @Test
    void buildTrajectoryPath_throwsBusinessExceptionWhenConfigIsIncomplete() {
        assertThrows(BusinessException.class, () -> Utils.buildTrajectoryPath(null, "traj", "type", "file"));
    }

    @Test
    void computeChecksumByType_throwsTechnicalException_whenSheetMissing_forDsr() throws IOException {
        Path file = workbookFile("dsr.xlsx", "other");
        assertThrows(TechnicalException.class, () -> Utils.computeChecksumByType(file, TrajectoryType.DSR, "2030-2031", "FR"));
    }

    @Test
    void computeChecksumByType_throwsTechnicalException_whenHorizonSheetMissing_forLink() throws IOException {
        Path file = workbookFile("links.xlsx", "other", "parameters");
        assertThrows(TechnicalException.class, () -> Utils.computeChecksumByType(file, TrajectoryType.LINK, "2030-2031", null));
    }

    @Test
    void computeChecksumByType_throwsTechnicalException_whenParametersSheetMissing_forLink() throws IOException {
        Path file = workbookFile("links.xlsx", "2030-2031");
        assertThrows(TechnicalException.class, () -> Utils.computeChecksumByType(file, TrajectoryType.LINK, "2030-2031", null));
    }

    @Test
    void computeChecksumByType_throwsTechnicalException_whenHorizonColumnMissing_forLink() throws IOException {
        Path file = workbookFile("links.xlsx", "2030-2031", "parameters");
        assertThrows(TechnicalException.class, () -> Utils.computeChecksumByType(file, TrajectoryType.LINK, "2030-2031", null));
    }

    @Test
    void calculateDirectoryChecksumWithSpecificSheets_throwsTechnicalExceptionWhenFileResolvesOutsideDirectory() throws IOException {
        Path base = Files.createDirectory(tempDir.resolve("base"));
        Path outside = Files.writeString(tempDir.resolve("outside.xlsx"), "outside");
        Files.createSymbolicLink(base.resolve("file.xlsx"), outside);
        Map<String, List<String>> filesWithSheets = Map.of("file.xlsx", List.of());
        assertThrows(TechnicalException.class, () -> Utils.calculateDirectoryChecksumWithSpecificSheets(base, filesWithSheets));
    }

    @Test
    void calculateFlowbasedFilesChecksum_throwsTechnicalExceptionWhenRequiredFileResolvesOutside() throws IOException {
        Path trajectory = flowbasedTrajectory();
        Path outside = Files.writeString(tempDir.resolve("outside.xlsx"), "outside");
        Path link = trajectory.resolve("Flowbased_nodes_links.xlsx");
        Files.delete(link);
        Files.createSymbolicLink(link, outside);
        assertThrows(TechnicalException.class, () -> Utils.calculateFlowbasedFilesChecksum(trajectory));
    }

    @Test
    void calculateFlowbasedFilesChecksum_throwsTechnicalExceptionWhenRestrictionsDirectoryResolvesOutside() throws IOException {
        Path trajectory = flowbasedTrajectory();
        Path outside = Files.createDirectory(tempDir.resolve("outside"));
        Files.createSymbolicLink(trajectory.resolve("restriction_ahc"), outside);
        assertThrows(TechnicalException.class, () -> Utils.calculateFlowbasedFilesChecksum(trajectory));
    }

    @Test
    void calculateFlowbasedFilesChecksum_throwsTechnicalExceptionWhenRestrictionsDirectoryIsSymlink() throws IOException {
        Path trajectory = flowbasedTrajectory();
        Path other = Files.createDirectory(trajectory.resolve("other"));
        Files.createSymbolicLink(trajectory.resolve("restriction_ahc"), other);
        assertThrows(TechnicalException.class, () -> Utils.calculateFlowbasedFilesChecksum(trajectory));
    }

    private Path workbookFile(String name, String... sheets) throws IOException {
        Path file = tempDir.resolve(name);
        try (var wb = new XSSFWorkbook(); var out = Files.newOutputStream(file)) {
            for (String sheet : sheets) {
                wb.createSheet(sheet).createRow(0).createCell(0).setCellValue("Param");
            }
            wb.write(out);
        }
        return file;
    }

    private Path flowbasedTrajectory() throws IOException {
        Path trajectory = Files.createDirectory(tempDir.resolve("trajectory"));
        Files.writeString(trajectory.resolve("Flowbased_nodes_links.xlsx"), "nodes and links");
        Files.writeString(trajectory.resolve("IdTypDays.csv"), "1,2,Winter");
        Files.writeString(trajectory.resolve("areas_necessary.xlsx"), "areas\nFR");
        return trajectory;
    }
}