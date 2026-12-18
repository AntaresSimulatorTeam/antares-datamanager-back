package com.rte_france.antares.datamanager_back.util.excel_file_validators;

import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.AreaColumns;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.ExcelFileType;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.LinksColumns;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static com.rte_france.antares.datamanager_back.util.DecimalUtils.isDouble;
import static com.rte_france.antares.datamanager_back.util.DecimalUtils.parseDouble;

@Slf4j
@UtilityClass
public class ExcelCommonValidator {
    private static final String ERROR_READING_FILE_WITH_ARG = "Error reading file {0}: ";
    private static final String ERROR_FILE_MISSING_EXPECTED_SHEET = "File {0} does not contain the expected sheet: {1}";
    private static final String ERROR_FILE_MISSING_VALID_HEADER_ROW = "File {0} does not contain a valid header row.";
    private static final String ERROR_INVALID_COLUMN_NAMES_FOR_HORIZON = "Invalid column(s) name(s): {0} for horizon {1} in {2} trajectory";
    private static final String ERROR_COLUMNS_NOT_FOUND_FOR_HORIZON = "Columns: {0} not found for horizon {1} in {2} trajectory";
    private static final String ERROR_EMPTY_VALUES_FOUND_FOR_HORIZON = "Empty values found for {0}(s): {1} for horizon {2} in {3} trajectory";
    private static final String ERROR_WAITING_FOR_BOOLEAN_VALUE_IN_COLUMNS = "Waiting for boolean value(s) in column(s) {0} in {1} trajectory";
    private static final String ERROR_WAITING_FOR_STRING_VALUE_FOR_HORIZON = "Waiting for String value for {0}: {2} in {3} trajectory for horizon {1}";
    private static final String ERROR_COLUMN_NOT_FOUND_FOR_HORIZON_IN_TRAJECTORY = "Column {0} not found for horizon {1} in trajectory: {2}";
    private static final String ERROR_DUPLICATE_NAME_FOR_HORIZON_IN_TRAJECTORY = "Duplicate value in column 'Name' for horizon {0} in {1} trajectory. Values: {2} are considered identical";
    private static final String ERROR_DUPLICATE_VALUE_FOR_TRAJECTORY = "Duplicate value for {0}(s): {1} for {2} trajectory";
    private static final String ERROR_MISSING_HEADER_ROW_IN_TRAJECTORY = "Missing header row in ";
    private static final String ERROR_CLUSTER_VALUES_NOT_NUMERIC_IN_TRAJECTORY = "Values for cluster {0} are not numeric in ";
    private static final String ERROR_UNABLE_TO_READ_FILE_FOR_TRAJECTORY = "Unable to read file for ";
    private static final String ERROR_EMPTY_VALUES_HVDC_FOUND_FOR_HORIZON = "Missing values in HVDC values for links {0} in {1} trajectory";
    private static final String ERROR_DIRECT_HVDC_EXCEEDS_HVAC = "Direct HVDC capacity cannot exceed Direct HVAC values for links {0} in {1} trajectory because HVAC includes HVDC";
    private static final String ERROR_INDIRECT_HVDC_EXCEEDS_HVAC = "Indirect HVDC capacity cannot exceed Indirect HVAC values for links {0} in {1} trajectory because HVAC includes HVDC";
    // 0-based column indexes: HVDC_MW_direct (col 11) vs direct HVAC columns (cols 2, 4, 6, 8)
    private static final int HVDC_MW_DIRECT_INDEX = 10;
    private static final List<Integer> HVAC_DIRECT_INDEXES = List.of(1, 3, 5, 7);
    // 0-based column indexes: HVDC_MW_Indirect (col 12) vs indirect HVAC columns (cols 3, 5, 7, 9)
    private static final int HVDC_MW_INDIRECT_INDEX = 11;
    private static final List<Integer> HVAC_INDIRECT_INDEXES = List.of(2, 4, 6, 8);

    public static final String AREAS = "areas";
    private static final Set<String> TRUE_VALUES= Set.of("true", "vrai", "oui", "yes", "1");
    private static final Set<String> FALSE_VALUES = Set.of("false", "faux", "non", "no", "0");

    /**
     * @param path     trajectory file
     * @param fileType to verify columns names using ColumnEnums
     * @param horizon  sheet name to be read
     */
    public static void checkIfColumnsAreValid(Path path, ExcelFileType fileType, String horizon, String trajectoryType) {
        checkIfColumnsAreValid(path, fileType, horizon, trajectoryType, List.of());
    }

