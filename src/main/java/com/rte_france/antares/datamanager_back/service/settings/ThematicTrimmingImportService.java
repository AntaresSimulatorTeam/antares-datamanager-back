package com.rte_france.antares.datamanager_back.service.settings;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.ThematicTrimmingRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.TrimmingCategoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.ThematicTrimmingEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrimmingCategoryEntity;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.rte_france.antares.datamanager_back.util.Utils.getFileNameWithoutExtensionAndWithoutPrefix;

@Slf4j
@Service
@RequiredArgsConstructor
public class ThematicTrimmingImportService {
    private static final String ERROR_THEMATIC_TRIMMING_FOLDER_NOT_FOUND = "Thematic trimming folder not found: {0}";
    private static final String ERROR_THEMATIC_TRIMMING_FILE_NOT_FOUND = "Thematic trimming file not found: {0}";
    private static final String ERROR_THEMATIC_TRIMMING_ALREADY_PROCESSED = "File already processed with same content : {0}";
    private static final String ERROR_TRAJECTORY_NAME_TOO_LONG = "Trajectory name cannot exceed 60 characters";
    private static final String ERROR_MISSING_SHEET = "Missing first sheet in thematic trimming file of {0} trajectory";
    private static final String ERROR_EMPTY_VARIABLE_NAME = "The file cannot be empty in Thematic Trimming trajectory {0}";
    private static final String ERROR_VARIABLE_WITHOUT_CATEGORY = "Variable {0} is declared before any category section in {1} trajectory";
    private static final String ERROR_VARIABLE_NAME_TOO_LONG = "Column A values cannot exceed 60 characters in Thematic Trimming trajectory {0}";
    private static final String ERROR_COLUMN_NOT_BOOLEAN = "Colunm {0} must be boolean in Thematic Trimming trajectory {1}";

