package com.rte_france.antares.datamanager_back.service.settings.impl;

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
import java.util.Optional;
import java.util.stream.IntStream;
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
    private static final String ERROR_AREA_MISSING = "Areas column must be filled in Geographic Trimming trajectory {0}";
    private static final String ERROR_AREA_TOO_LONG = "Areas cannot exceed 60 characters in Geographic Trimming trajectory {0}";
    private static final String ERROR_COLUMN_NOT_BOOLEAN = "Column {0} must be boolean in Geographic Trimming trajectory {1}";

    private static final String FILE_EXTENSION = ".xlsx";
    private static final int AREA_COLUMN = 0;
    private static final int FILTER_BY_YEAR_COLUMN = 1;
    private static final int MAX_AREA_LENGTH = 60;
    private static final String DEFAULT_FILTER_BY_YEAR_HEADER = "Filter by year";

    private final TrajectoryRepository trajectoryRepository;
    private final GeographicTrimmingRepository geographicTrimmingRepository;
    private final PathSecurityUtil pathSecurityUtil;
    private final UserService userService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public TrajectoryEntity importGeographicTrimming(String trajectoryToUse) throws IOException {
        Path filePath = resolveTrajectoryFile(trajectoryToUse);
        int previousVersion = findPreviousVersion(filePath);
        List<String> selectedAreas = readSelectedAreas(filePath, trajectoryToUse);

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
            throw badRequest(ERROR_GEOGRAPHIC_TRIMMING_FILE_NOT_FOUND, fileName);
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

    // Validates every data row, then keeps the areas with "Filter by year" TRUE.
    private List<String> readSelectedAreas(Path filePath, String trajectoryName) throws IOException {
        try (InputStream inputStream = Files.newInputStream(filePath);
             Workbook workbook = WorkbookFactory.create(inputStream)) {
            Sheet sheet = workbook.getSheetAt(0);
            RowValidator validator = new RowValidator(new DataFormatter(),
                    workbook.getCreationHelper().createFormulaEvaluator(), trajectoryName);
            String filterByYearHeader = validator.filterByYearHeader(sheet.getRow(0));
            return StreamSupport.stream(sheet.spliterator(), false)
                    .filter(row -> row.getRowNum() > 0)
                    .flatMap(row -> validator.selectedArea(row, filterByYearHeader).stream())
                    .toList();
        }
    }

    private static BusinessException badRequest(String message, String... arguments) {
        return BusinessException.builder()
                .message(message)
                .errorMessageArguments(List.of(arguments))
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    private static GeographicTrimmingEntity toEntity(String area, TrajectoryEntity trajectory) {
        return GeographicTrimmingEntity.builder()
                .trajectory(trajectory)
                .area(area)
                .filterByYear(true)
                .build();
    }

    /**
     * Checks the format for the rows of one geographic trimming sheet and returns the selected area for each
     * area when it is selected (Filter by year TRUE).
     *
     * @param formatter      reads cells as displayed in Excel
     * @param evaluator      evaluates formula cells
     * @param trajectoryName the trajectory name for error messages
     */
    private record RowValidator(DataFormatter formatter, FormulaEvaluator evaluator, String trajectoryName) {

        // Empty for a blank line or a FALSE row
        Optional<String> selectedArea(Row row, String filterByYearHeader) {
            String area = AreaNaming.trimName(text(row, AREA_COLUMN));
            if (area == null) {
                if (hasValueAfterAreaColumn(row)) {
                    throw badRequest(ERROR_AREA_MISSING, trajectoryName);
                }
                return Optional.empty();
            }
            if (area.length() > MAX_AREA_LENGTH) {
                throw badRequest(ERROR_AREA_TOO_LONG, trajectoryName);
            }
            return isFilteredByYear(row, filterByYearHeader) ? Optional.of(area) : Optional.empty();
        }

        // Excel may store the value as text, as a boolean or as a formula: TRUE/FALSE
        private boolean isFilteredByYear(Row row, String filterByYearHeader) {
            String value = text(row, FILTER_BY_YEAR_COLUMN);
            if (Boolean.TRUE.toString().equalsIgnoreCase(value) || Boolean.FALSE.toString().equalsIgnoreCase(value)) {
                return Boolean.parseBoolean(value);
            }
            throw badRequest(ERROR_COLUMN_NOT_BOOLEAN, filterByYearHeader, trajectoryName);
        }

        private boolean hasValueAfterAreaColumn(Row row) {
            return IntStream.range(AREA_COLUMN + 1, Math.max(row.getLastCellNum(), 0))
                    .anyMatch(column -> !text(row, column).isEmpty());
        }

        String filterByYearHeader(Row headerRow) {
            String header = headerRow == null ? "" : text(headerRow, FILTER_BY_YEAR_COLUMN);
            return header.isEmpty() ? DEFAULT_FILTER_BY_YEAR_HEADER : header;
        }

        private String text(Row row, int column) {
            return formatter.formatCellValue(row.getCell(column), evaluator).trim();
        }
    }
}
