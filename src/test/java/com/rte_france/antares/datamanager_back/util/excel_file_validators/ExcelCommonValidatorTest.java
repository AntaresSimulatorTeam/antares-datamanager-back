package com.rte_france.antares.datamanager_back.util.excel_file_validators;

import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.util.CreateExcelTestUtil;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.ExcelFileType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

class ExcelCommonValidatorTest {

    @TempDir
    Path tempDir;

    @Test
    void checkNumericDataCMorMR_ShouldHandleSemicolonWithCommaDecimal() throws IOException {
        Path csvFile = tempDir.resolve("test_semicolon_valid.csv");
        Files.write(csvFile, List.of(
                "DATE_HEURE;HEURE;Cluster1;Cluster2",
                "2024-01-01;01:00;10,5;20,0"
        ));

        assertDoesNotThrow(() -> ExcelCommonValidator.checkNumericDataCMorMR(csvFile, "traj1", "CM"));
    }

    @Test
    void checkNumericDataCMorMR_ShouldHandleCommaDelimiterWithDotDecimal() throws IOException {
        Path csvFile = tempDir.resolve("test_comma_valid.csv");
        Files.write(csvFile, List.of(
                "DATE_HEURE,HEURE,Cluster1,Cluster2",
                "2024-01-01,01:00,10.5,20.0"
        ));

        assertDoesNotThrow(() -> ExcelCommonValidator.checkNumericDataCMorMR(csvFile, "traj1", "CM"));
    }

    @Test
    void checkNumericDataCMorMR_ShouldCorrectlyParseSemicolonWithCommaDecimal() throws IOException {
        Path csvFile = tempDir.resolve("test_semicolon_numeric_fail.csv");
        Files.write(csvFile, List.of(
                "DATE_HEURE;HEURE;Cluster1;Cluster2",
                "2024-01-01;01:00;10,5;NOT_A_NUMBER"
        ));

        // If the semicolon is correctly detected, it should identify "NOT_A_NUMBER" as invalid.
        assertThrows(BusinessException.class, () -> ExcelCommonValidator.checkNumericDataCMorMR(csvFile, "traj1", "CM"));
    }

    @Test
    void checkNumericDataCMorMR_ShouldThrowForUnknownFileType() throws IOException {
        Path csvFile = tempDir.resolve("test_unknown_type.csv");
        Files.write(csvFile, List.of("DATE_HEURE,HEURE,Cluster1"));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> ExcelCommonValidator.checkNumericDataCMorMR(csvFile, "traj1", "UNKNOWN")
        );

