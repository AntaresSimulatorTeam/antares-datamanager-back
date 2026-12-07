package com.rte_france.antares.datamanager_back.service.dsr.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.DsrRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.AreaEntity;
import com.rte_france.antares.datamanager_back.repository.model.DsrClusterEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.dsr.DsrFileProcessorService;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.DsrClusterColumns;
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
import java.util.*;

import static com.rte_france.antares.datamanager_back.util.AreaNaming.isOthers;
import static com.rte_france.antares.datamanager_back.service.thermal.impl.ThermalFileProcessorServiceImpl.UNKNOWN_USER;
import static com.rte_france.antares.datamanager_back.util.Utils.*;
import static com.rte_france.antares.datamanager_back.util.excel_file_validators.ExcelCommonValidator.isRowEmpty;

@Slf4j
@Service
@RequiredArgsConstructor
public class DsrFileProcessorServiceImpl implements DsrFileProcessorService {
    private static final String ERROR_TRAJECTORY_FILE_NAME_PREFIX = "The trajectory file name must start with {0}";
    private static final String ERROR_DSR_MISSING_AREA_FOR_ROW = "Area is missing in DSR trajectory {0} for row: {1}";
    private static final String ERROR_DSR_CLUSTER_VALUE_TOO_LONG = "Value {0} too long in DSR Cluster trajectory {1} for area {2} and horizon {3}";
    private static final String ERROR_DSR_CLUSTER_VALUES_NOT_NUMERIC = "Values {0} for node {1} / cluster {2} must be numeric in DSR Cluster trajectory {3}";
    private static final String ERROR_DSR_CLUSTER_VALUES_NOT_INTEGER = "Values {0} for node {1} / cluster {2} must be integer in DSR Cluster trajectory {3}";
    private static final String ERROR_DSR_MODULATION_NOT_BOOLEAN = "Modulation for node {0} / cluster {1} are not boolean in DSR trajectory {2}";

    private final AntaresDataManagerProperties antaresDataManagerProperties;
    private final TrajectoryRepository trajectoryRepository;
    private final UserService userService;
    private final AreaRepository areaRepository;
    private final DsrRepository dsrRepository;

    private static final String DSR_PREFIX = "cluster_DSR_";

