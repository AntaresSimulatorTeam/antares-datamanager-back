package com.rte_france.antares.datamanager_back.service.thermal.impl;

import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.StudyRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalControlService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.rte_france.antares.datamanager_back.util.AreaNaming.isOthers;
import static com.rte_france.antares.datamanager_back.util.AreaNaming.OTHERS;
import static com.rte_france.antares.datamanager_back.util.Utils.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ThermalControlsServiceImpl implements ThermalControlService {
    private static final String ERROR_CLUSTERS_NOT_IN_TRAJECTORY = "Clusters : {0} are not in {1} trajectory";
    private static final String ERROR_CLUSTERS_NOT_IN_COMMON_TRAJECTORY = "Clusters {0} are not in Common trajectory {1}";
    private static final String ERROR_CLUSTERS_NOT_IN_SPECIFIC_TRAJECTORY = "Clusters {0} are not in Specific trajectory {1}";
    private static final String ERROR_FUEL_NOT_IN_TRAJECTORY_FOR_HORIZON = "Fuel {0} does not exist in {1} Trajectory {2} for horizon {3}";
    private static final String ERROR_STUDY_NOT_FOUND = "Study with id {0} not found";
    private static final String ERROR_THERMAL_COSTS_NULL_OR_EMPTY_HEADER = "Null or empty header not allowed at column {0} in THERMAL Costs trajectory {1} in {2} tab";
    private static final String ERROR_THERMAL_COSTS_NULL_VALUE_IN_COLUMN = "Null value not allowed for column {0} in THERMAL Costs trajectory {1} in {2} tab";
    private static final String ERROR_THERMAL_COSTS_POWER_OR_HORIZON_NOT_NUMERIC = "The value of power or number of horizon {0} in THERMAL Costs trajectory {1} in {2} tab must be numeric";

    private final StudyRepository studyRepository;
    private final TrajectoryRepository trajectoryRepository;
    public static final String SHEET_COSTS = "costs";
    public static final String SHEET_RATE = "rate";

    private record TabValidationSpec(String sheetName, String horizonMissingMessage, String noDataMessage) {}
    private static final List<TabValidationSpec> COSTS_TABS = List.of(
            new TabValidationSpec(
                    SHEET_COSTS,
                    "Horizon does not exist in THERMAL Costs trajectory {0} in costs tab",
                    "No data for horizon {0} in THERMAL Costs trajectory {1} in costs tab"
            ),
            new TabValidationSpec(
                    SHEET_RATE,
                    "Horizon does not exist in THERMAL Costs trajectory {1} in rate tab",
                    "No data for horizon {0} in THERMAL Costs trajectory {1} in rate tab"
            )
    );


    /**
     * Checks for missing clusters in the provided parameter clusters.
     *
     * @param studyId        The ID of the study.
     * @param horizon        The horizon for the trajectory.
     * @param paramClusters  The set of parameter clusters to check.
     * @param trajectoryType The type of the trajectory.
     * @param area           The area associated with the trajectory.
     */
    @Override
    public void checkMissingClusters(Integer studyId, String horizon, Set<String> paramClusters, TrajectoryType trajectoryType, String area) {
        Set<String> clustersWithoutParameters;

        if (area != null) {
            mergeExistingSpecificClusters(studyId, paramClusters, trajectoryType, area);
        }
        Set<String> installedPowerClusters = TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.equals(trajectoryType) ?
                getInstalledPowerClustersByStudyId(studyId, horizon) : getInstalledPowerClusterAreaByStudyId(studyId, horizon, area);

        if (!installedPowerClusters.isEmpty()) {
            clustersWithoutParameters = installedPowerClusters.stream()
                    .filter(cluster -> !paramClusters.contains(cluster))
                    .collect(Collectors.toSet());

            if (!clustersWithoutParameters.isEmpty()) {
                var paramType = trajectoryType.equals(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER) ? "Common" : "Specific";
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(String.join(", ", clustersWithoutParameters), paramType))
                        .message(ERROR_CLUSTERS_NOT_IN_TRAJECTORY)
                        .build();
            }
        }
    }

    /**
     * Verifies that all clusters in the thermal installed power trajectory are present in the common parameter trajectory.
     *
     * @param studyId    The ID of the study.
     * @param horizon    The horizon for the trajectory.
     * @param capacities The list of thermal cluster capacities.
     */
    @Override
    public void verifyClustersInCommonParamTrajectory(Integer studyId, String horizon, List<ThermalClusterCapacityEntity> capacities) {

        TrajectoryEntity thermalCommonParamTrajectory = trajectoryRepository
                .findByTypeAndStudyId(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name(), studyId).stream().findFirst().orElse(null);

        if (thermalCommonParamTrajectory != null) {
            Set<String> commonParamClusters = thermalCommonParamTrajectory.getThermalCommonParameters().stream()
                    .map(e -> e.getThermalClusterRef().getName())
                    .collect(Collectors.toSet());

            Set<String> installedPowerClusters = getInstalledPowerClustersByStudyId(studyId, horizon);
            capacities.forEach(e -> installedPowerClusters.add(e.getThermalClusterRef().getName()));

            List<String> missingClusters = installedPowerClusters.stream()
                    .filter(cluster -> !commonParamClusters.contains(cluster))
                    .toList();

            if (!missingClusters.isEmpty()) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(String.join(", ", missingClusters), thermalCommonParamTrajectory.getFileName()))
                        .message(ERROR_CLUSTERS_NOT_IN_COMMON_TRAJECTORY)
                        .build();
            }
        }
    }

    /**
     * Verifies that all clusters in the thermal installed power trajectory are present in the specific parameter trajectory.
     *
     * @param studyId    The ID of the study.
     * @param horizon    The horizon for the trajectory.
     * @param capacities The list of thermal cluster capacities.
     */
    @Override
    public void verifyClustersInSpecificParamTrajectory(Integer studyId, String horizon, List<ThermalClusterCapacityEntity> capacities, String area) {
        String effectiveArea = (area == null || area.isBlank()) ? OTHERS : area;

        List<TrajectoryEntity> specificParamTrajectories = trajectoryRepository
                .findByTypeAndStudyId(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name(), studyId);

        if (!specificParamTrajectories.isEmpty()) {

            Set<String> specificParamAreaClusters = extractSpecificParamAreaClusters(specificParamTrajectories, effectiveArea);

            if (specificParamAreaClusters.isEmpty()) {
                return;
            }

            //Retrieve all clusters/areas from installed power that already exists and the ones being imported
            Set<String> installedPowerAreaClusters = getInstalledPowerClusterAreaByStudyId(studyId, horizon, effectiveArea);
            capacities.forEach(e -> installedPowerAreaClusters.add(clusterAreaKey(e.getThermalClusterRef().getName(), e.getArea())));

            List<String> missingAreaClusters = installedPowerAreaClusters.stream()
                    .filter(ac -> !specificParamAreaClusters.contains(ac))
                    .toList();

            if (!missingAreaClusters.isEmpty()) {
                String trajectoryName = specificParamTrajectories.getFirst().getFileName();
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(String.join(", ", missingAreaClusters), trajectoryName))
                        .message(ERROR_CLUSTERS_NOT_IN_SPECIFIC_TRAJECTORY)
                        .build();
            }
        }
    }

    private Set<String> extractSpecificParamAreaClusters(List<TrajectoryEntity> specificParamTrajectories, String effectiveArea){
        return specificParamTrajectories.stream()
                .filter(t -> AreaNaming.sameArea(t.getArea(), effectiveArea) || isOthers(t.getArea()))
                .map(TrajectoryEntity::getThermalSpecificParameters)
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .filter(e -> {
                    // If the trajectory area is OTHERS, check that NODE matches the area of the thermal capacity trajectory.
                    if (e.getTrajectory() != null && isOthers(e.getTrajectory().getArea())) {
                        return AreaNaming.sameArea(e.getNode(), effectiveArea);
                    }
                    return true;
                })
                .map(e -> clusterAreaKey(e.getCluster() != null ? e.getCluster() : "", e.getArea()))
                .collect(Collectors.toSet());
    }

    @Override
    public void verifyCostsTrajectory(String horizon, Path trajectoryFilePath, String trajectoryName, Integer studyId) throws IOException {

        try (InputStream inputStream = Files.newInputStream(trajectoryFilePath);
             Workbook workbook = WorkbookFactory.create(inputStream)) {

            Sheet costsSheet = workbook.getSheet(SHEET_COSTS);
            Sheet rateSheet = workbook.getSheet(SHEET_RATE);
            validateCostsAndRateSheets(costsSheet, rateSheet, trajectoryName);
            ThermalCostSheetValidator.validate(costsSheet, trajectoryName);

            Map<String, Sheet> sheetsByName = Map.of(
                    SHEET_COSTS, costsSheet,
                    SHEET_RATE, rateSheet
            );
            for (TabValidationSpec tabSpec : COSTS_TABS) {
                if (SHEET_RATE.equals(tabSpec.sheetName())) {
                    ThermalCostSheetValidator.validateRate(rateSheet, trajectoryName);
                }
                validateTrajectoryTab(sheetsByName.get(tabSpec.sheetName()), horizon, trajectoryName, tabSpec);
            }

        } catch (IOException e) {
            throw buildBadRequest("Cannot open trajectory file {0}", List.of(trajectoryName));
        }
    }

    private void validateCostsAndRateSheets(Sheet costsSheet, Sheet rateSheet, String trajectoryName) {
        if (costsSheet == null && rateSheet == null) {
            throw buildBadRequest("Missing costs/rate data in trajectory {0}", List.of(trajectoryName));
        }
        if (costsSheet == null) {
            throw buildBadRequest("Missing costs data in trajectory {0}", List.of(trajectoryName));
        }
        if (rateSheet == null) {
            throw buildBadRequest("Missing rate data in trajectory {0}", List.of(trajectoryName));
        }
    }

    private void validateTrajectoryTab(
            Sheet sheet,
            String horizon,
            String trajectoryName,
            TabValidationSpec tabSpec) {
        Row header = sheet.getRow(0);
        if (header == null) {
            throw buildBadRequest(tabSpec.horizonMissingMessage(), List.of(horizon, trajectoryName));
        }
        Integer horizonColumn = findHorizonColumnIndex(header, horizon);

        if (horizonColumn == null) {
            throw buildBadRequest(tabSpec.horizonMissingMessage(), List.of(horizon, trajectoryName));
        }
        if (!hasNonBlankDataInHorizonColumn(sheet, horizonColumn)) {
            throw buildBadRequest(tabSpec.noDataMessage(), List.of(horizon, trajectoryName));
        }

        validateDataCells(sheet, trajectoryName, tabSpec.sheetName(), horizonColumn);
    }

    private boolean hasNonBlankDataInHorizonColumn(Sheet sheet, int horizonColumn) {
        for (int r = 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }

            Object value = getCellValue(row, horizonColumn);
            if (value != null && (!(value instanceof String castValue) || !(castValue.trim().isEmpty()))) {
                return true;
            }
        }
        return false;
    }

    private BusinessException buildBadRequest(String message, List<String> args) {
        return BusinessException.builder()
                .message(message)
                .errorMessageArguments(args)
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }


    private void mergeExistingSpecificClusters(Integer studyId, Set<String> paramClusters, TrajectoryType trajectoryType, String area) {
        if (trajectoryType.equals(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER)) {
            String effectiveArea = (area == null || area.isBlank()) ? OTHERS : area;

            Stream<TrajectoryEntity> trajectoryStream = trajectoryRepository
                    .findByTypeAndStudyId(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name(), studyId)
                    .stream();

            if (!isOthers(effectiveArea)) {
                trajectoryStream = trajectoryStream.filter(t -> isOthers(t.getArea()));
            }

            Set<String> existingSpecificsClustersAreaInBd = trajectoryStream
                    .map(TrajectoryEntity::getThermalSpecificParameters)
                    .filter(Objects::nonNull)
                    .flatMap(List::stream)
                    .filter(e -> isOthers(effectiveArea) || AreaNaming.sameArea(effectiveArea, e.getArea()))
                    .filter(e -> e.getCluster() != null)
                    .map(e -> clusterAreaKey(e.getCluster(), e.getArea()))
                    .collect(Collectors.toSet());

            // Ensure mutable before modification
            if (!(paramClusters instanceof HashSet)) {
                paramClusters = new HashSet<>(paramClusters);
            }

            paramClusters.addAll(existingSpecificsClustersAreaInBd);
        }
    }

    /**
     * Builds the "cluster/AREA" key used to match clusters between the installed power and the specific parameters.
     *
     * @param cluster the cluster name, kept as is
     * @param area    the area name, can be null or blank
     * @return the cluster, "/", then the area key (empty if the area is null or blank)
     */
    public static String clusterAreaKey(String cluster, String area) {
        return cluster + "/" + AreaNaming.keyPart(area);
    }

    public Set<String> getInstalledPowerClustersByStudyId(Integer studyId, String horizon) {
        return getInstalledPowerClusters(studyId, horizon, null);
    }

    public Set<String> getInstalledPowerClusterAreaByStudyId(Integer studyId, String horizon, String area) {
        return getInstalledPowerClusters(studyId, horizon, area);
    }

    @Override
    public void verifyThermalFuel(Integer studyId, String horizon, String trajectoryName, Set<String> listEconomicFuel, TrajectoryType trajectoryType) throws IOException {
        //horizon pattern yyyy-yyyy+1
        Pattern horizonPattern = Pattern.compile("^(\\d{4})-(\\d{4})$");
        Matcher horizonMatcher = horizonPattern.matcher(horizon);
        String buildHorizon = horizonMatcher.matches() ? horizon : Integer.parseInt(horizon) - 1 + "-" + horizon;

        Set<String> listFuelOfThermalCommonParam = getListTechnologyOfThermalCommonParam(studyId, buildHorizon);

        listFuelOfThermalCommonParam.forEach(commonFuel -> {
            String commonFuelLower = commonFuel.toLowerCase();
            if (!listEconomicFuel.isEmpty() && !listEconomicFuel.contains(commonFuelLower)) {
                final String typeTrajectoryName = trajectoryType.equals(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER) ? "Cost" : "Economic";
                throw BusinessException.builder()
                        .message(ERROR_FUEL_NOT_IN_TRAJECTORY_FOR_HORIZON)
                        .errorMessageArguments(List.of(commonFuel, typeTrajectoryName, trajectoryName, horizon))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
        });
    }

    private Set<String> getListTechnologyOfThermalCommonParam(Integer studyId, String buildHorizon) {

        StudyEntity study = studyRepository.findById(studyId)
                .orElseThrow(() -> BusinessException.builder()
                        .message(ERROR_STUDY_NOT_FOUND)
                        .errorMessageArguments(List.of(studyId.toString()))
                        .httpStatus(HttpStatus.NOT_FOUND)
                        .build());

        // Collect thermal cluster names from capacity trajectories
        Set<String> capacityClusters = study.getTrajectories().stream()
                .filter(t -> TrajectoryType.THERMAL_CAPACITY.name().equals(t.getType()) && buildHorizon.equals(t.getHorizon()))
                .flatMap(t -> t.getThermalClusterCapacities().stream())
                .map(ThermalClusterCapacityEntity::getThermalClusterRef)
                .map(ThermalClusterRef::getName)
                .map(String::toLowerCase)
                .collect(Collectors.toSet());

        // Collect technologies for matching common parameters
        return study.getTrajectories().stream()
                .filter(t -> TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name().equals(t.getType()) && buildHorizon.equals(t.getHorizon()))
                .flatMap(t -> t.getThermalCommonParameters().stream())
                .filter(p ->
                        capacityClusters.isEmpty() || capacityClusters.contains(p.getThermalClusterRef().getName().toLowerCase()))
                .map(ThermalCommonParameterEntity::getFuel)
                .collect(Collectors.toSet());
    }


    /**
     * Méthode générique utilisée par les deux précédentes.
     */
    private Set<String> getInstalledPowerClusters(Integer studyId, String horizon, String area) {
        String effectiveArea = (area == null || area.isBlank()) ? OTHERS : area;
        List<TrajectoryEntity> installedTrajectories = trajectoryRepository
                .findAllByStudyIdAndHorizonAndTypeOrderByVersionDesc(studyId, horizon, TrajectoryType.THERMAL_CAPACITY.name());

        Stream<ThermalClusterCapacityEntity> capacityStream = installedTrajectories.stream()
                .map(TrajectoryEntity::getThermalClusterCapacities)
                .filter(Objects::nonNull)
                .flatMap(List::stream);

        if (area == null) {
            // Cas getInstalledPowerClustersByStudyId
            return capacityStream
                    .map(e -> e.getThermalClusterRef().getName())
                    .collect(Collectors.toSet());
        } else {
            // Cas getInstalledPowerClusterAreaByStudyId
            return capacityStream
                    .filter(e -> AreaNaming.sameArea(effectiveArea, e.getArea()) || isOthers(effectiveArea))
                    .map(e -> clusterAreaKey(e.getThermalClusterRef().getName(), e.getArea())).collect(Collectors.toSet());
        }
    }

    public void validateDataCells(Sheet sheet, String trajectoryName, String tabName, Integer horizonCol) {
        Row header = sheet.getRow(0);
        if (header == null || horizonCol == null) return;

        int firstDataRow = 1;

        // Valider l'en-tête de la colonne horizon
        if (isCellBlank(header.getCell(horizonCol))) {
            String colLetter = org.apache.poi.ss.util.CellReference.convertNumToColString(horizonCol);
            throw BusinessException.builder()
                    .message(ERROR_THERMAL_COSTS_NULL_OR_EMPTY_HEADER)
                    .errorMessageArguments(List.of(colLetter, trajectoryName, tabName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        // Valider les cellules de la colonne horizon
        for (int r = firstDataRow; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;

            Cell cell = row.getCell(horizonCol);
            if (isCellBlank(cell)) continue; // Ignorer les cellules vides

            Object value = getCellValue(row, horizonCol);
            String columnName = getColumnName(header.getCell(horizonCol));

            if (value == null || (value instanceof String castValue && castValue.trim().isEmpty())) {
                throw BusinessException.builder()
                        .message(ERROR_THERMAL_COSTS_NULL_VALUE_IN_COLUMN)
                        .errorMessageArguments(List.of(columnName, trajectoryName, tabName))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }

            if (!isNumeric(value)) {
                throw BusinessException.builder()
                        .message(ERROR_THERMAL_COSTS_POWER_OR_HORIZON_NOT_NUMERIC)
                        .errorMessageArguments(List.of(columnName, trajectoryName, tabName))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
        }
    }


    // Utility to check if a cell is null or blank
    private boolean isCellBlank(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) return true;
        Object value = getCellValue(cell.getRow(), cell.getColumnIndex());
        return value instanceof String castValue && castValue.trim().isEmpty();
    }


    /**
     * Converts a cell value to String (handles STRING and NUMERIC types)
     */
    private String getColumnName(Cell cell) {
        if (cell == null) {
            return "UNKNOWN";
        }

        if (cell.getCellType() == CellType.NUMERIC) {
            return String.valueOf((int) cell.getNumericCellValue());
        }
        return cell.getStringCellValue();
    }


}
