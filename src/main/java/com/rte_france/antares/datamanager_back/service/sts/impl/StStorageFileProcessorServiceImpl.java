package com.rte_france.antares.datamanager_back.service.sts.impl;

import com.rte_france.antares.datamanager_back.repository.model.AreaEntity;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.StConstraintsHoursEntity;
import com.rte_france.antares.datamanager_back.repository.model.StConstraintsParameterEntity;
import com.rte_france.antares.datamanager_back.repository.model.StStorageEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.sts.StStorageConstraintsFileProcessorService;
import com.rte_france.antares.datamanager_back.service.sts.StStorageFileProcessorService;
import com.rte_france.antares.datamanager_back.service.sts.StsTsFile;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import com.rte_france.antares.datamanager_back.util.Utils;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.StStorageColumns;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.rte_france.antares.datamanager_back.util.AreaNaming.isOthers;
import static com.rte_france.antares.datamanager_back.service.thermal.impl.ThermalFileProcessorServiceImpl.UNKNOWN_USER;
import static com.rte_france.antares.datamanager_back.util.Utils.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class StStorageFileProcessorServiceImpl implements StStorageFileProcessorService {
    private static final String ERROR_TRAJECTORY_NAME_MUST_START_WITH = " {0} Trajectory name must start with : {1} ";
    private static final String ERROR_ST_STORAGE_DATA_NOT_FOUND_FOR_HORIZON = "No ST Storage data found in the file for horizon: ";
    private static final String ERROR_AMBIGUOUS_STS_SERIES_FILE = "Ambiguous STS series file: {0}";
    private static final String ERROR_INVALID_STS_FILE = "Invalid STS file: {0}";
    private static final String ERROR_STS_CLUSTER_FILE_AMBIGUOUS = "STS cluster file is ambiguous for trajectory {0}";
    private static final String ERROR_FILE_ALREADY_PROCESSED_DOUBLE_SPACE = "File already processed  with same content : {0}";
    private static final String ERROR_NO_AREA_TRAJECTORY_AREAS_IN_STS = "None of the areas of trajectory AREA are present in STS trajectory ";
    private static final String ERROR_NO_NEW_STS_AREAS_TO_IMPORT = "No new STS areas to import for trajectory {0}; all study areas are already covered";
    private static final String ERROR_STS_MISSING_AREA_FOR_ROW = "Area is missing in STS trajectory {0} for row: {1}";
    private static final String ERROR_STS_NO_VALID_CLUSTER_NAME = "No valid cluster name found in the trajectory {0} for area {1} and horizon {2}";
    private static final String ERROR_STS_NO_VALID_CLUSTER_GROUP = "No valid cluster group found in the trajectory {0} for area {1} and horizon {2}";
    private static final String ERROR_STS_EMPTY_ALLOW_OVERFLOW = "Empty values found for Allow_overflow for area {0}, horizon {1} in {2} trajectory";
    private static final String ERROR_STS_ALLOW_OVERFLOW_NOT_BOOLEAN = "Waiting for boolean value(s) in column(s) Allow_overflow for area {0} in {1} trajectory";
    private static final String ERROR_STS_VALUES_NOT_NUMERIC = "Values Injection, Withdrawal, Storage, Efficiency_injection, Efficiency_withdrawal and Initial_level must be numeric in STS trajectory {0}";
    private static final String ERROR_STS_EFFICIENCY_AND_INITIAL_LEVEL_OUT_OF_RANGE = "Values Efficiency_injection and Initial_level must be between 0 and 1 in STS trajectory {0}";
    private static final String ERROR_STS_FLAGS_NOT_BOOLEAN = "Values Initial_level_optim, Enabled, Series and Constraints must be boolean in STS trajectory {0}";
    private static final String ERROR_STS_MISSING_TS_FILES = "Missing TS files: {0} for {1} in trajectory {2}";
    private static final String ERROR_STS_BATTERY_CONSTRAINTS_FILES_NOT_FOUND = "File(s) {0} not found under STS/{1}/constraints for trajectory {2}";
    private static final String ERROR_STS_SELECTED_AREA_NOT_IN_NODE_COLUMN = "Selected area {0} is not present in the 'node' column of STS trajectory {1}";

    private final AntaresDataManagerProperties antaresDataManagerProperties;
    private final TrajectoryRepository trajectoryRepository;
    private final UserService userService;
    private final AreaRepository areaRepository;
    private final StStorageConstraintsFileProcessorService stStorageConstraintsFileProcessorService;


    private static final Integer SERIES_INDEX = 11;
    private static final Integer CONSTRAINTS_INDEX = 12;
    private static final Integer ALLOW_OVERFLOW_INDEX = 13;
    private static final String SERIES_FILES = "series";
    private static final String CONSTRAINTS_FILES = "constraints";
    private static final String EXCEL_EXTENSION = ".xlsx";
    private static final String STS_TRAJECTORY_PREFIX = "cluster_";
    private final PathSecurityUtil pathSecurityUtil;


    @Transactional(rollbackFor = {IOException.class})
    @Override
    public TrajectoryEntity processStStorageFile(String trajectoryToUse, String horizon, Integer studyId, boolean isCivilYear, String areaParam, String technology) throws IOException {
        final String stsTrajectoryPrefix = STS_TRAJECTORY_PREFIX+ technology.toLowerCase() + "_";
        if (!trajectoryToUse.toLowerCase().startsWith(stsTrajectoryPrefix)) {
            throw BusinessException.builder()
                    .message(ERROR_TRAJECTORY_NAME_MUST_START_WITH)
                    .errorMessageArguments(List.of(trajectoryToUse, stsTrajectoryPrefix))
                    .build();
        }

        Path trajectoryFilePath = findTrajectoryFileCaseInsensitive(trajectoryToUse, technology);

        List<String> studyAreas = areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA.toString()).stream()
                .map(AreaEntity::getName)
                .toList();
        Set<AreaKey> existingStsAreas = isOthers(areaParam)
                ? AreaNaming.toAreaKeys(trajectoryRepository.findStStorageAreasByStudyIdAndTypeAndTechnology(studyId, TrajectoryType.STS.name(), technology))
                : Set.of();

        StringBuilder checksumBuilder = new StringBuilder();
        List<StStorageEntity> stStorageEntityList = buildStStorageLines(horizon.split("-")[1],
                trajectoryFilePath, areaParam, technology, studyAreas, studyId, existingStsAreas, checksumBuilder);
        boolean isSeriesTrue = stStorageEntityList.stream()
                .anyMatch(entity -> Boolean.TRUE.equals(entity.getSeries()) || Boolean.TRUE.equals(entity.getConstraintsFlag()));
        if (stStorageEntityList.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_ST_STORAGE_DATA_NOT_FOUND_FOR_HORIZON + horizon)
                    .build();
        }
        String checksum = calculateChecksum(checksumBuilder.toString());
        validateOptionalSeriesFiles(stStorageEntityList);
        TrajectoryEntity trajectoryEntity = buildStStorageTrajectory(trajectoryFilePath, horizon, areaParam,
                technology, isSeriesTrue, checksum, stStorageEntityList);
        stStorageEntityList.forEach(storage -> storage.setTrajectory(trajectoryEntity));
        trajectoryEntity.setStStorageEntities(stStorageEntityList);
        return trajectoryRepository.save(trajectoryEntity);
    }

    private void validateOptionalSeriesFiles(List<StStorageEntity> storages) throws IOException {
        for (StStorageEntity storage : storages) {
            if (storage.getTsPath() == null || storage.getTsPath().isBlank()) continue;
            Path directory = Path.of(storage.getTsPath()).toAbsolutePath().normalize();
            if (!Files.isDirectory(directory)) continue;
            try (Stream<Path> paths = Files.list(directory)) {
                List<Path> entries = paths.toList();
                for (StsTsFile optional : StsTsFile.optionalFiles()) {
                    List<Path> matches = entries.stream()
                            .filter(path -> path.getFileName().toString().equalsIgnoreCase(optional.fileName()))
                            .toList();
                    if (matches.size() > 1 || (matches.size() == 1 && !Files.isRegularFile(matches.getFirst()))) {
                        String path = directory.resolve(optional.fileName()).toString();
                        throw BusinessException.builder()
                                .message(matches.size() > 1 ? ERROR_AMBIGUOUS_STS_SERIES_FILE : ERROR_INVALID_STS_FILE)
                                .errorMessageArguments(List.of(path))
                                .httpStatus(HttpStatus.BAD_REQUEST).build();
                    }
                }
            }
        }
    }

    public Path findTrajectoryFileCaseInsensitive(String trajectoryFileName, String technology) throws IOException {
        Path root = Path.of(antaresDataManagerProperties.getNasDirectory())
                .resolve(antaresDataManagerProperties.getTrajectoryFilePath())
                .resolve(antaresDataManagerProperties.getStsDirectory());

        if (!Files.exists(root) || !Files.isDirectory(root)) {
            throw new NoSuchFileException("STS root not found: " + root);
        }

        Path techDir = findChildDirectoryIgnoreCase(root, technology).resolve("clusters");

        try (Stream<Path> s = Files.list(techDir)) {
            List<Path> files = s.filter(Files::isRegularFile).filter(p -> {
                String fn = p.getFileName().toString();
                return fn.equalsIgnoreCase(trajectoryFileName + EXCEL_EXTENSION) || fn.equalsIgnoreCase(trajectoryFileName + ".xls");
            }).toList();

            if (files.isEmpty()) {
                throw new NoSuchFileException("Trajectory file not found in " + techDir + " for '" + trajectoryFileName + "'");
            }
            if (files.size() > 1) {
                throw BusinessException.builder()
                        .message(ERROR_STS_CLUSTER_FILE_AMBIGUOUS)
                        .errorMessageArguments(List.of(trajectoryFileName))
                        .httpStatus(HttpStatus.BAD_REQUEST).build();
            }
            return files.getFirst();
        }
    }


    private TrajectoryEntity buildStStorageTrajectory(Path trajectoryFilePath, String horizon, String areaParam, String technology,
                                                      Boolean hasSeries, String checksum, List<StStorageEntity> storages) throws IOException {

        String createdBy = userService.getCurrentUserDetails() != null ? userService.getCurrentUserDetails().getNni() : UNKNOWN_USER;
        Optional<TrajectoryEntity> existingOpt = trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaAndTechnologyIgnoreCaseOrderByVersionDesc(getFileNameWithoutExtensionAndWithoutPrefix(trajectoryFilePath.getFileName().toString(), TrajectoryType.STS.name()), TrajectoryType.STS.name(), horizon, areaParam, technology);

        if (existingOpt.isPresent() && checksum.equals(existingOpt.get().getChecksum())
                && !bringsNewAreas(areaParam, storages, existingOpt.get())) {
            throw BusinessException.builder()
                    .message(ERROR_FILE_ALREADY_PROCESSED_DOUBLE_SPACE)
                    .errorMessageArguments(List.of(trajectoryFilePath.getFileName().toString()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        int previousVersion = existingOpt.map(TrajectoryEntity::getVersion).orElse(0);
        TrajectoryEntity trajectory = buildTrajectory(trajectoryFilePath, previousVersion, horizon.split("-")[1],
                createdBy, TrajectoryType.STS, areaParam, technology, hasSeries);
        trajectory.setChecksum(checksum);
        return trajectory;
    }

    // An OTHERS import skips the areas the other trajectories already cover
    // so we need to check if a new import will bring new areas
    private static boolean bringsNewAreas(String areaParam, List<StStorageEntity> storages, TrajectoryEntity existing) {
        if (!isOthers(areaParam)) {
            return false;
        }
        Set<AreaKey> storedAreas = AreaNaming.toAreaKeys(existing.getStStorageEntities().stream()
                .map(StStorageEntity::getArea)
                .toList());
        return storages.stream().anyMatch(storage -> !AreaNaming.hasArea(storedAreas, storage.getArea()));
    }

    private List<StStorageEntity> buildStStorageLines(String horizon, Path trajectoryFilePath,
                                                      String areaParam, String technology, List<String> studyAreas,
                                                      Integer studyId, Set<AreaKey> existingStsAreas,
                                                      StringBuilder checksumBuilder) throws IOException {
        List<StStorageEntity> results = new ArrayList<>();
        String trajectoryFileName = trajectoryFilePath.getFileName().toString();
        // Parse additional constraints once and cache by area
        Map<String, List<StConstraintsParameterEntity>> constraintsParamsCache = new HashMap<>();

        try (InputStream inputStream = Files.newInputStream(trajectoryFilePath); Workbook workbook = WorkbookFactory.create(inputStream)) {
            Sheet sheet = getRequiredSheet(workbook, horizon, trajectoryFilePath.getFileName().toString(), TrajectoryType.STS.name());

            String[] expectedColumns = StStorageColumns.getAllColumnNames();
            checkMissingColumns(sheet, expectedColumns, trajectoryFileName, TrajectoryType.STS);

            var foundStudyArea = processSheetRows(sheet, trajectoryFilePath, areaParam, technology, studyAreas,
                    studyId, horizon, constraintsParamsCache, results, trajectoryFileName, existingStsAreas, checksumBuilder);

            // The selected area must be present in the file's 'node' column, except when area is OTHERS.
            validateSelectedAreaPresence(areaParam, results, trajectoryFileName);

            if (!foundStudyArea) {
                throw BusinessException.builder()
                        .message(ERROR_NO_AREA_TRAJECTORY_AREAS_IN_STS + trajectoryFileName)
                        .build();
            }
            if (isOthers(areaParam) && results.isEmpty()) {
                throw BusinessException.builder()
                        .message(ERROR_NO_NEW_STS_AREAS_TO_IMPORT)
                        .errorMessageArguments(List.of(trajectoryFileName))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
        }
        return results;
    }

    private boolean processSheetRows(Sheet sheet, Path trajectoryFilePath, String areaParam, String technology,
                                     List<String> studyAreas, Integer studyId, String horizon,
                                     Map<String, List<StConstraintsParameterEntity>> constraintsParamsCache,
                                     List<StStorageEntity> results, String trajectoryFileName,
                                     Set<AreaKey> existingStsAreas,
                                     StringBuilder checksumBuilder) throws IOException {
        boolean foundStudyArea = false;
        boolean constraintsParametersLoaded = false;

        for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) { // skip header
            Row row = sheet.getRow(r);
            if (row == null || isRowEmpty(row)) continue;

            String rowArea = getStringCellValue(row, 0);
            String clusterName = getStringCellValue(row, 1);

            // Zone must be present
            validateMandatoryArea(rowArea, trajectoryFileName, r);

            if (!shouldIncludeRow(rowArea, areaParam) || !AreaNaming.containsArea(studyAreas, rowArea)) {
                continue;
            }
            foundStudyArea = true;
            if (isOthers(areaParam)
                    && existingStsAreas.contains(AreaKey.of(rowArea))) {
                continue;
            }

            validateRowFields(row, clusterName, trajectoryFileName, rowArea, horizon);
            Boolean rowConstraintsFlag = getBooleanCell(row, CONSTRAINTS_INDEX);
            if (Boolean.TRUE.equals(rowConstraintsFlag) && !constraintsParametersLoaded) {
                buildStsParameters(trajectoryFilePath, areaParam, technology, studyAreas, trajectoryFileName, constraintsParamsCache);
                constraintsParametersLoaded = true;
            }
            StStorageEntity entity = mapRowToEntity(row, trajectoryFilePath, technology, rowArea,
                    clusterName, trajectoryFileName, studyAreas, areaParam, studyId, rowConstraintsFlag, constraintsParamsCache);
            results.add(entity);
            appendStStorageRowToChecksum(entity, checksumBuilder);
        }
        return foundStudyArea;
    }

    private void appendStStorageRowToChecksum(StStorageEntity entity, StringBuilder checksumBuilder) {
        checksumBuilder.append(entity.getArea()).append("|")
                .append(entity.getName()).append("|")
                .append(entity.getGroupe()).append("|")
                .append(entity.getInjection()).append("|")
                .append(entity.getWithdrawal()).append("|")
                .append(entity.getStorage()).append("|")
                .append(entity.getEfficiencyInjection()).append("|")
                .append(entity.getEfficiencyWithdrawal()).append("|")
                .append(entity.getInitialLevel()).append("|")
                .append(entity.getInitialLevelOptim()).append("|")
                .append(entity.getEnabled()).append("|")
                .append(entity.getSeries()).append("|")
                .append(entity.getConstraintsFlag()).append("|")
                .append(entity.getAllowOverflow()).append("\n");
    }

    private void validateMandatoryArea(String rowArea, String trajectoryFileName, int rowIndex){
        if (rowArea == null || rowArea.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryFileName, String.valueOf(rowIndex)))
                    .message(ERROR_STS_MISSING_AREA_FOR_ROW)
                    .build();
        }
    }

    private void validateRowFields(Row row, String clusterName, String trajectoryFileName, String rowArea, String horizon){
        String groupName = getStringCellValue(row, 2);
        // Cluster name is mandatory
        if (clusterName == null || clusterName.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryFileName, rowArea, horizon))
                    .message(ERROR_STS_NO_VALID_CLUSTER_NAME)
                    .build();
        }

        // Group name is mandatory
        if (groupName == null || groupName.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryFileName, rowArea, horizon))
                    .message(ERROR_STS_NO_VALID_CLUSTER_GROUP)
                    .build();
        }

        validateNumericRange(row, 3, 8, trajectoryFileName);
        validateZeroToOneRange(row, trajectoryFileName);
        validateBooleanRange(row, 9, 12, trajectoryFileName);
        validateAllowOverflow(row, horizon, rowArea, trajectoryFileName);
    }

    private void validateAllowOverflow(Row row, String horizon, String area, String trajectoryFileName) {
        Cell cell = row.getCell(ALLOW_OVERFLOW_INDEX);
        boolean empty = cell == null || cell.getCellType() == CellType.BLANK;
        if (!empty) {
            CellType type = cell.getCellType() == CellType.FORMULA
                    ? cell.getCachedFormulaResultType() : cell.getCellType();
            empty = type == CellType.BLANK
                    || (type == CellType.STRING && cell.getStringCellValue().trim().isEmpty());
        }
        if (empty) {
            throw BusinessException.builder()
                    .message(ERROR_STS_EMPTY_ALLOW_OVERFLOW)
                    .errorMessageArguments(List.of(area, horizon, trajectoryFileName))
                    .build();
        }
        if (!isBooleanCell(cell)) {
            throw BusinessException.builder()
                    .message(ERROR_STS_ALLOW_OVERFLOW_NOT_BOOLEAN)
                    .errorMessageArguments(List.of(area, trajectoryFileName))
                    .build();
        }
    }

    private void buildStsParameters(Path trajectoryFilePath, String areaParam, String technology, List<String> studyAreas, String trajectoryFileName, Map<String, List<StConstraintsParameterEntity>> constraintsParamsCache) throws IOException {
        // Read constraints file once before processing storages
        Path constraintsPath = buildStsOptionalFilesPath(trajectoryFilePath, areaParam, technology, "", CONSTRAINTS_FILES);
        Path additionalConstraintsPath = pathSecurityUtil.resolveSafePath(constraintsPath.resolve(StsTsFile.ADDITIONAL_CONSTRAINTS.fileName()));

        if (Files.exists(additionalConstraintsPath)) {
            log.info("Reading STS additional constraints file={} for trajectory={}, area={}",
                    additionalConstraintsPath, trajectoryFileName, areaParam);
            List<StConstraintsParameterEntity> allParams =
                    stStorageConstraintsFileProcessorService.processConstraintsParametersAnHoursFile(
                            additionalConstraintsPath,
                            areaParam,
                            studyAreas,
                            technology,
                            "",
                            trajectoryFileName,
                            null
                    );
            constraintsParamsCache.put(areaParam, allParams);
        }
    }

    private boolean shouldIncludeRow(String rowArea, String areaParam) {
        return AreaNaming.sameArea(rowArea, areaParam) || isOthers(areaParam);
    }

    private String getStringCellValue(Row row, int idx) {
        Cell cell = row.getCell(idx);
        return cell == null ? null : cell.getStringCellValue();
    }

    private void validateNumericRange(Row row, int fromIdx, int toIdx, String trajectoryFileName) {
        for (int idx = fromIdx; idx <= toIdx; idx++) {
            Cell numericCell = row.getCell(idx);
            if (!isNumericCell(numericCell)) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(trajectoryFileName))
                        .message(ERROR_STS_VALUES_NOT_NUMERIC)
                        .build();
            }
        }
    }

    private void validateZeroToOneRange(Row row, String trajectoryFileName) {
        int[] indices = {6, 8}; // Efficiency_injection (G), Initial_level (I)
        for (int idx : indices) {
            double value = row.getCell(idx).getNumericCellValue();
            if (value < 0 || value > 1) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(trajectoryFileName))
                        .message(ERROR_STS_EFFICIENCY_AND_INITIAL_LEVEL_OUT_OF_RANGE)
                        .build();
            }
        }
    }

    private void validateBooleanRange(Row row, int fromIdx, int toIdx, String trajectoryFileName) {
        for (int idx = fromIdx; idx <= toIdx; idx++) {
            Cell cell = row.getCell(idx);
            if (!isBooleanCell(cell)) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(trajectoryFileName))
                        .message(ERROR_STS_FLAGS_NOT_BOOLEAN)
                        .build();
            }
        }
    }


    private StStorageEntity mapRowToEntity(Row row, Path trajectoryFilePath, String technology, String rowAreaName, String clusterName,
                                           String trajectoryFileName,
                                           List<String> studyAreas,
                                           String areaParam,
                                           Integer studyId,
                                           Boolean stsConstraintsFlag,
                                           Map<String, List<StConstraintsParameterEntity>> constraintsParamsCache) throws IOException {
        StStorageEntity stStorageEntity = new StStorageEntity();

        // Series/TS files handling
        Boolean stsSeriesFilesFlag = getBooleanCell(row, SERIES_INDEX);
        if (Boolean.TRUE.equals(stsSeriesFilesFlag)) {
            Path stsTsPath = buildStsOptionalFilesPath(trajectoryFilePath, rowAreaName, technology, clusterName, SERIES_FILES);
            List<String> missingFiles = isOptionalStsFileMissing(stsTsPath, SERIES_FILES, null);
            if (!missingFiles.isEmpty()) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(String.join(", ", missingFiles), rowAreaName, trajectoryFileName))
                        .message(ERROR_STS_MISSING_TS_FILES)
                        .build();
            }
            stStorageEntity.setTsPath(stsTsPath.toString());
        }
        if (Boolean.TRUE.equals(stsConstraintsFlag)) {
            log.info("STS constraints enabled for trajectory={}, area={}, cluster={}", trajectoryFileName, rowAreaName, clusterName);
            Path stsConstraintsPath = buildStsOptionalFilesPath(trajectoryFilePath, null, technology, null, CONSTRAINTS_FILES);
            List<String> missingFiles = isOptionalStsFileMissing(stsConstraintsPath, CONSTRAINTS_FILES, trajectoryFileName);
            if (!missingFiles.isEmpty()) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(String.join(", ", missingFiles), technology, trajectoryFileName))
                        .message(ERROR_STS_BATTERY_CONSTRAINTS_FILES_NOT_FOUND)
                        .build();
            }
            handleStsConstraints(
                    trajectoryFilePath,
                    rowAreaName,
                    technology,
                    clusterName,
                    trajectoryFileName,
                    areaParam,
                    studyAreas,
                    stStorageEntity,
                    studyId,
                    constraintsParamsCache);
        }
        stStorageEntity.setArea(rowAreaName);
        stStorageEntity.setName(clusterName);
        stStorageEntity.setGroupe(getStringCellValue(row, 2));
        stStorageEntity.setInjection(BigDecimal.valueOf(row.getCell(3).getNumericCellValue()));
        stStorageEntity.setWithdrawal(BigDecimal.valueOf(row.getCell(4).getNumericCellValue()));
        stStorageEntity.setStorage(BigDecimal.valueOf(row.getCell(5).getNumericCellValue()));
        stStorageEntity.setEfficiencyInjection(BigDecimal.valueOf(row.getCell(6).getNumericCellValue()));
        stStorageEntity.setEfficiencyWithdrawal(BigDecimal.valueOf(row.getCell(7).getNumericCellValue()));
        stStorageEntity.setInitialLevel(BigDecimal.valueOf(row.getCell(8).getNumericCellValue()));
        stStorageEntity.setInitialLevelOptim(getBooleanCell(row, 9));
        stStorageEntity.setEnabled(getBooleanCell(row, 10));
        stStorageEntity.setSeries(stsSeriesFilesFlag);
        stStorageEntity.setConstraintsFlag(stsConstraintsFlag);
        stStorageEntity.setAllowOverflow(Utils.getBooleanCell(row, ALLOW_OVERFLOW_INDEX));
        return stStorageEntity;
    }

    private void validateSelectedAreaPresence(String areaParam, List<StStorageEntity> results, String trajectoryFileName) {
        List<String> fileAreas = results.stream()
                .map(StStorageEntity::getArea)
                .toList();
        if (!areaParam.isBlank() && !isOthers(areaParam) && !AreaNaming.containsArea(fileAreas, areaParam)) {
            throw BusinessException.builder()
                    .message(ERROR_STS_SELECTED_AREA_NOT_IN_NODE_COLUMN)
                    .errorMessageArguments(List.of(areaParam, trajectoryFileName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    public Path buildStsOptionalFilesPath(Path trajectoryFilePath, String areaParam, String technology, String clusterName, String optionalFilesType) throws IOException {


        Path root = Path.of(antaresDataManagerProperties.getNasDirectory())
                .resolve(antaresDataManagerProperties.getTrajectoryFilePath())
                .resolve(antaresDataManagerProperties.getStsDirectory())
                .toAbsolutePath().normalize();
        Path techDir = findChildDirectoryIgnoreCase(root, technology).resolve(optionalFilesType);
        if(SERIES_FILES.equals(optionalFilesType)) {
            // \\\'STS\\<tech>\\series\\<trajectoire>\\<nom du cluster>\\<area>\\*
            Path trajectoryDir = findChildDirectoryIgnoreCase(techDir, getFileNameWithoutExtensionAndWithoutPrefix(trajectoryFilePath.getFileName().toString(), TrajectoryType.STS.name()));
            Path clusterSeriesDir = findChildDirectoryIgnoreCase(trajectoryDir, clusterName);
            return findChildDirectory(clusterSeriesDir, name -> AreaNaming.sameArea(name, areaParam))
                    .orElse(clusterSeriesDir.resolve(areaParam)).normalize();
        }

        else if(CONSTRAINTS_FILES.equals(optionalFilesType)) {
            // \\\'STS\\<tech>\\constraints\\
            return techDir;
        }

        throw new IllegalArgumentException("Invalid optionalFilesType: " + optionalFilesType);
    }

    private static List<String> isOptionalStsFileMissing(Path pathForFilesSts, String optionalFilesType, String trajectoryFileName) {
        if (SERIES_FILES.equals(optionalFilesType)) {
            String[] requiredFiles = StsTsFile.allFileNames();
            if (!Files.exists(pathForFilesSts) || !Files.isDirectory(pathForFilesSts)) {
                log.warn("ST Storage series directory not found: {}", pathForFilesSts);
                return Arrays.asList(requiredFiles);
            }

            File[] files = pathForFilesSts.toFile().listFiles();
            if (files == null || files.length == 0) {
                log.warn("Unable to list files in ST Storage series directory: {}", pathForFilesSts);
                return Arrays.asList(requiredFiles);
            }

            return areRequiredFilesMissing(files, requiredFiles);
        }

        if (CONSTRAINTS_FILES.equals(optionalFilesType)) {
            String constraintsCapacityFile = getFileNameWithoutExtensionAndWithoutPrefix(trajectoryFileName, TrajectoryType.STS.name()) + EXCEL_EXTENSION;
            String[] requiredFiles = {StsTsFile.ADDITIONAL_CONSTRAINTS.fileName(), constraintsCapacityFile};
            if (!Files.exists(pathForFilesSts) || !Files.isDirectory(pathForFilesSts)) {
                log.warn("ST Storage constraints directory not found: {}", pathForFilesSts);
                return Arrays.asList(requiredFiles);
            }

            File[] files = pathForFilesSts.toFile().listFiles();
            if (files == null || files.length == 0) {
                log.warn("Unable to list files in ST Storage constraints directory: {}", pathForFilesSts);
                return Arrays.asList(requiredFiles);
            }
            return areRequiredFilesMissing(files, requiredFiles);
        }

        return Collections.emptyList();
    }

    private static List<String> areRequiredFilesMissing(File[] files, String[] requiredFiles) {
        List<String> missingFiles = new ArrayList<>();
        for (String req : requiredFiles) {
            boolean found = Arrays.stream(files)
                    .anyMatch(f -> f.getName().equalsIgnoreCase(req));
            if (!found) {
                missingFiles.add(req);
            }
        }
        return missingFiles;
    }
    private boolean isRowEmpty(Row row) {
        for (int c = 0; c <= 12; c++) {
            Cell cell = row.getCell(c);
            if (cell != null && cell.getCellType() != CellType.BLANK) return false;
        }
        return true;
    }

    public void handleStsConstraints(Path trajectoryFilePath,
                                     String rowAreaName,
                                     String technology,
                                     String clusterName,
                                     String trajectoryFileName,
                                     String areaParam,
                                     List<String> studyAreas,
                                     StStorageEntity storage,
                                     Integer studyId,
                                     Map<String, List<StConstraintsParameterEntity>> constraintsParamsCache) throws IOException {

        // Get cached parameters for this area
        List<StConstraintsParameterEntity> parsedTemplateParams = constraintsParamsCache.getOrDefault(areaParam, List.of());

        if (parsedTemplateParams.isEmpty()) {
            log.info("No constraints parameters found for area={}, cluster={}", areaParam, clusterName);
            return;
        }

        Path constraintsPath = buildStsOptionalFilesPath(
                trajectoryFilePath,
                rowAreaName,
                technology,
                clusterName,
                CONSTRAINTS_FILES
        );

        // Filter parameters by storage's area and cluster
        List<StConstraintsParameterEntity> filteredParams = parsedTemplateParams.stream()
                .filter(p -> AreaNaming.sameArea(p.getZone(), rowAreaName)
                        && p.getCluster().equalsIgnoreCase(clusterName))
                .toList();

        if (filteredParams.isEmpty()) {
            log.info("No matching constraints for trajectory={}, area={}, cluster={}",
                    trajectoryFileName, rowAreaName, clusterName);
            return;
        }

        // Clone filtered parameters (for concurrency)
        List<StConstraintsParameterEntity> filteredNewParams = deepCopyParams(filteredParams);
        log.info("STS constraints assigned to trajectory={}, area={}, cluster={}: filteredCount={}",
                trajectoryFileName, rowAreaName, clusterName, filteredNewParams.size());

        filteredNewParams.forEach(p -> p.setStorage(storage));
        storage.setParameters(filteredNewParams);

        String constraintsCapacityFileName =
                getFileNameWithoutExtensionAndWithoutPrefix(
                        trajectoryFileName,
                        TrajectoryType.STS.name()
                ) + EXCEL_EXTENSION;
        Path fullConstraintsPath = constraintsPath.resolve(constraintsCapacityFileName);
        storage.setConstraintsPath(fullConstraintsPath.toString());
    }



    /**
     * Merges the new parameters into the storage entity's parameter list, ensuring that
     * any existing parameters with the same key are replaced by the new parameters.
     *
     * @param storage the storage entity containing the existing list of parameters
     * @param newParams a list of new parameters to be merged with the existing parameters
     */
    private void mergeWithPriority(StStorageEntity storage,
                                   List<StConstraintsParameterEntity> newParams) {

        if (storage.getParameters() == null) {
            storage.setParameters(new ArrayList<>());
        }

        Map<String, StConstraintsParameterEntity> map = storage.getParameters().stream()
                .collect(Collectors.toMap(
                        this::buildKey,
                        Function.identity(),
                        (a, b) -> a
                ));

        for (StConstraintsParameterEntity newParam : newParams) {
            String key = buildKey(newParam);
            map.put(key, newParam); // remplace si doublon
        }

        storage.setParameters(new ArrayList<>(map.values()));
    }

    private String buildKey(StConstraintsParameterEntity p) {
        return (p.getName() + "|" + AreaNaming.keyPart(p.getZone()) + "|" + p.getCluster()).toLowerCase(Locale.ROOT);
    }

    private List<StConstraintsParameterEntity> deepCopyParams(List<StConstraintsParameterEntity> source) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        return source.stream().map(this::deepCopyParam).toList();
    }

    private StConstraintsParameterEntity deepCopyParam(StConstraintsParameterEntity source) {
        StConstraintsParameterEntity copy = new StConstraintsParameterEntity();
        copy.setName(source.getName());
        copy.setZone(source.getZone());
        copy.setCluster(source.getCluster());
        copy.setVariable(source.getVariable());
        copy.setOperator(source.getOperator());
        copy.setEnabled(source.getEnabled());

        List<StConstraintsHoursEntity> copiedHours =
                Optional.ofNullable(source.getHours()).orElse(List.of()).stream().map(hour -> {
                    StConstraintsHoursEntity h =
                            new StConstraintsHoursEntity();
                    h.setOccurrence(hour.getOccurrence());
                    h.setStartHour(hour.getStartHour());
                    h.setEndHour(hour.getEndHour());
                    h.setParameter(copy);
                    return h;
                }).toList();
        copy.setHours(new ArrayList<>(copiedHours));
        return copy;
    }
}