        assertTrue(exception.getMessage().contains("Unknown file type"));
    }

    @Test
    void checkNumericDataCMorMR_ShouldThrowWhenHeaderIsMissing() throws IOException {
        Path csvFile = tempDir.resolve("test_missing_header.csv");
        Files.write(csvFile, List.of());

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> ExcelCommonValidator.checkNumericDataCMorMR(csvFile, "traj1", "MR")
        );

        assertTrue(exception.getMessage().contains("Missing header row"));
    }

    @Test
    void checkNumericDataCMorMR_ShouldAllowBlankValues() throws IOException {
        Path csvFile = tempDir.resolve("test_blank_values.csv");
        Files.write(csvFile, List.of(
                "DATE_HEURE,HEURE,Cluster1,Cluster2",
                "2024-01-01,01:00,,20.0",
                "2024-01-01,02:00,10.5,"
        ));

        assertDoesNotThrow(() -> ExcelCommonValidator.checkNumericDataCMorMR(csvFile, "traj1", "MR"));
    }

    @Test
    void checkNumericDataCMorMR_ShouldIgnoreRowsAfter8760() throws IOException {
        Path csvFile = tempDir.resolve("test_rows_limit.csv");
        List<String> lines = new java.util.ArrayList<>();
        lines.add("DATE_HEURE,HEURE,Cluster1");
        for (int i = 1; i <= 8760; i++) {
            lines.add("2024-01-01,01:00,10.0");
        }
        lines.add("2024-01-01,01:00,NOT_A_NUMBER");
        Files.write(csvFile, lines);

        assertDoesNotThrow(() -> ExcelCommonValidator.checkNumericDataCMorMR(csvFile, "traj1", "CM"));
    }

    @Test
    void checkIfColumnsAreValid_ShouldAllowEmptyDistrictForArea() throws IOException {
        Path excelFile = CreateExcelTestUtil.createExcelFile(
                tempDir,
                "area_empty_district.xlsx",
                "2035-2036",
                List.of("areas", "district", "spilled energy cost", "unsupplied energy cost", "x", "y", "r", "g", "b"),
                List.of(List.of("Area1", "", 100.0, 200.0, 1, 2, 3, 4, 5))
        );

        assertDoesNotThrow(() ->
                ExcelCommonValidator.checkIfColumnsAreValid(
                        excelFile,
                        ExcelFileType.AREAS,
                        "2035-2036",
                        TrajectoryType.AREA.name()
                )
        );
    }

    @Test
    void checkIfColumnsAreValid_ShouldThrowEmptyValuesForLinkWhenNonHvdcCellIsEmpty() throws IOException {
        Path excelFile = CreateExcelTestUtil.createExcelFile(
                tempDir,
                "link_empty_non_hvdc.xlsx",
                "2035-2036",
                List.of("Name", "Winter_HP_Direct_MW", "Winter_HP_Indirect_MW",
                        "Winter_HC_Direct_MW", "Winter_HC_Indirect_MW",
                        "Summer_HP_Direct_MW", "Summer_HP_Indirect_MW",
                        "Summer_HC_Direct_MW", "Summer_HC_Indirect_MW",
                        "Flowbased_perimeter", "HVDC_MW_Direct", "HVDC_MW_Indirect",
                        "HVDC_nb_direct", "HVDC_nb_indirect", "HVDC_FO_Rate_direct", "HVDC_FO_Rate_indirect"),
                List.of(List.of("AT-FR", "", 200, 150, 175, 300, 400, 250, 275, true, 50.0, 25.0, 2, 1, 1, 1))
        );

        BusinessException exception = assertThrows(BusinessException.class, () ->
                ExcelCommonValidator.checkIfColumnsAreValid(
                        excelFile,
                        ExcelFileType.LINKS,
                        "2035-2036",
                        TrajectoryType.LINK.name()
                )
        );

        assertEquals("Empty values found for {0}(s): {1} for horizon {2} in {3} trajectory", exception.getMessage());
        assertIterableEquals(List.of("link", "AT-FR", "2035-2036", "LINK"), exception.getErrorMessageArguments());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
    }

    @Test
    void checkIfColumnsAreValid_ShouldThrowHvdcSpecificErrorForLinkWhenHvdcCellIsEmpty() throws IOException {
        Path excelFile = CreateExcelTestUtil.createExcelFile(
                tempDir,
                "link_empty_hvdc.xlsx",
                "2035-2036",
                List.of("Name", "Winter_HP_Direct_MW", "Winter_HP_Indirect_MW",
                        "Winter_HC_Direct_MW", "Winter_HC_Indirect_MW",
                        "Summer_HP_Direct_MW", "Summer_HP_Indirect_MW",
                        "Summer_HC_Direct_MW", "Summer_HC_Indirect_MW",
                        "Flowbased_perimeter", "HVDC_MW_Direct", "HVDC_MW_Indirect",
                        "HVDC_nb_direct", "HVDC_nb_indirect", "HVDC_FO_Rate_direct", "HVDC_FO_Rate_indirect"),
                List.of(List.of("AT-FR", 100, 200, 150, 175, 300, 400, 250, 275, true, "", 25.0, 2, 1, 1, 1))
        );

        BusinessException exception = assertThrows(BusinessException.class, () ->
                ExcelCommonValidator.checkIfColumnsAreValid(
                        excelFile,
                        ExcelFileType.LINKS,
                        "2035-2036",
                        TrajectoryType.LINK.name()
                )
        );

        assertEquals("Missing values in HVDC values for links {0} in {1} trajectory", exception.getMessage());
        assertIterableEquals(List.of("AT-FR", "link_empty_hvdc.xlsx"), exception.getErrorMessageArguments());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
    }

}