    public static void checkIfColumnsAreValid(Path path, ExcelFileType fileType, String horizon, String trajectoryType, List<String> requiredSheets) {
        try (InputStream inputStream = Files.newInputStream(path);
             Workbook workbook = WorkbookFactory.create(inputStream)) {

            Sheet sheet = getSheet(workbook, path, horizon);
            requiredSheets.forEach(requiredSheet -> getSheet(workbook, path, requiredSheet));
            Row headerRow = getHeaderRow(sheet, path);

            List<String> actualColumns = extractActualColumns(headerRow);
            validateColumns(fileType, actualColumns, horizon, trajectoryType);
            checkAllRowsHaveValues(sheet, fileType.getColumnCount(), horizon, trajectoryType, path.getFileName().toString());

        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_READING_FILE_WITH_ARG + path.getFileName())
                    .cause(e.getCause())
                    .build();
        }
    }

    private static Sheet getSheet(Workbook workbook, Path path, String horizon) {
        Sheet sheet = workbook.getSheet(horizon);
        if (sheet == null) {
            throw BusinessException.builder()
                    .message(ERROR_FILE_MISSING_EXPECTED_SHEET)
                    .errorMessageArguments(List.of(path.getFileName().toString(), horizon))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return sheet;
    }

    private static Row getHeaderRow(Sheet sheet, Path path) {
        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            throw BusinessException.builder()
                    .message(ERROR_FILE_MISSING_VALID_HEADER_ROW)
                    .errorMessageArguments(List.of(path.getFileName().toString()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return headerRow;
    }

    private static List<String> extractActualColumns(Row headerRow) {
        List<String> actualColumns = new ArrayList<>();
        for (Cell cell : headerRow) {
            if (cell.getCellType() == CellType.STRING && !cell.getStringCellValue().trim().isEmpty()) {
                actualColumns.add(cell.getStringCellValue().trim());
            }
        }
        return actualColumns;
    }

    private static void validateColumns(ExcelFileType fileType, List<String> actualColumns, String horizon, String trajectoryType) {
        List<String> expectedColumns = fileType.getColumnNames();

        List<String> wrongColumnName = actualColumns.stream()
                .filter(actual -> actual != null && !actual.trim().isEmpty() &&
                        expectedColumns.stream()
                                .noneMatch(expected -> expected.equalsIgnoreCase(actual)))
                .toList();

        List<String> missingColumns = expectedColumns.stream()
                .filter(expected -> actualColumns.stream()
                        .noneMatch(actual -> actual != null &&
                                !actual.trim().isEmpty() &&
                                expected.equalsIgnoreCase(actual)))
                .toList();

        if (!wrongColumnName.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", wrongColumnName), horizon, trajectoryType))
                    .message(ERROR_INVALID_COLUMN_NAMES_FOR_HORIZON)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        } else if (!missingColumns.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", missingColumns), horizon, trajectoryType))
                    .message(ERROR_COLUMNS_NOT_FOUND_FOR_HORIZON)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }


    /**
     * Validates that all rows in the given sheet have values in their cells. Throws a {@code BusinessException}
     * if any empty cell is found, providing detailed information about the row and column where the error occurred.
     * The validation is performed based on the trajectory type which also determines how identifiers for rows
     * are extracted.
     *
     * @param sheet          the Excel sheet to validate; must not be {@code null}.
     * @param columnCount    the total number of columns to check in each row.
     * @param horizon        the horizon context used for error messaging; must not be {@code null} or empty.
     * @param trajectoryType the type of trajectory (e.g., AREA, LINK) that determines the identifier retrieval logic;
     *                       must not be {@code null}.
     * @throws BusinessException if any cell in the sheet is empty and throws detailed information about affected rows.
     */
    private static void checkAllRowsHaveValues(Sheet sheet, int columnCount, String horizon, String trajectoryType, String trajectoryName) {
        Set<String> emptyRowIdentifiers = new TreeSet<>();
        Set<String> emptyRowIdentifiersHvdc = new TreeSet<>();

        List<String> emptyCells = IntStream.rangeClosed(1, sheet.getLastRowNum())
                .mapToObj(sheet::getRow)
                .filter(row -> row != null && !isRowEmpty(row))
                .flatMap(row -> {
                    String identifier = "";
                    if (TrajectoryType.AREA.name().equals(trajectoryType)) {
                        int areasColumnIndex = findColumnIndex(sheet, AREAS, horizon, trajectoryType);
                        identifier = Optional.ofNullable(row.getCell(areasColumnIndex))
                                .map(ExcelCommonValidator::getCellValue)
                                .orElse("");
                    } else if (TrajectoryType.LINK.name().equals(trajectoryType)) {
                        int nameColumnIndex = findColumnIndex(sheet, "Name", horizon, trajectoryType);
                        identifier = Optional.ofNullable(row.getCell(nameColumnIndex))
                                .map(ExcelCommonValidator::getCellValue)
                                .orElse("");
                    }

                    final String finalIdentifier = identifier;
                    Row headerRow = sheet.getRow(0);
                    boolean isLink = TrajectoryType.LINK.name().equals(trajectoryType);

                    if (isLink) {
                        List<Integer> hvdcColumns = IntStream.range(0, columnCount)
                                .filter(colIndex -> isHvdcColumn(headerRow, colIndex))
                                .boxed()
                                .toList();
                        boolean hasEmptyHvdcCell = hvdcColumns.stream().anyMatch(colIndex -> isCellEmptyOrMissing(row, colIndex));
                        boolean hasFilledHvdcCell = hvdcColumns.stream().anyMatch(colIndex -> !isCellEmptyOrMissing(row, colIndex));
                        // HVDC columns are optional: either all filled or all empty
                        if (hasEmptyHvdcCell && hasFilledHvdcCell) {
                            emptyRowIdentifiersHvdc.add(finalIdentifier);
                        }
                    }

                    return IntStream.range(0, columnCount)
                            .mapToObj(colIndex -> {
                                if (isCellEmptyOrMissing(row, colIndex)) {
                                    if (TrajectoryType.AREA.name().equals(trajectoryType) && colIndex == AreaColumns.DISTRICT.getIndex()) {
                                        return null;
                                    }
                                    if (isLink && isHvdcColumn(headerRow, colIndex)) {
                                        return null;
                                    }
                                    emptyRowIdentifiers.add(finalIdentifier);
                                    return "Row " + (row.getRowNum() + 1) + " - Column " + (colIndex + 1);
                                }
                                return null;
                            })
                            .filter(Objects::nonNull);
                })
                .toList();


        if (TrajectoryType.LINK.name().equals(trajectoryType)) {
            checkHvdcHasEmptyValues(emptyRowIdentifiersHvdc, trajectoryName);
        }

        checkAllCellsHasEmptyValues(emptyCells, emptyRowIdentifiers, horizon, trajectoryType);
        
        if (TrajectoryType.LINK.name().equals(trajectoryType)) {
            List<String> linksWithDirectHvdcExceedingHvac = checkHvdcDoesNotExceedHvac(sheet, HVDC_MW_DIRECT_INDEX, HVAC_DIRECT_INDEXES);
            throwHvdcExceedsHvacIfNeeded(linksWithDirectHvdcExceedingHvac, ERROR_DIRECT_HVDC_EXCEEDS_HVAC, trajectoryName);

            List<String> linksWithIndirectHvdcExceedingHvac = checkHvdcDoesNotExceedHvac(sheet, HVDC_MW_INDIRECT_INDEX, HVAC_INDIRECT_INDEXES);
            throwHvdcExceedsHvacIfNeeded(linksWithIndirectHvdcExceedingHvac, ERROR_INDIRECT_HVDC_EXCEEDS_HVAC, trajectoryName);
        }
    }
    
    private static void checkHvdcHasEmptyValues(Set<String> emptyRowIdentifiersHvdc, String trajectoryName) {
        if (!emptyRowIdentifiersHvdc.isEmpty()) {
            String identifiersMessage = String.join(", ", emptyRowIdentifiersHvdc);

            throw BusinessException.builder()
                    .message(ERROR_EMPTY_VALUES_HVDC_FOUND_FOR_HORIZON)
                    .errorMessageArguments(List.of(identifiersMessage, trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private static void checkAllCellsHasEmptyValues(List<String> emptyCells, Set<String> emptyRowIdentifiers, String horizon, String trajectoryType) {
        if (!emptyCells.isEmpty()) {
            String identifiersMessage = String.join(", ", emptyRowIdentifiers);

            throw BusinessException.builder()
                    .message(ERROR_EMPTY_VALUES_FOUND_FOR_HORIZON)
                    .errorMessageArguments(List.of(
                            trajectoryType.toLowerCase(),
                            identifiersMessage,
                            horizon,
                            trajectoryType))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private static List<String> checkHvdcDoesNotExceedHvac(Sheet sheet, int hvdcIndex, List<Integer> hvacIndexes) {
        return IntStream.rangeClosed(1, sheet.getLastRowNum())
                .mapToObj(sheet::getRow)
                .filter(row -> row != null && !isRowEmpty(row))
                .filter(row -> getNumericCellValue(row, hvdcIndex)
                        .map(hvdc -> hvacIndexes.stream()
                                .map(hvacIndex -> getNumericCellValue(row, hvacIndex))
                                .flatMap(Optional::stream)
                                .anyMatch(hvac -> hvdc > hvac))
                        .orElse(false))
                .map(row -> Optional.ofNullable(row.getCell(0, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL))
                        .map(ExcelCommonValidator::getCellValue)
                        .orElse(""))
                .filter(linkName -> !linkName.isBlank() && !"NULL".equalsIgnoreCase(linkName))
                .distinct()
                .toList();
    }

    private static void throwHvdcExceedsHvacIfNeeded(List<String> linksExceedingHvac, String errorMessage, String trajectoryName) {
        if (!linksExceedingHvac.isEmpty()) {
            throw BusinessException.builder()
                    .message(errorMessage)
                    .errorMessageArguments(List.of(String.join(", ", linksExceedingHvac), trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    /**
     * Returns the numeric value of a cell, or empty if the cell is missing, empty or not numeric
     * (format errors are reported by the dedicated numeric validators).
     */
    private static Optional<Double> getNumericCellValue(Row row, int colIndex) {
        Cell cell = row.getCell(colIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (cell == null) {
            return Optional.empty();
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return Optional.of(cell.getNumericCellValue());
        }
        if (cell.getCellType() == CellType.STRING && isDouble(cell.getStringCellValue().trim())) {
            return Optional.of(parseDouble(cell.getStringCellValue().trim()));
        }
        return Optional.empty();
    }

    private static boolean isHvdcColumn(Row headerRow, int colIndex) {
        if (headerRow == null) {
            return false;
        }
        Cell headerCell = headerRow.getCell(colIndex);
        return headerCell != null
                && headerCell.getCellType() == CellType.STRING
                && headerCell.getStringCellValue().toLowerCase(Locale.ROOT).startsWith("hvdc");
    }

    private static boolean isCellEmptyOrMissing(Row row, int colIndex) {
        Cell cell = row.getCell(colIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        return cell == null || isCellEmpty(cell);
    }

    public static boolean isCellEmpty(Cell cell) {
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim().isEmpty();
            case NUMERIC, BOOLEAN, FORMULA -> false;
            case BLANK -> true;
            default -> true;
        };
    }
        /**
         * Check if a row is fully empty, even if formatted
         */
    public static boolean isRowEmpty(Row row) {
        return row == null || IntStream.range(0, row.getLastCellNum())
                .mapToObj(row::getCell)
                .allMatch(cell -> cell == null ||
                        cell.getCellType() == CellType.BLANK ||
                        (cell.getCellType() == CellType.STRING && cell.getStringCellValue().trim().isEmpty()));

    }


    public static void checkBooleanColumns(Sheet sheet, String horizon, List<String> booleanColumns, String trajectoryType) {
        checkBooleanColumns(sheet, horizon, booleanColumns, trajectoryType, false);
    }

    public static void checkBooleanColumns(Sheet sheet, String horizon, List<String> booleanColumns, String trajectoryType, boolean failOnEmpty) {
        Map<String, Integer> columnIndexes = booleanColumns.stream()
                .collect(Collectors.toMap(Function.identity(), column -> ExcelCommonValidator.findColumnIndex(sheet, column, horizon, trajectoryType)));

        String identifierColumn = (TrajectoryType.AREA.name().equals(trajectoryType))
                ? AreaColumns.AREAS.name()
                : ((TrajectoryType.LINK.name().equals(trajectoryType))
                ? LinksColumns.NAME.name()
                : null);


        int identifierColumnIndex = identifierColumn != null
                ? findColumnIndex(sheet, identifierColumn, horizon, trajectoryType)
                : -1;

        List<String> invalidIdentifiers = IntStream.rangeClosed(1, sheet.getLastRowNum())
                .mapToObj(sheet::getRow)
                .filter(Objects::nonNull)
                .filter(row -> columnIndexes.entrySet().stream()
                        .anyMatch(entry -> {
                            Cell cell = row.getCell(entry.getValue(), Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
                            if (failOnEmpty && isInvalidOrUndefinedCell(cell)) {
                                return true;
                            }
                            return !isValidBoolean(cell);
                        }))
                .map(row -> Optional.of(row)
                        .filter(r -> identifierColumnIndex >= 0)
                        .map(r -> r.getCell(identifierColumnIndex))
                        .map(ExcelCommonValidator::getCellValue)
                        .orElse(""))
                .distinct()
                .toList();
        if (!invalidIdentifiers.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_WAITING_FOR_BOOLEAN_VALUE_IN_COLUMNS)
                    .errorMessageArguments(List.of(
                            String.join(", ", booleanColumns),
                            trajectoryType))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

    }


    /**
     * @param sheet      to verify strings
     * @param horizon    sheet name
     * @param columnName where we expect values to be strings and throw error if a number is found
     */
    public static void checkStringColumns(Sheet sheet, String horizon, String columnName, String trajectoryType) {
        int columnIndex = findColumnIndex(sheet, columnName, horizon, trajectoryType);

        List<String> invalidCells = IntStream.rangeClosed(1, sheet.getLastRowNum())
                .mapToObj(sheet::getRow)
                .filter(Objects::nonNull)
                .map(row -> Map.entry(
                        row.getRowNum() + 1,
                        row.getCell(columnIndex, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK)
                ))
                .filter(entry -> {
                    Cell cell = entry.getValue();
                    if (isInvalidOrUndefinedCell(cell)) return false;

                    if (cell.getCellType() == CellType.NUMERIC) {
                        return true;
                    }

                    if (cell.getCellType() == CellType.STRING) {
                        String cellValue = cell.getStringCellValue().trim();
                        return cellValue.matches("\\d+"); // Invalid if it contains only digits
                    }

                    return false;
                })
                .map(entry -> {
                    String actualValue = getCellValue(entry.getValue());
                    return AREAS.equals(columnName) ?
                            actualValue :
                            "row " + entry.getKey() + ", Column " + (columnIndex + 1) + ": '" + actualValue + "'";
                })
                .toList();


        if (!invalidCells.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_WAITING_FOR_STRING_VALUE_FOR_HORIZON)
                    .errorMessageArguments(List.of(columnName, horizon, String.join(", ", invalidCells),trajectoryType))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

    }


    public static boolean isValidBoolean(Cell cell) {
        if (isInvalidOrUndefinedCell(cell)) return true;
        var value = getBooleanCellValue(cell);
        return value.isPresent();
    }

    public static boolean isInvalidOrUndefinedCell(Cell cell) {
        return cell == null || cell.getCellType() == CellType.BLANK;
    }

    /**
     * @param cell to check
     * @return boolean value expected and avoid null for formatted cells
     */
    public static Optional<Boolean> getBooleanCellValue(Cell cell) {

        // Cellule invalide
        if (isInvalidOrUndefinedCell(cell)) {
            return Optional.empty();
        }

        switch (cell.getCellType()) {

            case BOOLEAN:
                return Optional.of(cell.getBooleanCellValue());

            case STRING:
                String value = cell.getStringCellValue().trim().toLowerCase();
                if (TRUE_VALUES.contains(value)) return Optional.of(true);
                if (FALSE_VALUES.contains(value)) return Optional.of(false);
                break;

            case NUMERIC:
                double numericValue = cell.getNumericCellValue();

                if (numericValue == 1.0) return Optional.of(true);
                if (numericValue == 0.0) return Optional.of(false);
                break;

            default:
                break;
        }

        return Optional.empty();
    }

    /**
     * @param sheet      to be read
     * @param columnName column to be read
     * @param horizon    to make error clearer
     * @return column index to be found
     */
    static int findColumnIndex(Sheet sheet, String columnName, String horizon, String trajectoryType) {
        Row headerRow = sheet.getRow(0);
        return IntStream.range(0, headerRow.getPhysicalNumberOfCells())
                .filter(i -> columnName.equalsIgnoreCase(headerRow.getCell(i).getStringCellValue()))
                .findFirst()
                .orElseThrow(() -> BusinessException.builder()
                        .message(ERROR_COLUMN_NOT_FOUND_FOR_HORIZON_IN_TRAJECTORY)
                        .errorMessageArguments(List.of(columnName, horizon, trajectoryType))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build());
    }

    public static void checkForDuplicateValues(Sheet sheet, String columnName, String horizon, boolean checkSymmetric, String trajectoryType) {
        int columnIndex = findColumnIndex(sheet, columnName, horizon, trajectoryType);
        Map<String, String> seenValues = new HashMap<>();
        Set<String> identicalDuplicates = new TreeSet<>();
        Set<String> symmetricDuplicates = new TreeSet<>();

        sheet.forEach(row -> Optional.ofNullable(row.getCell(columnIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL))
                .map(ExcelCommonValidator::getCellValue)
                .map(String::trim)
                .filter(cellValue -> !cellValue.isEmpty())
                .ifPresent(cellValue -> {
                    String normalizedValue = checkSymmetric ? normalizeSymmetricValue(cellValue) : cellValue;

                    if (seenValues.containsKey(normalizedValue)) {
                        String firstOccurrence = seenValues.get(normalizedValue);
                        if (firstOccurrence.equals(cellValue)) {
                            identicalDuplicates.add(cellValue);
                        } else if (checkSymmetric) {
                            symmetricDuplicates.add(firstOccurrence);
                            symmetricDuplicates.add(cellValue);
                        }
                    }
                    seenValues.put(normalizedValue, cellValue);
                }));

        if (!symmetricDuplicates.isEmpty()) {
            String duplicatesList = String.join(", ", symmetricDuplicates);
            throw BusinessException.builder()
                    .message(ERROR_DUPLICATE_NAME_FOR_HORIZON_IN_TRAJECTORY)
                    .errorMessageArguments(List.of(horizon, trajectoryType, duplicatesList))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        if (!identicalDuplicates.isEmpty()) {
            String duplicatesList = String.join(", ", identicalDuplicates);
            throw BusinessException.builder()
                    .message(ERROR_DUPLICATE_VALUE_FOR_TRAJECTORY)
                    .errorMessageArguments(List.of(trajectoryType.toLowerCase(), duplicatesList, trajectoryType))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }




    private static String normalizeSymmetricValue(String value) {
        String[] parts = value.split("-");
        Arrays.sort(parts);
        return String.join("-", parts);
    }

    public static String getCellValue(Cell cell) {
        if (cell == null) {
            return "NULL";
        }

        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                double value = cell.getNumericCellValue();
                if (value == Math.floor(value)) {
                    yield String.valueOf((long) value);
                } else {
                    yield String.valueOf(value);
                }
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> cell.getCellFormula();
            default -> "NULL";
        };
    }

    public static void checkNumericDataCMorMR(Path file, String trajectoryName, String fileType) {
        String trajectoryLabel = switch (fileType.toUpperCase()) {
            case "CM" -> "THERMAL Cost Modulation trajectory ";
            case "MR" -> "THERMAL Must Run trajectory ";
            default -> throw BusinessException.builder()
                    .message("Unknown file type: " + fileType)
                    .build();
        };

        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String headerLine = reader.readLine();
            if (headerLine == null) {
                throw BusinessException.builder()
                        .message(ERROR_MISSING_HEADER_ROW_IN_TRAJECTORY + trajectoryLabel + trajectoryName)
                        .build();
            }

            // Dynamic delimiter detection
            String delimiter = headerLine.contains(";") ? ";" : ",";
            String[] headers = headerLine.split(delimiter, -1);
            int lastColumn = headers.length;

            String line;
            for (int rowIndex = 1; (line = reader.readLine()) != null && rowIndex <= 8760; rowIndex++) {
                String[] values = line.split(delimiter, -1);

                for (int colIndex = 2; colIndex < lastColumn && colIndex < values.length; colIndex++) {
                    String valueStr = values[colIndex].trim();
                    if (valueStr.isEmpty()) continue; // blanks allowed

                    if (!isDouble(valueStr)) {
                        String clusterName = headers[colIndex].trim();
                        throw BusinessException.builder()
                                .errorMessageArguments(List.of(clusterName))
                                .message(ERROR_CLUSTER_VALUES_NOT_NUMERIC_IN_TRAJECTORY + trajectoryLabel + trajectoryName)
                                .build();
                    }
                }
            }

        } catch (IOException e) {
            throw BusinessException.builder()
                    .message(ERROR_UNABLE_TO_READ_FILE_FOR_TRAJECTORY + trajectoryLabel + trajectoryName)
                    .build();
        }
    }



}