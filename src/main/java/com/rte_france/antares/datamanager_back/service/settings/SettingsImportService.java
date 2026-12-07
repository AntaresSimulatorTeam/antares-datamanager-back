package com.rte_france.antares.datamanager_back.service.settings;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.*;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import com.rte_france.antares.datamanager_back.util.Utils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.rte_france.antares.datamanager_back.dto.TrajectoryType.SETTINGS;
import static com.rte_france.antares.datamanager_back.util.Utils.getFileNameWithoutExtensionAndWithoutPrefix;

@Slf4j
@Service
@RequiredArgsConstructor
public class SettingsImportService {
    private static final String ERROR_TRAJECTORY_SETTINGS_FOLDER_NOT_FOUND = "Trajectory settings folder not found: {0}";
    private static final String ERROR_SETTINGS_FILE_NOT_FOUND = "Settings file not found: {0}";
    private static final String ERROR_SETTINGS_FILE_ALREADY_PROCESSED = "Settings file already processed with same checksum: {0}";
    private static final String ERROR_MISSING_MC_SCENARIO_PLAYLIST_TAB = "Missing MC scenario playlist tab in {0} trajectory";
    private static final String ERROR_MISSING_DATA_IN_MC_SCENARIO_PLAYLIST_TAB = "Missing data in MC scenario playlist tab in {0} trajectory";
    private static final String ERROR_INVALID_OR_MISSING_NUMBER_IN_GENERAL_TAB = "Invalid or missing Number in General tab in {0} trajectory";
    private static final String ERROR_INVALID_PLAYLIST_YEAR_AT_ROW = "Invalid Playlist year at row {0} in MC scenario playlist tab in {1} trajectory";
    private static final String ERROR_PLAYLIST_YEAR_NOT_LESS_THAN_NUMBER = "Playlist year Data in MC scenario playlist tab must be less than {0} (Number in General Tab) in {1} trajectory";
    private static final String ERROR_PLAYLIST_YEAR_DUPLICATE = "Playlist year Data in MC scenario playlist tab must be unique (no duplicates allowed) in {0} trajectory";
    private static final String ERROR_INVALID_WEIGHT_AT_ROW = "Invalid Weight at row {0} in MC scenario playlist tab in {1} trajectory";
    private static final String ERROR_INVALID_VALUE_AT_ROW_IN_PLAYLIST_TAB = "Invalid {0} at row {1} in MC scenario playlist tab in {2} trajectory";
    private static final String ERROR_MISSING_COLUMN_IN_MC_SCENARIO_PLAYLIST_TAB = "Missing {0} column in MC scenario playlist tab in {1} trajectory";

    private static final String UNKNOWN_USER = "UNKNOWN";
    private static final String SETTINGS_FILE_SUFFIX = ".xlsx";

    public static final String GENERAL = "General";
    public static final String OPTIMIZATION = "Optimization";
    public static final String ADVANCED_PARAMETERS = "Advanced parameters";
    public static final String MC_SCENARIO_PLAYLIST = "MC scenario playlist";

    // General Parameters Keys
    private static final String KEY_MODE = "Mode";
    private static final String KEY_HORIZON = "Horizon";
    private static final String KEY_NUMBER_OF_MC_YEAR = "Number";
    private static final String KEY_FIRST_DAY = "First day";
    private static final String KEY_LAST_DAY = "Last day";
    private static final String KEY_1ST_JANUARY = "1st january";
    private static final String KEY_YEAR = "Year";
    private static final String KEY_WEEK = "Week";
    private static final String KEY_LEAP_YEAR = "Leap Year";
    private static final String KEY_YEAR_BY_YEAR = "Year-by-year";
    private static final String KEY_SYNTHESIS = "Simulation synthesis";
    private static final String KEY_BUILDING_MODE = "Building mode";
    private static final String KEY_SELECTION_MODE = "Selection mode";
    private static final String KEY_THEMATIC_TRIMMING = "Thematic trimming";
    private static final String KEY_GEOGRAPHIC_TRIMMING = "Geographic trimming";
    private static final String KEY_NBTIMESERIESTHERMAL = "Nbtimeseriesthermal";
    private static final String KEY_STORENEWSET = "MC Scenario";