    private static final int MAX_TRAJECTORY_NAME_LENGTH = 60;
    private static final int MAX_VARIABLE_LENGTH = 60;
    private static final String DEFAULT_OUTPUT_COLUMN = "Output";
    private static final String FILE_SUFFIX = ".xlsx";
    private static final Pattern SECTION_PATTERN = Pattern.compile("^\\[(.+)]$");
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}");

    private final TrajectoryRepository trajectoryRepository;
    private final TrimmingCategoryRepository trimmingCategoryRepository;
    private final ThematicTrimmingRepository thematicTrimmingRepository;
    private final AntaresDataManagerProperties antaresDataManagerProperties;
    private final PathSecurityUtil pathSecurityUtil;
    private final UserService userService;

    @Transactional(rollbackFor = IOException.class)
    public TrajectoryEntity importThematicTrimming(String trajectoryToUse) throws IOException {
        if (trajectoryToUse.length() > MAX_TRAJECTORY_NAME_LENGTH) {
            throw badRequest(ERROR_TRAJECTORY_NAME_TOO_LONG);
        }
        Path folder = Path.of(antaresDataManagerProperties.getNasDirectory(),
                        antaresDataManagerProperties.getTrajectoryFilePath(),
                        antaresDataManagerProperties.getThematicTrimmingDirectory())
                .normalize();
        if (!Files.isDirectory(folder)) {
            throw badRequest(ERROR_THEMATIC_TRIMMING_FOLDER_NOT_FOUND, folder.toString());
        }

        Path filePath = pathSecurityUtil.resolveSafePath(folder,  trajectoryToUse + FILE_SUFFIX);
        if (!Files.isRegularFile(filePath)) {
            throw badRequest(ERROR_THEMATIC_TRIMMING_FILE_NOT_FOUND, filePath.toString());
        }
        log.info("Loading thematic trimming from: {}", filePath);

        byte[] content = Files.readAllBytes(filePath);
        String checksum = DigestUtils.sha256Hex(content);
        List<ThematicEntry> entries;
        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(content))) {
            if (workbook.getNumberOfSheets() == 0) {
                throw badRequest(ERROR_MISSING_SHEET, trajectoryToUse);
            }
            entries = readThematicSheet(workbook.getSheetAt(0), trajectoryToUse);
        }

        String fileName = getFileNameWithoutExtensionAndWithoutPrefix(filePath.getFileName().toString(), TrajectoryType.THEMATIC_TRIMMING.name());
        Optional<TrajectoryEntity> existing = trajectoryRepository.findFirstByFileNameAndTypeOrderByVersionDesc(fileName, TrajectoryType.THEMATIC_TRIMMING.name());
        int version = 1;
        if (existing.isPresent()) {
            if (checksum.equals(existing.get().getChecksum())) {
                throw BusinessException.builder()
                        .message(ERROR_THEMATIC_TRIMMING_ALREADY_PROCESSED)
                        .errorMessageArguments(List.of(filePath.getFileName().toString()))
                        .httpStatus(HttpStatus.CONFLICT)
                        .build();
            }
            version = existing.get().getVersion() + 1;
        }
        String createdBy = userService.getCurrentUserDetails() != null ? userService.getCurrentUserDetails().getNni() : "UNKNOWN__USER";

        TrajectoryEntity trajectory = trajectoryRepository.save(TrajectoryEntity.builder()
                .fileName(fileName)
                .fileSize((long) content.length)
                .creationDate(LocalDateTime.now())
                .createdBy(createdBy)
                .checksum(checksum)
                .lastModificationContentDate(LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(Files.getLastModifiedTime(filePath).toMillis()),
                        ZoneId.systemDefault()))
                .type(TrajectoryType.THEMATIC_TRIMMING.name())
                .hasTimeSeries(false)
                .version(version)
                .build());

        Map<String, TrimmingCategoryEntity> categories = loadCategories();
        List<ThematicTrimmingEntity> rows = new ArrayList<>();
        for (ThematicEntry entry : entries) {
            TrimmingCategoryEntity category = categories.computeIfAbsent(normalize(entry.category()),
                    key -> trimmingCategoryRepository.save(TrimmingCategoryEntity.builder().category(entry.category()).build()));
            rows.add(ThematicTrimmingEntity.builder()
                    .trajectory(trajectory)
                    .variable(entry.variable())
                    .category(category)
                    .output(entry.output())
                    .build());
        }
        thematicTrimmingRepository.saveAll(rows);

        log.info("Successfully imported thematic trimming from: {} (version: {}, variables: {})", filePath, version, rows.size());
        return trajectory;
    }

    private List<ThematicEntry> readThematicSheet(Sheet sheet, String trajectoryName) {
        DataFormatter formatter = new DataFormatter();
        List<ThematicEntry> entries = new ArrayList<>();
        String currentCategory = null;
        String outputColumnName = DEFAULT_OUTPUT_COLUMN;
        for (Row row : sheet) {
            String firstCell = formatter.formatCellValue(row.getCell(0)).trim();
            if (firstCell.isEmpty()) {
                if (hasValueOutsideFirstColumn(row, formatter)) {
                    throw badRequest(ERROR_EMPTY_VARIABLE_NAME, trajectoryName);
                }
                continue;
            }
            Matcher section = SECTION_PATTERN.matcher(firstCell);
            if (section.matches()) {
                currentCategory = section.group(1).trim();
                String header = formatter.formatCellValue(row.getCell(1)).trim();
                outputColumnName = header.isEmpty() ? DEFAULT_OUTPUT_COLUMN : header;
                continue;
            }
            if (currentCategory == null) {
                throw badRequest(ERROR_VARIABLE_WITHOUT_CATEGORY, firstCell, trajectoryName);
            }
            if (firstCell.length() > MAX_VARIABLE_LENGTH) {
                throw badRequest(ERROR_VARIABLE_NAME_TOO_LONG, trajectoryName);
            }
            entries.add(new ThematicEntry(firstCell, currentCategory, readOutput(row.getCell(1), outputColumnName, trajectoryName)));
        }
        return entries;
    }

    private static boolean hasValueOutsideFirstColumn(Row row, DataFormatter formatter) {
        for (int i = 1; i < row.getLastCellNum(); i++) {
            if (!formatter.formatCellValue(row.getCell(i)).trim().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static Boolean readOutput(Cell cell, String columnName, String trajectoryName) {
        String value = cell == null ? "" : new DataFormatter().formatCellValue(cell).trim();
        if ("TRUE".equalsIgnoreCase(value)) {
            return true;
        }
        if ("FALSE".equalsIgnoreCase(value)) {
            return false;
        }
        throw badRequest(ERROR_COLUMN_NOT_BOOLEAN, columnName, trajectoryName);
    }

    private Map<String, TrimmingCategoryEntity> loadCategories() {
        Map<String, TrimmingCategoryEntity> categories = new HashMap<>();
        trimmingCategoryRepository.findAll().forEach(category -> categories.put(normalize(category.getCategory()), category));
        return categories;
    }

    private static String normalize(String value) {
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD);
        return DIACRITICS.matcher(decomposed).replaceAll("").trim().toLowerCase(Locale.ROOT);
    }

    private static BusinessException badRequest(String message, String... arguments) {
        return BusinessException.builder()
                .message(message)
                .errorMessageArguments(List.of(arguments))
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    private record ThematicEntry(String variable, String category, Boolean output) {
    }
}
