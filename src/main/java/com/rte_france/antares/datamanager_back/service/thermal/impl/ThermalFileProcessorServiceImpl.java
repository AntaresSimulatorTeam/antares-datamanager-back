package com.rte_france.antares.datamanager_back.service.thermal.impl;

import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.dto.ThermalClusterCapacityDto;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.StudyRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalClusterRefService;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalControlService;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalEconomicCostAndRateService;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalFileProcessorService;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.Utils;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.ThermalCommonParamColumns;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.ThermalClusterColumns;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.rte_france.antares.datamanager_back.util.AreaNaming.isOthers;
import static com.rte_france.antares.datamanager_back.repository.model.WarningCode.THERMAL_INSTALLED_POWER_MISSING_AREAS;
import static com.rte_france.antares.datamanager_back.util.CastCellUtil.castDouble;
import static com.rte_france.antares.datamanager_back.util.CastCellUtil.castString;
import static com.rte_france.antares.datamanager_back.util.Utils.*;
import static com.rte_france.antares.datamanager_back.util.excel_file_validators.ExcelCommonValidator.isRowEmpty;

@Slf4j
@Service
@RequiredArgsConstructor
public class ThermalFileProcessorServiceImpl implements ThermalFileProcessorService {
    private static final String ERROR_FILE_ALREADY_PROCESSED_CONTENT = "File already processed with same content {0}";
    private static final String LOG_THERMAL_INSTALLED_POWER_START = "Début du traitement du fichier THERMAL Installed Power : {}";
    private static final String ERROR_BUILD_THERMAL_CAPACITY_CLUSTER_LIST_FAILED = "could not build thermal_capacity cluster  list : ";
    private static final String ERROR_NO_DATA_FROM_LINE_6_COMMON_PARAM = "No data found from line 6 in Common Param trajectory";
    private static final String ERROR_THERMAL_COMMON_PARAM_UNSUPPORTED_VALUE = "The value {0} in line {1} is not supported in THERMAL Common Param trajectory {2}";
    private static final String ERROR_STUDY_NOT_FOUND_BY_ID = "Study not found with id: ";
    private static final String ERROR_THERMAL_INSTALLED_POWER_MISSING_TECHNOLOGY = "Node {0} must have a technology value in THERMAL Installed Power {1}";
    private static final String ERROR_THERMAL_INSTALLED_POWER_FUEL_TOO_LONG = "Fuel cannot exceed {0} characters on line {1} in THERMAL Installed Power trajectory {2}";
    private static final String ERROR_WAITING_FOR_BOOLEAN_VALUES_IN_COLUMNS = "Waiting for boolean value(s) in column(s) {0} in {1} trajectory";
    private static final String ERROR_NO_AREA_TRAJECTORY_IN_THERMAL_INSTALLED_POWER = "No area of the AREA trajectory is present in THERMAL Installed Power trajectory ";
    private static final String ERROR_THERMAL_INSTALLED_POWER_NULL_COLUMN = "Null value not allowed for column {0} in THERMAL Installed Power trajectory {1}";
    private static final String ERROR_THERMAL_INSTALLED_POWER_VALUE_NOT_NUMERIC = "The value of power or number of horizon {0} in THERMAL Installed Power trajectory  {1} must be numeric";
    private static final String ERROR_THERMAL_INSTALLED_POWER_NUMBER_BELOW_ZERO = "NUMBER values do not be < 0 in THERMAL Installed Power trajectory: {0}";
    private static final String ERROR_THERMAL_INSTALLED_POWER_MISSING_HORIZON_COLUMNS = "The columns representing the horizon  {0} are missing in THERMAL Installed Power trajectory {1}";
    private static final String ERROR_EXPECTED_COLUMN_MISSING_OR_MISPLACED = "The expected column ''{0}'' is missing or misplaced in the file {1}";
    private static final String ERROR_THERMAL_INSTALLED_POWER_MISSING_POWER_OR_NUMBER_CATEGORY = "Area/Cluster {0} must have power AND number category in THERMAL Installed Power trajectory {1}";
    private static final String ERROR_THERMAL_INSTALLED_POWER_MISMATCHED_TO_USE = "Area/Cluster {0} must have same to_use value for power AND number category in THERMAL Installed Power trajectory {1}";
    private static final String ERROR_THERMAL_INSTALLED_POWER_MISMATCHED_TYPE = "Area/Cluster {0} must have same type value for power AND number category in THERMAL Installed Power trajectory {1}";
    private static final String ERROR_COMMON_PARAMETERS_COLUMN_MISSING_OR_MISPLACED = "The expected column ''{0}'' is missing or misplaced in the Common Parameters file {1}";

    public static final String UNKNOWN_USER = "UNKNOWN__USER";
    private final TrajectoryRepository trajectoryRepository;

    private final AreaRepository areaRepository;

    private final UserService userService;

    private final StudyRepository studyRepository;

