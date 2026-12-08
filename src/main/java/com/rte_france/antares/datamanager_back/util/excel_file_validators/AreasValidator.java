package com.rte_france.antares.datamanager_back.util.excel_file_validators;

import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.AreaColumns;
import org.apache.poi.ss.usermodel.*;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.IntStream;

import static com.rte_france.antares.datamanager_back.util.excel_file_validators.ExcelCommonValidator.*;


public class AreasValidator {
    private static final String ERROR_SHEET_NOT_FOUND_IN_FILE = "Sheet {0} not found in file: {1}";
    private static final String ERROR_READING_FILE_DOUBLE_SPACE = "Error reading file:  {0}";
    private static final String ERROR_DUPLICATE_VALUE_FOR_TRAJECTORY = "Duplicate value for {0}(s): {1} for {2} trajectory";
    private static final String ERROR_WAITING_FOR_NUMERIC_VALUES_IN_COLUMNS = "Waiting for Numeric values in {0} columns for area(s) {1}";
    private static final String ERROR_WAITING_FOR_POSITIVE_NUMERIC_VALUES_IN_COLUMNS = "Waiting for positive Numeric values in {0} columns for area(s) {1}";
    private static final String ERROR_VALUE_TOO_LONG_IN_TRAJECTORY = "Value too long for {0}(s) : {1} in {2} trajectory";

    private static final int AREAS_MAX_LENGTH = 20;
    private static final int AREAS_ME_MAX_LENGTH = 60;
    private static final int DISTRICT_MAX_LENGTH = 100;

    private AreasValidator() {

    }

