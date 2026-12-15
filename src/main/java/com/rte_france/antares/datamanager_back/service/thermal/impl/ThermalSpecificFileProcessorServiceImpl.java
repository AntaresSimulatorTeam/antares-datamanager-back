package com.rte_france.antares.datamanager_back.service.thermal.impl;

import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.*;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalControlService;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalSpecificFileProcessorService;
import com.rte_france.antares.datamanager_back.util.Utils;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.ExcelCommonValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

import static com.rte_france.antares.datamanager_back.util.AreaNaming.isOthers;
import static com.rte_france.antares.datamanager_back.util.CastCellUtil.*;
import static com.rte_france.antares.datamanager_back.util.Utils.*;


@Slf4j
@Service
@RequiredArgsConstructor
public class ThermalSpecificFileProcessorServiceImpl implements ThermalSpecificFileProcessorService {
    private static final String ERROR_THERMAL_SPECIFIC_PARAM_NO_AREA_IN_AREA = "None of the areas of trajectory AREA are present in THERMAL Specific Param trajectory ";
    private static final String ERROR_PROCESSING_FILE = "Error processing file: ";
    private static final String ERROR_THERMAL_SPECIFIC_PARAM_HORIZON_NOT_FOUND = "Horizon {0} does not exist in the THERMAL Specific Param trajectory {1}";
    private static final String ERROR_THERMAL_SPECIFIC_PARAM_MISSING_COLUMNS = "Missing columns {0} in THERMAL Specific Param trajectory {1}";
    private static final String ERROR_THERMAL_SPECIFIC_PARAM_NOT_NUMERIC = " are not numeric in THERMAL Specific Param trajectory ";
    private static final String ERROR_THERMAL_SPECIFIC_PARAM_NOT_BOOLEAN = " are not boolean in THERMAL Specific Param trajectory ";

    private static final String VALUES_FOR_NODE_MESSAGE_PREFIX = "Values for node ";
    private static final String PO_DURATION_COLUMN_NAME = "PO duration for node ";
    private static final String CLUSTER_MESSAGE_SEPARATOR = " / cluster ";
    private static final String MUST_BE_POSITIVE_IN_THERMAL_SPECIFIC_PARAM_TRAJECTORY = " must be positive in THERMAL Specific Param trajectory ";
    private static final String MUST_BE_GREATER_THAN_ZERO_IN_THERMAL_SPECIFIC_PARAM_TRAJECTORY = " must be greater than zero in THERMAL Specific Param trajectory ";

    private final AreaRepository areaRepository;
    private final TrajectoryRepository trajectoryRepository;
    private final ThermalControlService thermalControlService;
    private final ThermalSpecificParametersRepository thermalSpecificParametersRepository;