    // Optimization Parameters Keys
    private static final String KEY_SIMPLEX_OPTIMIZATION_RANGE = "simplex optimization range";
    private static final String KEY_TRANSMISSION_CAPACITIES = "transmission capacities";
    private static final String KEY_BINDING_CONSTRAINTS = "binding constraints";
    private static final String KEY_HURDLE_COSTS = "Hurdles costs";
    private static final String KEY_THERMAL_CLUSTERS_MIN_STABLE_POWER = "thermal clusters min stable power";
    private static final String KEY_THERMAL_CLUSTERS_MIN_UD_TIME = "thermal clusters min UD time";
    private static final String KEY_DAY_AHEAD_RESERVE = "day ahead reserve";
    private static final String KEY_STRATEGIC_RESERVE = "strategic reserve";
    private static final String KEY_SPINNING_RESERVE = "spinning reserve";
    private static final String KEY_PRIMARY_RESERVE = "primary reserve";
    private static final String KEY_EXPORT_MPS = "export mps";
    private static final String KEY_UNFEASIBLE_PROBLEM_BEHAVIOR = "Unfeasible problem behavior";

    // Advanced Parameters Keys
    private static final String KEY_HYDRO_HEURISTIC_POLICY = "hydro heuristic policy";
    private static final String KEY_HYDRO_PRICING_MODE = "hydro pricing mode";
    private static final String KEY_POWER_FLUCTUATIONS = "power fluctuations";
    private static final String KEY_SHEDDING_POLICY = "shedding policy";
    private static final String KEY_UNIT_COMMITMENT_MODE = "unit commitment mode";
    private static final String KEY_NUMBER_OF_CORES_MODE = "Simulation cores";
    private static final String KEY_RENEWABLE_GENERATION_MODELLING = "renewable generation modeling";
    private static final String KEY_ACCURATE_SHAVE_PEAKS_INCLUDE_SHORT_TERM_STORAGE = "Acurate shave peaks include short term storage";


    // Seeds Parameters Keys
    private static final String KEY_SEED_TS_GEN_THERMAL = "Thermal time-series generation";
    private static final String KEY_SEED_TS_NUMBERS = "Time-series draws (MC scenario builder)";
    private static final String KEY_SEED_UNSUPPLIED_ENERGY_COSTS = "Noise on unsupplied energy costs";
    private static final String KEY_SEED_SPILLED_ENERGY_COSTS = "Noise on spilled energy costs";
    private static final String KEY_SEED_THERMAL_COSTS = "Noise on thermal plants costs";
    private static final String KEY_SEED_HYDRO_COSTS = "Noise on virtual hydro costs";
    private static final String KEY_SEED_INITIAL_RESERVOIR_LEVELS = "Initial reservoir levels";
    private static final String CUSTOM_VALUE = "custom";


    private final SettingsGeneralParametersRepository generalParametersRepository;
    private final SettingsOptimizationParametersRepository optimizationParametersRepository;
    private final SettingsAdvancedParametersRepository advancedParametersRepository;
    private final SettingsSeedsParametersRepository seedsParametersRepository;
    private final SettingsMcPlaylistRepository mcPlaylistRepository;
    private final TrajectoryRepository trajectoryRepository;
    private final AntaresDataManagerProperties antaresDataManagerProperties;
    private final PathSecurityUtil pathSecurityUtil;

