package com.rte_france.antares.datamanager_back.service.load.impl;

import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.LoadRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.load.LoadFileProcessorService;
import com.rte_france.antares.datamanager_back.service.common.WarningService;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class LoadFileProcessorServiceImpl implements LoadFileProcessorService {
    private static final String ERROR_LOAD_OTHER_AREAS_MISSING_FILES = "Missing file(s) for area(s) {0} in LOAD Other areas trajectory {1}\n" +
            "Please re import trajectory {1} to complete area(s)";

    private final TrajectoryRepository trajectoryRepository;
    private final AreaRepository areaRepository;
    private final WarningService warningService;
    private final LoadRepository loadRepository;



    @Override
    public Set<WarningMessageEntity> checkForMissingLoadFiles(Path trajectoryPath, String horizon, Integer studyId,
                                                              String userNni, TrajectoryEntity trajectory) {
        return checkMissingLoad(
                studyId,
                userNni,
                trajectory,
                getFileCheckerByPath(trajectoryPath, horizon)
        );
    }

    @Override
    public Set<WarningMessageEntity> checkForMissingLoadByAreaFromDb(String horizon, Integer studyId,
                                                                     String userNni, TrajectoryEntity trajectory) {
        return checkMissingLoad(
                studyId,
                userNni,
                trajectory,
                getFileCheckerByDatabase(horizon, trajectory)
        );
    }

    /**
     * Main logic for both checkForMissingLoadFiles and checkForMissingLoadByAreaFromDb
     */
    public List<String> getAreasLoadWithoutTrajectorySelected(Integer studyId) {
        Map<AreaKey, String> studyAreas = areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA.toString()).stream()
                .map(AreaEntity::getName)
                .collect(Collectors.toMap(AreaKey::of, name -> name, (first, second) -> first, LinkedHashMap::new));

        Set<AreaKey> customAreas = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.LOAD.name(), studyId).stream()
                .map(TrajectoryEntity::getArea)
                .filter(area -> AreaNaming.trimName(area) != null && !AreaNaming.isOthers(area))
                .map(AreaKey::of)
                .collect(Collectors.toSet());

        return studyAreas.entrySet().stream()
                .filter(entry -> !customAreas.contains(entry.getKey()))
                .map(Map.Entry::getValue)
                .toList();
    }


    private Set<WarningMessageEntity> checkMissingLoad(Integer studyId,
                                                       String userNni,
                                                       TrajectoryEntity trajectory,
                                                       LoadChecker loadChecker) {
        List<String> impactedAreas = getAreasLoadWithoutTrajectorySelected(studyId);

        List<String> missingLoadFiles = impactedAreas.stream()
                .filter(area -> !loadChecker.exists(area))
                .toList();

        if (!impactedAreas.isEmpty() && missingLoadFiles.size() == impactedAreas.size()) {
            throw BusinessException.builder()
                    .message(ERROR_LOAD_OTHER_AREAS_MISSING_FILES)
                    .errorMessageArguments(Arrays.asList(
                            String.join(", ", impactedAreas),
                            trajectory.getFileName()
                    ))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        Set<WarningMessageEntity> warningMessages = new HashSet<>();
        if (!missingLoadFiles.isEmpty()) {
            warningService.addWarning(
                    warningMessages,
                    Arrays.asList(String.join(", ", missingLoadFiles), trajectory.getFileName()),
                    WarningCode.LOAD_MISSING_TRAJECTORY_FOR_AREAS,
                    studyId,
                    userNni,
                    trajectory
            );
        }

        return warningMessages;
    }

    /**
     * Returns a LoadChecker that checks for file existence on disk.
     */
    private LoadChecker getFileCheckerByPath(Path trajectoryPath, String horizon) {
        return area -> Files.exists(trajectoryPath.resolve("load_" + AreaNaming.fileToken(area) + "_" + horizon + ".txt"));
    }

    /**
     * Returns a LoadChecker that checks for file existence in the database.
     * If the file does not exist, it creates a new LoadEntity and saves it.
     */
    private LoadChecker getFileCheckerByDatabase(String horizon, TrajectoryEntity trajectory) {
        if (trajectory.getLoadEntities() != null && !trajectory.getLoadEntities().isEmpty()) {
            Set<AreaKey> areasInThisOthers = AreaNaming.toAreaKeys(trajectory.getLoadEntities().stream()
                    .map(LoadEntity::getArea)
                    .toList());

            return area -> areasInThisOthers.contains(AreaKey.of(area));
        }

        String trajFileName = trajectory.getFileName();
        return area -> {
            // Stored load file names use the uppercase area
            String fn = "load_" + AreaKey.of(area).value() + "_" + horizon + ".txt";
            return loadRepository.findByFileNameAndTrajectoryFileName(fn, trajFileName).isPresent();
        };
    }


    @FunctionalInterface
    private interface LoadChecker {
        boolean exists(String area);
    }
}