    private final ThermalControlService thermalControlService;

    private final ThermalEconomicCostAndRateService thermalEconomicCostAndRateService;

    private final ThermalClusterRefService thermalClusterRefService;

    private static final String YEAR_MONTH_PATTERN = "%04d_%02d";

    /**
     * Processes a thermal common parameter file and saves the corresponding trajectory.
     *
     * @param path    The path to the thermal common parameter file.
     * @param horizon The horizon for the trajectory.
     * @param list    The list of thermal common parameter entities.
     * @param type    The type of trajectory.
     * @return The saved trajectory entity.
     * @throws IOException If an error occurs while processing the file.
     */
    @Override
    public TrajectoryEntity processThermalCommonParameterFile(Path path, String horizon, List<ThermalCommonParameterEntity> list, TrajectoryType type) throws IOException {
        String createdBy = userService.getCurrentUserDetails() != null ? userService.getCurrentUserDetails().getNni() : UNKNOWN_USER;
        // Find existing trajectory for same file name/horizon/type
        Optional<TrajectoryEntity> existingOpt = trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                getFileNameWithoutExtensionAndWithoutPrefix(path.getFileName().toString(), TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name()),
                horizon,
                TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.name()
        );

        TrajectoryEntity trajectory;
        if (existingOpt.isPresent() && checkTrajectoryVersion(path, existingOpt.get())) {
            // Same identifiers but different checksum -> version +1
            trajectory = buildTrajectory(path, existingOpt.get().getVersion(), horizon, createdBy, TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER, null, null, null);
        } else {
            // No existing or not same file -> new trajectory with version 1
            trajectory = buildTrajectory(path, 0, horizon, createdBy, TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER, null, null, null);
        }
        return saveThermalCommonTrajectory(trajectory, list, TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER);
    }

    /**
     * Processes a thermal capacity file and saves the corresponding trajectory.
     *
     * @param path                      The path to the thermal capacity file.
     * @param horizon                   The horizon for the trajectory.
     * @param thermalClusterCapacityDto The DTO containing thermal cluster capacity data.
     * @param type                      The type of trajectory.
     * @param area                      The area associated with the trajectory.
     * @param technology                The technology associated with the trajectory.
     * @return The saved trajectory entity.
     * @throws IOException If an error occurs while processing the file.
     */
    @Override
    public TrajectoryEntity processThermalCapacityFile(Path path, String horizon, ThermalClusterCapacityDto thermalClusterCapacityDto, TrajectoryType type, String area, String technology) throws IOException {
        String createdBy = userService.getCurrentUserDetails() != null ? userService.getCurrentUserDetails().getNni() : UNKNOWN_USER;
        return saveThermalCapacitiesTrajectory(buildTrajectory(path, 0, horizon, createdBy, TrajectoryType.THERMAL_CAPACITY, area, technology, null), thermalClusterCapacityDto, type);
    }

    @Override
    public TrajectoryEntity processThermalEconomicCostsAndRatesFile(Path path, String horizon, List<ThermalCostTypeEntity> thermalEconomicCosts, List<ThermalCostsRateEntity> thermalEconomicRates, TrajectoryType type) throws IOException {
        String createdBy = userService.getCurrentUserDetails() != null ? userService.getCurrentUserDetails().getNni() : UNKNOWN_USER;

        String trajectoryTypeName = TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name();
        String fileName = getFileNameWithoutExtensionAndWithoutPrefix(path.getFileName().toString(), trajectoryTypeName);
        Optional<TrajectoryEntity> existingTrajectoryOpt = trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(fileName, horizon, trajectoryTypeName);

        TrajectoryEntity trajectory;
        String checksum = calculateThermalCostTrajectoryChecksum(thermalEconomicCosts, thermalEconomicRates);

        if (existingTrajectoryOpt.isPresent() && existingTrajectoryOpt.get().getChecksum() != null) {
            if (existingTrajectoryOpt.get().getChecksum().equals(checksum)) {
                log.info("Le contenu du fichier {} n'a pas changé par rapport à la dernière version enregistrée.", path.getFileName());
                throw BusinessException.builder()
                        .message(ERROR_FILE_ALREADY_PROCESSED_CONTENT)
                        .errorMessageArguments(List.of(path.getFileName().toString()))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();

            }
            // Same identifiers but different checksum -> version +1
            trajectory = buildTrajectory(path, existingTrajectoryOpt.get().getVersion(), horizon, createdBy, TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER, null, null, null);
        } else {
            // No existing or different file -> new trajectory with version 1
            trajectory = buildTrajectory(path, 0, horizon, createdBy, TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER, null, null, null);
        }
        trajectory.setChecksum(checksum);
        return thermalEconomicCostAndRateService.saveThermalEconomicCostAndRateTrajectory(trajectory, thermalEconomicCosts, thermalEconomicRates, TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER);
    }


    /**
     * Saves a thermal capacities trajectory.
     *
     * @param trajectory                The trajectory entity to save.
     * @param thermalClusterCapacityDto The DTO containing thermal cluster capacity data.
     * @param type                      The type of trajectory.
     * @return The saved trajectory entity.
     */
    @Override
    public TrajectoryEntity saveThermalCapacitiesTrajectory(TrajectoryEntity trajectory, ThermalClusterCapacityDto thermalClusterCapacityDto, TrajectoryType type) {
        trajectory.setType(type.name());
        trajectory.setVersion(thermalClusterCapacityDto.getVersion());
        trajectory.setChecksum(thermalClusterCapacityDto.getChecksum());
        List<ThermalClusterCapacityEntity> thermalEntities = thermalClusterCapacityDto.getThermalClusterCapacities();
        thermalEntities.forEach(thermalEntity -> thermalEntity.setTrajectory(trajectory));
        if (!thermalEntities.isEmpty()) {
            trajectory.setThermalClusterCapacities(thermalEntities);

        }
        if (thermalClusterCapacityDto.getWarningMessage() != null) {
            thermalClusterCapacityDto.getWarningMessage().setTrajectory(trajectory);
            trajectory.setWarningMessages(Set.of(thermalClusterCapacityDto.getWarningMessage()));
        }

        return trajectoryRepository.save(trajectory);
    }

    /**
     * Saves a thermal common parameter trajectory.
     *
     * @param trajectory                       The trajectory entity to save.
     * @param thermalCommonParameterEntityList The list of thermal common parameter entities.
     * @param type                             The type of trajectory.
     * @return The saved trajectory entity.
     */
    @Override
    public TrajectoryEntity saveThermalCommonTrajectory(TrajectoryEntity trajectory, List<ThermalCommonParameterEntity> thermalCommonParameterEntityList, TrajectoryType type) {
        trajectory.setType(type.name());
        thermalCommonParameterEntityList.forEach(thermalEntity -> thermalEntity.setTrajectory(trajectory));
        trajectory.setThermalCommonParameters(thermalCommonParameterEntityList);
        return trajectoryRepository.save(trajectory);
    }

    /**
     * Builds a ThermalClusterCapacityDto object by processing a thermal installed power file.
     *
     * @param path        The path to the thermal installed power file.
     * @param horizon     The horizon for the trajectory.
     * @param isCivilYear Indicates if the horizon is a civil year.
     * @param area        The area associated with the trajectory.
     * @param technology  The technology associated with the trajectory.
     * @param studyId     The ID of the study.
     * @return A ThermalClusterCapacityDto object containing the processed data.
     */
    @Override
    public ThermalClusterCapacityDto buildThermalClusterCapacityValuesList(
            Path path, String horizon, boolean isCivilYear, String area, String technology, Integer studyId) {
        WarningMessageEntity warningMessage = null;
        ThermalClusterCapacityDto dto = new ThermalClusterCapacityDto();
        log.info(LOG_THERMAL_INSTALLED_POWER_START, path.getFileName());

        List<ThermalClusterCapacityEntity> capacities = new ArrayList<>();
        Set<String> otherAreas = new HashSet<>();
        StringBuilder checksumBuilder = new StringBuilder();
        boolean isSpecificAreaFound = false;
        List<String> studyAreas;

        try (InputStream inputStream = Files.newInputStream(path);
             Workbook workbook = WorkbookFactory.create(inputStream)) {

            Sheet sheet = workbook.getSheetAt(0);
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            Row header = sheet.getRow(0);
            validateHeaderColumns(header, path);
            validateHorizonColumnsPresent(header, horizon, isCivilYear, path);
            studyAreas = getStudyAreasForCurrentStudy(studyId);

            for (Row row : sheet) {
                if (row.getRowNum() == 0 || isRowEmpty(row)) continue;

                String rowArea = row.getCell(1).getStringCellValue().trim();

                if (rowArea.isEmpty()) continue;
                String trajectoryName = path.getFileName().toString();

                if (!isOthers(area)) {
                    if (AreaNaming.sameArea(rowArea, area)) {
                        isSpecificAreaFound = true;
                        processThermalRow(row, header, horizon, isCivilYear, technology, rowArea, capacities, checksumBuilder, trajectoryName, evaluator, studyAreas);
                    }
                } else {
                    otherAreas.add(rowArea);
                    processThermalRow(row, header, horizon, isCivilYear, technology, rowArea, capacities, checksumBuilder, trajectoryName, evaluator, studyAreas);
                }
            }
        } catch (IOException e) {
            log.error("Erreur lors de la lecture du fichier : {}", e.getMessage());
            throw TechnicalException.builder()
                    .message(ERROR_BUILD_THERMAL_CAPACITY_CLUSTER_LIST_FAILED + e.getMessage())
                    .build();
        }

        List<ThermalClusterCapacityEntity> filteredCapacities = capacities.stream()
                .filter(capacity -> AreaNaming.containsArea(studyAreas, capacity.getArea()))
                .toList();

        String checksum = calculateChecksum(checksumBuilder.toString());
        Optional<TrajectoryEntity> existingTrajectory = findExistingTrajectory(path, horizon, area, technology);

        handleChecksumAndVersion(dto, existingTrajectory, checksum, path);

        checkPowerAndNumberWithSameToUse(filteredCapacities, path.getFileName().toString());

        thermalControlService.verifyClustersInCommonParamTrajectory(studyId, horizon, filteredCapacities);

        thermalControlService.verifyClustersInSpecificParamTrajectory(studyId, horizon, filteredCapacities, area);

        if (isOthers(area)) {
            log.info("Areas liés à l'étude récupérées : {}", studyAreas);
            warningMessage = buildWarningMessage(path, area, studyId, isSpecificAreaFound, otherAreas, studyAreas);
        }
        log.info("Fin du traitement du fichier THERMAL Installed Power : {} ({} clusters trouvés)", path.getFileName(), filteredCapacities.size());
        dto.setThermalClusterCapacities(filteredCapacities);
        dto.setWarningMessage(warningMessage);

        return dto;
    }

    public Set<String> getTechnologiesFromCostsAndCo2(Integer studyId) {
        List<TrajectoryEntity> trajectories = trajectoryRepository.findByTypeAndStudyId(null, studyId);

        return trajectories.stream()
                .filter(trajectory -> trajectory.getType().equals(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.name())
                        || trajectory.getType().equals(TrajectoryType.THERMAL_ECONOMIC_PARAMETER.name()))
                .flatMap(t -> Stream.concat(
                        Optional.ofNullable(t.getThermalCosts()).stream().flatMap(List::stream)
                                .map(cost -> cost.getThermalType().getFuel()),
                        Optional.ofNullable(t.getThermalEconomicCo2s()).stream().flatMap(List::stream)
                                .map(ThermalEconomicCo2Entity::getFuel)
                ))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(String::toLowerCase)
                .collect(Collectors.toSet());
    }

    /**
     * Builds a list of ThermalCommonParameterEntity objects by processing a thermal common parameter file.
     *
     * @param path    The path to the thermal common parameter file.
     * @param horizon The horizon for the trajectory.
     * @param studyId The ID of the study.
     * @return A list of ThermalCommonParameterEntity objects.
     */
    @Override
    public List<ThermalCommonParameterEntity> buildThermalCommonParameterValuesList(Path path, String horizon, Integer studyId) {
        try (InputStream inputStream = Files.newInputStream(path);
             Workbook workbook = WorkbookFactory.create(inputStream)) {

            Sheet sheet = findHorizonSheetOrThrow(workbook, horizon);
            Row header = sheet.getRow(4);
            validateCommonParamHeaderColumns(header, path);

            Set<String> commonParamClusters = new HashSet<>();
            List<ThermalCommonParameterEntity> thermalParameters = parseThermalCommonParameterRows(sheet, header, commonParamClusters, path.getFileName().toString());

            if (thermalParameters.isEmpty()) {
                throw BusinessException.builder()
                        .message(ERROR_NO_DATA_FROM_LINE_6_COMMON_PARAM)
                        .build();
            }

            thermalControlService.checkMissingClusters(studyId, horizon, commonParamClusters, TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER, null);

            return thermalParameters;
        } catch (IOException e) {
            throwTechnicalException(e);
            return Collections.emptyList(); // unreachable, mais pour le compilateur
        }
    }

    private List<ThermalCommonParameterEntity> parseThermalCommonParameterRows(Sheet sheet, Row header, Set<String> commonParamClusters, String trajectoryName) {
        List<ThermalCommonParameterEntity> thermalParameters = new ArrayList<>();
        for (Row row : sheet) {
            if (row.getRowNum() <= 4) continue;
            String clusterName = checkNoSpecialCharacters(castString(getCellValue(row, 1)), row.getRowNum(), trajectoryName);
            if (clusterName == null || clusterName.isEmpty()) continue;
            String clusterPemmdb = checkNoSpecialCharacters(castString(getCellValue(row, 0)), row.getRowNum(), trajectoryName);
            commonParamClusters.add(clusterName);
            ThermalCommonParameterEntity param = buildThermalCommonParameterEntity(row, clusterName, clusterPemmdb, header, trajectoryName);
            thermalParameters.add(param);
        }
        return thermalParameters;
    }


    private ThermalCommonParameterEntity buildThermalCommonParameterEntity(Row row, String clusterName, String clusterPemmdb, Row header, String trajectoryName) {
        String technology = checkNoSpecialCharacters(castString(getCellValue(row, 3)), row.getRowNum(), trajectoryName);

        return ThermalCommonParameterEntity.builder()
                .thermalClusterRef(thermalClusterRefService.findOrCreateThermalClusterRef(null,clusterName, clusterPemmdb))
                .category(castDouble(getCellValue(row, 2), header.getCell(2).getStringCellValue(), row.getRowNum()))
                .fuel(technology)
                .type(checkNoSpecialCharacters(castString(getCellValue(row, 4)), row.getRowNum(), trajectoryName))
                .efficiencyRange(castString(getCellValue(row, 5)))
                .efficiencyDefault(castDouble(getCellValue(row, 6), header.getCell(6).getStringCellValue(), row.getRowNum()))
                .co2(castDouble(getCellValue(row, 7), header.getCell(7).getStringCellValue(), row.getRowNum()))
                .omCost(castDouble(getCellValue(row, 8), header.getCell(8).getStringCellValue(), row.getRowNum()))
                .minUpTime(castDouble(getCellValue(row, 9), header.getCell(9).getStringCellValue(), row.getRowNum()))
                .minDownTime(castDouble(getCellValue(row, 10), header.getCell(10).getStringCellValue(), row.getRowNum()))
                .startUpFuel(castDouble(getCellValue(row, 11), header.getCell(11).getStringCellValue(), row.getRowNum()))
                .startUpFixCost(castDouble(getCellValue(row, 12), header.getCell(12).getStringCellValue(), row.getRowNum()))
                .startUpFuelColdStart(castDouble(getCellValue(row, 13), header.getCell(13).getStringCellValue(), row.getRowNum()))
                .startUpFixCostColdStart(castDouble(getCellValue(row, 14), header.getCell(14).getStringCellValue(), row.getRowNum()))
                .startUpFuelHotStart(castDouble(getCellValue(row, 15), header.getCell(15).getStringCellValue(), row.getRowNum()))
                .startUpFixCostHotStart(castDouble(getCellValue(row, 16), header.getCell(16).getStringCellValue(), row.getRowNum()))
                .transitionHotWarm(castDouble(getCellValue(row, 17), header.getCell(17).getStringCellValue(), row.getRowNum()))
                .transitionHotCold(castDouble(getCellValue(row, 18), header.getCell(18).getStringCellValue(), row.getRowNum()))
                .shutdownTime(castDouble(getCellValue(row, 19), header.getCell(19).getStringCellValue(), row.getRowNum()))
                .startupTime(castDouble(getCellValue(row, 20), header.getCell(20).getStringCellValue(), row.getRowNum()))
                .foRateDefault(castDouble(getCellValue(row, 21), header.getCell(21).getStringCellValue(), row.getRowNum()))
                .foDurationDefault(castDouble(getCellValue(row, 22), header.getCell(22).getStringCellValue(), row.getRowNum()))
                .poDurationDefault(castDouble(getCellValue(row, 23), header.getCell(23).getStringCellValue(), row.getRowNum()))
                .poWinterDefault(castDouble(getCellValue(row, 24), header.getCell(24).getStringCellValue(), row.getRowNum()))
                .minStableGenerationDefault(castDouble(getCellValue(row, 25), header.getCell(25).getStringCellValue(), row.getRowNum()))
                .rampUp(castDouble(getCellValue(row, 26), header.getCell(26).getStringCellValue(), row.getRowNum()))
                .rampDown(castDouble(getCellValue(row, 27), header.getCell(27).getStringCellValue(), row.getRowNum()))
                .fixedGenerationReduction(castDouble(getCellValue(row, 28), header.getCell(28).getStringCellValue(), row.getRowNum()))
                .build();
    }

    public static String checkNoSpecialCharacters(String value, int rowNum, String trajectoryName) {
        if (value != null && !value.isBlank()
                && !value.matches("[a-zA-Z0-9 _\\-/]+")) {

            throw BusinessException.builder()
                    .message(ERROR_THERMAL_COMMON_PARAM_UNSUPPORTED_VALUE)
                    .errorMessageArguments(List.of(value, String.valueOf(rowNum+1), trajectoryName))
                    .build();
        }
        return value;
    }

    private Optional<TrajectoryEntity> findExistingTrajectory(Path path, String horizon, String area, String technology) {
        return trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaAndTechnologyIgnoreCaseOrderByVersionDesc(
                getFileNameWithoutExtensionAndWithoutPrefix(path.getFileName().toString(), TrajectoryType.THERMAL_CAPACITY.name()),
                TrajectoryType.THERMAL_CAPACITY.name(),
                horizon,
                area,
                technology);
    }


    public void handleChecksumAndVersion(ThermalClusterCapacityDto dto, Optional<TrajectoryEntity> existingTrajectory, String checksum, Path path) {
        if (existingTrajectory.isPresent() && existingTrajectory.get().getChecksum() != null) {
            if (existingTrajectory.get().getChecksum().equals(checksum)) {
                throwAlreadyProcessedFileException(path);
            } else {
                dto.setChecksum(checksum);
                dto.setVersion(existingTrajectory.get().getVersion() + 1);
            }
        } else if (existingTrajectory.isEmpty()) {
            dto.setChecksum(checksum);
            dto.setVersion(1);
        }
    }




    public WarningMessageEntity buildWarningMessage(Path path, String area, Integer studyId, boolean isSpecificAreaFound, Set<String> listOfOtherArea, List<String> studyAreas) {
        List<String> listMissingArea = checkForMissingArea(area, isSpecificAreaFound, listOfOtherArea, studyAreas, path);
        //save warning if missing areas
        WarningMessageEntity warningMessage = null;

        if (!listMissingArea.isEmpty()) {
            String message = "The following areas are missing in the THERMAL Installed Power trajectory " + path.getFileName() + " : " + String.join(", ", listMissingArea);
            log.info(message);
            warningMessage = WarningMessageEntity.builder()
                    .warningContent(message)
                    .warningLevel(WarningLevel.WARNING_LEVEL)
                    .warningCode(THERMAL_INSTALLED_POWER_MISSING_AREAS)
                    .study(studyRepository.findById(studyId)
                            .orElseThrow(() -> BusinessException.builder()
                                    .message(ERROR_STUDY_NOT_FOUND_BY_ID + studyId)
                                    .httpStatus(HttpStatus.NOT_FOUND)
                                    .build()))
                    .creationDate(LocalDateTime.now())
                    .createdBy(userService.getCurrentUserDetails() != null ? userService.getCurrentUserDetails().getNni() : UNKNOWN_USER)
                    .isAck(false)
                    .build();
        } else {
            log.info("Toutes les areas sont présentes dans le fichier {}", path.getFileName());
        }
        return warningMessage;
    }

    private List<String> getStudyAreasForCurrentStudy(Integer studyId) {
        // À adapter selon votre contexte pour récupérer l'id de l'étude
        return areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA.toString())
                .stream()
                .map(AreaEntity::getName)
                .toList();
    }

    private void processThermalRow(Row row, Row header, String horizon, boolean isCivilYear, String technology, String rowArea, List<ThermalClusterCapacityEntity> result, StringBuilder checksum, String trajectoryName, FormulaEvaluator evaluator, List<String> studyAreas) {
        String fuel = row.getCell(2).getStringCellValue();
        String techName = getStringCell(row, 3);
        String clusterName = row.getCell(4).getStringCellValue();
        String categoryStr = row.getCell(5).getStringCellValue().toLowerCase();

        if (techName == null || techName.isBlank()) {
            throw BusinessException.builder()
                    .message(ERROR_THERMAL_INSTALLED_POWER_MISSING_TECHNOLOGY)
                    .errorMessageArguments(List.of(rowArea, trajectoryName))
                    .build();
        }

        if (technology != null && !technology.isEmpty() && !techName.equalsIgnoreCase(technology)) return;

        for (int i = 6; i < header.getLastCellNum(); i++) {
            if (header.getCell(i) != null && !header.getCell(i).getStringCellValue().isEmpty()) {
                String monthYear = header.getCell(i).getStringCellValue();
                boolean toUse = readToUse(row);
                if (!isCellInHorizon(monthYear, horizon, isCivilYear) || !toUse) continue;

                validateCapacityFuelLength(fuel, row.getRowNum(), rowArea, studyAreas, trajectoryName);

                CategoryEnum category = categoryStr.equals(CategoryEnum.POWER.name().toLowerCase())
                        ? CategoryEnum.POWER
                        : CategoryEnum.NUMBER;

                double value = capacityValue(row, i, horizon, trajectoryName, category, evaluator);

                // Ajout des valeurs au checksum
                checksum.append(rowArea).append("|")
                        .append(techName).append("|")
                        .append(clusterName).append("|")
                        .append(category.name()).append("|")
                        .append(monthYear).append("|")
                        .append(value).append("|")
                        .append(fuel).append("|")
                        .append(toUse).append("\n");

                ThermalClusterCapacityEntity entity = ThermalClusterCapacityEntity.builder()
                        .toUse(toUse)
                        .area(rowArea)
                        .fuel(fuel)
                        .thermalClusterRef(thermalClusterRefService.findOrCreateThermalClusterRef(techName, clusterName, null))
                        .category(category)
                        .monthYear(monthYear)
                        .value(value)
                        .build();
                result.add(entity);
            }
        }
    }

    private void validateCapacityFuelLength(String fuel, int rowNum, String rowArea, List<String> studyAreas, String trajectoryName) {
        if (fuel.length() > ThermalClusterCapacityEntity.FUEL_MAX_LENGTH && AreaNaming.containsArea(studyAreas, rowArea)) {
            throw BusinessException.builder()
                    .message(ERROR_THERMAL_INSTALLED_POWER_FUEL_TOO_LONG)
                    .errorMessageArguments(List.of(String.valueOf(ThermalClusterCapacityEntity.FUEL_MAX_LENGTH), String.valueOf(rowNum + 1), trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private boolean readToUse(Row row) {
        Boolean toUse = Utils.getBooleanCellOrDefault(row, 0, false);
        if (toUse == null) {
            throw BusinessException.builder()
                    .message(ERROR_WAITING_FOR_BOOLEAN_VALUES_IN_COLUMNS)
                    .errorMessageArguments(List.of("to_use", "THERMAL Installed Power"))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return toUse;
    }

    private List<String> checkForMissingArea(String area, boolean isSpecificAreaFound, Set<String> listOfOtherArea, List<String> studyAreas, Path path) {
        if (!isOthers(area)) {
            if (!isSpecificAreaFound) {
                throw BusinessException.builder()
                        .message(ERROR_NO_AREA_TRAJECTORY_IN_THERMAL_INSTALLED_POWER + path.getFileName())
                        .build();
            }
            return Collections.emptyList();
        }

        List<String> missingAreas = studyAreas.stream()
                .filter(studyArea -> !AreaNaming.containsArea(listOfOtherArea, studyArea))
                .toList();

        if (missingAreas.size() == studyAreas.size()) {
            throw BusinessException.builder()
                    .message(ERROR_NO_AREA_TRAJECTORY_IN_THERMAL_INSTALLED_POWER + path.getFileName())
                    .build();
        }

        return missingAreas;
    }

    private static double capacityValue(Row row, int i, String horizon, String trajectoryFileName, CategoryEnum category, FormulaEvaluator evaluator) {
        Cell cell = row.getCell(i);
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(Integer.toString(i), trajectoryFileName))
                    .message(ERROR_THERMAL_INSTALLED_POWER_NULL_COLUMN)
                    .build();
        }

        double value;
        if (cell.getCellType() == CellType.FORMULA) {
            FormulaAndValue formulaAndValue = getFormulaAndValue(cell, evaluator);
            Double numericValue = formulaAndValue.getNumericValue();
            if (numericValue == null || Double.isNaN(numericValue)) {
                throw BusinessException.builder()
                        .message("The value of power or number of horizon {0} in THERMAL Installed Power trajectory  {1} must be formula")
                        .errorMessageArguments(List.of(horizon, trajectoryFileName))
                        .build();
            }
            value = numericValue;
        } else if (cell.getCellType() == CellType.NUMERIC) {
            value = cell.getNumericCellValue();
        } else {
            try {
                value = Double.parseDouble(cell.getStringCellValue());
                if (Double.isNaN(value)) {
                    throw BusinessException.builder()
                            .message(ERROR_THERMAL_INSTALLED_POWER_VALUE_NOT_NUMERIC)
                            .errorMessageArguments(List.of(horizon, trajectoryFileName))
                            .build();
                }
            } catch (NumberFormatException e) {
                throw BusinessException.builder()
                        .message(ERROR_THERMAL_INSTALLED_POWER_VALUE_NOT_NUMERIC)
                        .errorMessageArguments(List.of(horizon, trajectoryFileName))
                        .build();
            }
        }

        if (category == CategoryEnum.NUMBER && value < 0) {
            throw BusinessException.builder()
                    .message(ERROR_THERMAL_INSTALLED_POWER_NUMBER_BELOW_ZERO)
                    .errorMessageArguments(List.of(trajectoryFileName))
                    .build();
        }

        return value;
    }

    /**
     * Validates that the horizon columns are present in the header row.
     *
     * @param header      the header row of the sheet
     * @param horizon     the horizon to validate
     * @param isCivilYear whether the horizon is a civil year
     * @param path        the path of the file being processed
     */
    private void validateHorizonColumnsPresent(Row header, String horizon, boolean isCivilYear, Path path) {
        log.info("Vérification de la présence des colonnes pour l'horizon : {}", horizon);
        List<String> expectedColumns = getExpectedColumns(horizon, isCivilYear);

        List<String> actualColumns = new ArrayList<>();
        for (int i = 6; i < header.getLastCellNum(); i++) {
            if(header.getCell(i) != null && !header.getCell(i).getStringCellValue().isEmpty()) {
            String colName = header.getCell(i).getStringCellValue();
            if (isCellInHorizon(colName, horizon, isCivilYear)) {
                actualColumns.add(colName);
            }
            }
        }
        for (String col : expectedColumns) {
            if (!actualColumns.contains(col)) {
                throw BusinessException.builder()
                        .message(ERROR_THERMAL_INSTALLED_POWER_MISSING_HORIZON_COLUMNS)
                        .errorMessageArguments(List.of(horizon, path.getFileName().toString()))
                        .build();
            }
        }
    }

    private void validateHeaderColumns(Row header, Path path) {
        List<String> requiredColumns = ThermalClusterColumns.getAllColumnNames();
        for (int i = 0; i < requiredColumns.size(); i++) {
            String cellValue = header.getCell(i).getStringCellValue();
            if (!cellValue.equalsIgnoreCase(requiredColumns.get(i))) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(requiredColumns.get(i), path.getFileName().toString()))
                        .message(ERROR_EXPECTED_COLUMN_MISSING_OR_MISPLACED)
                        .build();
            }
        }
    }

    private static List<String> getExpectedColumns(String horizon, boolean isCivilYear) {
        List<String> expectedColumns = new ArrayList<>();
        int horizonYear = Integer.parseInt(horizon.split("-")[0]);
        // Génère la liste des colonnes attendues selon le mode
        if (isCivilYear) {
            for (int m = 1; m <= 12; m++) {
                String col = String.format(YEAR_MONTH_PATTERN, horizonYear, m);
                expectedColumns.add(col);
            }
        } else {
            for (int m = 7; m <= 12; m++) {
                String col = String.format(YEAR_MONTH_PATTERN, horizonYear, m);
                expectedColumns.add(col);
            }
            for (int m = 1; m <= 6; m++) {
                String col = String.format(YEAR_MONTH_PATTERN, horizonYear + 1, m);
                expectedColumns.add(col);
            }
        }
        return expectedColumns;
    }


    public boolean isCellInHorizon(String monthYear, String horizon, boolean isCivilYear) {
        // monthYear format: yyyy-MM
        String[] parts = monthYear.split("_");
        int year = Integer.parseInt(parts[0]);
        int month = Integer.parseInt(parts[1]);
        int horizonYear = Integer.parseInt(horizon.split("-")[0]);

        if (isCivilYear) {
            // Année civile : janvier à décembre de l'année horizon
            return year == horizonYear;
        } else {
            // Année à cheval : juillet année horizon à juin année horizon+1
            if (year == horizonYear && month >= 7) return true;
            if (year == horizonYear + 1 && month <= 6) return true;
            return false;
        }
    }


    public static void checkPowerAndNumberWithSameToUse(List<ThermalClusterCapacityEntity> thermalClusterCapacities, String fileName) {
        Map<String, List<ThermalClusterCapacityEntity>> grouped = thermalClusterCapacities.stream()
                .collect(Collectors.groupingBy(e -> AreaNaming.keyPart(e.getArea()) + "/" + e.getThermalClusterRef().getName()));

        List<String> missingCategoryGroups = new ArrayList<>();
        List<String> invalidToUseGroups = new ArrayList<>();
        List<String> invalidTypes = new ArrayList<>();

        for (Map.Entry<String, List<ThermalClusterCapacityEntity>> entry : grouped.entrySet()) {
            Optional<ThermalClusterCapacityEntity> power = entry.getValue().stream()
                    .filter(e -> e.getCategory() == CategoryEnum.POWER)
                    .findFirst();
            Optional<ThermalClusterCapacityEntity> number = entry.getValue().stream()
                    .filter(e -> e.getCategory() == CategoryEnum.NUMBER)
                    .findFirst();

            if (power.isEmpty() || number.isEmpty()) {
                missingCategoryGroups.add(entry.getKey());
            } else if (!Objects.equals(power.get().getToUse(), number.get().getToUse())) {
                invalidToUseGroups.add(entry.getKey());
            } else if (!Objects.equals(power.get().getThermalClusterRef().getThermalTechnology(), number.get().getThermalClusterRef().getThermalTechnology())) {
                invalidTypes.add(entry.getKey());
            }
        }

        if (!missingCategoryGroups.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_THERMAL_INSTALLED_POWER_MISSING_POWER_OR_NUMBER_CATEGORY)
                    .errorMessageArguments(List.of(String.join(", ", missingCategoryGroups), fileName))
                    .build();
        }

        if (!invalidToUseGroups.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_THERMAL_INSTALLED_POWER_MISMATCHED_TO_USE)
                    .errorMessageArguments(List.of(String.join(", ", invalidToUseGroups), fileName))
                    .build();
        }

        if (!invalidTypes.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_THERMAL_INSTALLED_POWER_MISMATCHED_TYPE)
                    .errorMessageArguments(List.of(String.join(", ", invalidTypes), fileName))
                    .build();
        }
    }




    private void validateCommonParamHeaderColumns(Row header, Path path) {
        var allColumnNames = ThermalCommonParamColumns.getAllColumnNames();
        for (int i = 0; i < allColumnNames.size(); i++) {
            Cell cell = header.getCell(i);
            String cellValue = cell != null ? cell.getStringCellValue() : null;
            if (cellValue == null || !cellValue.equalsIgnoreCase(allColumnNames.get(i))) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(allColumnNames.get(i), path.getFileName().toString()))
                        .message(ERROR_COMMON_PARAMETERS_COLUMN_MISSING_OR_MISPLACED)
                        .build();
            }
        }
    }


}