    @Transactional(rollbackFor = {IOException.class})
    public TrajectoryEntity importSettings(String trajectoryToUse, String horizon, Integer studyId, String area) throws IOException {
        // Get the trajectory settings directory from the configuration
        String settingsDirectory = antaresDataManagerProperties.getTrajectorySettingsDirectory();

        // Full path to trajectory folder
        Path trajectoryFolder = Path.of(antaresDataManagerProperties.getNasDirectory(), antaresDataManagerProperties.getTrajectoryFilePath(), settingsDirectory)
                .normalize();

        log.info("Loading trajectory settings from: {}", trajectoryFolder);

        // Check trajectory folder exists
        if (!Files.isDirectory(trajectoryFolder)) {
            throw BusinessException.builder()
                    .message(ERROR_TRAJECTORY_SETTINGS_FOLDER_NOT_FOUND)
                    .errorMessageArguments(List.of(trajectoryFolder.toString()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        // Build settings file path, confined to the trajectory folder
        String settingsFileName = trajectoryToUse + SETTINGS_FILE_SUFFIX;
        Path filePath = pathSecurityUtil.resolveSafePath(trajectoryFolder, settingsFileName);

        // Check settings file exists
        if (!Files.isRegularFile(filePath)) {
            throw BusinessException.builder()
                    .message(ERROR_SETTINGS_FILE_NOT_FOUND)
                    .errorMessageArguments(List.of(filePath.toString()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        try (InputStream fileInputStream = Files.newInputStream(filePath);
             Workbook workbook = new XSSFWorkbook(fileInputStream)) {

            Sheet generalSheet = workbook.getSheet(GENERAL);
            Map<String, Object> generalData = generalSheet == null ? Map.of() : readParametersSheet(generalSheet);
            List<PlaylistEntry> playlist = isCustomPlaylist(generalData)
                    ? readMcPlaylist(workbook, generalData, trajectoryToUse)
                    : List.of();

            // Calculate checksums per sheet
            Map<String, String> sheetChecksums = calculateSheetChecksums(workbook);
            String combinedChecksum = calculateCombinedChecksum(sheetChecksums);

            // Build trajectory entity
            TrajectoryEntity trajectory = buildSettingsTrajectory(
                    trajectoryToUse, 
                    filePath, 
                    horizon, 
                    area, 
                    combinedChecksum
            );

            // Check if already processed
            Optional<TrajectoryEntity> existingTrajectory = trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(
                    getFileNameWithoutExtensionAndWithoutPrefix(filePath.getFileName().toString(), SETTINGS.name()),
                    SETTINGS.name(),
                    horizon,
                    area
            );

            if (existingTrajectory.isPresent()) {
                if (existingTrajectory.get().getChecksum().equals(combinedChecksum)) {
                    throw BusinessException.builder()
                            .message(ERROR_SETTINGS_FILE_ALREADY_PROCESSED)
                            .errorMessageArguments(List.of(filePath.getFileName().toString()))
                            .httpStatus(HttpStatus.CONFLICT)
                            .build();
                } else {
                    trajectory.setVersion(existingTrajectory.get().getVersion() + 1);
                }
            } else {
                trajectory.setVersion(1);
            }

            // Save trajectory
            TrajectoryEntity savedTrajectory = trajectoryRepository.save(trajectory);

            // Import settings
            importGeneralParameters(workbook, savedTrajectory, sheetChecksums);
            importOptimizationParameters(workbook, savedTrajectory, sheetChecksums);
            importAdvancedParameters(workbook, savedTrajectory, sheetChecksums);
            importSeedsParameters(workbook, savedTrajectory, sheetChecksums);
            if (!playlist.isEmpty()) {
                mcPlaylistRepository.saveAll(playlist.stream()
                        .map(entry -> SettingsMcPlaylistEntity.builder()
                                .playlistYear(entry.year())
                                .weight(entry.weight())
                                .trajectory(savedTrajectory)
                                .build())
                        .toList());
            }

            log.info("Successfully imported trajectory settings from: {} (version: {}, checksum: {})", 
                    filePath, trajectory.getVersion(), combinedChecksum);
            
            return savedTrajectory;
        }
    }

    public Map<String, String> calculateSheetChecksums(Workbook workbook) throws IOException {
        Map<String, String> sheetChecksums = new HashMap<>();
        List<String> listOfSheet = List.of(GENERAL, OPTIMIZATION, ADVANCED_PARAMETERS);
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            String sheetName = sheet.getSheetName();
            if(listOfSheet.contains(sheetName)) {
                String checksum = calculateSheetChecksum(sheet);
                sheetChecksums.put(sheetName, checksum);
                log.debug("Sheet '{}' checksum: {}", sheetName, checksum);
            }
        }
        Sheet generalSheet = workbook.getSheet(GENERAL);
        Sheet playlistSheet = workbook.getSheet(MC_SCENARIO_PLAYLIST);
        if (generalSheet != null && playlistSheet != null && isCustomPlaylist(readParametersSheet(generalSheet))) {
            sheetChecksums.put(MC_SCENARIO_PLAYLIST, calculateSheetChecksum(playlistSheet));
        }
        
        return sheetChecksums;
    }

    private boolean isCustomPlaylist(Map<String, Object> generalData) {
        return CUSTOM_VALUE.equalsIgnoreCase(ParameterValueConverter.getStringValue(generalData, KEY_SELECTION_MODE));
    }

    private List<PlaylistEntry> readMcPlaylist(Workbook workbook, Map<String, Object> generalData, String trajectoryName) {
        Sheet sheet = workbook.getSheet(MC_SCENARIO_PLAYLIST);
        if (sheet == null) {
            throw playlistError(ERROR_MISSING_MC_SCENARIO_PLAYLIST_TAB, trajectoryName);
        }

        List<Row> dataRows = new ArrayList<>();
        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (!isEmptyRow(row)) {
                dataRows.add(row);
            }
        }
        if (dataRows.isEmpty()) {
            throw playlistError(ERROR_MISSING_DATA_IN_MC_SCENARIO_PLAYLIST_TAB, trajectoryName);
        }

        int yearColumn = findPlaylistColumn(sheet.getRow(0), "Playlist year", trajectoryName);
        int weightColumn = findPlaylistColumn(sheet.getRow(0), "Weight", trajectoryName);
        Integer number = parseInteger(generalData.get("number"));
        if (number == null) {
            throw playlistError(ERROR_INVALID_OR_MISSING_NUMBER_IN_GENERAL_TAB, trajectoryName);
        }

        List<PlaylistEntry> entries = new ArrayList<>();
        Set<Integer> years = new HashSet<>();
        for (Row row : dataRows) {
            int year = readPlaylistYear(row, yearColumn, number, years, trajectoryName);
            BigDecimal weight = readPlaylistWeight(row, weightColumn, trajectoryName);
            entries.add(new PlaylistEntry(year, weight));
        }
        return entries;
    }

    private int readPlaylistYear(Row row, int yearColumn, int number, Set<Integer> years, String trajectoryName) {
        Integer year = parseInteger(readPlaylistValue(row, yearColumn, "Playlist year", trajectoryName));
        if (year == null || year <= 0) {
            throw playlistError(ERROR_INVALID_PLAYLIST_YEAR_AT_ROW,
                    String.valueOf(row.getRowNum() + 1), trajectoryName);
        }
        if (year > number) {
            throw playlistError(ERROR_PLAYLIST_YEAR_NOT_LESS_THAN_NUMBER,
                    Integer.toString(number), trajectoryName);
        }
        if (!years.add(year)) {
            throw playlistError(ERROR_PLAYLIST_YEAR_DUPLICATE,
                    trajectoryName);
        }
        return year;
    }

    private BigDecimal readPlaylistWeight(Row row, int weightColumn, String trajectoryName) {
        Object weightValue = readPlaylistValue(row, weightColumn, "Weight", trajectoryName);
        if (isEmptyValue(weightValue)) {
            return null;
        }
        BigDecimal weight = parseDecimal(weightValue);
        if (weight == null) {
            throw playlistError(ERROR_INVALID_WEIGHT_AT_ROW,
                    String.valueOf(row.getRowNum() + 1), trajectoryName);
        }
        return weight;
    }

    private boolean isEmptyRow(Row row) {
        if (row == null) {
            return true;
        }
        for (int i = 0; i < row.getLastCellNum(); i++) {
            Cell cell = row.getCell(i, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
            if (cell != null && (cell.getCellType() == CellType.ERROR
                    || cell.getCellType() == CellType.FORMULA && Utils.getCellValue(cell) == null)) {
                return false;
            }
            if (!isEmptyValue(Utils.getCellValue(row, i))) {
                return false;
            }
        }
        return true;
    }

    private boolean isEmptyValue(Object value) {
        return value == null || value instanceof String text && text.isBlank();
    }

    private Object readPlaylistValue(Row row, int column, String name, String trajectoryName) {
        Cell cell = row.getCell(column, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        Object value = Utils.getCellValue(cell);
        if (cell != null && (cell.getCellType() == CellType.ERROR
                || cell.getCellType() == CellType.FORMULA && value == null)) {
            throw playlistError(ERROR_INVALID_VALUE_AT_ROW_IN_PLAYLIST_TAB,
                    name, String.valueOf(row.getRowNum() + 1), trajectoryName);
        }
        return value;
    }

    private int findPlaylistColumn(Row header, String columnName, String trajectoryName) {
        if (header != null) {
            for (int i = 0; i < header.getLastCellNum(); i++) {
                Object value = Utils.getCellValue(header, i);
                if (value instanceof String text && columnName.equalsIgnoreCase(text.trim())) {
                    return i;
                }
            }
        }
        throw playlistError(ERROR_MISSING_COLUMN_IN_MC_SCENARIO_PLAYLIST_TAB, columnName, trajectoryName);
    }

    private BigDecimal parseDecimal(Object value) {
        if (!(value instanceof Number) && !(value instanceof String)) {
            return null;
        }
        try {
            return new BigDecimal(value.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Integer parseInteger(Object value) {
        BigDecimal decimal = parseDecimal(value);
        if (decimal == null) {
            return null;
        }
        try {
            return decimal.intValueExact();
        } catch (ArithmeticException e) {
            return null;
        }
    }

    private BusinessException playlistError(String message, String... arguments) {
        return BusinessException.builder()
                .message(message)
                .errorMessageArguments(List.of(arguments))
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    private record PlaylistEntry(int year, BigDecimal weight) {
    }

    public String calculateSheetChecksum(Sheet sheet) {
        StringBuilder sheetContent = new StringBuilder();
        
        for (int rowNum = 0; rowNum <= sheet.getLastRowNum(); rowNum++) {
            Row row = sheet.getRow(rowNum);
            if (row == null) {
                continue;
            }
            
            for (int cellNum = 0; cellNum < row.getLastCellNum(); cellNum++) {
                Object cellValue = Utils.getCellValue(row, cellNum);
                if (cellValue != null) {
                    sheetContent.append(cellValue).append("|");
                }
            }
            sheetContent.append("\n");
        }
        
        return DigestUtils.sha256Hex(sheetContent.toString());
    }

    public String calculateCombinedChecksum(Map<String, String> sheetChecksums) {
        StringBuilder combined = new StringBuilder();
        sheetChecksums.values().forEach(combined::append);
        return DigestUtils.sha256Hex(combined.toString());
    }

    private TrajectoryEntity buildSettingsTrajectory(String trajectoryToUse, Path filePath, String horizon, String area, String checksum) throws IOException {
        String createdBy = getCurrentUser();

        // file name without extension

        return TrajectoryEntity.builder()
                .fileName(getFileNameWithoutExtensionAndWithoutPrefix(filePath.getFileName().toString(), SETTINGS.name()))// file name without extension
                .fileSize(Files.size(filePath))
                .creationDate(LocalDateTime.now())
                .createdBy(createdBy)
                .checksum(checksum)
                .lastModificationContentDate(LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(Files.getLastModifiedTime(filePath).toMillis()),
                        ZoneId.systemDefault()))
                .horizon(horizon)
                .area(area)
                .type(SETTINGS.name())
                .hasTimeSeries(false)
                .build();
    }

    public String getCurrentUser() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return UNKNOWN_USER;
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof UserDetails) {
            return ((UserDetails) principal).getUsername();
        }
        return UNKNOWN_USER;
    }

    public void importGeneralParameters(Workbook workbook, TrajectoryEntity trajectory, Map<String, String> sheetChecksums) {
        Sheet sheet = workbook.getSheet(GENERAL);
        if (sheet == null) {
            log.warn("Sheet 'General parameters' not found");
            return;
        }

        Map<String, Object> dataMap = readParametersSheet(sheet);

        SettingsGeneralParametersEntity entity = SettingsGeneralParametersEntity.builder()
                .mode(mapValue(dataMap, KEY_MODE, SettingsValueMapper.MODE))
                .horizon(ParameterValueConverter.getStringValue(dataMap, KEY_HORIZON))
                .nbYears(isCustomPlaylist(dataMap)
                        ? parseInteger(dataMap.get("number"))
                        : ParameterValueConverter.getIntValue(dataMap, KEY_NUMBER_OF_MC_YEAR))
                .simulationStart(ParameterValueConverter.getIntValue(dataMap, KEY_FIRST_DAY))
                .simulationEnd(ParameterValueConverter.getIntValue(dataMap, KEY_LAST_DAY))
                .januaryFirst(ParameterValueConverter.getStringValue(dataMap, KEY_1ST_JANUARY))
                .firstMonthInYear(mapValue(dataMap, KEY_YEAR, SettingsValueMapper.FIRST_MONTH_IN_YEAR))
                .firstWeekDay(mapValue(dataMap, KEY_WEEK, SettingsValueMapper.FIRST_WEEK_DAY))
                .leapYear(ParameterValueConverter.getBooleanValue(dataMap, KEY_LEAP_YEAR))
                .yearByYear(ParameterValueConverter.getBooleanValue(dataMap, KEY_YEAR_BY_YEAR))
                .simulationSynthesis(ParameterValueConverter.getBooleanValue(dataMap, KEY_SYNTHESIS))
                .buildingMode(ParameterValueConverter.getStringValue(dataMap, KEY_BUILDING_MODE))
                .userPlaylist(ParameterValueConverter.getStringValue(dataMap, KEY_SELECTION_MODE).equalsIgnoreCase(CUSTOM_VALUE))
                .thematicTrimming(ParameterValueConverter.getStringValue(dataMap, KEY_THEMATIC_TRIMMING).equalsIgnoreCase(CUSTOM_VALUE))
                .geographicTrimming(ParameterValueConverter.getStringValue(dataMap, KEY_GEOGRAPHIC_TRIMMING).equalsIgnoreCase(CUSTOM_VALUE))
                .nbTimeseriesThermal(ParameterValueConverter.getIntValue(dataMap, KEY_NBTIMESERIESTHERMAL))
                .storeNewSet(ParameterValueConverter.getBooleanValue(dataMap, KEY_STORENEWSET))
                .trajectory(trajectory)
                .build();


        generalParametersRepository.save(entity);
        log.debug("General parameters imported successfully (checksum: {})", sheetChecksums.get(GENERAL));
    }

    public void importOptimizationParameters(Workbook workbook, TrajectoryEntity trajectory, Map<String, String> sheetChecksums) {
        Sheet sheet = workbook.getSheet(OPTIMIZATION);
        if (sheet == null) {
            log.warn("Sheet 'Optimization' not found");
            return;
        }

        Map<String, Object> dataMap = readParametersSheet(sheet);


        SettingsOptimizationParametersEntity entity = SettingsOptimizationParametersEntity.builder()
                .simplexRange(mapValue(dataMap, KEY_SIMPLEX_OPTIMIZATION_RANGE, SettingsValueMapper.SIMPLEX_RANGE))
                .transmissionCapacities(mapValue(dataMap, KEY_TRANSMISSION_CAPACITIES, SettingsValueMapper.TRANSMISSION_CAPACITIES))
                .includeConstraints(ParameterValueConverter.getBooleanValue(dataMap, KEY_BINDING_CONSTRAINTS))
                .includeHurdlecosts(ParameterValueConverter.getBooleanValue(dataMap, KEY_HURDLE_COSTS))
                .includeTcMinstablepower(ParameterValueConverter.getBooleanValue(dataMap, KEY_THERMAL_CLUSTERS_MIN_STABLE_POWER))
                .includeTcMinUdTime(ParameterValueConverter.getBooleanValue(dataMap, KEY_THERMAL_CLUSTERS_MIN_UD_TIME))
                .includeDayahead(ParameterValueConverter.getBooleanValue(dataMap, KEY_DAY_AHEAD_RESERVE))
                .includeStrategicreserve(ParameterValueConverter.getBooleanValue(dataMap, KEY_STRATEGIC_RESERVE))
                .includeSpinningreserve(ParameterValueConverter.getBooleanValue(dataMap, KEY_SPINNING_RESERVE))
                .includePrimaryreserve(ParameterValueConverter.getBooleanValue(dataMap, KEY_PRIMARY_RESERVE))
                .includeExportmps(mapValue(dataMap, KEY_EXPORT_MPS, SettingsValueMapper.EXPORT_MPS))
                .includeUnfeasibleProblemBehavior(mapValue(dataMap, KEY_UNFEASIBLE_PROBLEM_BEHAVIOR, SettingsValueMapper.UNFEASIBLE_PROBLEM_BEHAVIOR))
                .trajectory(trajectory)
                .build();

        optimizationParametersRepository.save(entity);
        log.debug("Optimization parameters imported successfully (checksum: {})", sheetChecksums.get(OPTIMIZATION));
    }

    public void importAdvancedParameters(Workbook workbook, TrajectoryEntity trajectory, Map<String, String> sheetChecksums) {
        Sheet sheet = workbook.getSheet(ADVANCED_PARAMETERS);
        if (sheet == null) {
            log.warn("Sheet 'Advanced parameters' not found");
            return;
        }

        Map<String, Object> dataMap = readParametersSheet(sheet);

        SettingsAdvancedParametersEntity entity = SettingsAdvancedParametersEntity.builder()
                .hydroHeuristicPolicy(mapValue(dataMap, KEY_HYDRO_HEURISTIC_POLICY, SettingsValueMapper.HYDRO_HEURISTIC_POLICY))
                .hydroPricingMode(mapValue(dataMap, KEY_HYDRO_PRICING_MODE, SettingsValueMapper.HYDRO_PRICING_MODE))
                .powerFluctuations(mapValue(dataMap, KEY_POWER_FLUCTUATIONS, SettingsValueMapper.POWER_FLUCTUATIONS))
                .sheddingPolicy(mapValue(dataMap, KEY_SHEDDING_POLICY, SettingsValueMapper.SHEDDING_POLICY))
                .unitCommitmentMode(mapValue(dataMap, KEY_UNIT_COMMITMENT_MODE, SettingsValueMapper.UNIT_COMMITMENT_MODE))
                .numberOfCoresMode(mapValue(dataMap, KEY_NUMBER_OF_CORES_MODE, SettingsValueMapper.NUMBER_OF_CORES_MODE))
                .renewableGenerationModelling(mapValue(dataMap, KEY_RENEWABLE_GENERATION_MODELLING, SettingsValueMapper.RENEWABLE_GENERATION_MODELLING))
                .accurateShavePeaksIncludeShortTermtorage(ParameterValueConverter.getBooleanValue(dataMap, KEY_ACCURATE_SHAVE_PEAKS_INCLUDE_SHORT_TERM_STORAGE))
                .trajectory(trajectory)
                .build();

        advancedParametersRepository.save(entity);
        log.debug("Advanced parameters imported successfully (checksum: {})", sheetChecksums.get(ADVANCED_PARAMETERS));
    }

    private static String mapValue(Map<String, Object> dataMap, String key, SettingsValueMapper mapper) {
        return mapper.map(key, ParameterValueConverter.getStringValue(dataMap, key));
    }

    public void importSeedsParameters(Workbook workbook, TrajectoryEntity trajectory, Map<String, String> sheetChecksums) {
        Sheet sheet = workbook.getSheet(ADVANCED_PARAMETERS);
        if (sheet == null) {
            log.warn("Sheet 'Advanced parameters' not found for seeds");
            return;
        }

        Map<String, Object> dataMap = readParametersSheet(sheet);

        SettingsSeedsParametersEntity entity = SettingsSeedsParametersEntity.builder()
                .seedTsgenThermal(ParameterValueConverter.getIntValue(dataMap, KEY_SEED_TS_GEN_THERMAL))
                .seedTsnumbers(ParameterValueConverter.getIntValue(dataMap, KEY_SEED_TS_NUMBERS))
                .seedUnsuppliedEnergyCosts(ParameterValueConverter.getIntValue(dataMap, KEY_SEED_UNSUPPLIED_ENERGY_COSTS))
                .seedSpilledEnergyCosts(ParameterValueConverter.getIntValue(dataMap, KEY_SEED_SPILLED_ENERGY_COSTS))
                .seedThermalCosts(ParameterValueConverter.getIntValue(dataMap, KEY_SEED_THERMAL_COSTS))
                .seedHydroCosts(ParameterValueConverter.getIntValue(dataMap, KEY_SEED_HYDRO_COSTS))
                .seedInitialReservoirLevels(ParameterValueConverter.getIntValue(dataMap, KEY_SEED_INITIAL_RESERVOIR_LEVELS))
                .trajectory(trajectory)
                .build();

        seedsParametersRepository.save(entity);
        log.debug("Seeds parameters imported successfully (checksum: {})", sheetChecksums.get(ADVANCED_PARAMETERS));
    }

    private Map<String, Object> readParametersSheet(Sheet sheet) {
        Map<String, Object> dataMap = new HashMap<>();
        
        for (int rowNum = 0; rowNum <= sheet.getLastRowNum(); rowNum++) {
            Row row = sheet.getRow(rowNum);
            if (row == null || row.getLastCellNum() < 2) {
                continue;
            }

            Object keyObj = Utils.getCellValue(row, 0);
            Object valueObj = Utils.getCellValue(row, 1);

            if (keyObj != null && valueObj != null) {
                // Normaliser la clé : minuscules et remplacer les espaces par des traits d'union
                String baseKey = keyObj.toString().trim().toLowerCase().replaceAll("\\s+", "-");
                // En cas de doublon, ne pas écraser la valeur : créer une nouvelle clé suffixée (_2, _3, ...)
                String key = baseKey;
                int suffix = 2;
                while (dataMap.containsKey(key)) {
                    key = baseKey + "-" + suffix++;
                }
                if (!key.equals(baseKey)) {
                    log.warn("Duplicate key '{}' found in sheet '{}', stored as '{}'", baseKey, sheet.getSheetName(), key);
                }
                dataMap.put(key, valueObj);
            }
        }

        return dataMap;
    }

}
