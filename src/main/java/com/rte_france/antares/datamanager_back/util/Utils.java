package com.rte_france.antares.datamanager_back.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.google.common.hash.Hashing;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.model.ThermalCostTypeEntity;
import com.rte_france.antares.datamanager_back.repository.model.ThermalCostsRateEntity;
import com.rte_france.antares.datamanager_back.repository.model.ThermalModulationParameterEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryFileEntity;
import com.rte_france.antares.datamanager_back.service.res.ResRowProcessingContext;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.*;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.rte_france.antares.datamanager_back.util.AreaNaming.isOthers;
import static com.rte_france.antares.datamanager_back.dto.TrajectoryType.*;
import static com.rte_france.antares.datamanager_back.service.common.impl.TrajectoryServiceImpl.*;
import static com.rte_france.antares.datamanager_back.util.TrajectoryPrefixes.*;
import static java.util.regex.Pattern.compile;


/**
 * Utility class for file and trajectory related operations.
 */
@Slf4j
@UtilityClass
public class Utils {
    private static final String ERROR_GET_FILE_CHECKSUM_FAILED = "could not get file checksum : {0}";
    private static final String ERROR_FILE_ALREADY_PROCESSED_DOUBLE_SPACE = "File already processed  with same content : {0}";
    private static final String ERROR_FILE_ALREADY_PROCESSED_WITH_COLON = "File already processed with same content : {0}";
    private static final String ERROR_HORIZON_NOT_EXIST_IN_THE_TRAJECTORY = "Horizon {0} does not exist in the {1} trajectory";
    private static final String ERROR_CHECK_HORIZON_EXIST_FAILED = "could not check if horizon exist : {0}";
    private static final String ERROR_INVALID_DATE_FORMAT = "Invalid date format";
    private static final String ERROR_SHEET_NOT_FOUND = "Sheet ''{0}'' not found: {1}";
    private static final String ERROR_FEUILLE_NON_TROUVEE = "Feuille ''{0}'' non trouvée dans le fichier : {1}";
    private static final String ERROR_HEADER_ROW_MISSING_IN_SHEET = "Header row missing in sheet ''{0}''";
    private static final String ERROR_COLUMN_NOT_FOUND_IN_HEADER = "Column ''{0}'' not found in header of sheet '{1}'";
    private static final String ERROR_PARAMETERS_SHEET_NOT_FOUND = "Sheet 'parameters' not found: ";
    private static final String ERROR_MISSING_SUITABLE_SHEET_FOR_HORIZON = "Missing suitable sheet for horizon ''{0}''";
    private static final String ERROR_DIRECTORY_NOT_FOUND_UNDER = "Directory not found under {0} for ''{1}''";
    private static final String ERROR_MISSING_COLUMNS_IN_STS_ADDITIONAL_CONSTRAINT = "Missing columns {0} in {1} tab in STS {2} Additional Constraint file";
    private static final String ERROR_MISSING_COLUMNS_IN_TRAJECTORY = "Missing columns {0} in {1} trajectory {2}";
    private static final String ERROR_HORIZON_NOT_EXIST_IN_THE_NAMED_TRAJECTORY = "Horizon {0} does not exist in the {1} trajectory {2}";
    private static final String ERROR_FILE_ALREADY_PROCESSED_NO_COLON = "File already processed with same content {0}";
    private static final String ERROR_PROCESSING_FILE_MAP_NULL_OR_EMPTY = "Error processing file: files map is null or empty";
    private static final String ERROR_PROCESSING_FILE_REQUIRED_NOT_FOUND = "Error processing file: required file not found: ";
    private static final String ERROR_TAB_NOT_EXIST_IN_TRAJECTORY = "{0} tab does not exist in the {1} trajectory {2}";
    private static final String ERROR_PROCESSING_FILE_SYMLINKS_NOT_ALLOWED = "Error processing file: directory symbolic links are not allowed";
    private static final String ERROR_VALUES_CANNOT_BE_EMPTY_IN_TRAJECTORY = "{0} values can't be empty in {0} trajectory {1}";
    private static final String ERROR_NO_AREA_TRAJECTORY_AREAS_IN_TRAJECTORY = "None of the areas of trajectory AREA are present in {0} trajectory {1}";
    private static final String ERROR_SELECTED_AREA_NOT_IN_NODE_COLUMN = "Selected area {0} is not present in the 'node' column of {1} trajectory {2}";
    private static final String ERROR_AREA_NOT_IN_NODE_COLUMN = "Area {0} is not present in the 'node' column of {1} trajectory {2}";
    private static final String ERROR_SELECTED_TECHNOLOGY_NOT_IN_NODE_COLUMN = "Selected technology {1}/{0} is not present in the 'node' column of {2} trajectory {3}";
    private static final String ERROR_NO_FR_RES_CAPACITY_FILE_IN_DIRECTORY = "No FR res capacity file found in directory: ";
    private static final String ERROR_TRAJECTORY_FILE_NAME_PREFIX = "The trajectory file name must start with {0}";
    private static final String ERROR_INSTALLED_RES_FILE_NO_SHEET = "InstalledRes file has no sheet: ";
    private static final String ERROR_MISSING_HEADER_IN_FILE = "Missing header in {0} file: {1}";
    private static final String ERROR_TRAJECTORY_HEADER_INVALID = "{0} trajectory header is invalid";
    private static final String ERROR_HORIZON_NOT_EXIST_IN_NAMED_TRAJECTORY = "Horizon {0} does not exist {1} trajectory {2}";
    private static final String ERROR_VALUES_FOR_NODE_GROUP_CLUSTER_NOT_NUMERIC = "Values for node/group/cluster {0} are not numeric in {1} trajectory {2}";
    private static final String ERROR_NO_DATA_FOUND_IN_TRAJECTORY = "No data found in {0} trajectory {1}";
    private static final String ERROR_NO_DATA_IN_DSR_CLUSTER_FOR_HORIZON = "No data in DSR Cluster trajectory {0} for horizon: {1}";
    private static final String ERROR_INVALID_TRAJECTORY_PATH = "Invalid trajectory path: ";
    private static final String ERROR_ANTARES_PATH_CONFIG_INCOMPLETE = "Antares path configuration is incomplete";

    private static final String AREAS_PREFIX = "areas_";
    private static final String LINKS_PREFIX = "links_";
    private static final String THERMAL_PREFIX = "thermal_";
    private static final String THERMAL_COMMON_PREFIX = "common_param_";
    private static final String THERMAL_SPECIFIC_PREFIX = "specific_param_";
    private static final String THERMAL_ECONOMIC_PREFIX = "economic_param_";
    private static final String THERMAL_ECONOMIC_COST_PREFIX = "costs_";
    private static final String DSR_PREFIX = "cluster_DSR_";
    private static final String DSR_CAPACITY_MODULATION = "cm_";
    private static final String MISC_CAPACITY_PREFIX = "installedMisc_";
    private static final Set<String> TRUE_VALUES= Set.of("true", "vrai", "oui", "yes", "1");
    private static final Set<String> FALSE_VALUES = Set.of("false", "faux", "non", "no", "0");
    private static final String HORIZON_PATTERN= "^\\d{4}-\\d{4}$";
    private static final String SHA_256 = "SHA-256";
    private static final String ERROR_PROCESSING_FILE = "Error processing file: ";
    private static final String XLSX_EXTANSION = ".xlsx";

    public static final String ERROR_DIRECTORY_NULL = "Error processing file: directory path is null";
    public static final String ERROR_DIRECTORY_NOT_EXIST = "Error processing file: directory does not exist or is not a directory";
    public static final String ERROR_FILE_PATH_OUTSIDE = "Error processing file: file path is outside of the allowed directory";

