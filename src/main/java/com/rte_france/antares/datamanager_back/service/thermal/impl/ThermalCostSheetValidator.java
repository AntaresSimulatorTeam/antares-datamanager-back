package com.rte_france.antares.datamanager_back.service.thermal.impl;

import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.ThermalEconomicCostColumns;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellReference;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.rte_france.antares.datamanager_back.util.Utils.getCellValue;

final class ThermalCostSheetValidator {
    private static final List<ThermalEconomicCostColumns> REQUIRED = List.of(
            ThermalEconomicCostColumns.FUEL, ThermalEconomicCostColumns.COMMENT,
            ThermalEconomicCostColumns.UNIT, ThermalEconomicCostColumns.MODULATION,
            ThermalEconomicCostColumns.RATIO);
    private static final List<ThermalEconomicCostColumns> SHORT_COLUMNS = List.of(
            ThermalEconomicCostColumns.FUEL, ThermalEconomicCostColumns.UNIT,
            ThermalEconomicCostColumns.MODULATION);

    private ThermalCostSheetValidator() {
    }

    static int validate(Sheet sheet, String trajectoryName) {
        Row header = sheet.getRow(0);
        List<String> names = readHeaderNames(header);
        boolean countryFirst = !names.isEmpty() && "country".equals(names.get(0));
        int offset = countryFirst ? 1 : 0;
        validateHeaders(names, offset, trajectoryName);
        validateDataRows(sheet, countryFirst, offset, trajectoryName);
        return offset;
    }

    static void validateRate(Sheet sheet, String trajectoryName) {
        List<String> names = readHeaderNames(sheet.getRow(0));
        int lastNonBlank = lastNonBlankIndex(names);
        List<String> missing = new ArrayList<>();
        if (names.isEmpty() || !"rate".equals(names.get(0))) {
            missing.add("rate");
        }
        if (!containsYear(names, 1, lastNonBlank)) {
            missing.add("YYYY");
        }
        if (!missing.isEmpty()) {
            String message = missing.size() == 1 && missing.contains("rate")
                    ? "Missing column {0} in Thermal Costs trajectory {1} in rate tab"
                    : "Missing columns {0} in Thermal Costs trajectory {1} in rate tab";
            throw badRequest(message, String.join(", ", missing), trajectoryName);
        }
        validateUnexpectedHeaders(names, 1, lastNonBlank, trajectoryName, "rate");
    }