    public static void validateAreaColumns(Path path, String horizon, String trajectoryType) throws BusinessException {
        try (Workbook workbook = WorkbookFactory.create(Files.newInputStream(path))) {
            Sheet sheet = workbook.getSheet(horizon);
            if (sheet == null) {
                throw BusinessException.builder()
                        .message(ERROR_SHEET_NOT_FOUND_IN_FILE)
                        .errorMessageArguments(List.of(horizon, path.getFileName().toString()))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }

            checkColumnsRules(sheet, horizon, new ArrayList<>(), AreaColumns.getStringColumnNames(), AreaColumns.getNumericalColumnNames(), TrajectoryType.AREA.name());
            checkColumnValueLength(sheet, horizon, AreaColumns.AREAS.getDisplayName(), trajectoryType.equals(TrajectoryType.AREA_ME.name()) ? AREAS_ME_MAX_LENGTH : AREAS_MAX_LENGTH);
            checkColumnValueLength(sheet, horizon, AreaColumns.DISTRICT.getDisplayName(), DISTRICT_MAX_LENGTH);
            checkForDuplicateAreas(sheet, horizon);
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_READING_FILE_DOUBLE_SPACE)
                    .errorMessageArguments(List.of(path.getFileName().toString()))
                    .cause(e.getCause())
                    .build();
        }
    }


    /**
     * Two area names that differ only by case designate the same area, so they are duplicates (Antares cannot create both).
     */
    private static void checkForDuplicateAreas(Sheet sheet, String horizon) {
        int columnIndex = findColumnIndex(sheet, AreaColumns.AREAS.getDisplayName(), horizon, TrajectoryType.AREA.name());
        Map<AreaKey, String> firstSpellingByKey = new HashMap<>();
        Set<String> duplicates = new TreeSet<>();

        sheet.forEach(row -> Optional.ofNullable(row.getCell(columnIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL))
                .map(ExcelCommonValidator::getCellValue)
                .map(String::trim)
                .filter(areaName -> !areaName.isEmpty())
                .ifPresent(areaName -> {
                    String firstSpelling = firstSpellingByKey.putIfAbsent(AreaKey.of(areaName), areaName);
                    if (firstSpelling != null) {
                        duplicates.add(firstSpelling);
                        duplicates.add(areaName);
                    }
                }));

        if (!duplicates.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_DUPLICATE_VALUE_FOR_TRAJECTORY)
                    .errorMessageArguments(List.of(TrajectoryType.AREA.name().toLowerCase(), String.join(", ", duplicates), TrajectoryType.AREA.name()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private static void checkColumnsRules(Sheet sheet, String horizon, List<String> booleanColumns, List<String> stringColumns, List<String> numericalColumns, String trajectoryType) {
        checkBooleanColumns(sheet, horizon, booleanColumns, trajectoryType);
        checkNumericalColumns(sheet, horizon, numericalColumns, trajectoryType);
    }

    /**
     * Returns the area name as text, whether the cell is numeric, alphanumeric or alphabetic.
     * Returns an empty string for missing or blank cells.
     */
    private static String getAreaName(Row row) {
        Cell cell = row.getCell(0);
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return "";
        }
        return getCellValue(cell).trim();
    }

    public static void checkNumericalColumns(Sheet sheet, String horizon, List<String> numericalColumns, String trajectoryType) {
        Set<String> invalidAreas = new LinkedHashSet<>();
        Set<String> invalidColumns = new LinkedHashSet<>();
        Set<String> negativeValueAreas = new LinkedHashSet<>();
        Set<String> negativeValueColumns = new LinkedHashSet<>();

        // Pre-calculate column indices to avoid repeated lookups
        List<Integer> columnIndices = numericalColumns.stream()
                .map(columnName -> findColumnIndex(sheet, columnName, horizon, trajectoryType))
                .toList();

        for (int r = 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null || isRowEmpty(row)) continue;

            String areaName = getAreaName(row);

            for (int i = 0; i < numericalColumns.size(); i++) {
                String columnName = numericalColumns.get(i);
                int colIndex = columnIndices.get(i);
                Cell cell = row.getCell(colIndex);

                if (isCellNotNumeric(cell)) {
                    invalidAreas.add(areaName);
                    invalidColumns.add(columnName);
                } else if (isNegativeValueNotAllowed(columnName, cell)) {
                    negativeValueAreas.add(areaName);
                    negativeValueColumns.add(columnName);
                }
            }
        }

        throwExceptionIfErrors(invalidColumns, invalidAreas, ERROR_WAITING_FOR_NUMERIC_VALUES_IN_COLUMNS);
        throwExceptionIfErrors(negativeValueColumns, negativeValueAreas, ERROR_WAITING_FOR_POSITIVE_NUMERIC_VALUES_IN_COLUMNS);
    }

    private static boolean isCellNotNumeric(Cell cell) {
        return cell == null || cell.getCellType() != CellType.NUMERIC || isInvalidOrUndefinedCell(cell);
    }

    private static boolean isNegativeValueNotAllowed(String columnName, Cell cell) {
        return (AreaColumns.SPILLED_ENERGY_COST.getDisplayName().equals(columnName)
                || AreaColumns.UNSUPPLIED_ENERGY_COST.getDisplayName().equals(columnName))
                && cell.getNumericCellValue() < 0;
    }

    private static void throwExceptionIfErrors(Set<String> columns, Set<String> areas, String message) {
        if (!columns.isEmpty()) {
            throw BusinessException.builder()
                    .message(message)
                    .errorMessageArguments(List.of(String.join(", ", columns), String.join(", ", areas)))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    /**
     * Validates that the length of values in a specified column within a sheet does not exceed the maximum allowed length.
     * If any value in the specified column exceeds the maximum length, a BusinessException is thrown.
     *
     * @param sheet      the sheet to validate
     * @param horizon    the specified horizon parameter for error context
     * @param columnName the name of the column containing values to be validated
     * @param maxLength  the maximum allowed length for the values in the column
     */
    public static void checkColumnValueLength(Sheet sheet, String horizon, String columnName, int maxLength) {
        int columnIndex = findColumnIndex(sheet, columnName, horizon, TrajectoryType.AREA.name());

        List<String> invalidRows = IntStream.range(1, sheet.getPhysicalNumberOfRows())
                .mapToObj(sheet::getRow)
                .filter(row -> row != null && row.getPhysicalNumberOfCells() > 0
                        && !getAreaName(row).isEmpty()) // Skip empty rows
                .filter(row -> {
                    Cell cell = row.getCell(columnIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    if (cell != null && cell.getCellType() == CellType.STRING) {
                        String value = cell.getStringCellValue().trim();
                        return value.length() > maxLength;
                    }
                    return false;
                })
                .map(row -> row.getCell(columnIndex).getStringCellValue().trim())
                .toList();


        if (!invalidRows.isEmpty()) {
            var invalidRowsJoin = String.join(", ", invalidRows);
            throw BusinessException.builder()
                    .message(ERROR_VALUE_TOO_LONG_IN_TRAJECTORY)
                    .errorMessageArguments(List.of(columnName, invalidRowsJoin, TrajectoryType.AREA.name()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }
}
