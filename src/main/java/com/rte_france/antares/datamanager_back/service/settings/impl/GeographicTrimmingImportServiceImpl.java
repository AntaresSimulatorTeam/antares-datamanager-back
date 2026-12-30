package com.rte_france.antares.datamanager_back.service.settings.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.GeographicTrimmingRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.GeographicTrimmingEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.settings.GeographicTrimmingImportService;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.StreamSupport;

import static com.rte_france.antares.datamanager_back.dto.TrajectoryType.GEOGRAPHIC_TRIMMING;
import static com.rte_france.antares.datamanager_back.util.Utils.buildTrajectory;
import static com.rte_france.antares.datamanager_back.util.Utils.getFileChecksum;
import static com.rte_france.antares.datamanager_back.util.Utils.getFileNameWithoutExtensionAndWithoutPrefix;

@Slf4j
@Service
@RequiredArgsConstructor
public class GeographicTrimmingImportServiceImpl implements GeographicTrimmingImportService {
    private static final String ERROR_GEOGRAPHIC_TRIMMING_FILE_NOT_FOUND = "Geographic trimming file not found: {0}";
    private static final String ERROR_FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT = "File already processed with same content : {0}";

    private static final String FILE_EXTENSION = ".xlsx";
    private static final String SELECTED_VALUE = "TRUE";
    private static final int AREA_COLUMN = 0;
    private static final int FILTER_BY_YEAR_COLUMN = 1;

    private final TrajectoryRepository trajectoryRepository;
    private final GeographicTrimmingRepository geographicTrimmingRepository;
    private final AntaresDataManagerProperties antaresDataManagerProperties;
    private final PathSecurityUtil pathSecurityUtil;
    private final UserService userService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public TrajectoryEntity importGeographicTrimming(String trajectoryToUse) throws IOException {
        Path filePath = resolveTrajectoryFile(trajectoryToUse);
        int previousVersion = findPreviousVersion(filePath);
        List<String> selectedAreas = readSelectedAreas(filePath);

        TrajectoryEntity trajectory = trajectoryRepository.save(buildTrajectory(filePath, previousVersion, null,
                userService.getCurrentUserDetails().getNni(), GEOGRAPHIC_TRIMMING, null, null, false));
        geographicTrimmingRepository.saveAll(selectedAreas.stream()
                .map(area -> toEntity(area, trajectory))
                .toList());

        log.info("Geographic trimming trajectory {} imported (id: {}, version: {}, areas: {})",
                trajectory.getFileName(), trajectory.getId(), trajectory.getVersion(), selectedAreas.size());
        return trajectory;
    }

    private Path resolveTrajectoryFile(String trajectoryToUse) {
        String fileName = trajectoryToUse + FILE_EXTENSION;
        Path filePath = pathSecurityUtil.resolveSafePath(
                properties -> Path.of(properties.getNasDirectory(), properties.getTrajectoryFilePath(),
                        properties.getGeographicTrimmingDirectory()),
                fileName);
        if (!Files.isRegularFile(filePath)) {
            throw BusinessException.builder()
                    .message(ERROR_GEOGRAPHIC_TRIMMING_FILE_NOT_FOUND)
                    .errorMessageArguments(List.of(fileName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return filePath;
    }

    // Returns 0 when the name was never imported; throws if the latest version has the same content.
    private int findPreviousVersion(Path filePath) throws IOException {
        String fileName = filePath.getFileName().toString();
        String trajectoryName = getFileNameWithoutExtensionAndWithoutPrefix(fileName, GEOGRAPHIC_TRIMMING.name());
        String checksum = getFileChecksum(filePath.toString());
        Optional<TrajectoryEntity> latest = trajectoryRepository
                .findFirstByFileNameAndTypeOrderByVersionDesc(trajectoryName, GEOGRAPHIC_TRIMMING.name());
        if (latest.isEmpty()) {
            return 0;
        }
        if (checksum.equals(latest.get().getChecksum())) {
            throw BusinessException.builder()
                    .message(ERROR_FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT)
                    .errorMessageArguments(List.of(fileName))
                    .httpStatus(HttpStatus.CONFLICT)
                    .build();
        }
        return latest.get().getVersion();
    }

    // Keeps the areas whose "Filter by year" cell is TRUE
    private List<String> readSelectedAreas(Path filePath) throws IOException {
        DataFormatter formatter = new DataFormatter();
        try (InputStream inputStream = Files.newInputStream(filePath);
             Workbook workbook = WorkbookFactory.create(inputStream)) {
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            Sheet sheet = workbook.getSheetAt(0);
            return StreamSupport.stream(sheet.spliterator(), false)
                    .filter(row -> row.getRowNum() > 0)
                    .filter(row -> SELECTED_VALUE.equalsIgnoreCase(cellText(row, FILTER_BY_YEAR_COLUMN, formatter, evaluator)))
                    .map(row -> AreaNaming.trimName(cellText(row, AREA_COLUMN, formatter, evaluator)))
                    .filter(Objects::nonNull)
                    .toList();
        }
    }

    // Without the evaluator, a formula cell would be read as its expression ("TRUE()") instead of its result.
    private static String cellText(Row row, int column, DataFormatter formatter, FormulaEvaluator evaluator) {
        return formatter.formatCellValue(row.getCell(column), evaluator).trim();
    }

    private static GeographicTrimmingEntity toEntity(String area, TrajectoryEntity trajectory) {
        return GeographicTrimmingEntity.builder()
                .trajectory(trajectory)
                .area(area)
                .filterByYear(true)
                .build();
    }
}