    private static List<String> readHeaderNames(Row header) {
        int lastCell = header == null ? 0 : header.getLastCellNum();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < lastCell; i++) {
            String name = headerValue(header.getCell(i));
            names.add(name);
        }
        return names;
    }

    private static void validateHeaders(List<String> names, int offset, String trajectoryName) {
        int lastNonBlank = lastNonBlankIndex(names);
        int yearStart = offset + REQUIRED.size();
        validateRequiredHeaders(names, lastNonBlank, trajectoryName);
        validateHeaderLayout(names, offset, yearStart, lastNonBlank, trajectoryName);
        validateUnexpectedHeaders(names, yearStart, lastNonBlank, trajectoryName, "costs");
    }

    private static void validateRequiredHeaders(
            List<String> names, int lastNonBlank, String trajectoryName) {
        Set<String> missing = new LinkedHashSet<>();
        for (ThermalEconomicCostColumns column : REQUIRED) {
            if (!names.contains(column.getDisplayName())) {
                missing.add(column.getDisplayName());
            }
        }
        if (!containsYear(names, 0, lastNonBlank)) {
            missing.add("YYYY");
        }
        if (!missing.isEmpty()) {
            throw badRequest("Missing columns {0} in Thermal Costs trajectory {1} in costs tab",
                    String.join(", ", missing), trajectoryName);
        }
    }

    private static void validateHeaderLayout(
            List<String> names, int offset, int yearStart, int lastNonBlank, String trajectoryName) {
        Set<String> duplicates = new LinkedHashSet<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i <= lastNonBlank; i++) {
            String name = names.get(i);
            if (name != null && ("country".equals(name) || isRequiredHeader(name) || isYear(name))
                    && !seen.add(name)) {
                duplicates.add(name);
            }
        }
        if (!duplicates.isEmpty()) {
            throw badRequest("Duplicate columns {0} in Thermal Costs trajectory {1} in costs tab",
                    String.join(", ", duplicates), trajectoryName);
        }

        Set<String> misplaced = new LinkedHashSet<>();
        if (names.indexOf("country") > 0) {
            misplaced.add("country");
        }
        for (int i = 0; i < REQUIRED.size(); i++) {
            String expected = REQUIRED.get(i).getDisplayName();
            if (names.indexOf(expected) != i + offset) {
                misplaced.add(expected);
            }
        }
        for (int i = 0; i < Math.min(yearStart, names.size()); i++) {
            if (isYear(names.get(i))) {
                misplaced.add(names.get(i));
            }
        }
        if (!misplaced.isEmpty()) {
            throw badRequest("Misplaced columns {0} in Thermal Costs trajectory {1} in costs tab",
                    String.join(", ", misplaced), trajectoryName);
        }
    }

    private static boolean isRequiredHeader(String name) {
        return REQUIRED.stream().anyMatch(column -> column.getDisplayName().equals(name));
    }

    private static boolean containsYear(List<String> names, int yearStart, int lastNonBlank) {
        for (int i = yearStart; i <= lastNonBlank; i++) {
            if (isYear(names.get(i))) {
                return true;
            }
        }
        return false;
    }

    private static void validateUnexpectedHeaders(
            List<String> names, int yearStart, int lastNonBlank, String trajectoryName, String tab) {
        Set<String> unexpected = new LinkedHashSet<>();
        for (int i = 0; i <= lastNonBlank; i++) {
            String name = names.get(i);
            if (name == null) {
                unexpected.add("<empty at " + CellReference.convertNumToColString(i) + ">");
            } else if (i >= yearStart && (!isYear(name) || isDuplicateYear(names, yearStart, i, name))) {
                unexpected.add(name);
            }
        }
        if (!unexpected.isEmpty()) {
            String message = "costs".equals(tab)
                    ? "Unexpected columns {0} in Thermal Costs trajectory {1} in costs tab"
                    : "Unexpected columns {0} in Thermal Costs trajectory {1} in rate tab";
            throw badRequest(message, String.join(", ", unexpected), trajectoryName);
        }
    }

    private static boolean isDuplicateYear(List<String> names, int yearStart, int index, String name) {
        return isYear(name) && names.subList(yearStart, index).contains(name);
    }

    private static int lastNonBlankIndex(List<String> names) {
        for (int i = names.size() - 1; i >= 0; i--) {
            if (names.get(i) != null) {
                return i;
            }
        }
        return -1;
    }

    private static void validateDataRows(Sheet sheet, boolean countryFirst, int offset, String trajectoryName) {
        DataValidationErrors errors = new DataValidationErrors();
        for (int rowIndex = 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (row != null) {
                collectRowErrors(row, countryFirst, offset, errors);
            }
        }
        throwDataValidationError(errors, trajectoryName);
    }

    private static void collectRowErrors(Row row, boolean countryFirst, int offset, DataValidationErrors errors) {
        if (countryFirst && exceedsLength(getCellValue(row, ThermalEconomicCostColumns.COUNTRY.getIndex()), 10)) {
            errors.countryTooLong = true;
        }
        for (ThermalEconomicCostColumns column : SHORT_COLUMNS) {
            Object value = getCellValue(row, column.indexWithCountryOffset(offset));
            if (exceedsLength(value, 20)) {
                errors.tooLong.add(column.getDisplayName());
            }
        }
        Object comment = getCellValue(row, ThermalEconomicCostColumns.COMMENT.indexWithCountryOffset(offset));
        if (exceedsLength(comment, 255)) {
            errors.commentTooLong = true;
        }
        if (hasInvalidRatio(row, offset)) {
            errors.invalidRatio = true;
        }
    }

    private static boolean hasInvalidRatio(Row row, int offset) {
        int ratioIndex = ThermalEconomicCostColumns.RATIO.indexWithCountryOffset(offset);
        Cell ratioCell = row.getCell(ratioIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        Object ratio = getCellValue(ratioCell);
        if (ratio == null) {
            return ratioCell != null && ratioCell.getCellType() != CellType.BLANK;
        }
        if (ratio instanceof String text && text.isBlank()) {
            return false;
        }
        try {
            new BigDecimal(String.valueOf(ratio));
            return false;
        } catch (NumberFormatException e) {
            return true;
        }
    }

    private static void throwDataValidationError(DataValidationErrors errors, String trajectoryName) {
        if (!errors.tooLong.isEmpty()) {
            throw badRequest("Columns {0} value cannot exceed 20 characters in Thermal Costs trajectory {1} in costs tab",
                    String.join(", ", errors.tooLong), trajectoryName);
        }
        if (errors.countryTooLong) {
            throw badRequest("Column country value cannot exceed 10 characters in Thermal Costs trajectory {0} in costs tab",
                    trajectoryName);
        }
        if (errors.commentTooLong) {
            throw badRequest("Column comment value cannot exceed 255 characters in Thermal Costs trajectory {0} in costs tab",
                    trajectoryName);
        }
        if (errors.invalidRatio) {
            throw badRequest("Column ratio_ncv_hcv must be numeric in Thermal Costs trajectory {0} in costs tab",
                    trajectoryName);
        }
    }

    private static final class DataValidationErrors {
        Set<String> tooLong = new LinkedHashSet<>();
        boolean countryTooLong;
        boolean commentTooLong;
        boolean invalidRatio;
    }

    private static String headerValue(Cell cell) {
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.STRING) {
            String value = cell.getStringCellValue().trim();
            return value.isEmpty() ? null : value.toLowerCase(Locale.ROOT);
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            double value = cell.getNumericCellValue();
            return value == Math.floor(value) && value >= 1000 && value <= 9999
                    ? Integer.toString((int) value) : Double.toString(value);
        }
        if (cell.getCellType() == CellType.BLANK) {
            return null;
        }
        return cell.toString().trim().toLowerCase(Locale.ROOT);
    }

    private static boolean isYear(String value) {
        return value != null && value.matches("[0-9]{4}");
    }

    private static boolean exceedsLength(Object value, int limit) {
        if (value == null) {
            return false;
        }
        String text = String.valueOf(value);
        return text.codePointCount(0, text.length()) > limit;
    }

    private static BusinessException badRequest(String message, String... arguments) {
        return BusinessException.builder()
                .message(message)
                .errorMessageArguments(List.of(arguments))
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }
}
