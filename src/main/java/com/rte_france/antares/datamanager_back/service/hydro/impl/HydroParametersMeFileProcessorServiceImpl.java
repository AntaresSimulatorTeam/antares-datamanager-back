package com.rte_france.antares.datamanager_back.service.hydro.impl;

import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.dto.UserInfoDto;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.*;
import com.rte_france.antares.datamanager_back.repository.model.AreaEntity;
import com.rte_france.antares.datamanager_back.repository.model.HydroAllocationMeEntity;
import com.rte_france.antares.datamanager_back.repository.model.HydroParametersMeEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.hydro.HydroParametersMeFileProcessorService;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.HydroParametersMeColumns;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

import static com.rte_france.antares.datamanager_back.util.Utils.*;
import static com.rte_france.antares.datamanager_back.util.excel_file_validators.ExcelCommonValidator.isRowEmpty;

@Slf4j
@Service
@RequiredArgsConstructor
public class HydroParametersMeFileProcessorServiceImpl implements HydroParametersMeFileProcessorService {
    private static final String ERROR_USER_NNI_COULD_NOT_BE_DETERMINED = "User NNI could not be determined";
    private static final String ERROR_MISSING_REQUIRED_FILE = "Missing required file: {0}";
    private static final String ERROR_FILE_ALREADY_PROCESSED_WITH_COLON = "File already processed with same content : {0}";
    private static final String ERROR_HYDRO_ALLOCATION_NO_ME_NODES_COLUMN = "No column relating to ME nodes present in the hydroAllocation file in {0} trajectory";
    private static final String ERROR_HYDRO_ME_PARAM_HYDRO_NO_AREA_IN_AREA_ME = "No area from the HYDRO_ME Param Hydro trajectory is present in the AREA_ME trajectory.";
    private static final String ERROR_HYDRO_ME_HYDRO_ALLOCATION_NO_AREA_IN_AREA_ME = "No area from the HYDRO_ME Hydro Allocation trajectory is present in the AREA_ME trajectory";
    private static final String ERROR_HYDRO_ME_PARAM_HYDRO_MISSING_HORIZON = "Missing horizon {0} in HYDRO_ME Param Hydro trajectory {1}";
    private static final String ERROR_HYDRO_ME_PARAM_HYDRO_NODE_REQUIRED = "Node column must be filled in HYDRO_ME Param Hydro trajectory {0}";
    private static final String ERROR_HYDRO_ME_PARAM_HYDRO_NODE_TOO_LONG = "Node cannot exceed 60 characters in HYDRO_ME Param Hydro trajectory {0}";
    private static final String ERROR_HYDRO_ME_PARAM_ALLOCATION_MISSING_HORIZON = "Missing horizon {0} in HYDRO_ME Param Allocation trajectory {1}";
    private static final String ERROR_HYDRO_ME_PARAM_ALLOCATION_MISSING_HEADER_ROW = "Missing header row in HYDRO_ME Param Allocation trajectory {0}";
    private static final String ERROR_HYDRO_ME_PARAM_ALLOCATION_LOAD_REQUIRED = "load column must be filled in HYDRO_ME Param Allocation trajectory {0}";
    private static final String ERROR_HYDRO_ME_PARAM_HYDRO_COLUMN_REQUIRED = "Column {0} must not be null or empty  in HYDRO_ME Param Hydro trajectory {1}";
    private static final String ERROR_HYDRO_ME_PARAM_HYDRO_COLUMN_NOT_NUMERIC = "Column {0} must be numeric in HYDRO_ME Param Hydro trajectory {1}";
    private static final String ERROR_HYDRO_ME_PARAM_ALLOCATION_COLUMN_NOT_NUMERIC = "Column {0} must be numeric in HYDRO_ME Param Allocation trajectory {1}";
    private static final String ERROR_HYDRO_ME_PARAM_HYDRO_COLUMN_NOT_BOOLEAN = "Column {0} must be boolean in HYDRO_ME Param Hydro trajectory {1}";