    /**
     * Builds a list of ThermalSpecificParametersEntity objects based on the provided trajectory file
     * and associated parameters such as trajectory name, horizon, area, and study ID.
     * This method processes the thermal specific parameter trajectory file, validates data,
     * and checks for business logic constraints.
     *
     * @param trajectoryName     the name of the thermal specific parameter trajectory
     * @param trajectoryFilePath the file path of the thermal specific parameter trajectory
     * @param horizon            the horizon identifier to locate the specific sheet in the file
     * @param area               the selected area for which the data is being validated and processed
     * @param studyId            the identifier of the study, used for validating associated areas
     * @return a list of ThermalSpecificParametersEntity objects based on the valid rows of the trajectory file
     * @throws BusinessException  if there are validation or business logic errors
     * @throws TechnicalException if there are issues processing the file
     */
    @Override
    public List<ThermalSpecificParametersEntity> buildThermalSpecificParameterValueList(String trajectoryName, Path trajectoryFilePath, String horizon, String area, Integer studyId) {
        List<ThermalSpecificParametersEntity> specificParams = new ArrayList<>();
        try (InputStream inputStream = Files.newInputStream(trajectoryFilePath); Workbook workbook = WorkbookFactory.create(inputStream)) {
            Sheet sheet = resolveSpecificSheet(workbook, horizon, trajectoryName);
            Row header = resolveSpecificHeader(sheet);
            validateHeaderColumns(header, trajectoryName);

            List<String> studyAreas = getStudyAreasForCurrentStudy(studyId);
            boolean isOthers = isOthers(area);

            for (Row row : sheet) {
                if (row.getRowNum() > 2) {
                    String rowArea = castString(getCellValue(row, 0));
                    if (shouldSkipSpecificRow(rowArea, isOthers, area, studyAreas)) continue;

                    String clusterName = castString(getCellValue(row, 1));

                    checkNumericColumns(row, rowArea, clusterName, trajectoryName);
                    processThermalSpecificRow(row, header, specificParams, trajectoryName);
                }
            }

            if (specificParams.isEmpty()) {
                throw BusinessException.builder()
                        .message(ERROR_THERMAL_SPECIFIC_PARAM_NO_AREA_IN_AREA + trajectoryName)
                        .build();
            }

          Set<String> specificClusters = buildSpecificClusters(specificParams);

          thermalControlService.checkMissingClusters(studyId, horizon, specificClusters, TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER, area);

            return specificParams;
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_PROCESSING_FILE + e.getMessage())
                    .build();
        }
    }

    private Sheet resolveSpecificSheet(Workbook workbook, String horizon, String trajectoryName) {
        Sheet sheet = findHorizonSheet(workbook, horizon);
        if (sheet != null) {
            return sheet;
        }
        throw BusinessException.builder()
                .errorMessageArguments(List.of(horizon, trajectoryName))
                .message(ERROR_THERMAL_SPECIFIC_PARAM_HORIZON_NOT_FOUND)
                .build();
    }

    private Row resolveSpecificHeader(Sheet sheet) {
        Row header = sheet.getRow(2);
        if (header == null || header.getLastCellNum() <= 0) {
            return sheet.getRow(0);
        }
        return header;
    }

    private boolean shouldSkipSpecificRow(String rowArea, boolean isOthers, String selectedArea, List<String> studyAreas) {
        if (rowArea == null || rowArea.isBlank()) {
            return true;
        }
        if (!isOthers && !AreaNaming.sameArea(rowArea, selectedArea)) {
            return true;
        }
        return !AreaNaming.containsArea(studyAreas, rowArea);
    }

 private Set<String> buildSpecificClusters(List<ThermalSpecificParametersEntity> specificParams) {
       return specificParams.stream().filter(Objects::nonNull)
               .map(e -> ThermalControlsServiceImpl.clusterAreaKey(e.getCluster(), e.getArea())).collect(Collectors.toSet());}

    @Override
    public TrajectoryEntity saveThermalSpecificTrajectory(TrajectoryEntity trajectory, List<ThermalSpecificParametersEntity> thermalSpecificParameters, TrajectoryType type) {
        trajectory.setType(type.name());
        if (thermalSpecificParameters != null && !thermalSpecificParameters.isEmpty()) {
            thermalSpecificParameters.forEach(p -> p.setTrajectory(trajectory));
            trajectory.setThermalSpecificParameters(thermalSpecificParameters);
        }
        return trajectoryRepository.save(trajectory);


    }

    @Override
    public Set<String> getListClusterByAreaForSpecificParam(String horizon, Integer studyId, boolean mr) {
        List<ThermalSpecificParametersEntity> params = thermalSpecificParametersRepository.findPreferredEntitiesByStudyIdAndHorizon(studyId, horizon);
       return params.stream().filter(p -> Objects.equals(mr ? p.getMrSpecific() : p.getCmSpecific(), 1)).map(p -> AreaNaming.clusterNameKey(AreaNaming.clusterName(p.getArea(), p.getCluster()))).collect(Collectors.toSet());
    }

    @Override
    public boolean isParamModulationRequired(String horizon, Integer studyId) {
        Set<ThermalSpecificParametersEntity> clustersWithCmOrMr = thermalSpecificParametersRepository.findPreferredEntitiesByStudyIdAndHorizon(studyId, horizon).stream().filter(p -> Objects.equals(p.getMrSpecific(), 1) || Objects.equals(p.getCmSpecific(), 1)).collect(Collectors.toSet());
        return !clustersWithCmOrMr.isEmpty();
    }

    private List<String> getStudyAreasForCurrentStudy(Integer studyId) {

        List<AreaEntity> areas = areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA.toString());
        if (areas == null) {
            return Collections.emptyList();
        }
        return areas.stream().map(AreaEntity::getName).toList();
    }

    private void processThermalSpecificRow(Row row, Row header, List<ThermalSpecificParametersEntity> result, String trajectoryName) {
        if(row != null) {
            String areaName = castString(getCellValue(row, 0));
            String clusterName = castString(getCellValue(row, 1));

            log.info("Processing THERMAL Specific Param row for area: {}, cluster: {}", areaName, clusterName);

            ThermalSpecificParametersEntity entity = ThermalSpecificParametersEntity.builder()
                    .cluster(clusterName)
                    .node(areaName)
                    .minStableGeneration(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 2), getHeaderText(header, 2), row.getRowNum())))
                    .spinning(specificParamValueMustBePositive(areaName, clusterName, trajectoryName, castDouble(getCellValue(row, 3), getHeaderText(header, 3), row.getRowNum())))
                    .efficiency(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 4), getHeaderText(header, 4), row.getRowNum())))
                    .foRate(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 5), getHeaderText(header, 5), row.getRowNum())))
                    .foDuration(specificParamValueMustBePositive(areaName, clusterName, trajectoryName, castDouble(getCellValue(row, 6), getHeaderText(header, 6), row.getRowNum())))
                    .poDuration(specificParamValueMustGreaterThanZero(areaName, clusterName, trajectoryName, castDouble(getCellValue(row, 7), getHeaderText(header, 7), row.getRowNum())))
                    .poWinter(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 8), getHeaderText(header, 8), row.getRowNum())))
                    .marginalCost(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 9), getHeaderText(header, 9), row.getRowNum())))
                    .marketBid(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 10), getHeaderText(header, 10), row.getRowNum())))
                    .mrSpecific(castBooleanToInt(Utils.getBooleanCellOrNull(row, 11)))
                    .cmSpecific(castBooleanToInt(Utils.getBooleanCellOrNull(row, 12)))
                    .npoMaxWinter(castInt(getCellValue(row, 13)))
                    .npoMaxSummer(castInt(getCellValue(row, 14)))
                    .nbUnit(castInt(getCellValue(row, 15)))
                    .f1(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 16), getHeaderText(header, 16), row.getRowNum())))
                    .f2(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 17), getHeaderText(header, 17), row.getRowNum())))
                    .f3(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 18), getHeaderText(header, 18), row.getRowNum())))
                    .f4(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 19), getHeaderText(header, 29), row.getRowNum())))
                    .f5(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 20), getHeaderText(header, 20), row.getRowNum())))
                    .f6(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 21), getHeaderText(header, 21), row.getRowNum())))
                    .f7(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 22), getHeaderText(header, 22), row.getRowNum())))
                    .f8(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 23), getHeaderText(header, 23), row.getRowNum())))
                    .f9(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 24), getHeaderText(header, 24), row.getRowNum())))
                    .f10(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 25), getHeaderText(header, 25), row.getRowNum())))
                    .f11(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 26), getHeaderText(header, 26), row.getRowNum())))
                    .f12(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 27), getHeaderText(header, 27), row.getRowNum())))
                    .p1(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 28), getHeaderText(header, 28), row.getRowNum())))
                    .p2(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 29), getHeaderText(header, 29), row.getRowNum())))
                    .p3(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 30), getHeaderText(header, 30), row.getRowNum())))
                    .p4(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 31), getHeaderText(header, 31), row.getRowNum())))
                    .p5(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 32), getHeaderText(header, 32), row.getRowNum())))
                    .p6(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 33), getHeaderText(header, 33), row.getRowNum())))
                    .p7(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 34), getHeaderText(header, 34), row.getRowNum())))
                    .p8(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 35), getHeaderText(header, 35), row.getRowNum())))
                    .p9(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 36), getHeaderText(header, 36), row.getRowNum())))
                    .p10(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 37), getHeaderText(header, 37), row.getRowNum())))
                    .p11(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 38), getHeaderText(header, 38), row.getRowNum())))
                    .p12(specificParamValueMustBePositiveBigDecimal(areaName, clusterName, trajectoryName, castBigDecimal(getCellValue(row, 39), getHeaderText(header, 39), row.getRowNum())))
                    .area(areaName)
                    .build();
            result.add(entity);
        }
    }

    private Double specificParamValueMustBePositive(String areaName, String clusterName, String trajectoryName, Double value) {
        if (value != null && Double.compare(value, 0.0) < 0) {
            throw BusinessException.builder().message(VALUES_FOR_NODE_MESSAGE_PREFIX + areaName + CLUSTER_MESSAGE_SEPARATOR + clusterName + MUST_BE_POSITIVE_IN_THERMAL_SPECIFIC_PARAM_TRAJECTORY + trajectoryName).build();
        }
        return value;
    }

    private Double specificParamValueMustGreaterThanZero(String areaName, String clusterName, String trajectoryName, Double value) {
        if (value == null || Double.compare(value, 0.0) <= 0) {
            throw BusinessException.builder().message(PO_DURATION_COLUMN_NAME + areaName + CLUSTER_MESSAGE_SEPARATOR + clusterName + MUST_BE_GREATER_THAN_ZERO_IN_THERMAL_SPECIFIC_PARAM_TRAJECTORY + trajectoryName).build();
        }
        return value;
    }

    private BigDecimal specificParamValueMustBePositiveBigDecimal(String areaName, String clusterName, String trajectoryName, BigDecimal value) {
        if (value != null && value.compareTo(BigDecimal.ZERO) < 0) {
            throw BusinessException.builder().message(VALUES_FOR_NODE_MESSAGE_PREFIX + areaName + CLUSTER_MESSAGE_SEPARATOR + clusterName + MUST_BE_POSITIVE_IN_THERMAL_SPECIFIC_PARAM_TRAJECTORY + trajectoryName).build();
        }
        return value;
    }

    private void validateHeaderColumns(Row header, String trajectoryName) {
        List<String> expected = buildExpectedHeaderNames();
        List<Set<String>> aliases = buildHeaderAliases(expected);
        List<String> missingNames = findMissingExpectedHeaders(header, expected, aliases);

        if (!missingNames.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", missingNames), trajectoryName))
                    .message(ERROR_THERMAL_SPECIFIC_PARAM_MISSING_COLUMNS)
                    .build();
        }
    }

    private List<String> buildExpectedHeaderNames() {
        List<String> expected = new ArrayList<>(List.of("node", "cluster", "min_stable_generation", "spinning", "efficiency", "FO_rate", "FO_duration", "PO_duration", "PO_winter", "marginal_cost", "market_bid", "MR_specific", "CM_specific", "NPO_max_winter", "NPO_max_summer", "nb_unit"));
        for (int i = 1; i <= 12; i++) {
            expected.add("F" + i);
        }
        for (int i = 1; i <= 12; i++) {
            expected.add("P" + i);
        }
        return expected;
    }

    private List<Set<String>> buildHeaderAliases(List<String> expected) {
        List<Set<String>> aliases = new ArrayList<>();
        for (String s : expected) {
            Set<String> values = new HashSet<>();
            values.add(normalized(s));
            aliases.add(values);
        }
        aliases.get(1).add(normalized("cluster"));
        return aliases;
    }

    private List<String> findMissingExpectedHeaders(Row header, List<String> expected, List<Set<String>> aliases) {
        if (header == null) {
            return new ArrayList<>(expected);
        }

        Set<String> present = collectNormalizedPresentHeaders(header);
        List<String> missingNames = new ArrayList<>();
        for (int i = 0; i < expected.size(); i++) {
            if (!containsAnyAlias(present, aliases.get(i))) {
                missingNames.add(expected.get(i));
            }
        }
        return missingNames;
    }

    private Set<String> collectNormalizedPresentHeaders(Row header) {
        Set<String> present = new HashSet<>();
        short last = header.getLastCellNum();
        for (int i = 0; i < last; i++) {
            String actual = getHeaderLabel(header, i);
            if (actual != null && !actual.isBlank()) {
                present.add(normalized(actual));
            }
        }
        return present;
    }

    private boolean containsAnyAlias(Set<String> present, Set<String> aliases) {
        for (String alias : aliases) {
            if (present.contains(alias)) {
                return true;
            }
        }
        return false;
    }

    private String getHeaderLabel(Row header, int index) {
        if (header == null) return null;
        Object v = getCellValue(header, index);
        String s = castString(v);
        return s == null ? null : s.trim();
    }

    private String getHeaderText(Row header, int index) {
        String s = getHeaderLabel(header, index);
        if (s == null || s.isBlank()) return toExcelColumn(index);
        return s;
    }

    private String normalized(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private void checkNumericColumns(Row row, String areaName, String clusterName, String trajectoryName) {
        for (int i = 2; i <= 39; i++) {
            if (i == 11 || i == 12) {
                checkBooleanColumn(row, i, areaName, clusterName, trajectoryName);
                continue;
            }

            Double value;
            try {
                value = getNumericCellValue(row, i);
            } catch (IllegalArgumentException e) {
                throw BusinessException.builder()
                        .message(VALUES_FOR_NODE_MESSAGE_PREFIX + areaName + CLUSTER_MESSAGE_SEPARATOR + clusterName
                                + ERROR_THERMAL_SPECIFIC_PARAM_NOT_NUMERIC + trajectoryName)
                        .build();
            }

            if (value != null && value < 0) {
                throw BusinessException.builder()
                        .message(VALUES_FOR_NODE_MESSAGE_PREFIX + areaName + CLUSTER_MESSAGE_SEPARATOR + clusterName
                                + MUST_BE_POSITIVE_IN_THERMAL_SPECIFIC_PARAM_TRAJECTORY + trajectoryName)
                        .build();
            }
        }
    }

    private void checkBooleanColumn(Row row, int index, String areaName, String clusterName, String trajectoryName) {
        Cell cell = row.getCell(index, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (cell == null || ExcelCommonValidator.isCellEmpty(cell)) {
            return;
        }
        if (Utils.getBooleanCellOrNull(row, index) == null) {
            throw BusinessException.builder()
                    .message(VALUES_FOR_NODE_MESSAGE_PREFIX + areaName + CLUSTER_MESSAGE_SEPARATOR + clusterName
                            + ERROR_THERMAL_SPECIFIC_PARAM_NOT_BOOLEAN + trajectoryName)
                    .build();
        }
    }

    private static String toExcelColumn(int index0Based) {
        int n = index0Based + 1; // convert to 1-based
        StringBuilder sb = new StringBuilder();
        while (n > 0) {
            int rem = (n - 1) % 26;
            sb.insert(0, (char) ('A' + rem));
            n = (n - 1) / 26;
        }
        return sb.toString();
    }

    public static Double getNumericCellValue(Row row, int cellIndex) {
        Cell cell = row.getCell(cellIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);

        if (cell == null) {
            return null;
        }

        return switch (cell.getCellType()) {
            case NUMERIC -> cell.getNumericCellValue();

            case STRING -> {
                String value = cell.getStringCellValue().trim();

                if (value.isEmpty()) {
                    yield null;
                }

                try {
                    double result = Double.parseDouble(value);
                    if (Double.isNaN(result)) {
                        throw new IllegalArgumentException(
                                "Cell [" + cell.getAddress() + "] contains a NaN value"
                        );
                    }
                    yield result;
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException(
                            "Cell [" + cell.getAddress() + "] contains a non-numeric value: " + value
                    );
                }
            }

            case FORMULA -> {
                FormulaEvaluator evaluator = row.getSheet()
                        .getWorkbook()
                        .getCreationHelper()
                        .createFormulaEvaluator();

                CellValue evaluated = evaluator.evaluate(cell);

                if (evaluated == null) {
                    yield null;
                }

                yield switch (evaluated.getCellType()) {
                    case NUMERIC -> evaluated.getNumberValue();

                    case STRING -> {
                        String value = evaluated.getStringValue().trim();

                        if (value.isEmpty()) {
                            yield null;
                        }

                        try {
                            Double result = Double.valueOf(value);
                            if (result.isNaN()) {
                                throw new IllegalArgumentException(
                                        "Formula cell [" + cell.getAddress()
                                                + "] evaluates to a NaN value"
                                );
                            }
                            yield result;
                        } catch (NumberFormatException e) {
                            throw new IllegalArgumentException(
                                    "Formula cell [" + cell.getAddress()
                                            + "] evaluates to a non-numeric value: " + value
                            );
                        }
                    }

                    default -> throw new IllegalArgumentException(
                            "Formula cell [" + cell.getAddress()
                                    + "] does not evaluate to a numeric value"
                    );
                };
            }

            default -> throw new IllegalArgumentException(
                    "Cell [" + cell.getAddress() + "] is not numeric"
            );
        };
    }
}