    /**
     * Calculates and returns the SHA-256 checksum of a file.
     *
     * @param filePath The path of the file to calculate the checksum for.
     * @return The calculated SHA-256 checksum of the file.
     * @throws IOException If an I/O error occurs reading from the file or a malformed or unmappable byte sequence is read.
     */
    public static String getFileChecksum(String filePath) throws IOException {
        try (InputStream inputStream = Files.newInputStream(Path.of(filePath))) {
            return DigestUtils.sha256Hex(inputStream);
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_GET_FILE_CHECKSUM_FAILED)
                    .errorMessageArguments(List.of(filePath))
                    .build();
        }
    }

    /**
     * Builds the trajectory file entry of a main workbook, including its SHA-256 content checksum.
     */
    public static TrajectoryFileEntity buildTrajectoryFileWithChecksum(Path file) throws IOException {
        return toTrajectoryFileEntity(file, getFileChecksum(file.toString()));
    }

    /**
     * Builds a trajectory file entry with a checksum already computed by the caller.
     */
    public static TrajectoryFileEntity buildTrajectoryFileWithChecksum(Path file, String checksum) throws IOException {
        return toTrajectoryFileEntity(file, checksum);
    }

    /**
     * Builds a trajectory file entry without checksum: only its size and last modification date are compared.
     */
    public static TrajectoryFileEntity buildTrajectoryFile(Path file) throws IOException {
        return toTrajectoryFileEntity(file, null);
    }

    private static TrajectoryFileEntity toTrajectoryFileEntity(Path file, @Nullable String checksum) throws IOException {
        Path absolute = file.toAbsolutePath().normalize();
        // Truncated to seconds so that values read back from the database compare equal.
        LocalDateTime lastModified = LocalDateTime.ofInstant(Files.getLastModifiedTime(absolute).toInstant(), ZoneId.systemDefault())
                .truncatedTo(ChronoUnit.SECONDS);
        return TrajectoryFileEntity.builder()
                .fileName(absolute.getFileName().toString())
                .filePath(absolute.toString())
                .fileSize(Files.size(absolute))
                .lastModificationDate(lastModified)
                .checksum(checksum)
                .build();
    }

    /**
     * Adds the file named {@code fileName} (case-insensitive) found in {@code directory} to {@code files}, if it exists.
     */
    public static void addExistingTrajectoryFile(Map<Path, TrajectoryFileEntity> files, Path directory, String fileName) throws IOException {
        if (!Files.isDirectory(directory)) return;
        List<Path> matches;
        try (Stream<Path> entries = Files.list(directory)) {
            matches = entries.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().equalsIgnoreCase(fileName))
                    .toList();
        }
        for (Path match : matches) {
            Path key = match.toAbsolutePath().normalize();
            if (!files.containsKey(key)) {
                files.put(key, buildTrajectoryFile(key));
            }
        }
    }

    /**
     * Tells whether an import is identical to an already stored trajectory: same main workbook checksum and same
     * size and last modification date for every other file.
     */
    public static boolean isUnchangedTrajectory(List<TrajectoryFileEntity> currentFiles, @Nullable String currentChecksum,
                                                @Nullable TrajectoryEntity existing) {
        if (existing == null) return false;
        return currentChecksum != null
                && currentChecksum.equals(existing.getChecksum())
                && auxiliaryFileSignatures(currentFiles).equals(auxiliaryFileSignatures(existing.getTrajectoryFileEntities()));
    }

    /**
     * Returns the names of the stored trajectory files that are missing or differ from their stored state:
     * a file with a stored checksum (the cluster workbook) is compared on its checksum only; other files are compared
     * on size and last modification date.
     */
    public static List<String> findModifiedTrajectoryFiles(@Nullable List<TrajectoryFileEntity> storedFiles) throws IOException {
        return findModifiedTrajectoryFiles(storedFiles, stored -> getFileChecksum(stored.getFilePath()));
    }

    /**
     * Same as {@link #findModifiedTrajectoryFiles(List)}, but the content checksum of each stored file with a checksum
     * is computed by {@code currentChecksum}, so that a file can be checked with the same computation as its import.
     */
    public static List<String> findModifiedTrajectoryFiles(@Nullable List<TrajectoryFileEntity> storedFiles,
                                                           FileChecksumProvider currentChecksum) throws IOException {
        List<String> modified = new ArrayList<>();
        for (TrajectoryFileEntity stored : Optional.ofNullable(storedFiles).orElse(List.of())) {
            Path path = Path.of(stored.getFilePath());
            if (!Files.isRegularFile(path)) {
                modified.add(stored.getFileName());
                continue;
            }
            TrajectoryFileEntity current = toTrajectoryFileEntity(path, stored.getChecksum() != null ? currentChecksum.checksumOf(stored) : null);
            boolean same = stored.getChecksum() != null
                    ? stored.getChecksum().equals(current.getChecksum())
                    : Objects.equals(current.getFileSize(), stored.getFileSize())
                    && Objects.equals(current.getLastModificationDate(), stored.getLastModificationDate());
            if (!same) {
                modified.add(stored.getFileName());
            }
        }
        return modified;
    }

    /**
     * Computes the checksum of a stored trajectory file from its current content.
     */
    @FunctionalInterface
    public interface FileChecksumProvider {
        String checksumOf(TrajectoryFileEntity storedFile) throws IOException;
    }

    /**
     * Returns the names of files that are present in the directories of the stored trajectory files, match one of
     * {@code expectedFileNames} (case-insensitive) and were not part of the stored trajectory.
     */
    public static List<String> findAddedTrajectoryFiles(@Nullable List<TrajectoryFileEntity> storedFiles,
                                                        Collection<String> expectedFileNames) throws IOException {
        List<Path> storedPaths = Optional.ofNullable(storedFiles).orElse(List.of()).stream()
                .map(file -> Path.of(file.getFilePath()).toAbsolutePath().normalize())
                .toList();
        Set<Path> directories = storedPaths.stream()
                .map(Path::getParent)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<String> expected = expectedFileNames.stream()
                .map(name -> name.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        List<String> added = new ArrayList<>();
        for (Path directory : directories) {
            if (!Files.isDirectory(directory)) continue;
            try (Stream<Path> entries = Files.list(directory)) {
                entries.filter(Files::isRegularFile)
                        .filter(path -> expected.contains(path.getFileName().toString().toLowerCase(Locale.ROOT)))
                        .filter(path -> !storedPaths.contains(path.toAbsolutePath().normalize()))
                        .map(path -> path.getFileName().toString())
                        .forEach(added::add);
            }
        }
        return added;
    }

    private static Set<String> auxiliaryFileSignatures(@Nullable List<TrajectoryFileEntity> files) {
        return Optional.ofNullable(files).orElse(List.of()).stream()
                .filter(file -> file.getChecksum() == null)
                .map(file -> file.getFilePath() + "|" + file.getFileSize() + "|" + file.getLastModificationDate())
                .collect(Collectors.toSet());
    }

    public static boolean isSameFileWithSameContent(Path path, TrajectoryEntity trajectoryEntity) throws IOException {
        return getFileNameWithoutExtensionAndWithoutPrefix(path.getFileName().toString(), trajectoryEntity.getType()).equals(trajectoryEntity.getFileName())
                && trajectoryEntity.getChecksum().equals(computeChecksumByType(path, TrajectoryType.valueOf(trajectoryEntity.getType()), trajectoryEntity.getHorizon(), trajectoryEntity.getArea()));
    }

    public static boolean isSameFileWithDifferentContent(Path path, TrajectoryEntity trajectoryEntity) throws IOException {
        return getFileNameWithoutExtensionAndWithoutPrefix(path.getFileName().toString(), trajectoryEntity.getType()).equals(trajectoryEntity.getFileName())
                && !trajectoryEntity.getChecksum().equals(computeChecksumByType(path, TrajectoryType.valueOf(trajectoryEntity.getType()), trajectoryEntity.getHorizon(), trajectoryEntity.getArea()));
    }

    public static boolean isSameTrajectory(Path path, TrajectoryEntity trajectoryEntity) throws IOException {
        return getFileNameWithoutExtensionAndWithoutPrefix(path.getFileName().toString(), trajectoryEntity.getType()).equals(trajectoryEntity.getFileName())
                && (trajectoryEntity.getLastModificationContentDate()
                .truncatedTo(ChronoUnit.SECONDS)
                .isEqual(Files.getLastModifiedTime(path)
                        .toInstant()
                        .atZone(ZoneId.systemDefault())
                        .toLocalDateTime()
                        .truncatedTo(ChronoUnit.SECONDS)));
    }

    public static List<String> getValidLoadFileNamesWithHorizon(Path dir, String area, String expectedHorizon, List<String> areaLoadAlreadyChosen, List<String> areaWithStudy) throws IOException {
        String areaRegex = isOthers(area) ? "[a-z0-9]+" : Pattern.quote(AreaNaming.fileToken(area));

        Pattern pattern = compile("load_(" + areaRegex + ")_(\\d{4}-\\d{4})\\.txt");

        List<String> loadsFileNames = new ArrayList<>();

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.txt")) {
            for (Path file : stream) {
                String fileName = file.getFileName().toString().toLowerCase();
                Matcher matcher = pattern.matcher(fileName);
                if (matcher.matches()) {
                    String areaFromFile = matcher.group(1);
                    String horizon = matcher.group(2);
                    boolean isValid = isValidLoadFile(horizon, expectedHorizon, areaFromFile, areaLoadAlreadyChosen, areaWithStudy);
                    if (isValid) {
                        loadsFileNames.add(fileName);
                    }
                }
            }
        }
        return loadsFileNames;
    }

    private static boolean isValidLoadFile(String horizon, String expectedHorizon, String areaFromFile, List<String> areaLoadAlreadyChosen, List<String> areaWithStudy) {
        boolean isAreaValid = AreaNaming.containsArea(areaWithStudy, areaFromFile);
        boolean isAreaNotChosen = !AreaNaming.containsArea(areaLoadAlreadyChosen, areaFromFile);
        return horizon.equals(expectedHorizon) && isAreaValid && isAreaNotChosen;
    }

    /**
     * Builds a trajectory from the given path to a file.
     *
     * @param path the path to the file to process
     * @return the built trajectory
     * @throws IOException if an I/O error occurs
     */
    public static TrajectoryEntity buildTrajectory(Path path, int versionTrajectory, String horizon, String
            createdBy, TrajectoryType trajectoryType, String area, String technology, Boolean hasSeries) throws IOException {
        String checksum = computeChecksumByType(path, trajectoryType, horizon, area);
        return TrajectoryEntity.builder()
                .fileName(getFileNameWithoutExtensionAndWithoutPrefix(path.getFileName().toString(), trajectoryType.name()))// file name without extension
                .fileSize(Files.size(path))
                .lastModificationContentDate(LocalDateTime.ofInstant(Instant.ofEpochMilli(Files.getLastModifiedTime(path).toMillis()), ZoneId.systemDefault()))
                .creationDate(LocalDateTime.now())
                .createdBy(createdBy)
                .version(versionTrajectory == 0 ? 1 : versionTrajectory + 1)
                .checksum(checksum)
                .horizon(civilToChevalHorizon(horizon))
                .area(area)
                .technology(Optional.ofNullable(technology).map(t -> StringUtils.lowerCase(t, Locale.ROOT)).orElse(null))
                .type(trajectoryType.name())
                .hasTimeSeries(Boolean.TRUE.equals(hasSeries))
                .build();
    }

    /**
     * Checks the version of a trajectory by comparing the file name, file size, and checksum with a given TrajectoryEntity.
     * If the file has already been processed, a warning is logged and a RuntimeException is thrown.
     *
     * @param path             The path to the file to check the version of.
     * @param trajectoryEntity The TrajectoryEntity to compare the file to.
     * @throws IOException If an I/O error occurs reading from the file or a malformed or unmappable byte sequence is read.
     */
    public static boolean checkTrajectoryVersion(Path path, TrajectoryEntity trajectoryEntity) throws IOException {
        if (isSameFileWithDifferentContent(path, trajectoryEntity)) {
            log.info("File already processed but with different content : {}", path.getFileName());
            return true;
        } else if (isSameFileWithSameContent(path, trajectoryEntity)) {
            throw BusinessException.builder()
                    .message(ERROR_FILE_ALREADY_PROCESSED_DOUBLE_SPACE)
                    .errorMessageArguments(List.of(path.getFileName().toString()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return false;
    }

    public static boolean checkParamModulationTrajectoryVersion(
            List<ThermalModulationParameterEntity> thermalModulationParameterEntityList,
            TrajectoryEntity trajectoryEntity) {

        if (thermalModulationParameterEntityList == null || thermalModulationParameterEntityList.isEmpty() ||
                trajectoryEntity.getThermalModulationParameters() == null || trajectoryEntity.getThermalModulationParameters().isEmpty()) {
            return false;
        }

        String newCmChecksum = extractChecksum(thermalModulationParameterEntityList, "CM_");
        String newMrChecksum = extractChecksum(thermalModulationParameterEntityList, "MR_");

        String existingCmChecksum = extractChecksum(trajectoryEntity.getThermalModulationParameters(), "CM_");
        String existingMrChecksum = extractChecksum(trajectoryEntity.getThermalModulationParameters(), "MR_");

        boolean sameCm = Objects.equals(newCmChecksum, existingCmChecksum);
        boolean sameMr = Objects.equals(newMrChecksum, existingMrChecksum);

        if (sameCm && sameMr) {
            throw BusinessException.builder()
                    .message(ERROR_FILE_ALREADY_PROCESSED_WITH_COLON)
                    .errorMessageArguments(List.of(trajectoryEntity.getFileName()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return true;
    }

    private static String extractChecksum(List<ThermalModulationParameterEntity> entities, String prefix) {
        return entities.stream()
                .filter(param -> param.getTsName().startsWith(prefix))
                .map(ThermalModulationParameterEntity::getChecksum)
                .findFirst()
                .orElse(null);
    }

    private static String removeClusterPrefix(String fileName) {
        // enlève un préfixe du type "cluster_<techno>_" au début du nom, insensible à la casse
        return fileName.replaceFirst("(?i)^cluster_[^_]+_", "");
    }

    public static String getFileNameWithoutExtensionAndWithoutPrefix(String fileName, String trajectoryType) {
        Objects.requireNonNull(fileName);
        if (fileName.isBlank()) {
            throw TechnicalException.builder().message("Empty fileName").build();
        }
        String prefix;
        if (Objects.equals(trajectoryType, TrajectoryType.AREA.toString())) {
            prefix = AREAS_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.LINK.toString())) {
            prefix = LINKS_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.THERMAL_CAPACITY.toString())) {
            prefix = THERMAL_CAPACITY_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER.toString())) {
            prefix = THERMAL_COMMON_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.toString())) {
            prefix = THERMAL_SPECIFIC_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.THERMAL_ECONOMIC_PARAMETER.toString())) {
            prefix = THERMAL_ECONOMIC_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER.toString())) {
            prefix = THERMAL_ECONOMIC_COST_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.DSR.toString())) {
            prefix = DSR_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.DSR_CAPACITY_MODULATION.toString())) {
            prefix = DSR_CAPACITY_PREFIX;
        } else if (Objects.equals(trajectoryType, MISC_CAPACITY.toString())) {
            prefix = MISC_CAPACITY_PREFIX;
        } else if (Objects.equals(trajectoryType, RES_CAPACITY.toString())) {
            prefix = RES_CAPACITY_PREFIX;
        } else if (Objects.equals(trajectoryType, RES_TECHNOLOGY_DISTRIBUTION.toString())) {
            prefix = RES_TECHNOLOGY_DISTRIBUTION_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.RES_ZONAL_DISTRIBUTION.toString())) {
            prefix = RES_ZONAL_DISTRIBUTION_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.SETTINGS.toString())) {
            prefix = SETTINGS_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.SCENARIO_BUILDER.toString())) {
            prefix = SCENARIO_BUILDER_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.GEOGRAPHIC_TRIMMING.toString())) {
            prefix = GEOGRAPHIC_TRIMMING_PREFIX;
        } else if (Objects.equals(trajectoryType, TrajectoryType.THEMATIC_TRIMMING.toString())) {
            prefix = THEMATIC_TRIMMING_PREFIX;
        }

        else {
            prefix = "";
        }

        if (Objects.equals(trajectoryType, TrajectoryType.STS.toString())) {
            fileName = removeClusterPrefix(fileName);
        } else if (!prefix.isEmpty() && fileName.toLowerCase().startsWith(prefix.toLowerCase())) {
            fileName = fileName.substring(prefix.length());
        }

        int lastDotIndex = fileName.lastIndexOf('.');
        if (lastDotIndex <= 0) {
            return fileName;
        }
        return fileName.substring(0, lastDotIndex);
    }


    /**
     * Finds a sheet in the provided workbook that matches the given horizon name.
     * The search attempts an exact match with the horizon name if it is not null or blank.
     *
     * @param workbook the workbook to search in; must not be null
     * @param horizon  the name of the horizon to locate; can be null or blank
     * @return the sheet matching the horizon name, or null if no match is found
     */
    public static Sheet findHorizonSheet(Workbook workbook, String horizon) {
        if (workbook == null) return null;

        if (horizon != null && !horizon.isBlank()) {
            return workbook.getSheet(horizon);

        }
        return null;
    }


    public record FormulaAndValue(String formula, Object value) {
        public boolean hasFormula() {
            return formula != null && !formula.isBlank();
        }

        public boolean hasValue() {
            return value != null;
        }

        public Double getNumericValue() {
            if (value instanceof Number n) {
                return n.doubleValue();
            } else if (value instanceof String s) {
                try {
                    return Double.parseDouble(s.trim());
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
            return null;
        }

        public String getStringValue() {
            return value == null ? null : String.valueOf(value);
        }

        public Boolean getBooleanValue() {
            if (value instanceof Boolean b) {
                return b;
            } else if (value instanceof String s) {
                return Boolean.parseBoolean(s.trim());
            }
            return null;
        }
    }

    public static FormulaAndValue getFormulaAndValue(Cell cell) {
        return getFormulaAndValue(cell, null);
    }

    public static FormulaAndValue getFormulaAndValue(Cell cell, FormulaEvaluator evaluator) {
        if (cell == null) {
            return new FormulaAndValue(null, null);
        }

        String formula = null;
        if (cell.getCellType() == CellType.FORMULA) {
            try {
                formula = cell.getCellFormula();
            } catch (Exception e) {
                log.warn("Could not retrieve formula for cell {}: {}", cell.getAddress(), e.getMessage());
            }
        }

        Object value = getCellValue(cell, evaluator);
        return new FormulaAndValue(formula, value);
    }

    public static FormulaAndValue getFormulaAndValue(Row row, int cellIndex) {
        return getFormulaAndValue(row, cellIndex, null);
    }

    public static FormulaAndValue getFormulaAndValue(Row row, int cellIndex, FormulaEvaluator evaluator) {
        if (row == null) {
            return new FormulaAndValue(null, null);
        }
        Cell cell = row.getCell(cellIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        return getFormulaAndValue(cell, evaluator);
    }

    public static Object getCellValue(Row row, int cellIndex) {
        return getCellValue(row, cellIndex, null);
    }

    public static Object getCellValue(Row row, int cellIndex, FormulaEvaluator evaluator) {
        if (row == null) {
            return null;
        }
        Cell cell = row.getCell(cellIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        return getCellValue(cell, evaluator);
    }

    public static Object getCellValue(Cell cell) {
        return getCellValue(cell, null);
    }

    public static Object getCellValue(Cell cell, FormulaEvaluator evaluator) {
        if (cell == null) {
            return null;
        }

        return switch (cell.getCellType()) {
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield cell.getLocalDateTimeCellValue();
                }
                yield cell.getNumericCellValue();
            }
            case STRING -> cell.getStringCellValue();
            case BOOLEAN -> cell.getBooleanCellValue();
            case BLANK -> null;
            case FORMULA -> {
                CellValue evaluated = null;
                try {
                    FormulaEvaluator formulaEvaluator = evaluator != null
                            ? evaluator
                            : cell.getSheet().getWorkbook().getCreationHelper().createFormulaEvaluator();
                    evaluated = formulaEvaluator.evaluate(cell);
                } catch (Exception e) {
                    log.warn("Could not evaluate formula for cell {}: {}", cell.getAddress(), e.getMessage());
                }

                if (evaluated != null) {
                    yield switch (evaluated.getCellType()) {
                        case NUMERIC -> evaluated.getNumberValue();
                        case STRING -> evaluated.getStringValue();
                        case BOOLEAN -> evaluated.getBooleanValue();
                        default -> null;
                    };
                }

                yield switch (cell.getCachedFormulaResultType()) {
                    case NUMERIC -> cell.getNumericCellValue();
                    case STRING -> cell.getStringCellValue();
                    case BOOLEAN -> cell.getBooleanCellValue();
                    default -> null;
                };
            }
            default -> null;
        };
    }

    public void checkIfHorizonExist(Path path, String horizon, String trajectoryType) {
        try (InputStream inputStream = Files.newInputStream(path);
             Workbook workbook = WorkbookFactory.create(inputStream)) {
            if (workbook.getSheet(horizon) == null) {
                throw BusinessException.builder()
                        .message(ERROR_HORIZON_NOT_EXIST_IN_THE_TRAJECTORY)
                        .errorMessageArguments(List.of(horizon, trajectoryType))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }

        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_CHECK_HORIZON_EXIST_FAILED)
                    .errorMessageArguments(List.of(horizon, path.getFileName().toString()))
                    .cause(e.getCause())
                    .build();
        }
    }

    /**
     * Parses a string to a LocalDateTime object.
     *
     * @param dateStr the string to parse, expected in the format "yyyy-MM-dd'T'HH:mm:ss"
     * @return the parsed LocalDateTime object
     * @throws TechnicalException if the string cannot be parsed to a LocalDateTime
     */
    public static LocalDateTime parseToLocalDateTime(String dateStr) {
        try {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
            return LocalDateTime.parse(dateStr, formatter);
        } catch (DateTimeParseException e) {
            throw TechnicalException.builder()
                    .message(ERROR_INVALID_DATE_FORMAT)
                    .cause(e.getCause())
                    .build();
        }
    }


    /**
     * Verifies if the provided string is in the expected date format.
     *
     * @param dateStr the string to verify, expected in the format "yyyy-MM-dd'T'HH:mm:ss"
     * @return true if dateStr can be parsed to LocalDateTime in the specified format; false otherwise
     * <p>
     * TODO: Confirm the date format "yyyy-MM-dd'T'HH:mm:ss" with functional team.
     */
    public static boolean hasValidDateFormat(String dateStr) {
        try {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
            LocalDateTime.parse(dateStr, formatter);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    public static String asJsonString(final Object obj) throws JsonProcessingException {
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(SerializationFeature.FAIL_ON_EMPTY_BEANS, false);
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return mapper.writeValueAsString(obj);
    }

    /**
     * Ensures a file is of a certain extension
     *
     * @param path       file path
     * @param getFileExt Method to get the correct file format
     * @return The same path or the fixed one
     */
    public static Path ensureExtension(Path path, Supplier<String> getFileExt) {
        Objects.requireNonNull(path);
        Objects.requireNonNull(getFileExt);

        var ext = "." + getFileExt.get();
        return path.toString().endsWith(ext) ? path : path.resolveSibling(path.getFileName() + ext);
    }

    /**
     * Calcule le checksum SHA-256 d'un fichier de trajectoire en fonction de son type
     *
     * @param path    chemin vers le fichier .xlsx
     * @param type    type de la trajectoire
     * @param horizon horizon concerné
     * @return hash SHA-256 sous forme hexadécimale
     * @throws IOException en cas de fichier introuvable ou feuille absente
     */
    public static String computeChecksumByType(Path path, TrajectoryType type, String horizon, String area) throws IOException {
        return switch (type) {
            case LOAD, THERMAL_CAPACITY, RES_TECHNOLOGY_DISTRIBUTION, RES_ZONAL_DISTRIBUTION, SCENARIO_BUILDER, GEOGRAPHIC_TRIMMING -> getFileChecksum(path.toString());
            case RES_CAPACITY -> AreaNaming.sameArea("FR", area) ? calculateDirectoryChecksum(path) : getFileChecksum(path.toString());
            case LINK -> computeLinkChecksum(path.toString(), horizon);
            case THERMAL_TECHNICAL_MODULATION_PARAMETER, THERMAL_ECONOMIC_COST_PARAMETER, THERMAL_ECONOMIC_PARAMETER ->
                    "NA";
            case STS, AREA_ME, LINK_ME , STS_ME, EFFICIENCY_ME , HYDRO_CAPACITY_ME, THERMAL_CAPACITY_ME->
                    computeSheetChecksum(path.toString(), horizon.matches(HORIZON_PATTERN) ? horizon.split("-")[1] : horizon);
            case CONSTRAINT_ME -> computeConstraintMeChecksum(path.toString(), horizon);
            case HYDRO_PARAMETERS_ME -> computeHydroParametersMeChecksum(path, horizon);
            case HYDRO_TIME_SERIES_ME, HYDRO_RESERVOIR_LEVELS_ME, HYDRO_WATER_VALUES_ME -> calculateDirectoryChecksum(path);
            case DSR ->
                    computeDsrChecksum(path.toString(), horizon.matches(HORIZON_PATTERN) ? horizon.split("-")[1] : horizon, area);
            case MISC_CAPACITY -> "checksum_misc";
            case ADEQUACY_PATCH -> computeAdequacyPatchChecksum(path.toString());
            default -> computeSheetChecksum(path.toString(), horizon);
        };
    }

    private static String computeAdequacyPatchChecksum(String filePath) throws IOException {
        try (InputStream in = Files.newInputStream(Path.of(filePath));
             Workbook wb = WorkbookFactory.create(in)) {

            StringBuilder sb = new StringBuilder();

            Sheet settingsSheet = wb.getSheet("settings");
            if (settingsSheet != null) {
                sb.append(hashWholeSheet(settingsSheet));
            }

            Sheet perimetreSheet = wb.getSheet("perimetre");
            if (perimetreSheet != null) {
                sb.append(hashWholeSheet(perimetreSheet));
            }

            return Hashing.sha256().hashString(sb.toString(), StandardCharsets.UTF_8).toString();
        }
    }

    private static String computeConstraintMeChecksum(String filePath, String horizon) throws IOException {
        try (InputStream in = Files.newInputStream(Path.of(filePath));
             Workbook wb = WorkbookFactory.create(in)) {

            StringBuilder sb = new StringBuilder();

            Sheet listAreaDescSheet = wb.getSheet("listArea_desc");
            if (listAreaDescSheet != null) {
                sb.append(hashWholeSheet(listAreaDescSheet));
            }

            Sheet listClusterDescSheet = wb.getSheet("listCluster_desc");
            if (listClusterDescSheet != null) {
                sb.append(hashWholeSheet(listClusterDescSheet));
            }

            String horizonYear = horizon.matches(HORIZON_PATTERN) ? horizon.split("-")[1] : horizon;
            Sheet horizonSheet = wb.getSheet(horizonYear);
            if (horizonSheet != null) {
                sb.append(hashWholeSheet(horizonSheet));
            }

            return Hashing.sha256().hashString(sb.toString(), StandardCharsets.UTF_8).toString();
        }
    }

    private static String computeHydroParametersMeChecksum(Path directoryPath, String horizon) throws IOException {
        String horizonYear = horizon.matches(HORIZON_PATTERN) ? horizon.split("-")[1] : horizon;
        
        StringBuilder combinedHash = new StringBuilder();
        
        // Hash param_hydro_ME.xlsx sheet
        Path paramHydroPath = directoryPath.resolve("param_hydro_ME.xlsx");
        if (Files.exists(paramHydroPath)) {
            try (InputStream in = Files.newInputStream(paramHydroPath);
                 Workbook wb = WorkbookFactory.create(in)) {
                Sheet horizonSheet = wb.getSheet(horizonYear);
                if (horizonSheet != null) {
                    combinedHash.append(hashWholeSheet(horizonSheet));
                }
            }
        }
        
        // Hash hydroAllocation_ME.xlsx sheet
        Path hydroAllocationPath = directoryPath.resolve("hydroAllocation_ME.xlsx");
        if (Files.exists(hydroAllocationPath)) {
            try (InputStream in = Files.newInputStream(hydroAllocationPath);
                 Workbook wb = WorkbookFactory.create(in)) {
                Sheet horizonSheet = wb.getSheet(horizonYear);
                if (horizonSheet != null) {
                    combinedHash.append(hashWholeSheet(horizonSheet));
                }
            }
        }
        
        return Hashing.sha256().hashString(combinedHash.toString(), StandardCharsets.UTF_8).toString();
    }

    private static String canonicalRow(Row row) {
        StringBuilder sb = new StringBuilder();

        for (int c = 0; c < row.getLastCellNum(); c++) {
            sb.append(getCellValue(row, c)).append("|");
        }

        return sb.toString();
    }

    private static String hashSheet(Sheet sheet, Predicate<String> rowFilter) {
        var sb = new StringBuilder();

        for (var i = 1; i <= sheet.getLastRowNum(); i++) { // skip header
            var row = sheet.getRow(i);
            if (row != null && row.getCell(1 /* 2ème colonne */) != null) {
                var area = row.getCell(1).getStringCellValue();
                if (rowFilter.test(area)) {
                    sb.append(canonicalRow(row)).append("\n");
                }
            }
        }

        return Hashing.sha256().hashString(sb.toString(), StandardCharsets.UTF_8).toString();
    }

    private static String computeDsrChecksum(String filePath, String horizon, String areaFilter) throws IOException {
        try (var in = Files.newInputStream(Path.of(filePath));
             var wb = WorkbookFactory.create(in)) {

            var horizonSheet = wb.getSheet(horizon);
            if (horizonSheet == null) {
                throw TechnicalException.builder()
                        .errorMessageArguments(List.of(horizon, filePath))
                        .message(ERROR_SHEET_NOT_FOUND)
                        .build();
            }

            var isOthers = isOthers(areaFilter);
            var hHash = hashSheet(horizonSheet, area -> isOthers || AreaNaming.sameArea(areaFilter, area));

            return Hashing.sha256()
                    .hashString(hHash, StandardCharsets.UTF_8)
                    .toString();
        }
    }

    /**
     * Computes the checksum of an STS cluster workbook restricted to the rows that belong to the trajectory area:
     * the rows of {@code area}, or for OTHERS the rows of the study areas. Import and verification share it.
     *
     * @param path       the STS workbook
     * @param horizon    the horizon, either {@code 2025-2030} or {@code 2030}
     * @param area       the trajectory area, or OTHERS
     * @param studyAreas the names of the study areas
     * @return the SHA-256 checksum of the selected rows
     */
    public static String computeStsChecksum(Path path, String horizon, String area, Collection<String> studyAreas) throws IOException {
        String sheetName = horizon.contains("-") ? horizon.split("-")[1] : horizon;
        try (InputStream in = Files.newInputStream(path); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet(sheetName);
            if (sheet == null) {
                throw TechnicalException.builder()
                        .message("Sheet '" + sheetName + "' not found: " + path)
                        .build();
            }
            boolean others = isOthers(area);
            StringBuilder sb = new StringBuilder();
            for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) { // skip header
                Row row = sheet.getRow(r);
                if (row == null || !(getCellValue(row, 0) instanceof String rowArea)) continue;
                boolean selected = AreaNaming.containsArea(studyAreas, rowArea)
                        && (others || AreaNaming.sameArea(rowArea, area));
                if (selected) {
                    sb.append(canonicalRow(row)).append("\n");
                }
            }
            return calculateChecksum(sb.toString());
        }
    }

    public static String computeSheetChecksum(String filePath, String sheetName) throws IOException {
        try (InputStream in = Files.newInputStream(Path.of(filePath));
             Workbook wb = WorkbookFactory.create(in)) {

            Sheet sheet = wb.getSheet(sheetName);
            if (sheet == null) {
                throw TechnicalException.builder()
                        .errorMessageArguments(List.of(sheetName, filePath))
                        .message(ERROR_FEUILLE_NON_TROUVEE)
                        .build();
            }
            return hashWholeSheet(sheet);
        }
    }

    private static String cellToString(Cell c) {
        return switch (c.getCellType()) {
            case STRING -> c.getStringCellValue();
            case NUMERIC -> String.valueOf(c.getNumericCellValue());
            case BOOLEAN -> String.valueOf(c.getBooleanCellValue());
            case FORMULA -> c.getCellFormula();
            case BLANK -> "BLANK";
            default -> "NULL";
        };
    }

    private static String hashWholeSheet(Sheet sheet) {
        var sb = new StringBuilder();
        for (var row : sheet) {
            for (var cell : row) {
                sb.append(cellToString(cell)).append('|');
            }
            sb.append('\n');
        }
        return Hashing.sha256().hashString(sb.toString(), StandardCharsets.UTF_8).toString();
    }

    private static String hashColumnByHeader(Sheet sheet, String headerNameRaw) {
        var headerName = headerNameRaw.trim();
        var header = sheet.getRow(0);
        if (header == null) {
            throw TechnicalException.builder()
                    .errorMessageArguments(List.of(sheet.getSheetName()))
                    .message(ERROR_HEADER_ROW_MISSING_IN_SHEET)
                    .build();
        }

        var col = -1;
        for (var c : header) {
            if (c != null && c.getCellType() == CellType.STRING
                    && headerName.equalsIgnoreCase(c.getStringCellValue().trim())) {
                col = c.getColumnIndex();
                break;
            }
        }
        if (col < 0) {
            throw TechnicalException.builder()
                    .errorMessageArguments(List.of(headerName, sheet.getSheetName()))
                    .message(ERROR_COLUMN_NOT_FOUND_IN_HEADER)
                    .build();
        }

        var entries = new ArrayList<String>();
        for (var r = 1; r <= sheet.getLastRowNum(); r++) {
            var row = sheet.getRow(r);
            if (row == null) continue;

            var key = "ROW_" + r;
            var k = row.getCell(0);
            if (k != null && k.getCellType() == CellType.STRING) key = k.getStringCellValue().trim();

            entries.add(key + "=" + cellToString(row.getCell(col)));
        }
        entries.sort(String.CASE_INSENSITIVE_ORDER);
        return Hashing.sha256().hashString(String.join("\n", entries), StandardCharsets.UTF_8).toString();
    }

    private static String computeLinkChecksum(String filePath, String horizon) throws IOException {
        try (var in = Files.newInputStream(Path.of(filePath));
             var wb = WorkbookFactory.create(in)) {

            var horizonSheet = wb.getSheet(horizon);
            if (horizonSheet == null) {
                throw TechnicalException.builder()
                        .errorMessageArguments(List.of(horizon, filePath))
                        .message(ERROR_SHEET_NOT_FOUND)
                        .build();
            }
            var hHash = hashWholeSheet(horizonSheet);

            var params = wb.getSheet("parameters");
            if (params == null) {
                throw TechnicalException.builder()
                        .message(ERROR_PARAMETERS_SHEET_NOT_FOUND + filePath)
                        .build();
            }
            var pHash = hashColumnByHeader(params, horizon);

            return Hashing.sha256().hashString(hHash + pHash, StandardCharsets.UTF_8).toString();
        }
    }


    /**
     * Extracts the area identifier from a given file name.
     * The expected file name format is "load_AREA_HORIZON.txt", where "AREA" represents the area identifier.
     * If the file name does not match the expected format or "load" is not the prefix, the method returns null.
     *
     * @param fileName The name of the file from which the area identifier should be extracted.
     * @return The extracted area identifier from the file name, or null if the format is invalid or the prefix is incorrect.
     */
    public static String extractAreaFromFileName(String fileName) {

        String[] parts = fileName.split("_");
        if (parts.length >= 3 && parts[0].equals("load")) {
            return parts[1]; // Retourne la partie "area" (ex: "at" pour "load_at_2030-2031.txt")
        }
        return null;
    }

    public static Sheet findHorizonSheetOrThrow(Workbook workbook, String horizon) {
        Sheet sheet = findHorizonSheet(workbook, horizon);
        if (sheet == null) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(horizon))
                    .message(ERROR_MISSING_SUITABLE_SHEET_FOR_HORIZON)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return sheet;
    }

    /**
     * Finds the column index whose header matches the horizon string exactly.
     */
    public static Integer findHorizonColumnIndex(Row header, String horizon) {
        for (int i = 0; i < header.getLastCellNum(); i++) {
            Cell cell = header.getCell(i);
            if (cell != null) {
                String headerValue = getHeaderValue(cell);
                if (headerValue != null && headerValue.equals(horizon)) {
                    return i;
                }
            }
        }
        return null;
    }


    private String getHeaderValue(Cell cell) {
        if (cell == null) {
            return null;
        }
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                double numValue = cell.getNumericCellValue();

                if (numValue == Math.floor(numValue)) {
                    yield String.valueOf((int) numValue);
                } else {
                    yield String.valueOf(numValue);
                }
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> null;
        };
    }

    public String calculateThermalCostTrajectoryChecksum(List<ThermalCostTypeEntity> thermalCostsType, List<ThermalCostsRateEntity> thermalRates) {

        String thermalCostsPart =
                thermalCostsType == null ? "" :
                        thermalCostsType.stream()
                                .filter(Objects::nonNull)
                                .flatMap(costType -> costType.getThermalCostEntities().stream()
                                        .filter(Objects::nonNull)
                                        .map(cost -> new StringBuilder()
                                                .append(cost.getCost())
                                                .append(cost.getYear())
                                                .append(nullSafe(costType.getCountry()))
                                                .append(nullSafe(costType.getFuel()))
                                                .append(nullSafe(costType.getComment()))
                                                .append(nullSafe(costType.getUnit()))
                                                .append(nullSafe(costType.getModulation()))
                                                .append(nullSafe(costType.getRatioNcvHcv()))
                                                .append(";")
                                                .toString()
                                        )
                                )
                                .collect(Collectors.joining());

        String thermalRatesPart =
                thermalRates == null ? "" :
                        thermalRates.stream()
                                .filter(Objects::nonNull)
                                .map(rate -> new StringBuilder()
                                        .append(rate.getRateType())
                                        .append(rate.getValue())
                                        .append(rate.getYear())
                                        .append("|")
                                        .toString()
                                )
                                .collect(Collectors.joining());

        String finalString = thermalCostsPart + thermalRatesPart;

        return Integer.toHexString(finalString.hashCode());
    }

    private static String nullSafe(Object o) {
        return o == null ? "" : o.toString();
    }

    public static Optional<Path> findFile(Path directory, String fileName) throws IOException {
        Path baseDir = directory.toRealPath().normalize();

        // Reject dangerous path input
        Path target = baseDir.resolve(fileName).normalize();
        if (!target.startsWith(baseDir)) {
            throw new SecurityException("Invalid file path: path traversal attempt detected");
        }

        try (var files = Files.list(baseDir)) {
            return files
                    .filter(p -> p.getFileName().toString().equals(target.getFileName().toString()))
                    .findFirst();
        }
    }

    public static List<Path> listChildDirectories(Path parent) {
        try (Stream<Path> s = Files.list(parent)) {
            return s
                    .filter(Files::isDirectory)
                    .filter(Utils::isDirectoryNotEmpty)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static boolean isDirectoryNotEmpty(Path dir) {
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir)) {
            return entries.iterator().hasNext();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Path findChildDirectoryIgnoreCase(Path parent, String childName) throws IOException {
        return findChildDirectory(parent, name -> name.equalsIgnoreCase(childName))
                .orElseThrow(() -> BusinessException.builder()
                        .errorMessageArguments(List.of(extractStsPathFromErrorMessage(parent.toString()), childName))
                        .message(ERROR_DIRECTORY_NOT_FOUND_UNDER)
                        .build());
    }

    /**
     * Finds a child directory whose name matches.
     *
     * @param parent      the directory to look in
     * @param nameMatches the test on the child directory name
     * @return the first matching child directory, or empty if there is none
     * @throws IOException if the parent directory can't be listed
     */
    public static Optional<Path> findChildDirectory(Path parent, Predicate<String> nameMatches) throws IOException {
        try (Stream<Path> s = Files.list(parent)) {
            return s.filter(Files::isDirectory)
                    .filter(p -> nameMatches.test(p.getFileName().toString()))
                    .findFirst();
        }
    }

    // java
    public static String extractStsPathFromErrorMessage(String errorMessage) {
        if (errorMessage == null) return null;
        Pattern p = compile("(?i)INPUT/([^\\s']+)(?:\\sfor|$)");
        Matcher m = p.matcher(errorMessage);
        return m.find() ? m.group(1) : errorMessage;
    }

    public static String civilToChevalHorizon(String horizon) {
        if (horizon == null) return null;
        String s = horizon.trim();
        if (s.length() == 4 && s.chars().allMatch(Character::isDigit)) {
            int year = Integer.parseInt(s);
            return String.format("%04d-%s", year - 1, s);
        }
        return s;
    }

    @Nullable
    private Boolean parseBooleanString(String s) {
        if (s == null) return null;
        s = s.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return null;
        if (TRUE_VALUES.contains(s)) return true;
        if(FALSE_VALUES.contains(s)) return false;

        return null;
    }

    @Nullable
    public Boolean getBooleanCell(Row row, int idx) {
        Cell cell = row.getCell(idx);
        if (cell == null) return null;

        switch (cell.getCellType()) {
            case BOOLEAN:
                return cell.getBooleanCellValue();

            case FORMULA:
                switch (cell.getCachedFormulaResultType()) {
                    case BOOLEAN:
                        return cell.getBooleanCellValue();
                    case NUMERIC:
                        return parserBooleanNumber(cell.getNumericCellValue());
                    case STRING:
                        return parseBooleanString(cell.getStringCellValue());
                    default:
                        return null;
                }

            case STRING:
                return parseBooleanString(cell.getStringCellValue());

            case NUMERIC:
                return parserBooleanNumber(cell.getNumericCellValue());

            default:
                return null;
        }
    }

    private boolean isParsableAsDouble(String s) {
        if (s == null) return false;
        String trimmed = s.trim();
        if (trimmed.isEmpty()) return false;
        try {
            Double.parseDouble(trimmed);
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    public boolean isNumericCellAndNotBlank(Cell cell) {
        if (cell == null) return false;
        CellType t = cell.getCellType();
        if (t == CellType.BLANK) return false;
        if (t == CellType.NUMERIC) return true;
        if (t == CellType.FORMULA) {
            CellType resType = cell.getCachedFormulaResultType();
            if (resType == CellType.NUMERIC) return true;
            if (resType == CellType.STRING) {
                return isParsableAsDouble(cell.getStringCellValue());
            }
            return false;
        }
        if (t == CellType.STRING) {
            return isParsableAsDouble(cell.getStringCellValue());
        }
        return false;
    }

    public boolean isNumericCell(Cell cell) {
        if (cell == null) return false;
        CellType t = cell.getCellType();
        if (t == CellType.NUMERIC) return true;
        if (t == CellType.FORMULA) {
            CellType resType = cell.getCachedFormulaResultType();
            return resType == CellType.NUMERIC;
        }
        if (t == CellType.STRING) {
            return isParsableAsDouble(cell.getStringCellValue());
        }
        return false;
    }

    public boolean isNumericCellWithFormula(Cell cell, FormulaEvaluator evaluator) {
        if (cell == null) return false;

        // Délégation directe à isNumericCell pour tout ce qui n'est pas une formule
        if (cell.getCellType() != CellType.FORMULA) {
            return isNumericCell(cell);
        }

        // Traitement spécifique aux formules
        try {
            FormulaEvaluator formulaEvaluator = evaluator != null
                    ? evaluator
                    : cell.getSheet().getWorkbook().getCreationHelper().createFormulaEvaluator();
            CellValue evaluated = formulaEvaluator.evaluate(cell);
            if (evaluated != null) {
                if (evaluated.getCellType() == CellType.NUMERIC) return true;
                if (evaluated.getCellType() == CellType.STRING) {
                    return isParsableAsDouble(evaluated.getStringValue());
                }
                return false;
            }
        } catch (Exception ignored) {
            return false;
        }

        // Fallback sur la valeur en cache de la formule
        CellType resType = cell.getCachedFormulaResultType();
        if (resType == CellType.NUMERIC) return true;
        if (resType == CellType.STRING) {
            return isParsableAsDouble(cell.getStringCellValue());
        }
        return false;
    }

    public static void checkMissingColumns(
            Sheet sheet,
            String[] expectedColumns,
            String trajectoryName,
            TrajectoryType trajectoryType
    ) {
        checkMissingColumns(sheet, expectedColumns, trajectoryName, trajectoryType, null, null);
    }

    public static void checkMissingColumns(
            Sheet sheet,
            String[] expectedColumns,
            String trajectoryName,
            TrajectoryType trajectoryType,
            String sheetDisplayName,
            String technology
    ) {
        Row headerRow = sheet.getRow(0);
        List<String> missingColumns = new ArrayList<>();
        if (headerRow == null) {
            missingColumns.addAll(Arrays.asList(expectedColumns));
        } else {
            int lastCell = headerRow.getLastCellNum() < 0 ? 0 : headerRow.getLastCellNum();
            Set<String> headerNames = new HashSet<>();
            for (int i = 0; i < lastCell; i++) {
                Cell c = headerRow.getCell(i);
                if (c != null) {
                    String val = c.toString().trim().toLowerCase(Locale.ROOT);
                    if (!val.isEmpty()) headerNames.add(val);
                }
            }
            for (String expected : expectedColumns) {
                String norm = expected.trim().toLowerCase(Locale.ROOT);
                if (!headerNames.contains(norm)) {
                    missingColumns.add(expected);
                }
            }
        }
        if (!missingColumns.isEmpty()) {
            String missingList = String.join(", ", missingColumns);
            if (trajectoryType == TrajectoryType.STS && sheetDisplayName != null && technology != null) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(missingList, sheetDisplayName, technology))
                        .message(ERROR_MISSING_COLUMNS_IN_STS_ADDITIONAL_CONSTRAINT)
                        .build();
            }
            String label = getErrorMessageLabelFromType(trajectoryType.name());
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(missingList, label, trajectoryName))
                    .message(ERROR_MISSING_COLUMNS_IN_TRAJECTORY)
                    .build();
        }
    }

    public static boolean startsWithIgnoreCase(String name, String prefix) {
        if (name == null) {
            return false;
        }
        return name.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    public static Sheet getRequiredSheet(Workbook workbook, String horizon, String trajectoryToUse, String trajectoryType) {
        Sheet sheet = workbook.getNumberOfSheets() > 0 ? workbook.getSheet(horizon) : null;
        if (sheet == null) {
            throwTrajectoryValidationException(
                    trajectoryType,
                    ERROR_HORIZON_NOT_EXIST_IN_THE_NAMED_TRAJECTORY,
                    3,
                    horizon,
                    getErrorMessageLabelFromType(trajectoryType),
                    trajectoryToUse
            );
        }
        return sheet;
    }

    private static void throwTrajectoryValidationException(
            String trajectoryType,
            String message,
            int hydroSeriesArgumentIndex,
            String... arguments
    ) {
        List<String> messageArguments = new ArrayList<>(Arrays.asList(arguments));
        StringBuilder msg = new StringBuilder(message);

        if ("HYDRO_SERIES".equals(trajectoryType) || "HYDRO_PSP_SERIES".equals(trajectoryType)) {
            messageArguments.add("for maxpower file");
            msg.append(" {").append(hydroSeriesArgumentIndex).append("}");
        }

        throw BusinessException.builder()
                .errorMessageArguments(messageArguments)
                .message(msg.toString())
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    // Méthode utilitaire pour calculer le checksum SHA-256
    public String calculateChecksum(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance(SHA_256);
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("Erreur lors du calcul du checksum", e);
        }
    }

    public static void throwAlreadyProcessedFileException(Path path) throws BusinessException {
        log.info("Le contenu du fichier {} n'a pas changé par rapport à la dernière version enregistrée.", path.getFileName());
        throw BusinessException.builder()
                .message(ERROR_FILE_ALREADY_PROCESSED_NO_COLON)
                .errorMessageArguments(List.of(path.getFileName().toString()))
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    public static String calculateDirectoryChecksum(Path directory)
            throws IOException, TechnicalException {

        if (directory == null) {
            throw TechnicalException.builder()
                    .message(ERROR_DIRECTORY_NULL)
                    .build();
        }

        Path trustedDirectory = directory.toAbsolutePath().normalize();
        if (!Files.isDirectory(trustedDirectory)) {
            throw TechnicalException.builder()
                    .message(ERROR_DIRECTORY_NOT_EXIST)
                    .build();
        }

        Path canonicalBaseDirectory = trustedDirectory.toRealPath();

        try (Stream<Path> paths = Files.walk(canonicalBaseDirectory)) {
            MessageDigest digest = MessageDigest.getInstance(SHA_256);

            List<Path> files = paths
                    .filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(path -> canonicalBaseDirectory.relativize(path).toString()))
                    .toList();

            for (Path file : files) {
                Path canonicalFile = file.toRealPath();
                if (!canonicalFile.startsWith(canonicalBaseDirectory)) {
                    throw TechnicalException.builder()
                            .message(ERROR_FILE_PATH_OUTSIDE)
                            .build();
                }

                // Hash du chemin relatif (important)
                Path relativePath = canonicalBaseDirectory.relativize(canonicalFile);
                digest.update(relativePath.toString().getBytes());

                // Hash du contenu du fichier
                try (InputStream is = Files.newInputStream(canonicalFile)) {
                    byte[] buffer = new byte[8192];
                    int bytesRead;
                    while ((bytesRead = is.read(buffer)) != -1) {
                        digest.update(buffer, 0, bytesRead);
                    }
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw TechnicalException.builder()
                    .message(ERROR_PROCESSING_FILE + e.getMessage())
                    .build();
        }
    }

    public static String calculateDirectoryChecksumWithSpecificSheets(
            Path directory,
            Map<String, List<String>> filesWithSheets
    ) throws IOException, TechnicalException, BusinessException {
        if (filesWithSheets == null || filesWithSheets.isEmpty()) {
            throw TechnicalException.builder()
                    .message(ERROR_PROCESSING_FILE_MAP_NULL_OR_EMPTY)
                    .build();
        }

        Path canonicalBaseDirectory = getCanonicalDirectory(directory);

        try {
            MessageDigest digest = MessageDigest.getInstance(SHA_256);

            List<String> fileNames = filesWithSheets.keySet().stream().sorted().toList();

            for (String fileName : fileNames) {
                Path canonicalFile = resolveAndValidateFile(canonicalBaseDirectory, fileName);
                digest.update(fileName.getBytes(StandardCharsets.UTF_8));

                List<String> sheets = filesWithSheets.get(fileName);
                if (sheets != null && !sheets.isEmpty()) {
                    digestSpecificSheets(digest, canonicalFile, fileName, sheets, directory);
                } else {
                    digestEntireFile(digest, canonicalFile);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw TechnicalException.builder()
                    .message(ERROR_PROCESSING_FILE + e.getMessage())
                    .build();
        }
    }

    private static Path getCanonicalDirectory(Path directory) throws IOException, TechnicalException {
        if (directory == null) {
            throw TechnicalException.builder()
                    .message(ERROR_DIRECTORY_NULL)
                    .build();
        }

        Path trustedDirectory = directory.toAbsolutePath().normalize();
        if (!Files.isDirectory(trustedDirectory)) {
            throw TechnicalException.builder()
                    .message(ERROR_DIRECTORY_NOT_EXIST)
                    .build();
        }

        return trustedDirectory.toRealPath();
    }

    private static Path resolveAndValidateFile(Path canonicalBaseDirectory, String fileName)
            throws IOException, TechnicalException {
        Path filePath = canonicalBaseDirectory.resolve(fileName);
        if (!Files.exists(filePath)) {
            throw TechnicalException.builder()
                    .message(ERROR_PROCESSING_FILE_REQUIRED_NOT_FOUND + fileName)
                    .build();
        }

        Path canonicalFile = filePath.toRealPath();
        if (!canonicalFile.startsWith(canonicalBaseDirectory)) {
            throw TechnicalException.builder()
                    .message(ERROR_FILE_PATH_OUTSIDE)
                    .build();
        }
        return canonicalFile;
    }

    private static void digestSpecificSheets(
            MessageDigest digest,
            Path canonicalFile,
            String fileName,
            List<String> sheets,
            Path directory
    ) throws IOException, TechnicalException, BusinessException {
        try (InputStream is = Files.newInputStream(canonicalFile);
             Workbook wb = WorkbookFactory.create(is)) {
            for (String sheetName : sheets) {
                if (sheetName != null) {
                    Sheet sheet = wb.getSheet(sheetName);
                    if (sheet == null) {
                        throw BusinessException.builder()
                                .errorMessageArguments(List.of(
                                        capitalizeFirstLetter(sheetName),
                                        formatFileName(fileName),
                                        directory.getFileName().toString()
                                ))
                                .message(ERROR_TAB_NOT_EXIST_IN_TRAJECTORY)
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build();
                    }
                    digest.update(sheetName.getBytes(StandardCharsets.UTF_8));
                    String sheetHash = hashWholeSheet(sheet);
                    digest.update(sheetHash.getBytes(StandardCharsets.UTF_8));
                }
            }
        }
    }

    private static void digestEntireFile(MessageDigest digest, Path canonicalFile) throws IOException {
        try (InputStream is = Files.newInputStream(canonicalFile)) {
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = is.read(buffer)) != -1) {
                digest.update(buffer, 0, bytesRead);
            }
        }
    }

    private record FlowbasedRestrictionFile(String relativePath, Path canonicalPath) {
    }

    public static String calculateFlowbasedFilesChecksum(Path directory)
            throws IOException, TechnicalException {

        if (directory == null) {
            throw TechnicalException.builder()
                    .message(ERROR_DIRECTORY_NULL)
                    .build();
        }

        Path trustedDirectory = directory.toAbsolutePath().normalize();
        if (!Files.isDirectory(trustedDirectory)) {
            throw TechnicalException.builder()
                    .message(ERROR_DIRECTORY_NOT_EXIST)
                    .build();
        }

        Path canonicalBaseDirectory = trustedDirectory.toRealPath();

        try {
            MessageDigest digest = MessageDigest.getInstance(SHA_256);

            String[] requiredFiles = {
                    "Flowbased_nodes_links.xlsx",
                    "IdTypDays.csv",
                    "areas_necessary.xlsx"
            };

            for (String fileName : requiredFiles) {
                Path filePath = canonicalBaseDirectory.resolve(fileName);
                if (!Files.exists(filePath)) {
                    throw TechnicalException.builder()
                            .message(ERROR_PROCESSING_FILE_REQUIRED_NOT_FOUND + fileName)
                            .build();
                }

                Path canonicalFile = filePath.toRealPath();
                if (!canonicalFile.startsWith(canonicalBaseDirectory)) {
                    throw TechnicalException.builder()
                            .message(ERROR_FILE_PATH_OUTSIDE)
                            .build();
                }

                // Hash du fichier
                digest.update(fileName.getBytes());
                try (InputStream is = Files.newInputStream(canonicalFile)) {
                    byte[] buffer = new byte[8192];
                    int bytesRead;
                    while ((bytesRead = is.read(buffer)) != -1) {
                        digest.update(buffer, 0, bytesRead);
                    }
                }
            }
            Path restrictionsDirectory = canonicalBaseDirectory.resolve("restriction_ahc");
            if (!Files.notExists(restrictionsDirectory, LinkOption.NOFOLLOW_LINKS)) {
                Path canonicalRestrictionsDirectory = restrictionsDirectory.toRealPath();
                if (!canonicalRestrictionsDirectory.startsWith(canonicalBaseDirectory)) {
                    throw TechnicalException.builder()
                            .message(ERROR_FILE_PATH_OUTSIDE)
                            .build();
                }
                if (Files.isSymbolicLink(restrictionsDirectory)) {
                    throw TechnicalException.builder()
                            .message(ERROR_PROCESSING_FILE_SYMLINKS_NOT_ALLOWED)
                            .build();
                }
                if (!Files.isDirectory(canonicalRestrictionsDirectory)) {
                    throw new IOException("restriction_ahc is not a directory");
                }

                List<FlowbasedRestrictionFile> restrictionFiles = new ArrayList<>();
                try (Stream<Path> paths = Files.walk(canonicalRestrictionsDirectory)) {
                    for (Path path : paths.toList()) {
                        if (path.equals(canonicalRestrictionsDirectory)) {
                            continue;
                        }

                        Path canonicalPath = path.toRealPath();
                        if (!canonicalPath.startsWith(canonicalBaseDirectory)) {
                            throw TechnicalException.builder()
                                    .message(ERROR_FILE_PATH_OUTSIDE)
                                    .build();
                        }
                        if (Files.isSymbolicLink(path)) {
                            if (Files.isDirectory(canonicalPath)) {
                                throw TechnicalException.builder()
                                        .message(ERROR_PROCESSING_FILE_SYMLINKS_NOT_ALLOWED)
                                        .build();
                            }
                        } else if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                            continue;
                        }

                        if (!Files.isRegularFile(canonicalPath)) {
                            throw new IOException("restriction_ahc contains a non-regular file: " + path);
                        }

                        String relativePath = canonicalBaseDirectory.relativize(path)
                                .toString()
                                .replace(path.getFileSystem().getSeparator(), "/");
                        restrictionFiles.add(new FlowbasedRestrictionFile(relativePath, canonicalPath));
                    }
                } catch (UncheckedIOException e) {
                    throw e.getCause();
                }

                restrictionFiles.sort((left, right) -> Arrays.compareUnsigned(
                        left.relativePath().getBytes(StandardCharsets.UTF_8),
                        right.relativePath().getBytes(StandardCharsets.UTF_8)));
                for (FlowbasedRestrictionFile restrictionFile : restrictionFiles) {
                    digest.update(restrictionFile.relativePath().getBytes(StandardCharsets.UTF_8));
                    digestEntireFile(digest, restrictionFile.canonicalPath());
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw TechnicalException.builder()
                    .message(ERROR_PROCESSING_FILE + e.getMessage())
                    .build();
        }
    }

    public static String getErrorMessageLabelFromType(String type) {
        return switch (type) {
            case "DSR" -> "DSR cluster";
            case "DSR_CAPACITY_MODULATION" -> "DSR capacity modulation";
            case "MISC_CAPACITY" -> "MISC";
            case "RES_CAPACITY" -> "RES Installed power";
            case "RES_TECHNOLOGY_DISTRIBUTION" -> "Technological repartition";
            case "RES_ZONAL_DISTRIBUTION" -> "RES Zonal repartition";
            case "STS"-> "STS";
            case "HYDRO_SERIES" -> "Hydro Series";
            case "HYDRO_PSP_SERIES" -> "PSP_Virtual Series";
            case "HYDRO_ALLOCATION" -> "hydroAllocation TechnicalParameters";
            case "HYDRO_PARAMETERS" -> "hydroParameters TechnicalParameters";
            case "P2G_CAPACITY_COST" -> "horizon tab in P2G Capacity";
            default -> "trajectory";
        };
    }

    public void validateEmptyRequiredColumns(
            ResRowProcessingContext context,
            String[] requiredColumns,
            Object... values
    ) {
        List<String> missing = new ArrayList<>();

        for (int i = 0; i < requiredColumns.length; i++) {
            if (i >= values.length || values[i] == null) {
                missing.add(requiredColumns[i]);
            }
        }

        if (!missing.isEmpty()) {
            String label = getErrorMessageLabelFromType(context.getTrajectoryType().name());
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", missing), label, context.getTrajectoryToUse()))
                    .message(ERROR_VALUES_CANNOT_BE_EMPTY_IN_TRAJECTORY)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    public static void validateTrajectoryAreasPresence(List<String> studyAreas, List<String> fileAreas, TrajectoryType trajectoryType, String trajectoryToUse) {
        boolean hasNoAreaOfTrajectoryAreaInFile = studyAreas.stream()
                .noneMatch(sa -> fileAreas.stream()
                        .anyMatch(fa -> AreaNaming.sameArea(fa, sa)));

        if (hasNoAreaOfTrajectoryAreaInFile) {
            throwTrajectoryValidationException(
                    trajectoryType.name(),
                    ERROR_NO_AREA_TRAJECTORY_AREAS_IN_TRAJECTORY,
                    2,
                    getErrorMessageLabelFromType(trajectoryType.name()),
                    trajectoryToUse
            );
        }
    }

    public static void validateSelectedAreaPresence(String areaParam, List<String> fileAreas, TrajectoryType trajectoryType, String trajectoryToUse) {
        if (!areaParam.isBlank() && !isOthers(areaParam) && !AreaNaming.containsArea(fileAreas, areaParam)) {
            throwTrajectoryValidationException(
                    trajectoryType.name(),
                    ERROR_SELECTED_AREA_NOT_IN_NODE_COLUMN,
                    3,
                    areaParam,
                    getErrorMessageLabelFromType(trajectoryType.name()),
                    trajectoryToUse
            );
        }
    }

    public static void validateSelectedOthersAreaPresence(List<String> areasToCompare, List<String> fileAreas, TrajectoryType trajectoryType, String trajectoryToUse) {
        List<String> missingAreas = areasToCompare.stream()
                .filter(a -> !AreaNaming.containsArea(fileAreas, a))
                .toList();

        if (!missingAreas.isEmpty()) {
            throwTrajectoryValidationException(
                    trajectoryType.name(),
                    ERROR_AREA_NOT_IN_NODE_COLUMN,
                    3,
                    String.join(", ", missingAreas),
                    getErrorMessageLabelFromType(trajectoryType.name()),
                    trajectoryToUse
            );
        }
    }

    public static void validateTechnologyPresence(String technologyParam, List<String> fileTechnologies, TrajectoryType trajectoryType, String trajectoryFileName, String areaParam) {
        if (technologyParam != null && !technologyParam.isBlank() && !fileTechnologies.contains(technologyParam.toLowerCase())) {
            String label = getErrorMessageLabelFromType(trajectoryType.name());
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(technologyParam, areaParam, label, trajectoryFileName))
                    .message(ERROR_SELECTED_TECHNOLOGY_NOT_IN_NODE_COLUMN)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    public static List<Path> findFilesFromDepthWithPrefix(Path directoryPath, String prefix, int depth, String technology) throws IOException {

        // Ensure the base directory is trusted and exists
        if (directoryPath == null || !Files.isDirectory(directoryPath)) {
            throw BusinessException.builder()
                    .message(ERROR_NO_FR_RES_CAPACITY_FILE_IN_DIRECTORY + directoryPath)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        // Normalize and verify the directory to avoid traversal outside allowed root
        Path normalizedBase = directoryPath.toRealPath();

        try (Stream<Path> stream = Files.walk(normalizedBase, depth)) {
            List<Path> files = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                        if (technology != null && !technology.isEmpty()) {
                            return name.startsWith(prefix) && name.contains(technology) && name.endsWith(XLSX_EXTANSION);
                        } else {
                            return name.startsWith(prefix) && name.endsWith(XLSX_EXTANSION);
                        }
                    })
                    .toList();

            if (files.isEmpty()) {
                throw new IOException("No files found matching criteria in directory: " + directoryPath);
            }

            return files;
        }
    }

    public static int getRealLastColumn(Row row) {
        int last = -1;
        short max = row.getLastCellNum(); // nombre "déclaré" de cellules

        for (int c = 0; c < max; c++) {
            Cell cell = row.getCell(c, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
            if (cell != null && cell.getCellType() != CellType.BLANK) {
                last = c;
            }
        }
        return last + 1;
    }

    public static int getYearColIndex(int nbRequiredColumns, int lastCol, Row header, String horizonYear, int yearColIndex) {

        for (int c = nbRequiredColumns; c < lastCol; c++) {

            Cell cell = header.getCell(c, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
            if (cell == null) continue;

            String value = switch (cell.getCellType()) {
                case STRING -> cell.getStringCellValue().trim();
                case NUMERIC -> {
                    double num = cell.getNumericCellValue();
                    if (num == Math.floor(num)) yield String.valueOf((long) num);
                    yield String.valueOf(num);
                }
                case FORMULA -> {
                    // On récupère le résultat de la formule
                    try {
                        double num = cell.getNumericCellValue();
                        if (num == Math.floor(num)) yield String.valueOf((long) num);
                        yield String.valueOf(num);
                    } catch (Exception e) {
                        yield cell.getStringCellValue().trim();
                    }
                }
                default -> "";
            };

            if (horizonYear.equals(value)) {
                return c;
            }
        }

        return yearColIndex;
    }

    public void validatePrefixIfNeeded(String areaParam, String trajectoryToUse, TrajectoryType trajectoryType, String prefix) {
        if ((!AreaNaming.sameArea("FR", areaParam) &&
                !startsWithIgnoreCase(trajectoryToUse, prefix) && trajectoryType == RES_CAPACITY) ||
                (!startsWithIgnoreCase(trajectoryToUse, prefix) && trajectoryType == RES_TECHNOLOGY_DISTRIBUTION)
                ) {

            throw BusinessException.builder()
                    .errorMessageArguments(List.of(prefix))
                    .message(ERROR_TRAJECTORY_FILE_NAME_PREFIX)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    public Sheet getSheetOrThrow(Workbook workbook, Path filePath, int index) {
        if (workbook.getNumberOfSheets() == index) {
            throw BusinessException.builder()
                    .message(ERROR_INSTALLED_RES_FILE_NO_SHEET + filePath.getFileName())
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return workbook.getSheetAt(index);
    }

    public Row getHeaderOrThrow(Sheet sheet, Path filePath, TrajectoryType trajectoryType) {
        Row header = sheet.getRow(0);
        String label = getErrorMessageLabelFromType(trajectoryType.name());
        if (header == null) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(label, filePath.getFileName().toString()))
                    .message(ERROR_MISSING_HEADER_IN_FILE)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return header;
    }

    public void validateHeaderColumns(
            Row header,
            Sheet sheet,
            String[] requiredColumns,
            String trajectoryToUse,
            TrajectoryType trajectoryType
    ) {
        int lastCol = getRealLastColumn(header);
        if (lastCol < requiredColumns.length) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryType.name()))
                    .message(ERROR_TRAJECTORY_HEADER_INVALID)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        checkMissingColumns(sheet, requiredColumns, trajectoryToUse, trajectoryType);
    }

    public int resolveYearColumnIndex(Row header, String horizon, TrajectoryType trajectoryType, String trajectoryToUse, int nbRequiredColumns, boolean isCivilYear) {
        String horizonYear = horizon.split("-")[1];
        int yearColIndex = getYearColIndex(nbRequiredColumns, getRealLastColumn(header), header, horizonYear, -1);
        if (yearColIndex == -1) {
            String label = getErrorMessageLabelFromType(trajectoryType.name());
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(horizon, label, trajectoryToUse))
                    .message(ERROR_HORIZON_NOT_EXIST_IN_NAMED_TRAJECTORY)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return yearColIndex;
    }

    public String getStringCell(Row row, int index) {
        return Optional.ofNullable(getCellValue(row, index))
                .map(Object::toString)
                .orElse(null);
    }

    public String getStringNumberCell(Row row, int index) {
        Object value = getCellValue(row, index);

        if (value instanceof Number number) {
            double d = number.doubleValue();
            if (d == Math.floor(d)) {
                return String.valueOf((int) d); // 1.0 → "1"
            }
            return String.valueOf(d); // garde les décimales si nécessaires
        }

        return value != null ? value.toString() : null;
    }

    public static String toSnakeCase(String input) {
        if (input == null) {
            return null;
        }
        return input.trim()
                .toLowerCase()
                .replaceAll("\\s+", "_");
    }

    public void validateAreas(
            List<String> studyAreas,
            String selectedArea,
            List<String> fileAreas,
            String trajectoryToUse,
            TrajectoryType trajectoryType
    ) {
        validateTrajectoryAreasPresence(studyAreas, fileAreas, trajectoryType, trajectoryToUse);
        validateSelectedAreaPresence(selectedArea, fileAreas, trajectoryType, trajectoryToUse);
    }

    public void validateInvalidCombos(Set<String> invalidCombos, String trajectoryToUse, TrajectoryType trajectoryType) {
        if (!invalidCombos.isEmpty()) {
            String combos = String.join(", ", invalidCombos);
            String label = getErrorMessageLabelFromType(trajectoryType.name());
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(combos, label, trajectoryToUse))
                    .message(ERROR_VALUES_FOR_NODE_GROUP_CLUSTER_NOT_NUMERIC)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    public void validateEmptyRows(boolean allRowsEmpty, TrajectoryType trajectoryType, String trajectoryName) {
        if (allRowsEmpty) {
            String label = getErrorMessageLabelFromType(trajectoryType.name());
            throw BusinessException.builder()
                    .message(ERROR_NO_DATA_FOUND_IN_TRAJECTORY)
                    .errorMessageArguments(List.of(label, trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    public void throwTechnicalException(IOException e) {
        throw TechnicalException.builder()
                .message(ERROR_PROCESSING_FILE + e.getMessage())
                .build();
    }

    public void validateDataPresence(Boolean onlyHeader, String trajectoryFileName, String horizon) {
        if (Boolean.TRUE.equals(onlyHeader)) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryFileName, horizon))
                    .message(ERROR_NO_DATA_IN_DSR_CLUSTER_FOR_HORIZON)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    public Path validateAndResolveTrajectoryPath(Path directoryPath, String trajectoryToUse) throws IOException, BusinessException {
        Path realDirectoryPath = directoryPath.toRealPath();
        Path trajectoryFilePath = realDirectoryPath.resolve(trajectoryToUse).normalize();

        if (!trajectoryFilePath.startsWith(realDirectoryPath)) {
            throw BusinessException.builder()
                    .message(ERROR_INVALID_TRAJECTORY_PATH + trajectoryToUse)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        Path realTrajectoryFilePath = trajectoryFilePath.toRealPath();
        if (!realTrajectoryFilePath.startsWith(realDirectoryPath)) {
            throw BusinessException.builder()
                    .message(ERROR_INVALID_TRAJECTORY_PATH + trajectoryToUse)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return realTrajectoryFilePath;
    }

    // Utility to check if a value is numeric (Number or numeric string)
    public boolean isNumeric(Object value) {
        if (value instanceof Number number) {
            return !Double.isNaN((number).doubleValue());
        }
        if (value instanceof String stringValue) {
            try {
                double val = Double.parseDouble((stringValue).trim());
                return !Double.isNaN(val);
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return false;
    }

    public static String formatFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return fileName;
        }

        // Supprime l'extension
        int dotIndex = fileName.lastIndexOf('.');
        String nameWithoutExtension =
                dotIndex > 0 ? fileName.substring(0, dotIndex) : fileName;

        // Remplace _ et - par des espaces
        return nameWithoutExtension.replaceAll("[_-]+", " ").trim();
    }

    public static String capitalizeFirstLetter(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }

        return value.substring(0, 1).toUpperCase() + value.substring(1);
    }

    /**
     * Checks if a cell contains a boolean value (boolean, numeric 0/1, or string "true"/"false"/"0"/"1")
     */
    public static boolean isBooleanCell(Cell cell) {
        if (cell == null) return false;
        CellType t = cell.getCellType();
        if (t == CellType.BLANK) return false;
        if (t == CellType.BOOLEAN) return true;
        if (t == CellType.NUMERIC) {
            double value = cell.getNumericCellValue();
            return Double.compare(value, 0d) == 0 || Double.compare(value, 1d) == 0;
        }
        if (t == CellType.FORMULA) {
            CellType cachedType = cell.getCachedFormulaResultType();
            if (cachedType == CellType.BOOLEAN) return true;
            if (cachedType == CellType.NUMERIC) {
                double value = cell.getNumericCellValue();
                return Double.compare(value, 0d) == 0 || Double.compare(value, 1d) == 0;
            }
            if (cachedType == CellType.STRING) {
                return isBooleanStringValue(cell.getStringCellValue());
            }
            return false;
        }
        if (t == CellType.STRING) {
            return isBooleanStringValue(cell.getStringCellValue());
        }
        return false;
    }

    /**
     * Checks if a string value represents a boolean ("true", "false", "0", "1")
     */
    public static boolean isBooleanStringValue(String value) {
        if (value == null) return false;
        String normalized = value.trim().toLowerCase(java.util.Locale.ROOT);
        return TRUE_VALUES.contains(normalized) || FALSE_VALUES.contains(normalized);
    }

    public Path buildTrajectoryPath(String nasDir, String trajFilePath, String directoryByType, String trajectoryToUse) throws IOException {
        if (nasDir == null || trajFilePath == null || directoryByType == null) {
            throw BusinessException.builder()
                    .message(ERROR_ANTARES_PATH_CONFIG_INCOMPLETE)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        Path baseDirectory = Path.of(nasDir)
                .resolve(trajFilePath)
                .resolve(directoryByType)
                .normalize();

        if (!baseDirectory.endsWith("/")) {
            baseDirectory = baseDirectory.resolve("");
        }

        Path trajectoryFilePath = baseDirectory.resolve(trajectoryToUse+XLSX_EXTANSION).normalize();
        if (!trajectoryFilePath.startsWith(baseDirectory)) {
            throw new IOException("Path is outside of the target directory");
        }

        return trajectoryFilePath;
    }

    public boolean isSheetEmpty(Sheet sheet) {
        if (sheet == null) {
            return true;
        }
        if (sheet.getLastRowNum() < 0) {
            return true;
        }
        for (int rowIdx = 0; rowIdx <= sheet.getLastRowNum(); rowIdx++) {
            Row row = sheet.getRow(rowIdx);
            if (row != null && row.getLastCellNum() > 0) {
                return false;
            }
        }
        return true;
    }

    public TrajectoryEntity buildNewTrajectory(TrajectoryType type, String trajectoryToUse, String horizon, Path trajectoryPath, String userNni) throws IOException {
        return TrajectoryEntity.builder()
                .fileName(trajectoryToUse)
                .fileSize(Files.size(trajectoryPath))
                .createdBy(userNni)
                .version(1)
                .lastModificationContentDate(Files.getLastModifiedTime(trajectoryPath).toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime())
                .horizon(horizon)
                .checksum(computeChecksumByType(trajectoryPath, type, horizon, null))
                .type(type.name())
                .creationDate(LocalDateTime.now())
                .build();
    }

    public static long calculateDirectorySize(Path directory) throws IOException {
        long size = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (Path file : stream) {
                if (Files.isDirectory(file)) {
                    size += calculateDirectorySize(file);
                } else {
                    size += Files.size(file);
                }
            }
        }
        return size;
    }

    /**
     * Gives the keys of the areas of AREA or AREA_ME trajectories.
     *
     * @param trajectories the trajectories; a trajectory without area config is skipped
     * @return the keys of their areas
     */
    public static Set<AreaKey> extractAreaKeysFromAreaConfigs(List<TrajectoryEntity> trajectories) {
        return AreaNaming.toAreaKeys(trajectories.stream()
                .map(TrajectoryEntity::getAreaConfigEntities)
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .map(areaConfig -> areaConfig.getArea().getName())
                .toList());
    }

    public Boolean getBooleanCellOrNull(Row row, int index){
        return getBooleanCellOrDefault(row, index, null);
    }

    public Boolean getBooleanCellOrDefault(Row row, int index, Boolean defaultValue){
        var cell = row.getCell(index);
        if(cell == null || cell.getCellType() == CellType.BLANK){
            return defaultValue;
        }
        return getBooleanCell(row, index);
    }

    @Nullable
    private Boolean parserBooleanNumber(double n){
        if(n == 1d) return true;
        if(n == 0d) return false;
        return null;
    }
}