package com.rte_france.antares.datamanager_back.service.efficiency_me.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.dto.UserInfoDto;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.*;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.efficiency_me.EfficiencyMeFileProcessorService;
import com.rte_france.antares.datamanager_back.service.multi_energy.MultiEnergyCoherenceCheckService;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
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
import java.util.*;

import static com.rte_france.antares.datamanager_back.util.Utils.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class EfficiencyMeFileProcessorServiceImpl implements EfficiencyMeFileProcessorService {
    private static final String ERROR_HORIZON_MUST_NOT_BE_NULL = "Horizon must not be null";
    private static final String ERROR_TRAJECTORY_NAME_MAX_LENGTH = "Trajectory name cannot exceed 40 characters";
    private static final String ERROR_USER_NNI_COULD_NOT_BE_DETERMINED = "User NNI could not be determined";
    private static final String ERROR_FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT_SPACE_COLON = "File already processed with same content : {0}";
    private static final String ERROR_EFFICIENCY_ME_NO_AREA_IN_AREA_ME = "No area z_p2g from the EFFICIENCY_ME trajectory is present in the AREA_ME trajectory";
    private static final String ERROR_EFFICIENCY_ME_MISSING_HORIZON = "Missing horizon {0} in EFFICIENCY_ME trajectory {1}";
    private static final String ERROR_EFFICIENCY_ME_NODE_OR_CLUSTER_COLUMN_MISSING = "Node/Cluster column must be filled in EFFICIENCY_ME trajectory {0}";
    private static final String ERROR_EFFICIENCY_ME_NODE_OR_CLUSTER_MAX_LENGTH = "Node/Cluster cannot exceed 60 characters in EFFICIENCY_ME trajectory {0}";
    private static final String ERROR_EFFICIENCY_ME_COLUMN_EFFICIENCY_NOT_NUMERIC = "Column efficiency must be numeric in EFFICIENCY_ME trajectory {0}";

    private final TrajectoryRepository trajectoryRepository;
    private final UserService userService;
    private final AntaresDataManagerProperties antaresDataManagerProperties;
    private final EfficiencyMeRepository efficiencyMeRepository;
    private final MultiEnergyCoherenceCheckService multiEnergyCoherenceCheckService;

    private static final String PREFIX_EFFICIENCY_AREA = "z_p2g";

    @Transactional(rollbackFor = {IOException.class})
    @Override
    public TrajectoryEntity processEfficiencyMeFile(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        return saveEfficiencyMeTrajectoryInDb(trajectoryToUse, horizon, studyId);
    }

    public TrajectoryEntity saveEfficiencyMeTrajectoryInDb(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        if (horizon == null) {
            throw BusinessException.builder()
                    .message(ERROR_HORIZON_MUST_NOT_BE_NULL)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        if (trajectoryToUse.length() > 40) {
            throw BusinessException.builder()
                    .message(ERROR_TRAJECTORY_NAME_MAX_LENGTH)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        String userNni = Optional.ofNullable(userService.getCurrentUserDetails())
                .map(UserInfoDto::getNni)
                .orElseThrow(() ->
                        BusinessException.builder()
                                .message(ERROR_USER_NNI_COULD_NOT_BE_DETERMINED)
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build());
        String nasDir = antaresDataManagerProperties.getNasDirectory();
        String trajFilePath = antaresDataManagerProperties.getTrajectoryFilePath();
        String directoryByType = antaresDataManagerProperties.getEfficiencyMeDirectory();
        Path trajectoryPath = buildTrajectoryPath(nasDir, trajFilePath, directoryByType, trajectoryToUse);
        
        try (InputStream fis = Files.newInputStream(trajectoryPath);
             Workbook workbook = WorkbookFactory.create(fis)) {
            
            validateEfficiencyMeExcelFile(workbook, trajectoryToUse, horizon);
            
            Optional<TrajectoryEntity> existingTrajectoryOpt = trajectoryRepository
                    .findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(trajectoryToUse, horizon, TrajectoryType.EFFICIENCY_ME.name());
            Set<AreaKey> areasMeList = multiEnergyCoherenceCheckService.getAreasMe(studyId);
            
            if (existingTrajectoryOpt.isPresent()) {
                TrajectoryEntity existingTrajectory = existingTrajectoryOpt.get();
                if (isSameFileWithSameContent(trajectoryPath, existingTrajectory)) {
                    throw BusinessException.builder()
                            .message(ERROR_FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT_SPACE_COLON)
                            .errorMessageArguments(List.of(trajectoryToUse))
                            .httpStatus(HttpStatus.BAD_REQUEST)
                            .build();
                }
                TrajectoryEntity newTrajectory = buildNewTrajectory(TrajectoryType.EFFICIENCY_ME, trajectoryToUse, horizon, trajectoryPath, userNni);
                newTrajectory.setVersion(existingTrajectory.getVersion() + 1);
                TrajectoryEntity savedTrajectory = trajectoryRepository.save(newTrajectory);
                insertEfficiencyMeData(workbook, horizon, savedTrajectory, areasMeList);
                return savedTrajectory;
            }

            TrajectoryEntity newTrajectory = buildNewTrajectory(TrajectoryType.EFFICIENCY_ME, trajectoryToUse, horizon, trajectoryPath, userNni);
            TrajectoryEntity savedTrajectory = trajectoryRepository.save(newTrajectory);
            insertEfficiencyMeData(workbook, horizon, savedTrajectory, areasMeList);
            return savedTrajectory;
        }
    }

    private void insertEfficiencyMeData(Workbook workbook, String horizon, TrajectoryEntity trajectory, Set<AreaKey> areasMeList) {
        String horizonYear = horizon.matches("^\\d{4}-\\d{4}$") ? horizon.split("-")[1] : horizon;
        processHorizonSheet(workbook, horizonYear, trajectory, areasMeList);
    }

    private void processHorizonSheet(Workbook workbook, String horizonYear, TrajectoryEntity trajectory, Set<AreaKey> areasMeList) {
        Sheet sheet = workbook.getSheet(horizonYear);
        List<EfficiencyMeEntity> efficiencyMeEntities = new ArrayList<>();
        if (sheet == null) return;

        for (Row row : sheet) {
            if (!isRowValid(row, areasMeList)) continue;
            String nodeCluster = getCellStringValue(row, 0);
            String type = getCellStringValue(row, 1);
            String comments = getCellStringValue(row, 2);
            BigDecimal efficiency = getCellNumericValue(row, 3);
            
            EfficiencyMeEntity efficiencyMe = EfficiencyMeEntity.builder()
                    .nodeCluster(nodeCluster != null ? nodeCluster.trim() : "")
                    .type(type)
                    .comments(comments)
                    .efficiency(efficiency)
                    .trajectory(trajectory)
                    .build();
            
            efficiencyMeRepository.save(efficiencyMe);
            efficiencyMeEntities.add(efficiencyMe);
        }

        if (efficiencyMeEntities.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_EFFICIENCY_ME_NO_AREA_IN_AREA_ME)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        
        trajectory.setEfficiencyMeEntities(efficiencyMeEntities);
    }

    private boolean isRowValid(Row row, Set<AreaKey> areasMeList){
        if (row.getRowNum() == 0){
            return false;
        }
        String nodeCluster = getCellStringValue(row, 0);
        return nodeCluster != null && !nodeCluster.trim().isEmpty() && nodeCluster.toLowerCase(Locale.ROOT).startsWith(PREFIX_EFFICIENCY_AREA) && AreaNaming.hasArea(areasMeList, nodeCluster);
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

    private void validateEfficiencyMeExcelFile(Workbook workbook, String trajectoryName, String horizon) {
        if (trajectoryName.length() > 40) {
            throw BusinessException.builder()
                    .message(ERROR_TRAJECTORY_NAME_MAX_LENGTH)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        String horizonYearPlus1 = String.valueOf(Integer.parseInt(horizon.split("-")[1]));
        if (workbook.getSheet(horizonYearPlus1) == null) {
            throw BusinessException.builder()
                    .message(ERROR_EFFICIENCY_ME_MISSING_HORIZON)
                    .errorMessageArguments(List.of(horizonYearPlus1, trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        
        validateHorizonTab(workbook, horizonYearPlus1, trajectoryName);
    }

    private void validateHorizonTab(Workbook workbook, String horizonYear, String trajectoryName) {
        Sheet sheet = workbook.getSheet(horizonYear);
        if (isSheetEmpty(sheet)) {
            throw BusinessException.builder()
                    .message(ERROR_EFFICIENCY_ME_MISSING_HORIZON)
                    .errorMessageArguments(List.of(horizonYear, trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        
        validateSheetColumns(sheet, trajectoryName);
    }

    private void validateSheetColumns(Sheet sheet, String trajectoryName) {
        for (Row row : sheet) {
            if (row.getRowNum() == 0) continue;

            String nodeCluster = getCellStringValue(row, 0);
            if (nodeCluster != null && !nodeCluster.trim().isEmpty()) {
                validateClusterData(row, nodeCluster, trajectoryName);
            } else if (hasOtherData(row)) {
                    throw BusinessException.builder()
                            .message(ERROR_EFFICIENCY_ME_NODE_OR_CLUSTER_COLUMN_MISSING)
                            .errorMessageArguments(List.of(trajectoryName))
                            .httpStatus(HttpStatus.BAD_REQUEST)
                            .build();
            }
        }
    }

    private void validateClusterData(Row row, String nodeCluster, String trajectoryName){
        if (nodeCluster.length() > 60) {
            throw BusinessException.builder()
                    .message(ERROR_EFFICIENCY_ME_NODE_OR_CLUSTER_MAX_LENGTH)
                    .errorMessageArguments(List.of(trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        BigDecimal efficiency = getCellNumericValue(row, 3);
        if (efficiency == null) {
            throw BusinessException.builder()
                    .message(ERROR_EFFICIENCY_ME_COLUMN_EFFICIENCY_NOT_NUMERIC)
                    .errorMessageArguments(List.of(trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private boolean hasOtherData(Row row){
        for (int i = 1; i < 4; i++) {
            String cellValue = getCellStringValue(row, i);
            if (cellValue != null && !cellValue.trim().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private boolean isSameFileWithSameContent(Path trajectoryPath, TrajectoryEntity existingTrajectory) throws IOException {
        String newChecksum = computeChecksumByType(trajectoryPath, TrajectoryType.EFFICIENCY_ME, existingTrajectory.getHorizon(), null);
        return newChecksum.equals(existingTrajectory.getChecksum());
    }
}
