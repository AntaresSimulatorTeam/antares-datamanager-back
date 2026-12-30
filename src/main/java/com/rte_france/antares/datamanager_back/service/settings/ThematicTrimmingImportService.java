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
    private static final String ERROR_THEMATIC_TRIMMING_ALREADY_PROCESSED = "Thematic trimming file already processed with same checksum: {0}";
    private static final String ERROR_MISSING_SHEET = "Missing first sheet in thematic trimming file of {0} trajectory";
    private static final String ERROR_VARIABLE_WITHOUT_CATEGORY = "Variable {0} is declared before any category section in {1} trajectory";
    private static final String ERROR_INVALID_VARIABLE_NAME = "Invalid variable name {0} in {1} trajectory (must be 1 to 60 characters)";
    private static final String ERROR_INVALID_OUTPUT_VALUE = "Invalid Output value for variable {0} in {1} trajectory (expected TRUE or FALSE)";

    private static final String UNKNOWN_USER = "UNKNOWN";
    private static final String FILE_SUFFIX = ".xlsx";
    private static final int MAX_VARIABLE_LENGTH = 60;
    private static final Pattern SECTION_PATTERN = Pattern.compile("^\\[(.+)]$");
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}");

    private final TrajectoryRepository trajectoryRepository;
    private final TrimmingCategoryRepository trimmingCategoryRepository;
    private final ThematicTrimmingRepository thematicTrimmingRepository;
    private final AntaresDataManagerProperties antaresDataManagerProperties;
    private final PathSecurityUtil pathSecurityUtil;

    @Transactional(rollbackFor = IOException.class)
    public TrajectoryEntity importThematicTrimming(String trajectoryToUse) throws IOException {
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

        TrajectoryEntity trajectory = trajectoryRepository.save(TrajectoryEntity.builder()
                .fileName(fileName)
                .fileSize((long) content.length)
                .creationDate(LocalDateTime.now())
                .createdBy(getCurrentUser())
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
        for (Row row : sheet) {
            String firstCell = formatter.formatCellValue(row.getCell(0)).trim();
            if (firstCell.isEmpty()) {
                continue;
            }
            Matcher section = SECTION_PATTERN.matcher(firstCell);
            if (section.matches()) {
                currentCategory = section.group(1).trim();
                continue;
            }
            if (currentCategory == null) {
                throw badRequest(ERROR_VARIABLE_WITHOUT_CATEGORY, firstCell, trajectoryName);
            }
            if (firstCell.length() > MAX_VARIABLE_LENGTH) {
                throw badRequest(ERROR_INVALID_VARIABLE_NAME, firstCell, trajectoryName);
            }
            entries.add(new ThematicEntry(firstCell, currentCategory, readOutput(row.getCell(1), firstCell, trajectoryName)));
        }
        return entries;
    }

    private Boolean readOutput(Cell cell, String variable, String trajectoryName) {
        if (cell != null && cell.getCellType() == CellType.BOOLEAN) {
            return cell.getBooleanCellValue();
        }
        String value = cell == null ? "" : new DataFormatter().formatCellValue(cell).trim();
        if ("TRUE".equalsIgnoreCase(value)) {
            return true;
        }
        if ("FALSE".equalsIgnoreCase(value)) {
            return false;
        }
        throw badRequest(ERROR_INVALID_OUTPUT_VALUE, variable, trajectoryName);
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

    private String getCurrentUser() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UserDetails userDetails) {
            return userDetails.getUsername();
        }
        return UNKNOWN_USER;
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