    private final TrajectoryRepository trajectoryRepository;
    private final HydroParametersMeRepository hydroParametersMeRepository;
    private final HydroAllocationMeRepository hydroAllocationMeRepository;
    private final AreaRepository areaRepository;
    private final UserService userService;
    private final PathSecurityUtil pathSecurityUtil;

    private static final String PARAM_HYDRO_ME_FILE = "param_hydro_ME.xlsx";
    private static final String HYDRO_ALLOCATION_ME_FILE = "hydroAllocation_ME.xlsx";

    @Transactional(rollbackFor = {IOException.class})
    @Override
    public TrajectoryEntity processHydroParametersMeDirectory(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        return saveHydroParametersMeTrajectoryInDb(trajectoryToUse, horizon, studyId);
    }

    public TrajectoryEntity saveHydroParametersMeTrajectoryInDb(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        String userNni = Optional.ofNullable(userService.getCurrentUserDetails())
                .map(UserInfoDto::getNni)
                .orElseThrow(() ->
                        BusinessException.builder()
                                .message(ERROR_USER_NNI_COULD_NOT_BE_DETERMINED)
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build());

        Path trajectoryDir =  pathSecurityUtil.resolveSafePath(
                properties -> Path.of(properties.getNasDirectory(), properties.getTrajectoryFilePath(), properties.getHydroParametersMeDirectory(), trajectoryToUse)
        );
        Path paramHydroPath = trajectoryDir.resolve(PARAM_HYDRO_ME_FILE);
        Path hydroAllocationPath = trajectoryDir.resolve(HYDRO_ALLOCATION_ME_FILE);

        // Validate files exist
        if (!Files.exists(paramHydroPath)) {
            throw BusinessException.builder()
                    .message(ERROR_MISSING_REQUIRED_FILE)
                    .errorMessageArguments(List.of(PARAM_HYDRO_ME_FILE))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        if (!Files.exists(hydroAllocationPath)) {
            throw BusinessException.builder()
                    .message(ERROR_MISSING_REQUIRED_FILE)
                    .errorMessageArguments(List.of(HYDRO_ALLOCATION_ME_FILE))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        // Check if already exists with same content
        Optional<TrajectoryEntity> existingTrajectoryOpt = trajectoryRepository
                .findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(trajectoryToUse, horizon, TrajectoryType.HYDRO_PARAMETERS_ME.name());

        if (existingTrajectoryOpt.isPresent()) {
            TrajectoryEntity existingTrajectory = existingTrajectoryOpt.get();
            if (isSameFileWithSameContent(trajectoryDir, existingTrajectory)) {
                throw BusinessException.builder()
                        .message(ERROR_FILE_ALREADY_PROCESSED_WITH_COLON)
                        .errorMessageArguments(List.of(trajectoryToUse))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }

            TrajectoryEntity newTrajectory = buildNewHydroParametersMeTrajectory(trajectoryToUse, horizon, trajectoryDir, userNni);
            newTrajectory.setVersion(existingTrajectory.getVersion() + 1);
            TrajectoryEntity savedTrajectory = trajectoryRepository.save(newTrajectory);
            parseInsertAndValidate(paramHydroPath, hydroAllocationPath, trajectoryToUse, horizon, savedTrajectory.getId(), studyId);
            return savedTrajectory;
        }

        // New trajectory
        TrajectoryEntity newTrajectory = buildNewHydroParametersMeTrajectory(trajectoryToUse, horizon, trajectoryDir, userNni);
        TrajectoryEntity savedTrajectory = trajectoryRepository.save(newTrajectory);
        parseInsertAndValidate(paramHydroPath, hydroAllocationPath, trajectoryToUse, horizon, savedTrajectory.getId(), studyId);

        return savedTrajectory;
    }

    private void parseInsertAndValidate(Path paramHydroPath, Path hydroAllocationPath, String trajectoryToUse, String horizon,
                                        Integer trajectoryId, Integer studyId) throws IOException {
        Set<String> paramNodes = new HashSet<>();
        Set<String> loadAreas = new HashSet<>();
        Set<String> allocationNodes = new HashSet<>();
        Set<AreaKey> areaMeNames = getStudyAreaNames(studyId, TrajectoryType.AREA_ME);
        Set<AreaKey> validAreaNames = new HashSet<>(areaMeNames);
        validAreaNames.addAll(getStudyAreaNames(studyId, TrajectoryType.AREA));

        parseAndInsertParamHydroMe(paramHydroPath, trajectoryToUse, horizon, trajectoryId, areaMeNames, paramNodes);
        parseAndInsertHydroAllocationMe(
                hydroAllocationPath, trajectoryToUse, horizon, trajectoryId, validAreaNames, loadAreas, allocationNodes);

        if (allocationNodes.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ALLOCATION_NO_ME_NODES_COLUMN)
                    .errorMessageArguments(List.of(trajectoryToUse))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        validateHydroMeCoherence(studyId, paramNodes, loadAreas, allocationNodes);
    }

    @Override
    public void validateHydroParametersMeCoherence(Integer studyId, TrajectoryEntity trajectory) {
        Integer trajectoryId = trajectory.getId();
        Set<String> paramNodes = hydroParametersMeRepository.findByTrajectoryId(trajectoryId).stream()
                .map(HydroParametersMeEntity::getNode)
                .collect(Collectors.toSet());
        List<HydroAllocationMeEntity> allocations = hydroAllocationMeRepository.findByTrajectoryId(trajectoryId);
        Set<String> loadAreas = allocations.stream()
                .map(HydroAllocationMeEntity::getArea)
                .collect(Collectors.toSet());
        Set<String> allocationNodes = allocations.stream()
                .map(HydroAllocationMeEntity::getNode)
                .collect(Collectors.toSet());

        validateHydroMeCoherence(studyId, paramNodes, loadAreas, allocationNodes);
    }

    private void validateHydroMeCoherence(
            Integer studyId,
            Set<String> paramNodes,
            Set<String> loadAreas,
            Set<String> allocationNodes) {
        Set<AreaKey> areaMeNames = getStudyAreaNames(studyId, TrajectoryType.AREA_ME);
        Set<AreaKey> validAreaNames = new HashSet<>(areaMeNames);
        validAreaNames.addAll(getStudyAreaNames(studyId, TrajectoryType.AREA));

        boolean hasMatchingParamNode = paramNodes.stream()
                .anyMatch(node -> AreaNaming.hasArea(areaMeNames, node));
        if (!hasMatchingParamNode) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_PARAM_HYDRO_NO_AREA_IN_AREA_ME)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        boolean hasMatchingLoadArea = loadAreas.stream()
                .anyMatch(area -> AreaNaming.hasArea(validAreaNames, area));
        boolean hasMatchingAllocationNode = allocationNodes.stream()
                .anyMatch(node -> AreaNaming.hasArea(validAreaNames, node));
        if ((!loadAreas.isEmpty())
                && (!hasMatchingLoadArea || !hasMatchingAllocationNode)) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_HYDRO_ALLOCATION_NO_AREA_IN_AREA_ME)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private Set<AreaKey> getStudyAreaNames(Integer studyId, TrajectoryType trajectoryType) {
        return AreaNaming.toAreaKeys(areaRepository.findAllByStudyId(studyId, trajectoryType.name()).stream()
                .map(AreaEntity::getName)
                .toList());
    }

    private void parseAndInsertParamHydroMe(
            Path filePath,
            String trajectoryName,
            String horizon,
            Integer trajectoryId,
            Set<AreaKey> areaMeNames,
            Set<String> paramNodes) throws IOException {
        String horizonYear = extractHorizonYear(horizon);
        List<HydroParametersMeEntity> entitiesToInsert = new ArrayList<>();

        try (InputStream fis = Files.newInputStream(filePath);
             Workbook workbook = WorkbookFactory.create(fis)) {

            // Check if sheet exists for horizon
            Sheet sheet = workbook.getSheet(horizonYear);
            if (sheet == null) {
                throw BusinessException.builder()
                        .message(ERROR_HYDRO_ME_PARAM_HYDRO_MISSING_HORIZON)
                        .errorMessageArguments(List.of(horizonYear, trajectoryName))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }

            // Single pass: validate and collect data
            for (int rowIndex = 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                var row = sheet.getRow(rowIndex);
                if (row != null && !isRowEmpty(row)) {
                    // Validate Node column (A) - must be filled
                    Cell nodeCell = row.getCell(0);
                    String nodeName = getCellStringValue(nodeCell);
                    if (nodeName == null || nodeName.trim().isEmpty()) {
                        throw BusinessException.builder()
                                .message(ERROR_HYDRO_ME_PARAM_HYDRO_NODE_REQUIRED)
                                .errorMessageArguments(List.of(trajectoryName))
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build();
                    }

                    // Validate Node length <= 60 characters
                    if (nodeName.length() > 60) {
                        throw BusinessException.builder()
                                .message(ERROR_HYDRO_ME_PARAM_HYDRO_NODE_TOO_LONG)
                                .errorMessageArguments(List.of(trajectoryName))
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build();
                    }

                    String normalizedNodeName = nodeName.trim();
                    if (!AreaNaming.hasArea(areaMeNames, normalizedNodeName)) {
                        continue;
                    }

                    // Validate numeric columns: D (inter.daily.breakdown), E (inter.monthly.breakdown), F (initialize.reservoir.date), I (pumping.efficiency)
                    validateNumericColumn(row, HydroParametersMeColumns.INTER_MONTHLY_CORRELATION.getIndex(), HydroParametersMeColumns.INTER_MONTHLY_CORRELATION.getDisplayName(), trajectoryName);
                    validateNumericColumn(row, HydroParametersMeColumns.INTER_DAILY_BREAKDOWN.getIndex(), HydroParametersMeColumns.INTER_DAILY_BREAKDOWN.getDisplayName(), trajectoryName);
                    validateNumericColumn(row, HydroParametersMeColumns.INTER_DAILY_MODULATION.getIndex(), HydroParametersMeColumns.INTER_DAILY_MODULATION.getDisplayName(), trajectoryName);
                    validateNumericColumn(row, HydroParametersMeColumns.INTER_MONTHLY_BREAKDOWN.getIndex(), HydroParametersMeColumns.INTER_MONTHLY_BREAKDOWN.getDisplayName(), trajectoryName);
                    validateNumericColumn(row, HydroParametersMeColumns.INITIALIZE_RESERVOIR_DATE.getIndex(), HydroParametersMeColumns.INITIALIZE_RESERVOIR_DATE.getDisplayName(), trajectoryName);
                    validateNumericColumn(row, HydroParametersMeColumns.LEEWAY_LOW.getIndex(), HydroParametersMeColumns.LEEWAY_LOW.getDisplayName(), trajectoryName);
                    validateNumericColumn(row, HydroParametersMeColumns.LEEWAY_UP.getIndex(), HydroParametersMeColumns.LEEWAY_UP.getDisplayName(), trajectoryName);
                    validateNumericColumn(row, HydroParametersMeColumns.PUMPING_EFFICIENCY.getIndex(), HydroParametersMeColumns.PUMPING_EFFICIENCY.getDisplayName(), trajectoryName);

                // Validate boolean columns
                //reservoir management	follow.load	use.heuristic	use.water	hard.bounds	use.leeway	power.to.level
                validateBooleanColumn(row, HydroParametersMeColumns.RESERVOIR_MANAGEMENT.getIndex(), HydroParametersMeColumns.RESERVOIR_MANAGEMENT.getDisplayName(), trajectoryName);
                validateBooleanColumn(row, HydroParametersMeColumns.FOLLOW_LOAD.getIndex(), HydroParametersMeColumns.FOLLOW_LOAD.getDisplayName(), trajectoryName);
                validateBooleanColumn(row, HydroParametersMeColumns.USE_HEURISTIC.getIndex(), HydroParametersMeColumns.USE_HEURISTIC.getDisplayName(), trajectoryName);
                validateBooleanColumn(row, HydroParametersMeColumns.USE_WATER.getIndex(), HydroParametersMeColumns.USE_WATER.getDisplayName(), trajectoryName);
                validateBooleanColumn(row, HydroParametersMeColumns.HARD_BOUNDS.getIndex(), HydroParametersMeColumns.HARD_BOUNDS.getDisplayName(), trajectoryName);
                validateBooleanColumn(row, HydroParametersMeColumns.USE_LEEWAY.getIndex(), HydroParametersMeColumns.USE_LEEWAY.getDisplayName(), trajectoryName);
                validateBooleanColumn(row, HydroParametersMeColumns.POWER_TO_LEVEL.getIndex(), HydroParametersMeColumns.POWER_TO_LEVEL.getDisplayName(), trajectoryName);

                // Build entity and add to list for batch insert
                HydroParametersMeEntity entity = HydroParametersMeEntity.builder()
                        .trajectoryId(trajectoryId)
                        .node(nodeName)
                        .interMonthlyCorrelation(getNumericCellValue(row.getCell(HydroParametersMeColumns.INTER_MONTHLY_CORRELATION.getIndex())))
                        .interDailyBreakdown(getNumericCellValue(row.getCell(HydroParametersMeColumns.INTER_DAILY_BREAKDOWN.getIndex())))
                        .intraDailyModulation(getNumericCellValue(row.getCell(HydroParametersMeColumns.INTER_DAILY_MODULATION.getIndex())))
                        .interMonthlyBreakdown(getNumericCellValue(row.getCell(HydroParametersMeColumns.INTER_MONTHLY_BREAKDOWN.getIndex())))
                        .initializeReservoirDate(getIntCellValue(row.getCell(HydroParametersMeColumns.INITIALIZE_RESERVOIR_DATE.getIndex())))
                        .leewayLow(getNumericCellValue(row.getCell(HydroParametersMeColumns.LEEWAY_LOW.getIndex())))
                        .leewayUp(getNumericCellValue(row.getCell(HydroParametersMeColumns.LEEWAY_UP.getIndex())))
                        .pumpingEfficiency(getNumericCellValue(row.getCell(HydroParametersMeColumns.PUMPING_EFFICIENCY.getIndex())))
                        .reservoirManagement(getBooleanCellOrNull(row, HydroParametersMeColumns.RESERVOIR_MANAGEMENT.getIndex()))
                        .followLoad(getBooleanCellOrNull(row, HydroParametersMeColumns.FOLLOW_LOAD.getIndex()))
                        .useHeuristic(getBooleanCellOrNull(row, HydroParametersMeColumns.USE_HEURISTIC.getIndex()))
                        .useWater(getBooleanCellOrNull(row, HydroParametersMeColumns.USE_WATER.getIndex()))
                        .hardBounds(getBooleanCellOrNull(row, HydroParametersMeColumns.HARD_BOUNDS.getIndex()))
                        .useLeeway(getBooleanCellOrNull(row, HydroParametersMeColumns.USE_LEEWAY.getIndex()))
                        .powerToLevel(getBooleanCellOrNull(row, HydroParametersMeColumns.POWER_TO_LEVEL.getIndex()))
                        .build();

                    paramNodes.add(normalizedNodeName);
                    entitiesToInsert.add(entity);
                }
            }
        }

        // Batch insert all validated entities
        if (!entitiesToInsert.isEmpty()) {
            hydroParametersMeRepository.saveAll(entitiesToInsert);
            log.info("Inserted {} hydro parameters for trajectory {}", entitiesToInsert.size(), trajectoryName);
        }
    }

    private void parseAndInsertHydroAllocationMe(
            Path filePath,
            String trajectoryName,
            String horizon,
            Integer trajectoryId,
            Set<AreaKey> validAreaNames,
            Set<String> loadAreas,
            Set<String> allocationNodes) throws IOException {
        String horizonYear = extractHorizonYear(horizon);
        List<HydroAllocationMeEntity> entitiesToInsert = new ArrayList<>();

        try (InputStream fis = Files.newInputStream(filePath);
             Workbook workbook = WorkbookFactory.create(fis)) {

            // Check if sheet exists for horizon
            Sheet sheet = workbook.getSheet(horizonYear);
            if (sheet == null) {
                throw BusinessException.builder()
                        .message(ERROR_HYDRO_ME_PARAM_ALLOCATION_MISSING_HORIZON)
                        .errorMessageArguments(List.of(horizonYear, trajectoryName))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }

            // Get header row to extract node names
            Row headerRow = sheet.getRow(0);
            if (headerRow == null) {
                throw BusinessException.builder()
                        .message(ERROR_HYDRO_ME_PARAM_ALLOCATION_MISSING_HEADER_ROW)
                        .errorMessageArguments(List.of(trajectoryName))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }

            Map<Integer, String> validNodesByColumn = new HashMap<>();
            for (int cellIndex = 1; cellIndex < headerRow.getLastCellNum(); cellIndex++) {
                String nodeName = getCellStringValue(headerRow.getCell(cellIndex));
                if (nodeName != null
                        && !nodeName.trim().isEmpty()
                        && AreaNaming.hasArea(validAreaNames, nodeName)) {
                    String normalizedNodeName = nodeName.trim();
                    validNodesByColumn.put(cellIndex, normalizedNodeName);
                    allocationNodes.add(normalizedNodeName);
                }
            }

            // Single pass: validate and collect data
            for (int rowIndex = 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                if (row != null && !isRowEmpty(row)){
                    processRow(row, trajectoryName, trajectoryId, validAreaNames, validNodesByColumn, loadAreas, entitiesToInsert);
                }
            }
        }

        // Batch insert all validated entities
        if (!entitiesToInsert.isEmpty()) {
            hydroAllocationMeRepository.saveAll(entitiesToInsert);
            log.info("Inserted {} hydro allocations for trajectory {}", entitiesToInsert.size(), trajectoryName);
        }
    }

    private void processRow(Row row, String trajectoryName, Integer trajectoryId, Set<AreaKey> validAreaNames, Map<Integer, String> validNodesByColumn, Set<String> loadAreas, List<HydroAllocationMeEntity> entitiesToInsert){

        // Validate load column (A) - must be filled
        Cell loadCell = row.getCell(0);
        String areaName = getCellStringValue(loadCell);
        if (areaName == null || areaName.trim().isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_PARAM_ALLOCATION_LOAD_REQUIRED)
                    .errorMessageArguments(List.of(trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        String normalizedAreaName = areaName.trim();
        boolean isValidLoadArea = AreaNaming.hasArea(validAreaNames, normalizedAreaName);
        if (!isValidLoadArea) {
            return;
        }
        loadAreas.add(normalizedAreaName);

        // Validate node columns (from B onwards) are numeric and build entities
        for (int cellIndex = 1; cellIndex < row.getLastCellNum(); cellIndex++) {
            Cell cell = row.getCell(cellIndex);
            if (cell != null && cell.getCellType() != CellType.BLANK) {
                processCellAllocation(cell, cellIndex, normalizedAreaName, trajectoryName, trajectoryId, validNodesByColumn, entitiesToInsert);
            }
        }
    }

    private void validateNumericColumn(Row row, int cellIndex, String columnName, String trajectoryName) {
        Cell cell = row.getCell(cellIndex);
        if(cell == null || cell.getCellType() == CellType.BLANK || getCellStringValue(cell).isEmpty())
        {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_PARAM_HYDRO_COLUMN_REQUIRED)
                    .errorMessageArguments(List.of(columnName, trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        if (cell.getCellType() != CellType.BLANK && !isNumeric(cell)) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_PARAM_HYDRO_COLUMN_NOT_NUMERIC)
                    .errorMessageArguments(List.of(columnName, trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private void processCellAllocation(Cell cell, int cellIndex, String normalizedAreaName, String trajectoryName, Integer trajectoryId, Map<Integer, String> validNodesByColumn, List<HydroAllocationMeEntity> entitiesToInsert){
        String nodeName = validNodesByColumn.get(cellIndex);
        if (nodeName == null) {
            return;
        }
        if (!isNumeric(cell)) {
            String columnLetter = getCellColumnLetter(cellIndex);
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_PARAM_ALLOCATION_COLUMN_NOT_NUMERIC)
                    .errorMessageArguments(List.of(columnLetter, trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        var numericCellValue = getNumericCellValue(cell);
        if(numericCellValue != null && numericCellValue.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        // Build entity
        HydroAllocationMeEntity entity = HydroAllocationMeEntity.builder()
                .trajectoryId(trajectoryId)
                .area(normalizedAreaName)
                .node(nodeName)
                .allocationCoefficient(getNumericCellValue(cell))
                .build();

        entitiesToInsert.add(entity);
    }

    private void validateBooleanColumn(Row row, int cellIndex, String columnName, String trajectoryName) {
        Cell cell = row.getCell(cellIndex);
        var rawValue = getCellStringValue(cell);
        if(cell == null || cell.getCellType() == CellType.BLANK || rawValue == null || rawValue.isEmpty())
        {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_PARAM_HYDRO_COLUMN_REQUIRED)
                    .errorMessageArguments(List.of(columnName, trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        if (cell.getCellType() != CellType.BLANK && getBooleanCellOrNull(cell.getRow(), cell.getColumnIndex()) == null) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_PARAM_HYDRO_COLUMN_NOT_BOOLEAN)
                    .errorMessageArguments(List.of(columnName, trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private String extractHorizonYear(String horizon) {
        // horizon format: YYYY-YYYY+1, extract YYYY+1
        String[] parts = horizon.split("-");
        if (parts.length == 2) {
            return parts[1];
        }
        return horizon;
    }

    private TrajectoryEntity buildNewHydroParametersMeTrajectory(String trajectoryName, String horizon, Path trajectoryDir, String userNni) throws IOException {
        return TrajectoryEntity.builder()
                .fileName(trajectoryName)
                .fileSize(Files.size(trajectoryDir))
                .createdBy(userNni)
                .version(1)
                .lastModificationContentDate(Files.getLastModifiedTime(trajectoryDir).toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime())
                .horizon(horizon)
                .checksum(computeChecksumByType(trajectoryDir, TrajectoryType.HYDRO_PARAMETERS_ME, horizon, null))
                .type(TrajectoryType.HYDRO_PARAMETERS_ME.name())
                .creationDate(LocalDateTime.now())
                .build();
    }


    private boolean isNumeric(Cell cell) {
        if (cell.getCellType() == CellType.NUMERIC) {
            return true;
        }
        if (cell.getCellType() == CellType.STRING) {
            try {
                Double.parseDouble(cell.getStringCellValue());
                return true;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return false;
    }

    private String getCellStringValue(Cell cell) {
        if (cell == null) return "";
        return getStringCell(cell.getRow(), cell.getColumnIndex());
    }

    private BigDecimal getNumericCellValue(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return null;
        }
        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                return BigDecimal.valueOf(cell.getNumericCellValue());
            } else if (cell.getCellType() == CellType.STRING) {
                String value = cell.getStringCellValue();
                if (value.isEmpty()) return null;
                return new BigDecimal(value);
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return null;
    }

    private Integer getIntCellValue(Cell cell) {
        BigDecimal decimal = getNumericCellValue(cell);
        return decimal != null ? decimal.intValue() : null;
    }

    private String getCellColumnLetter(int cellIndex) {
        StringBuilder sb = new StringBuilder();
        int temp = cellIndex;
        while (temp >= 0) {
            sb.insert(0, (char) ('A' + (temp % 26)));
            temp = temp / 26 - 1;
        }
        return sb.toString();
    }
}
