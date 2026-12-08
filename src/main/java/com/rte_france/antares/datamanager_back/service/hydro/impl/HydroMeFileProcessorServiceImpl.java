package com.rte_france.antares.datamanager_back.service.hydro.impl;

import com.rte_france.antares.datamanager_back.service.multi_energy.MultiEnergyCoherenceCheckService;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.HydroWaterValuesFileUtil;
import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.dto.UserInfoDto;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.*;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.common.impl.TrajectoryServiceImpl;
import com.rte_france.antares.datamanager_back.service.hydro.HydroMeFileProcessorService;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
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

import static com.rte_france.antares.datamanager_back.util.Utils.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class HydroMeFileProcessorServiceImpl implements HydroMeFileProcessorService {
    private static final String ERROR_USER_NNI_COULD_NOT_BE_DETERMINED = "User NNI could not be determined";
    private static final String ERROR_FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT_SPACE_COLON = "File already processed with same content : {0}";
    private static final String ERROR_FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT = "File already processed with same content: {0}";
    private static final String ERROR_HYDRO_ME_NO_AREA_IN_AREA_ME = "No area from the HYDRO_ME trajectory is present in the AREA_ME trajectory";
    private static final String ERROR_HYDRO_ME_CAPACITY_NODE_COLUMN_MISSING = "Node column must be filled in HYDRO_ME Capacity trajectory ";
    private static final String ERROR_HYDRO_ME_CAPACITY_NODE_COLUMN_MAX_LENGTH = "Node column cannot exceed 60 characters in HYDRO_ME Capacity trajectory ";
    private static final String ERROR_HYDRO_ME_CAPACITY_MISSING_TIMESTEP_VALUE = "Missing {0} for {1} - timestep in HYDRO_ME Capacity trajectory {0}";
    private static final String ERROR_HYDRO_ME_CAPACITY_MISSING_HORIZON = "Missing horizon {0} in HYDRO_ME Capacity trajectory {1}";
    private static final String ERROR_HYDRO_ME_CAPACITY_COLUMN_NOT_NUMERIC = "Column {0} must be numeric in HYDRO_ME Capacity trajectory {1}";
    private static final String ERROR_HYDRO_ME_CAPACITY_INVALID_TIMESTEP_UNIT = "Column {0} must be 'daily', 'hourly' or 'annual' only in HYDRO_ME Capacity trajectory {1}";

    private final TrajectoryRepository trajectoryRepository;
    private final UserService userService;
    private final AntaresDataManagerProperties antaresDataManagerProperties;
    private final HydroCapacityMeRepository hydroCapacityMeRepository;
    private final TrajectoryServiceImpl trajectoryService;
    private final HydroReservoirLevelsMeFileProcessorServiceImpl hydroReservoirLevelsMeFileProcessorService;
    private final MultiEnergyCoherenceCheckService multiEnergyCoherenceCheckService;


    private static final String RESERVOIR_CAPACITY_COLUMN = "Reservoir Capacity [MWh]";
    private static final String GENERATING_PMAX_TIMESTEP_COLUMN = "Generating Pmax - timestep (daily/annual)";
    private static final String GENERATING_PMAX_COLUMN = "Generating Pmax [MW]";
    private static final String HOURS_GENERATING_PMAX_COLUMN = "hours at generating Pmax";
    private static final String PUMPING_PMAX_TIMESTEP_COLUMN = "Pumping Pmax - timestep (daily/annual)";
    private static final String PUMPING_PMAX_COLUMN = "Pumping Pmax [MW]";
    private static final String HOURS_PUMPING_PMAX_COLUMN = "hours at pumping Pmax";
    private static final String DAILY = "daily";

    private static final String GENERATING_PMAX_DAILY_TS_DIR = "Generating Pmax daily ts";
    private static final String PUMPING_PMAX_DAILY_TS_DIR = "Pumping Pmax daily ts";


    @Transactional(rollbackFor = {IOException.class})
    @Override
    public TrajectoryEntity processHydroCapacityMeFile(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        return saveHydroCapacityMeTrajectoryInDb(trajectoryToUse, horizon, studyId);
    }

    @Transactional(rollbackFor = {IOException.class})
    @Override
    public TrajectoryEntity processHydroWaterValuesMeDirectory(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        return saveHydroWaterValuesMeTrajectoryInDb(trajectoryToUse, horizon, studyId);
    }

    public TrajectoryEntity saveHydroCapacityMeTrajectoryInDb(String trajectoryToUse, String horizon, Integer studyId) throws IOException {

        String userNni = Optional.ofNullable(userService.getCurrentUserDetails())
                .map(UserInfoDto::getNni)
                .orElseThrow(() ->
                        BusinessException.builder()
                                .message(ERROR_USER_NNI_COULD_NOT_BE_DETERMINED)
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build());
        
        String nasDir = antaresDataManagerProperties.getNasDirectory();
        String trajFilePath = antaresDataManagerProperties.getTrajectoryFilePath();
        String directoryByType = antaresDataManagerProperties.getHydroCapacityMeDirectory();
        Path trajectoryPath = buildTrajectoryPath(nasDir, trajFilePath, directoryByType, trajectoryToUse);
        
        try (InputStream fis = Files.newInputStream(trajectoryPath);
             Workbook workbook = WorkbookFactory.create(fis)) {
            
            validateHydroCapacityMeExcelFile(workbook, trajectoryToUse, horizon);
            
            Optional<TrajectoryEntity> existingTrajectoryOpt = trajectoryRepository
                    .findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(trajectoryToUse, horizon, TrajectoryType.HYDRO_CAPACITY_ME.name());

            if (existingTrajectoryOpt.isPresent()) {
                TrajectoryEntity existingTrajectory = existingTrajectoryOpt.get();
                if (isSameFileWithSameContent(trajectoryPath, existingTrajectory, TrajectoryType.HYDRO_CAPACITY_ME)) {
                    throw BusinessException.builder()
                            .message(ERROR_FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT_SPACE_COLON)
                            .errorMessageArguments(List.of(trajectoryToUse))
                            .httpStatus(HttpStatus.BAD_REQUEST)
                            .build();
                }
                TrajectoryEntity newTrajectory = buildNewHydroCapacityMeTrajectory(trajectoryToUse, horizon, trajectoryPath, userNni);
                newTrajectory.setVersion(existingTrajectory.getVersion() + 1);
                TrajectoryEntity savedTrajectory = trajectoryRepository.save(newTrajectory);
                insertHydroCapacityMeData(workbook, horizon, trajectoryPath, savedTrajectory, studyId);
                return savedTrajectory;
            }

            TrajectoryEntity newTrajectory = buildNewHydroCapacityMeTrajectory(trajectoryToUse, horizon, trajectoryPath, userNni);
            TrajectoryEntity savedTrajectory = trajectoryRepository.save(newTrajectory);
            insertHydroCapacityMeData(workbook, horizon, trajectoryPath, savedTrajectory, studyId);
            return savedTrajectory;
        }
    }

    public TrajectoryEntity saveHydroWaterValuesMeTrajectoryInDb(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        String userNni = Optional.ofNullable(userService.getCurrentUserDetails())
                .map(UserInfoDto::getNni)
                .orElseThrow(() ->
                        BusinessException.builder()
                                .message(ERROR_USER_NNI_COULD_NOT_BE_DETERMINED)
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build());

        Path trajectoryPath = trajectoryService.buildTrajectoryPath(trajectoryToUse, TrajectoryType.HYDRO_WATER_VALUES_ME);

        validateHydroWaterValuesMeDirectory(trajectoryPath, trajectoryToUse, studyId, horizon);

        Optional<TrajectoryEntity> existingTrajectoryOpt = trajectoryRepository
                .findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(trajectoryToUse, horizon, TrajectoryType.HYDRO_WATER_VALUES_ME.name());

        if (existingTrajectoryOpt.isPresent()) {
            TrajectoryEntity existingTrajectory = existingTrajectoryOpt.get();
            if (isSameFileWithSameContent(trajectoryPath, existingTrajectory, TrajectoryType.HYDRO_WATER_VALUES_ME)) {
                throw BusinessException.builder()
                        .message(ERROR_FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT)
                        .errorMessageArguments(List.of(trajectoryToUse))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            TrajectoryEntity newTrajectory = buildNewHydroWaterValuesMeTrajectory(trajectoryToUse, horizon, trajectoryPath, userNni);
            newTrajectory.setVersion(existingTrajectory.getVersion() + 1);
            return trajectoryRepository.save(newTrajectory);
        }

        TrajectoryEntity newTrajectory = buildNewHydroWaterValuesMeTrajectory(trajectoryToUse, horizon, trajectoryPath, userNni);
        return trajectoryRepository.save(newTrajectory);
    }

    private void validateHydroWaterValuesMeDirectory(Path trajectoryPath, String trajectoryName, Integer studyId , String horizon) throws IOException {
        hydroReservoirLevelsMeFileProcessorService.validateHydroExcelDirectory(
                trajectoryPath,
                trajectoryName,
                horizon,
                studyId,
       true,
                HydroWaterValuesFileUtil::matchesNode
        );
    }

    private void insertHydroCapacityMeData(Workbook workbook, String horizon, Path trajectoryPath, TrajectoryEntity trajectory, Integer studyId) {
        String horizonYear = horizon.matches("^\\d{4}-\\d{4}$") ? String.valueOf(Integer.parseInt(horizon.split("-")[0]) + 1) : horizon;
        processHorizonSheet(workbook, horizonYear, trajectory, trajectoryPath, studyId);
    }


    private void processHorizonSheet(Workbook workbook, String horizonYear, TrajectoryEntity trajectory, Path trajectoryPath, Integer studyId) {
        Sheet sheet = workbook.getSheet(horizonYear);
        List<HydroCapacityMeEntity> hydroCapacityMeEntities = new ArrayList<>();
        if (sheet == null) return;

        // Get all nodes from AREA_ME trajectory for the study
        Set<AreaKey> areasMeNodes = multiEnergyCoherenceCheckService.getAreasMe(studyId);

        var  dailyFlags = new boolean[2];

        for (Row row : sheet) {
            if (row.getRowNum() == 0) continue;
            processRow(row, trajectory, areasMeNodes, hydroCapacityMeEntities, dailyFlags);
        }

        // Validate that all nodes in HYDRO_ME_CAPACITY exist in AREAS_ME
        if (hydroCapacityMeEntities.isEmpty()) {
                throw BusinessException.builder()
                        .message(ERROR_HYDRO_ME_NO_AREA_IN_AREA_ME)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
        }

        // Validate time series directories
        if (dailyFlags[0]) {
            validateTimeSeriesDirectory(trajectoryPath, GENERATING_PMAX_DAILY_TS_DIR, trajectory.getFileName());
        }
        if (dailyFlags[1]) {
            validateTimeSeriesDirectory(trajectoryPath, PUMPING_PMAX_DAILY_TS_DIR, trajectory.getFileName());
        }
    }

    private void processRow(Row row, TrajectoryEntity trajectory, Set<AreaKey> areasMeNodes, List<HydroCapacityMeEntity> hydroCapacityMeEntities, boolean[] dailyFlags){
        String node = getCellStringValue(row, 0);

        String generatingTimestep = getCellStringValue(row, 2);
        String pumpingTimestep = getCellStringValue(row, 5);

        // Validation during single pass
        if (node != null && !node.trim().isEmpty()) {
            if (!AreaNaming.hasArea(areasMeNodes, node)) {
                return;
            }
            var hydroCapacityMe = validateAndBuildEntity(node, trajectory, row, generatingTimestep, pumpingTimestep, dailyFlags);

            hydroCapacityMeRepository.save(hydroCapacityMe);
            hydroCapacityMeEntities.add(hydroCapacityMe);
        } else {
            boolean hasOtherData = false;
            for (int i = 1; i < 8; i++) {
                String cellValue = getCellStringValue(row, i);
                if ((cellValue != null && !cellValue.trim().isEmpty())) {
                    hasOtherData = true;
                    break;
                }
            }
            if (hasOtherData) {
                throw BusinessException.builder()
                        .message(ERROR_HYDRO_ME_CAPACITY_NODE_COLUMN_MISSING + trajectory.getFileName())
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
        }
    }

    private HydroCapacityMeEntity validateAndBuildEntity(String node, TrajectoryEntity trajectory, Row row, String generatingTimestep, String pumpingTimestep, boolean[] dailyFlags){
        if (node.length() > 60) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_CAPACITY_NODE_COLUMN_MAX_LENGTH + trajectory.getFileName())
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        validateNumericColumn(row, 1, RESERVOIR_CAPACITY_COLUMN, trajectory.getFileName());
        validateTimestepValue(generatingTimestep, GENERATING_PMAX_TIMESTEP_COLUMN, trajectory.getFileName());
        validateNumericColumn(row, 3, GENERATING_PMAX_COLUMN, trajectory.getFileName());
        validateNumericColumn(row, 4, HOURS_GENERATING_PMAX_COLUMN, trajectory.getFileName());
        validateTimestepValue(pumpingTimestep, PUMPING_PMAX_TIMESTEP_COLUMN, trajectory.getFileName());
        validateNumericColumn(row, 6, PUMPING_PMAX_COLUMN, trajectory.getFileName());
        validateNumericColumn(row, 7, HOURS_PUMPING_PMAX_COLUMN, trajectory.getFileName());

        // Track daily timesteps
        if (DAILY.equalsIgnoreCase(generatingTimestep)) {
            dailyFlags[0] = true;
        }
        if (DAILY.equalsIgnoreCase(pumpingTimestep)) {
            dailyFlags[1] = true;
        }

        // Data extraction and persistence in same pass
        BigDecimal reservoirCapacity = getCellNumericValue(row, 1);
        BigDecimal generatingPmax = getCellNumericValue(row, 3);
        BigDecimal hoursAtGeneratingPmax = getCellNumericValue(row, 4);
        BigDecimal pumpingPmax = getCellNumericValue(row, 6);
        BigDecimal hoursAtPumpingPmax = getCellNumericValue(row, 7);

        return HydroCapacityMeEntity.builder()
                .node(node.trim())
                .reservoirCapacity(reservoirCapacity)
                .generatingPmaxTimestep(generatingTimestep)
                .generatingPmax(generatingPmax)
                .hoursAtGeneratingPmax(hoursAtGeneratingPmax)
                .pumpingPmaxTimestep(pumpingTimestep)
                .pumpingPmax(pumpingPmax)
                .hoursAtPumpingPmax(hoursAtPumpingPmax)
                .trajectory(trajectory)
                .build();
    }

    private void validateTimeSeriesDirectory(Path trajectoryPath, String tsDirectoryName, String trajectoryName) {
        Path tsDirectory = trajectoryPath.getParent().resolve(tsDirectoryName);
        if (!Files.exists(tsDirectory)) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryName, tsDirectoryName))
                    .message(ERROR_HYDRO_ME_CAPACITY_MISSING_TIMESTEP_VALUE)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        String timestepType = tsDirectoryName.contains("Generating") ? "Generating Pmax" : "Pumping Pmax";
        
        // Check if file matching trajectory name exists in the time series directory
        Path tsFile = tsDirectory.resolve(trajectoryName + ".xlsx");
        if (!Files.exists(tsFile)) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryName, timestepType))
                    .message(ERROR_HYDRO_ME_CAPACITY_MISSING_TIMESTEP_VALUE)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private String getCellStringValue(Row row, int cellIndex) {
        if (row.getCell(cellIndex) == null) return null;
        try {
            return row.getCell(cellIndex).getStringCellValue();
        } catch (Exception e) {
            return null;
        }
    }

    private BigDecimal getCellNumericValue(Row row, int cellIndex) {
        if (row.getCell(cellIndex) == null) return null;
        try {
            return BigDecimal.valueOf(row.getCell(cellIndex).getNumericCellValue());
        } catch (Exception e) {
            return null;
        }
    }

    private void validateHydroCapacityMeExcelFile(Workbook workbook, String trajectoryName, String horizon) {
        String horizonYear = String.valueOf(Integer.parseInt(horizon.split("-")[1]));
        if (workbook.getSheet(horizonYear) == null) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(horizonYear, trajectoryName))
                    .message(ERROR_HYDRO_ME_CAPACITY_MISSING_HORIZON)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        
        Sheet sheet = workbook.getSheet(horizonYear);
        if (isSheetEmpty(sheet)) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(horizonYear, trajectoryName))
                    .message(ERROR_HYDRO_ME_CAPACITY_MISSING_HORIZON)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private void validateNumericColumn(Row row, int columnIndex, String columnName, String trajectoryName) {
        BigDecimal value = getCellNumericValue(row, columnIndex);
        if (value == null) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(columnName, trajectoryName))
                    .message(ERROR_HYDRO_ME_CAPACITY_COLUMN_NOT_NUMERIC)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private void validateTimestepValue(String value, String columnName, String trajectoryName) {
        if (value == null || value.trim().isEmpty()) return;
        if (!(DAILY.equalsIgnoreCase(value)
                || "hourly".equalsIgnoreCase(value)
                || "annual".equalsIgnoreCase(value))) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(columnName, trajectoryName))
                    .message(ERROR_HYDRO_ME_CAPACITY_INVALID_TIMESTEP_UNIT)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private boolean isSheetEmpty(Sheet sheet) {
        return sheet == null || sheet.getLastRowNum() <= 0;
    }

    private boolean isSameFileWithSameContent(Path trajectoryPath, TrajectoryEntity existingTrajectory, TrajectoryType trajectoryType) throws IOException {
        String newChecksum = computeChecksumByType(trajectoryPath, trajectoryType, existingTrajectory.getHorizon(), null);
        return newChecksum.equals(existingTrajectory.getChecksum());
    }

    private TrajectoryEntity buildNewHydroCapacityMeTrajectory(String trajectoryToUse, String horizon, Path trajectoryPath, String userNni) throws IOException {
        return TrajectoryEntity.builder()
                .fileName(trajectoryToUse)
                .fileSize(Files.size(trajectoryPath))
                .createdBy(userNni)
                .version(1)
                .lastModificationContentDate(Files.getLastModifiedTime(trajectoryPath).toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime())
                .horizon(horizon)
                .checksum(computeChecksumByType(trajectoryPath, TrajectoryType.HYDRO_CAPACITY_ME, horizon, null))
                .type(TrajectoryType.HYDRO_CAPACITY_ME.name())
                .creationDate(LocalDateTime.now())
                .build();
    }

    private TrajectoryEntity buildNewHydroWaterValuesMeTrajectory(String trajectoryToUse, String horizon, Path trajectoryPath, String userNni) throws IOException {
        return TrajectoryEntity.builder()
                .fileName(trajectoryToUse)
                .fileSize(Files.size(trajectoryPath))
                .createdBy(userNni)
                .version(1)
                .lastModificationContentDate(Files.getLastModifiedTime(trajectoryPath).toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime())
                .horizon(horizon)
                .checksum(computeChecksumByType(trajectoryPath, TrajectoryType.HYDRO_WATER_VALUES_ME, horizon, null))
                .type(TrajectoryType.HYDRO_WATER_VALUES_ME.name())
                .creationDate(LocalDateTime.now())
                .build();
    }
}