    @Transactional(rollbackFor = {IOException.class})
    @Override
    public TrajectoryEntity processDsrClusterFile(String trajectoryToUse, String horizon, Integer studyId, boolean isCivilYear, String area) throws IOException {
        // Check trajectory file name prefix
        boolean prefixMatch = startsWithIgnoreCase(trajectoryToUse, DSR_PREFIX);
        if (!prefixMatch) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(DSR_PREFIX))
                    .message(ERROR_TRAJECTORY_FILE_NAME_PREFIX)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        Path trajectoryFilePath = getTrajectoryFilePath(trajectoryToUse);
        List<String> studyAreas = areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA.toString()).stream().map(AreaEntity::getName).toList();
        List<DsrClusterEntity> dsrClusterEntities = buildDsrClusterEntities(horizon.split("-")[1], trajectoryFilePath, area, studyAreas);
        List<DsrClusterEntity> dsrClusterModulationRequired = dsrRepository.findAllDsrClusterEntitiesByStudyId(studyId);
        dsrClusterModulationRequired.addAll(dsrClusterEntities);
        
        boolean isSeriesTrue = dsrClusterModulationRequired.stream()
                .anyMatch(entity -> Boolean.TRUE.equals(entity.getModulation()));

        TrajectoryEntity trajectoryEntity = buildDsrClusterTrajectory(trajectoryFilePath, horizon, area, isSeriesTrue);

        dsrClusterEntities.forEach(dsrClusterEntity -> dsrClusterEntity.setTrajectory(trajectoryEntity));
        trajectoryEntity.setDsrClusterEntities(dsrClusterEntities);

        return trajectoryRepository.save(trajectoryEntity);
    }

    public Path getTrajectoryFilePath(String trajectoryToUse) throws IOException {
        //build the file path
        Path baseDirectory = Path.of(antaresDataManagerProperties.getNasDirectory())
                .resolve(antaresDataManagerProperties.getTrajectoryFilePath())
                .resolve(antaresDataManagerProperties.getDsrDirectory())
                .normalize();

        if (!baseDirectory.endsWith("/")) {
            baseDirectory = baseDirectory.resolve("");
        }

        //download the file
        Path trajectoryFilePath = baseDirectory.resolve(trajectoryToUse + ".xlsx").normalize();
        if (!trajectoryFilePath.startsWith(baseDirectory)) {
            throw new IOException("Path is outside of the target directory");
        }
        return trajectoryFilePath;
    }

    public static boolean startsWithIgnoreCase(String name, String prefix) {
        if (name == null) {
            return false;
        }
        return name.regionMatches(true, 0, prefix, 0, prefix.length());
    }


    private String getStringCellValue(Row row, int idx) {
        Cell cell = row.getCell(idx);
        return cell == null ? null : cell.getStringCellValue();
    }

    private boolean shouldIncludeRow(String rowArea, String areaParam) {
        return AreaNaming.sameArea(rowArea, areaParam) || isOthers(areaParam);
    }

    private void validateRow(String rowArea, String trajectoryFileName, int r) {
        if (rowArea == null || rowArea.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryFileName, String.valueOf(r)))
                    .message(ERROR_DSR_MISSING_AREA_FOR_ROW)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private void validateClusterNameLength(String clusterName, String trajectoryFileName, String rowArea, String horizon) {
        if (clusterName != null && clusterName.length() > 40) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(clusterName, trajectoryFileName, rowArea, horizon))
                    .message(ERROR_DSR_CLUSTER_VALUE_TOO_LONG)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private void validateNumericRange(Row header, Row row, int[] indexes, String rowArea, String clusterName, String trajectoryFileName) {
        List<String> wrongColumns = new ArrayList<>();

        for (int idx : indexes) {
            Cell cell = row.getCell(idx);

            if (!isNumericCell(cell)) {
                Cell headerCell = header.getCell(idx);
                String headerName = headerCell != null
                        ? headerCell.getStringCellValue()
                        : null;
                if(headerName!= null) wrongColumns.add(headerName);
            }
        }

        if (!wrongColumns.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", wrongColumns), rowArea, clusterName, trajectoryFileName))
                    .message(ERROR_DSR_CLUSTER_VALUES_NOT_NUMERIC)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private boolean isInteger(Cell cell) {
        return switch (cell.getCellType()) {
            case NUMERIC -> {
                double num = cell.getNumericCellValue();
                yield num % 1 == 0;
            }
            default -> false;
        };
    }

    private void validateIntegerRange(Row header, Row row, int[] indexes, String rowArea, String clusterName, String trajectoryFileName) {
        List<String> wrongColumns = new ArrayList<>();

        for (int idx : indexes) {
            Cell cell = row.getCell(idx);

            if (!isInteger(cell)) {
                Cell headerCell = header.getCell(idx);
                String headerName = headerCell != null
                        ? headerCell.getStringCellValue()
                        : null;
                if(headerName!= null) wrongColumns.add(headerName);
            }
        }
        if (!wrongColumns.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", wrongColumns), rowArea, clusterName, trajectoryFileName))
                    .message(ERROR_DSR_CLUSTER_VALUES_NOT_INTEGER)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private void validateBooleanValue(Row row, int idx, String rowArea, String clusterName, String trajectoryFileName) {
        if (getBooleanCellOrDefault(row, idx, false) == null) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(rowArea, clusterName, trajectoryFileName))
                    .message(ERROR_DSR_MODULATION_NOT_BOOLEAN)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private List<DsrClusterEntity> buildDsrClusterEntities(String horizon, Path trajectoryFilePath, String areaParam, List<String> studyAreas) throws IOException {
        List<DsrClusterEntity> results = new ArrayList<>();
        String trajectoryFileName = trajectoryFilePath.getFileName().toString();

        try (InputStream inputStream = Files.newInputStream(trajectoryFilePath); Workbook workbook = WorkbookFactory.create(inputStream)) {
            Sheet sheet = getRequiredSheet(workbook, horizon, trajectoryFilePath.getFileName().toString(), "DSR Cluster");
            Row header = sheet.getRow(0);
            checkMissingColumns(sheet, DsrClusterColumns.getAllColumnNames(), trajectoryFileName, TrajectoryType.DSR);

            List<String> fileAreas = new ArrayList<>();
            boolean onlyHeader = true;

            for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);

                onlyHeader = false;
                if (row == null || isRowEmpty(row)) continue;

                String rowArea = getStringCellValue(row, 1);

                // Zone must be present
                validateRow(rowArea, trajectoryFileName, r);

                Boolean toUse = getBooleanCellOrDefault(row, 0, false);
                if (toUse == null || !toUse) continue;

                fileAreas.add(rowArea);
                if (!shouldIncludeRow(rowArea, areaParam) || !AreaNaming.containsArea(studyAreas, rowArea)) {
                    continue;
                }
                String clusterName = getStringCellValue(row, 2);

                // Cluster name should not exceed 40 characters
                validateClusterNameLength(clusterName, trajectoryFileName, rowArea, horizon);

                int[] numericColumnIndexes = {3, 6, 8};
                validateNumericRange(header, row, numericColumnIndexes, rowArea, clusterName, trajectoryFileName);

                int[] integerColumnIndexes = {4, 5, 7};
                validateIntegerRange(header, row, integerColumnIndexes, rowArea, clusterName, trajectoryFileName);

                validateBooleanValue(row, 10, rowArea, clusterName, trajectoryFileName);

                DsrClusterEntity entity = mapRowToEntity(row, rowArea, clusterName);
                results.add(entity);
            }

            validateDataPresence(onlyHeader, trajectoryFileName, horizon);
            validateAreas(studyAreas, areaParam, fileAreas,trajectoryFileName, TrajectoryType.DSR);
        }
        return results;
    }

    private TrajectoryEntity buildDsrClusterTrajectory(Path trajectoryFilePath, String horizon, String areaParam, Boolean hasSeries) throws IOException {

        String createdBy = userService.getCurrentUserDetails() != null ? userService.getCurrentUserDetails().getNni() : UNKNOWN_USER;
        String fileName = getFileNameWithoutExtensionAndWithoutPrefix(trajectoryFilePath.getFileName().toString(), TrajectoryType.DSR.name());
        Optional<TrajectoryEntity> existingOpt = trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaAndTechnologyIgnoreCaseOrderByVersionDesc(fileName, TrajectoryType.DSR.name(), horizon, areaParam, null);

        TrajectoryEntity trajectory;
        if (existingOpt.isPresent() && checkTrajectoryVersion(trajectoryFilePath, existingOpt.get())) {
            // Same identifiers but different checksum -> version +1
            trajectory = buildTrajectory(trajectoryFilePath, existingOpt.get().getVersion(), horizon.split("-")[1], createdBy, TrajectoryType.DSR, areaParam, null, hasSeries);
        } else {
            // No existing or not same file -> new trajectory with version 1
            trajectory = buildTrajectory(trajectoryFilePath, 0, horizon.split("-")[1], createdBy, TrajectoryType.DSR, areaParam, null, hasSeries);
        }

        return trajectory;
    }

    private DsrClusterEntity mapRowToEntity(Row row, String rowArea, String clusterName) {
        DsrClusterEntity dsrClusterEntity = new DsrClusterEntity();

        dsrClusterEntity.setArea(rowArea);
        dsrClusterEntity.setName(clusterName);
        dsrClusterEntity.setToUse(getBooleanCellOrDefault(row, 0, false));
        dsrClusterEntity.setCapacity(BigDecimal.valueOf(row.getCell(3).getNumericCellValue()));
        dsrClusterEntity.setNbHourPerDay((int) row.getCell(4).getNumericCellValue());
        dsrClusterEntity.setMaxHourPerDay((int) row.getCell(5).getNumericCellValue());
        dsrClusterEntity.setPrice(BigDecimal.valueOf(row.getCell(6).getNumericCellValue()));
        dsrClusterEntity.setNbUnits((int) row.getCell(7).getNumericCellValue());
        dsrClusterEntity.setFoRate(BigDecimal.valueOf(row.getCell(8).getNumericCellValue()));
        dsrClusterEntity.setFoDuration((int) row.getCell(9).getNumericCellValue());
        dsrClusterEntity.setModulation(getBooleanCellOrDefault(row, 10, false));
        return dsrClusterEntity;
    }
}
