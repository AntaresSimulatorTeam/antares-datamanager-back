package com.rte_france.antares.datamanager_back.service.study.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.HydroAllocationMeRepository;
import com.rte_france.antares.datamanager_back.repository.HydroCapacityMeRepository;
import com.rte_france.antares.datamanager_back.repository.HydroParametersMeRepository;
import com.rte_france.antares.datamanager_back.repository.model.HydroAllocationMeEntity;
import com.rte_france.antares.datamanager_back.repository.model.HydroCapacityMeEntity;
import com.rte_france.antares.datamanager_back.repository.model.HydroParametersMeEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.common.impl.NasFileService;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import com.rte_france.antares.datamanager_back.util.HydroWaterValuesFileUtil;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesMatrix;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesMatrixColumn;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class HydroMeToJsonService {
    private static final String ERROR_HYDRO_ME_RESERVOIR_LEVELS_MISSING_DIRECTORY = "Missing HYDRO_ME Reservoir Levels trajectory directory {0}";
    private static final String ERROR_HYDRO_ME_RESERVOIR_LEVELS_MISSING_CHECKSUM = "Missing checksum for HYDRO_ME Reservoir Levels trajectory ";
    private static final String ERROR_HYDRO_ME_RESERVOIR_LEVELS_NO_FILES_FOUND = "No reservoir levels files found in HYDRO_ME trajectory {0}";
    private static final String ERROR_HYDRO_ME_RESERVOIR_LEVELS_GENERATE_SERIES_FAILED = "Failed to generate HYDRO_ME Reservoir Levels series from trajectory ";
    private static final String ERROR_HYDRO_TIME_SERIES_ME_MISSING_CHECKSUM = "Missing checksum for HYDRO_TIME_SERIES_ME trajectory ";
    private static final String ERROR_HYDRO_TIME_SERIES_ME_MISSING_DIRECTORY = "Missing HYDRO_TIME_SERIES_ME trajectory directory {0}";
    private static final String ERROR_HYDRO_TIME_SERIES_ME_NO_MATCHING_NODE_DIRECTORIES = "No matching node directories found in HYDRO_TIME_SERIES_ME trajectory {0}";
    private static final String ERROR_HYDRO_TIME_SERIES_ME_GENERATE_ARROW_FAILED = "Failed to generate HYDRO_TIME_SERIES_ME Arrow files from trajectory ";
    private static final String ERROR_HYDRO_TIME_SERIES_ME_MISSING_NODE_XLSX = "Missing {0}.xlsx in node directory {1} of HYDRO_TIME_SERIES_ME trajectory {2}";
    private static final String ERROR_HYDRO_TIME_SERIES_ME_READ_NODE_XLSX_FAILED = "Failed to read {0}.xlsx for node {1}: {2}";
    private static final String ERROR_HYDRO_TIME_SERIES_ME_MISSING_COLUMN_A = "Missing column A in {0}.xlsx for node {1} of HYDRO_TIME_SERIES_ME trajectory {2}";
    private static final String ERROR_HYDRO_WATER_VALUES_ME_MISSING_CHECKSUM = "Missing checksum for HYDRO_WATER_VALUES_ME trajectory ";
    private static final String ERROR_HYDRO_WATER_VALUES_ME_MISSING_DIRECTORY = "Missing HYDRO_WATER_VALUES_ME trajectory directory {0}";
    private static final String ERROR_HYDRO_WATER_VALUES_ME_AMBIGUOUS_NODE_MATCH = "Water Values file {0} matches multiple nodes: {1}";
    private static final String ERROR_HYDRO_WATER_VALUES_ME_READ_FILE_FAILED = "Failed to read Water Values file for node {0}: {1}";
    private static final String ERROR_HYDRO_WATER_VALUES_ME_NO_DATA_IN_COLUMN_A = "Water Values file {0} for node {1} has no data in column A";
    private static final String ERROR_HYDRO_WATER_VALUES_ME_NO_MATCHED_NODES = "No Water Values files matched HYDRO_ME nodes in trajectory {0}";
    private static final String ERROR_HYDRO_WATER_VALUES_ME_GENERATE_ARROW_FAILED = "Failed to generate HYDRO_WATER_VALUES_ME Arrow files from trajectory ";
    private static final String ERROR_HYDRO_ME_RESERVOIR_LEVELS_INVALID_HEADERS = "Invalid headers in HYDRO_ME Reservoir Levels file {0}; expected Date, Minimum, Moyenne, Maximum in this order";
    private static final String ERROR_HYDRO_ME_CAPACITY_MISSING_DAILY_FILE = "Missing {0} file {1} in HYDRO_ME Capacity trajectory {2} (required for node {3} with daily timestep)";
    private static final String ERROR_HYDRO_ME_CAPACITY_MISSING_DAILY_NODE_HEADER = "Missing node {0} in headers of {1} file {2} in HYDRO_ME Capacity trajectory {3} (required with daily timestep)";
    private static final String ERROR_GENERATE_SERIES_ARROWS_FAILED = "Failed to generate {0} series arrows from file {1}";

    private static final String PROPERTIES = "properties";
    private static final String RESERVOIR_CAPACITY = "reservoir_capacity";
    private static final String RESERVOIR = "reservoir";
    private static final String INTER_DAILY_BREAKDOWN = "inter_daily_breakdown";
    private static final String INTRA_DAILY_MODULATION = "intra_daily_modulation";
    private static final String INTER_MONTHLY_BREAKDOWN = "inter_monthly_breakdown";
    private static final String INITIALIZE_RESERVOIR_DATE = "initialize_reservoir_date";
    private static final String LEEWAY_LOW = "leeway_low";
    private static final String LEEWAY_UP = "leeway_up";
    private static final String PUMPING_EFFICIENCY = "pumping_efficiency";
    private static final String USE_WATER = "use_water";
    private static final String USE_HEURISTIC = "use_heuristic";
    private static final String HARD_BOUNDS = "hard_bounds";
    private static final String POWER_TO_LEVEL = "power_to_level";
    private static final String USE_LEEWAY = "use_leeway";
    private static final String FOLLOW_LOAD = "follow_load";
    private static final String INFLOW_STRUCTURE = "inflow_structure";
    private static final String INTERMONTHLY_CORRELATION = "intermonthly_correlation";
    private static final String GENERATING_PMAX = "generating_pmax";
    private static final String PUMPING_PMAX = "pumping_pmax";
    private static final String GENERATING_SERIES = "generating_series";
    private static final String PUMPING_SERIES = "pumping_series";
    private static final String RESERVOIR_TS = "reservoir_ts";
    private static final String TIMESERIES_TS = "timeseries_ts";
    private static final String WATER_VALUES_TS = "water_values_ts";
    private static final String ROR = "ror";
    private static final String MOD = "mod";
    private static final String ALLOCATION = "allocation";
    private static final String PMAX = "pmax";
    private static final String HOURS = "hours";
    private static final String ANNUAL = "annual";
    private static final String HOURLY = "hourly";
    private static final String DAILY = "daily";
    private static final String GENERATING_PREFIX = "generating";
    private static final String PUMPING_PREFIX = "pumping";
    private static final String GENERATING_PMAX_DAILY_TS_DIR = "Generating Pmax daily ts";
    private static final String PUMPING_PMAX_DAILY_TS_DIR = "Pumping Pmax daily ts";
    private static final String RESERVOIR_LEVELS_FILE_SUFFIX = "_reservoir_levels.xlsx";
    private static final String EXCEL_EXTENSION = ".xlsx";
    private static final List<String> RESERVOIR_LEVELS_HEADERS =
            List.of("date", "minimum", "moyenne", "maximum");
    private static final int DAYS_PER_YEAR = 365;
    private static final String ARROW_EXTENSION = ".arrow";

    private final HydroCapacityMeRepository hydroCapacityMeRepository;
    private final HydroParametersMeRepository hydroParametersMeRepository;
    private final HydroAllocationMeRepository hydroAllocationMeRepository;
    private final NasFileService nasFileService;
    private final TimeSeriesReader timeSeriesReader;
    private final AntaresDataManagerProperties antaresDataManagerProperties;
    private final PathSecurityUtil pathSecurityUtil;

    public Map<String, Object> buildHydroMeMap(TrajectoryEntity hydroCapacityMeTrajectory) {
        return buildHydroMeMap(hydroCapacityMeTrajectory, null);
    }

    /**
     * Builds the "hydro_me" map keyed by node, merging HYDRO_CAPACITY_ME data (reservoir capacity, pmax / series)
     * with HYDRO_PARAMETERS_ME data (hydro parameters, inflow structure and allocation).
     * For each timestep (generating / pumping): "annual" produces a {pmax, hours} entry,
     * "daily" reads the node column (365 daily values) from the associated "Generating/Pumping Pmax daily ts"
     * trajectory file, saves it as "generating_<node>.<uuid>.arrow" / "pumping_<node>.<uuid>.arrow" in the hydro ME output
     * directory and puts the arrow file name in the series entry.
     */
    public Map<String, Object> buildHydroMeMap(TrajectoryEntity hydroCapacityMeTrajectory,
                                               TrajectoryEntity hydroParametersMeTrajectory) {
        return buildHydroMeMap(hydroCapacityMeTrajectory, hydroParametersMeTrajectory, null, null);
    }

    public Map<String, Object> buildHydroMeMap(TrajectoryEntity hydroCapacityMeTrajectory,
                                               TrajectoryEntity hydroParametersMeTrajectory,
                                               TrajectoryEntity hydroReservoirLevelsMeTrajectory) {
        return buildHydroMeMap(
                hydroCapacityMeTrajectory, hydroParametersMeTrajectory, hydroReservoirLevelsMeTrajectory, null);
    }

    public Map<String, Object> buildHydroMeMap(TrajectoryEntity hydroCapacityMeTrajectory,
                                               TrajectoryEntity hydroParametersMeTrajectory,
                                               TrajectoryEntity hydroReservoirLevelsMeTrajectory,
                                               TrajectoryEntity hydroTimeSeriesMeTrajectory) {
        return buildHydroMeMap(hydroCapacityMeTrajectory, hydroParametersMeTrajectory,
                hydroReservoirLevelsMeTrajectory, hydroTimeSeriesMeTrajectory, null);
    }

    public Map<String, Object> buildHydroMeMap(TrajectoryEntity hydroCapacityMeTrajectory,
                                               TrajectoryEntity hydroParametersMeTrajectory,
                                               TrajectoryEntity hydroReservoirLevelsMeTrajectory,
                                               TrajectoryEntity hydroTimeSeriesMeTrajectory,
                                               TrajectoryEntity hydroWaterValuesMeTrajectory) {
        Map<AreaKey, HydroCapacityMeEntity> capacityByNode = loadCapacities(hydroCapacityMeTrajectory);
        Map<AreaKey, HydroParametersMeEntity> parametersByNode = loadParameters(hydroParametersMeTrajectory);
        Map<AreaKey, Map<String, BigDecimal>> allocationByNode = loadAllocations(hydroParametersMeTrajectory);

        Map<AreaKey, String> nodeNames = new LinkedHashMap<>();
        capacityByNode.forEach((key, c) -> nodeNames.putIfAbsent(key, c.getNode()));
        parametersByNode.forEach((key, p) -> nodeNames.putIfAbsent(key, p.getNode()));

        if (nodeNames.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<AreaKey, String> generatingSeries = loadDailySeries(
                hydroCapacityMeTrajectory, capacityByNode, nodeNames, PmaxKind.GENERATING);
        Map<AreaKey, String> pumpingSeries = loadDailySeries(
                hydroCapacityMeTrajectory, capacityByNode, nodeNames, PmaxKind.PUMPING);
        Map<AreaKey, String> reservoirSeries = buildReservoirTs(hydroReservoirLevelsMeTrajectory);
        Map<AreaKey, Map<String, String>> timeSeries = buildTimeSeriesTs(hydroTimeSeriesMeTrajectory, nodeNames);
        Map<AreaKey, String> waterValues = buildWaterValuesTs(hydroWaterValuesMeTrajectory, nodeNames);

        Map<String, Object> hydroMeMap = new LinkedHashMap<>();

        nodeNames.forEach((key, nodeName) -> {
            HydroCapacityMeEntity capacity = capacityByNode.get(key);
            HydroParametersMeEntity parameters = parametersByNode.get(key);

            Map<String, Object> nodeMap = new LinkedHashMap<>();
            nodeMap.put(PROPERTIES, buildProperties(capacity, parameters));

            if (parameters != null) {
                Map<String, Object> inflowStructure = new LinkedHashMap<>();
                inflowStructure.put(INTERMONTHLY_CORRELATION, parameters.getInterMonthlyCorrelation());
                nodeMap.put(INFLOW_STRUCTURE, inflowStructure);
            }
            String reservoirSeriesFile = reservoirSeries.get(key);
            if (reservoirSeriesFile != null) {
                nodeMap.put(RESERVOIR_TS, reservoirSeriesFile);
            }
            Map<String, String> nodeTimeSeries = timeSeries.get(key);
            if (nodeTimeSeries != null && !nodeTimeSeries.isEmpty()) {
                nodeMap.put(TIMESERIES_TS, nodeTimeSeries);
            }
            String waterValuesFile = waterValues.get(key);
            if (waterValuesFile != null) {
                nodeMap.put(WATER_VALUES_TS, waterValuesFile);
            }

            if (capacity != null) {
                addPmaxEntry(nodeMap, key, capacity.getGeneratingPmaxTimestep(), PmaxKind.GENERATING,
                        capacity.getGeneratingPmax(), capacity.getHoursAtGeneratingPmax(), generatingSeries);
                addPmaxEntry(nodeMap, key, capacity.getPumpingPmaxTimestep(), PmaxKind.PUMPING,
                        capacity.getPumpingPmax(), capacity.getHoursAtPumpingPmax(), pumpingSeries);
            }

            Map<String, BigDecimal> allocation = allocationByNode.get(key);
            if (allocation != null && !allocation.isEmpty()) {
                nodeMap.put(ALLOCATION, allocation);
            }

            hydroMeMap.put(nodeName, nodeMap);
        });

        log.info("hydroMeMapGenerator: {} nodes added", hydroMeMap.size());
        return hydroMeMap;
    }

    public Map<AreaKey, String> buildReservoirTs(TrajectoryEntity trajectory) {
        if (trajectory == null) {
            return Collections.emptyMap();
        }

        Path trajectoryDirectory = resolveHydroTrajectoryDirectory(
                antaresDataManagerProperties.getHydroReservoirLevelsMeDirectory(), trajectory.getFileName());
        if (!Files.isDirectory(trajectoryDirectory)) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_RESERVOIR_LEVELS_MISSING_DIRECTORY)
                    .errorMessageArguments(List.of(trajectory.getFileName()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        if (StringUtils.isBlank(trajectory.getChecksum())) {
            throw TechnicalException.builder()
                    .message(ERROR_HYDRO_ME_RESERVOIR_LEVELS_MISSING_CHECKSUM + trajectory.getFileName())
                    .build();
        }

        try (var files = Files.list(trajectoryDirectory)) {
            List<Path> reservoirFiles = files
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)
                            .endsWith(RESERVOIR_LEVELS_FILE_SUFFIX))
                    .map(path -> pathSecurityUtil.resolveSafePath(trajectoryDirectory, path.getFileName().toString()))
                    .filter(Files::isRegularFile)
                    .sorted()
                    .toList();
            if (reservoirFiles.isEmpty()) {
                throw BusinessException.builder()
                        .message(ERROR_HYDRO_ME_RESERVOIR_LEVELS_NO_FILES_FOUND)
                        .errorMessageArguments(List.of(trajectory.getFileName()))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            Map<AreaKey, String> reservoirSeries = new LinkedHashMap<>();
            for (Path file : reservoirFiles) {
                TimeSeriesMatrix matrix = timeSeriesReader.readFromXlsx(
                        file, resolveHorizonSheet(trajectory.getHorizon()), true);
                validateReservoirLevelsHeaders(matrix, file);

                TimeSeriesMatrix withoutDate = new TimeSeriesMatrix(matrix.columns().subList(1, 4));
                String sourceName = file.getFileName().toString();
                String baseName = sourceName.substring(0, sourceName.length() - EXCEL_EXTENSION.length());
                String nodeName = baseName.substring(
                        0, baseName.length() - "_reservoir_levels".length());
                String arrowFileName = baseName + "_" + trajectory.getChecksum() + ARROW_EXTENSION;
                nasFileService.saveMatrixToNasWithName(
                        withoutDate, arrowFileName, antaresDataManagerProperties.getHydroMeOutputDirectory());
                if (AreaNaming.trimName(nodeName) != null) {
                    reservoirSeries.put(AreaKey.of(nodeName), arrowFileName);
                }
                log.info("Hydro ME reservoir series for {} saved to {}", baseName, arrowFileName);
            }
            return reservoirSeries;
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_HYDRO_ME_RESERVOIR_LEVELS_GENERATE_SERIES_FAILED + trajectory.getFileName())
                    .cause(e)
                    .build();
        }
    }

    private Map<AreaKey, Map<String, String>> buildTimeSeriesTs(
            TrajectoryEntity trajectory, Map<AreaKey, String> nodeNames) {
        if (trajectory == null) {
            return Collections.emptyMap();
        }
        if (StringUtils.isBlank(trajectory.getChecksum())) {
            throw TechnicalException.builder()
                    .message(ERROR_HYDRO_TIME_SERIES_ME_MISSING_CHECKSUM + trajectory.getFileName())
                    .build();
        }

        Path trajectoryDirectory = resolveHydroTrajectoryDirectory(
                antaresDataManagerProperties.getHydroTimeSeriesMeDirectory(), trajectory.getFileName());
        if (!Files.isDirectory(trajectoryDirectory)) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_TIME_SERIES_ME_MISSING_DIRECTORY)
                    .errorMessageArguments(List.of(trajectory.getFileName()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        try (var directories = Files.list(trajectoryDirectory)) {
            List<Path> nodeDirectories = directories
                    .filter(directory -> AreaNaming.hasArea(nodeNames.keySet(), directory.getFileName().toString()))
                    .map(directory -> pathSecurityUtil.resolveSafePath(
                            trajectoryDirectory, directory.getFileName().toString()))
                    .filter(Files::isDirectory)
                    .sorted()
                    .toList();
            if (nodeDirectories.isEmpty()) {
                throw BusinessException.builder()
                        .message(ERROR_HYDRO_TIME_SERIES_ME_NO_MATCHING_NODE_DIRECTORIES)
                        .errorMessageArguments(List.of(trajectory.getFileName()))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            Map<AreaKey, Map<String, String>> result = new LinkedHashMap<>();
            for (Path nodeDirectory : nodeDirectories) {
                String node = nodeDirectory.getFileName().toString();
                Path rorFile = pathSecurityUtil.resolveSafePath(nodeDirectory, "ror.xlsx");
                Path modFile = pathSecurityUtil.resolveSafePath(nodeDirectory, "mod.xlsx");
                Map<String, String> nodeSeries = new LinkedHashMap<>();
                nodeSeries.put(ROR, readAndSaveHydroTimeSeries(
                        rorFile, node, ROR, trajectory));
                nodeSeries.put(MOD, readAndSaveHydroTimeSeries(
                        modFile, node, MOD, trajectory));
                result.put(AreaKey.of(node), nodeSeries);
            }
            return result;
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_HYDRO_TIME_SERIES_ME_GENERATE_ARROW_FAILED + trajectory.getFileName())
                    .cause(e)
                    .build();
        }
    }

    private String readAndSaveHydroTimeSeries(
            Path xlsxFile, String node, String seriesName, TrajectoryEntity trajectory) throws IOException {
        if (!Files.isRegularFile(xlsxFile)) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_TIME_SERIES_ME_MISSING_NODE_XLSX)
                    .errorMessageArguments(List.of(seriesName, node, trajectory.getFileName()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        TimeSeriesMatrix source;
        try {
            source = timeSeriesReader.readFromXlsx(
                    xlsxFile, resolveHorizonSheet(trajectory.getHorizon()), false);
        } catch (BusinessException e) {
            String originalMessage = MessageFormat.format(
                    e.getMessage(), e.getErrorMessageArguments().toArray());
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_TIME_SERIES_ME_READ_NODE_XLSX_FAILED)
                    .errorMessageArguments(List.of(seriesName, node, originalMessage))
                    .httpStatus(e.getHttpStatus())
                    .antaresErrorCode(e.getAntaresErrorCode())
                    .build();
        }
        if (source.columns().isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_TIME_SERIES_ME_MISSING_COLUMN_A)
                    .errorMessageArguments(List.of(seriesName, node, trajectory.getFileName()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        TimeSeriesMatrix series = new TimeSeriesMatrix(List.of(
                new TimeSeriesMatrixColumn(seriesName, source.columns().get(0).values())));
        String arrowFileName = node + "_" + seriesName + "." + trajectory.getChecksum() + ARROW_EXTENSION;
        nasFileService.saveMatrixToNasWithName(
                series, arrowFileName, antaresDataManagerProperties.getHydroMeOutputDirectory());
        log.info("Hydro ME {} series for node {} saved to {}", seriesName, node, arrowFileName);
        return arrowFileName;
    }

    private Map<AreaKey, String> buildWaterValuesTs(
            TrajectoryEntity trajectory, Map<AreaKey, String> nodeNames) {
        if (trajectory == null) {
            return Collections.emptyMap();
        }
        if (StringUtils.isBlank(trajectory.getChecksum())) {
            throw TechnicalException.builder()
                    .message(ERROR_HYDRO_WATER_VALUES_ME_MISSING_CHECKSUM + trajectory.getFileName())
                    .build();
        }

        Path trajectoryDirectory = resolveHydroTrajectoryDirectory(
                antaresDataManagerProperties.getHydroWaterValuesMeDirectory(), trajectory.getFileName());
        if (!Files.isDirectory(trajectoryDirectory)) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_WATER_VALUES_ME_MISSING_DIRECTORY)
                    .errorMessageArguments(List.of(trajectory.getFileName()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        try (var files = Files.list(trajectoryDirectory)) {
            List<Path> xlsxFiles = files
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXCEL_EXTENSION))
                    .map(path -> pathSecurityUtil.resolveSafePath(trajectoryDirectory, path.getFileName().toString()))
                    .filter(Files::isRegularFile)
                    .sorted()
                    .toList();
            Map<AreaKey, String> valuesByNode = new LinkedHashMap<>();
            for (Path xlsxFile : xlsxFiles) {
                String fileName = xlsxFile.getFileName().toString().toLowerCase(Locale.ROOT);
                List<Map.Entry<AreaKey, String>> matchingNodes = nodeNames.entrySet().stream()
                        .filter(entry -> HydroWaterValuesFileUtil.matchesNode(fileName, entry.getValue()))
                        .toList();
                if (matchingNodes.size() > 1) {
                    throw BusinessException.builder()
                            .message(ERROR_HYDRO_WATER_VALUES_ME_AMBIGUOUS_NODE_MATCH)
                            .errorMessageArguments(List.of(
                                    xlsxFile.getFileName().toString(),
                                    matchingNodes.stream().map(Map.Entry::getValue).collect(java.util.stream.Collectors.joining(", "))))
                            .httpStatus(HttpStatus.BAD_REQUEST)
                            .build();
                }
                if (matchingNodes.isEmpty()) {
                    continue;
                }

                Map.Entry<AreaKey, String> nodeEntry = matchingNodes.get(0);
                TimeSeriesMatrix matrix;
                try {
                    matrix = timeSeriesReader.readFromXlsx(
                            xlsxFile, resolveHorizonSheet(trajectory.getHorizon()), false);
                } catch (BusinessException e) {
                    String originalMessage = MessageFormat.format(
                            e.getMessage(), e.getErrorMessageArguments().toArray());
                    throw BusinessException.builder()
                            .message(ERROR_HYDRO_WATER_VALUES_ME_READ_FILE_FAILED)
                            .errorMessageArguments(List.of(nodeEntry.getValue(), originalMessage))
                            .httpStatus(e.getHttpStatus())
                            .antaresErrorCode(e.getAntaresErrorCode())
                            .build();
                }
                if (matrix.columns().isEmpty()) {
                    throw BusinessException.builder()
                            .message(ERROR_HYDRO_WATER_VALUES_ME_NO_DATA_IN_COLUMN_A)
                            .errorMessageArguments(List.of(xlsxFile.getFileName().toString(), nodeEntry.getValue()))
                            .httpStatus(HttpStatus.BAD_REQUEST)
                            .build();
                }

                String arrowFileName = nodeEntry.getValue() + "_" + trajectory.getChecksum() + ARROW_EXTENSION;
                nasFileService.saveMatrixToNasWithName(
                        matrix, arrowFileName, antaresDataManagerProperties.getHydroMeOutputDirectory());
                valuesByNode.put(nodeEntry.getKey(), arrowFileName);
                log.info("Hydro ME Water Values series for node {} saved to {}", nodeEntry.getValue(), arrowFileName);
            }
            if (valuesByNode.isEmpty()) {
                throw BusinessException.builder()
                        .message(ERROR_HYDRO_WATER_VALUES_ME_NO_MATCHED_NODES)
                        .errorMessageArguments(List.of(trajectory.getFileName()))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            return valuesByNode;
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_HYDRO_WATER_VALUES_ME_GENERATE_ARROW_FAILED + trajectory.getFileName())
                    .cause(e)
                    .build();
        }
    }

    private Path resolveHydroTrajectoryDirectory(String directory, String trajectoryName) {
        Path baseDirectory = pathSecurityUtil.resolveSafePath(
                properties -> Path.of(properties.getNasDirectory()),
                antaresDataManagerProperties.getTrajectoryFilePath(), directory);
        return pathSecurityUtil.resolveSafePath(baseDirectory, trajectoryName);
    }

    private static void validateReservoirLevelsHeaders(TimeSeriesMatrix matrix, Path file) {
        List<String> headers = matrix.columns().stream()
                .map(TimeSeriesMatrixColumn::name)
                .map(header -> header.trim().toLowerCase(Locale.ROOT))
                .toList();
        if (!headers.equals(RESERVOIR_LEVELS_HEADERS)) {
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_RESERVOIR_LEVELS_INVALID_HEADERS)
                    .errorMessageArguments(List.of(file.getFileName().toString()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private Map<String, Object> buildProperties(HydroCapacityMeEntity capacity, HydroParametersMeEntity parameters) {
        Map<String, Object> properties = new LinkedHashMap<>();
        if (capacity != null) {
            properties.put(RESERVOIR_CAPACITY, capacity.getReservoirCapacity());
        }
        if (parameters != null) {
            properties.put(RESERVOIR, parameters.getReservoirManagement());
            properties.put(INTER_DAILY_BREAKDOWN, parameters.getInterDailyBreakdown());
            properties.put(INTRA_DAILY_MODULATION, parameters.getIntraDailyModulation());
            properties.put(INTER_MONTHLY_BREAKDOWN, parameters.getInterMonthlyBreakdown());
            properties.put(INITIALIZE_RESERVOIR_DATE, parameters.getInitializeReservoirDate());
            properties.put(LEEWAY_LOW, parameters.getLeewayLow());
            properties.put(LEEWAY_UP, parameters.getLeewayUp());
            properties.put(PUMPING_EFFICIENCY, parameters.getPumpingEfficiency());
            properties.put(USE_WATER, parameters.getUseWater());
            properties.put(USE_HEURISTIC, parameters.getUseHeuristic());
            properties.put(HARD_BOUNDS, parameters.getHardBounds());
            properties.put(POWER_TO_LEVEL, parameters.getPowerToLevel());
            properties.put(USE_LEEWAY, parameters.getUseLeeway());
            properties.put(FOLLOW_LOAD, parameters.getFollowLoad());
        }
        return properties;
    }

    private Map<AreaKey, HydroCapacityMeEntity> loadCapacities(TrajectoryEntity trajectory) {
        if (trajectory == null || trajectory.getId() == null) {
            return Collections.emptyMap();
        }
        List<HydroCapacityMeEntity> capacities = hydroCapacityMeRepository.findByTrajectoryIdOrderByNodeAsc(trajectory.getId());
        Map<AreaKey, HydroCapacityMeEntity> byNode = new LinkedHashMap<>();
        if (capacities != null) {
            capacities.stream()
                    .filter(c -> c != null && StringUtils.isNotBlank(c.getNode()))
                    .forEach(c -> byNode.putIfAbsent(AreaKey.of(c.getNode()), c));
        }
        return byNode;
    }

    private Map<AreaKey, HydroParametersMeEntity> loadParameters(TrajectoryEntity trajectory) {
        if (trajectory == null || trajectory.getId() == null) {
            return Collections.emptyMap();
        }
        List<HydroParametersMeEntity> parameters = hydroParametersMeRepository.findByTrajectoryId(trajectory.getId());
        Map<AreaKey, HydroParametersMeEntity> byNode = new LinkedHashMap<>();
        if (parameters != null) {
            parameters.stream()
                    .filter(p -> p != null && StringUtils.isNotBlank(p.getNode()))
                    .forEach(p -> byNode.putIfAbsent(AreaKey.of(p.getNode()), p));
        }
        return byNode;
    }

    private Map<AreaKey, Map<String, BigDecimal>> loadAllocations(TrajectoryEntity trajectory) {
        if (trajectory == null || trajectory.getId() == null) {
            return Collections.emptyMap();
        }
        List<HydroAllocationMeEntity> allocations = hydroAllocationMeRepository.findByTrajectoryId(trajectory.getId());
        Map<AreaKey, Map<String, BigDecimal>> byNode = new LinkedHashMap<>();
        if (allocations != null) {
            allocations.stream()
                    .filter(a -> a != null && StringUtils.isNotBlank(a.getNode()) && StringUtils.isNotBlank(a.getArea()))
                    .forEach(a -> byNode.computeIfAbsent(AreaKey.of(a.getNode()), k -> new LinkedHashMap<>())
                            .put(a.getArea().trim(), a.getAllocationCoefficient()));
        }
        return byNode;
    }

    private enum PmaxKind {
        GENERATING(GENERATING_PMAX, GENERATING_SERIES, GENERATING_PREFIX, GENERATING_PMAX_DAILY_TS_DIR),
        PUMPING(PUMPING_PMAX, PUMPING_SERIES, PUMPING_PREFIX, PUMPING_PMAX_DAILY_TS_DIR);

        private final String pmaxKey;
        private final String seriesKey;
        private final String filePrefix;
        private final String tsDirectory;

        PmaxKind(String pmaxKey, String seriesKey, String filePrefix, String tsDirectory) {
            this.pmaxKey = pmaxKey;
            this.seriesKey = seriesKey;
            this.filePrefix = filePrefix;
            this.tsDirectory = tsDirectory;
        }
    }

    private void addPmaxEntry(Map<String, Object> nodeMap, AreaKey node, String timestep, PmaxKind kind,
                              BigDecimal pmax, BigDecimal hours, Map<AreaKey, String> dailySeries) {
        String normalizedTimestep = StringUtils.trim(timestep);
        if (ANNUAL.equalsIgnoreCase(normalizedTimestep) || HOURLY.equalsIgnoreCase(normalizedTimestep)) {
            Map<String, Object> pmaxMap = new LinkedHashMap<>();
            pmaxMap.put(PMAX, pmax);
            pmaxMap.put(HOURS, hours);
            nodeMap.put(kind.pmaxKey, pmaxMap);
        } else if (DAILY.equalsIgnoreCase(normalizedTimestep)) {
            String arrowFileName = dailySeries.get(node);
            if (arrowFileName != null) {
                nodeMap.put(kind.seriesKey, arrowFileName);
            }
        }
    }

    /**
     * Reads all requested daily node columns in one pass, then saves one Arrow file per node.
     */
    private Map<AreaKey, String> loadDailySeries(TrajectoryEntity trajectory,
                                                 Map<AreaKey, HydroCapacityMeEntity> capacityByNode,
                                                 Map<AreaKey, String> nodeNames,
                                                 PmaxKind kind) {
        if (trajectory == null) {
            return Collections.emptyMap();
        }

        Map<AreaKey, String> nodesToRead = new LinkedHashMap<>();
        capacityByNode.forEach((key, capacity) -> {
            String timestep = kind == PmaxKind.GENERATING
                    ? capacity.getGeneratingPmaxTimestep()
                    : capacity.getPumpingPmaxTimestep();
            if (DAILY.equalsIgnoreCase(StringUtils.trim(timestep))) {
                nodesToRead.put(key, nodeNames.get(key));
            }
        });
        if (nodesToRead.isEmpty()) {
            return Collections.emptyMap();
        }

        Path tsDirectory = pathSecurityUtil.resolveSafePath(
                properties -> Path.of(properties.getNasDirectory()),
                antaresDataManagerProperties.getTrajectoryFilePath(),
                antaresDataManagerProperties.getHydroCapacityMeDirectory(),
                kind.tsDirectory);
        Path tsFile = pathSecurityUtil.resolveSafePath(
                tsDirectory, trajectory.getFileName() + EXCEL_EXTENSION);
        if (!Files.isRegularFile(tsFile)) {
            String nodeName = nodesToRead.values().iterator().next();
            throw BusinessException.builder()
                    .message(ERROR_HYDRO_ME_CAPACITY_MISSING_DAILY_FILE)
                    .errorMessageArguments(List.of(kind.tsDirectory, trajectory.getFileName() + EXCEL_EXTENSION,
                            trajectory.getFileName(), nodeName.trim()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        try {
            TimeSeriesMatrix matrix = timeSeriesReader.readSelectedColumnsFromXlsx(
                    tsFile, resolveHorizonSheet(trajectory.getHorizon()), Set.copyOf(nodesToRead.values()));
            Map<AreaKey, TimeSeriesMatrixColumn> columnsByNode = new LinkedHashMap<>();
            matrix.columns().stream()
                    .filter(c -> AreaNaming.trimName(c.name()) != null)
                    .forEach(c -> columnsByNode.putIfAbsent(AreaKey.of(c.name()), c));

            Map<AreaKey, String> arrowFilesByNode = new LinkedHashMap<>();
            for (Map.Entry<AreaKey, String> entry : nodesToRead.entrySet()) {
                String node = entry.getValue().trim();
                TimeSeriesMatrixColumn column = columnsByNode.get(entry.getKey());
                if (column == null) {
                    throw BusinessException.builder()
                            .message(ERROR_HYDRO_ME_CAPACITY_MISSING_DAILY_NODE_HEADER)
                            .errorMessageArguments(List.of(node, kind.tsDirectory, trajectory.getFileName() + EXCEL_EXTENSION,
                                    trajectory.getFileName()))
                            .httpStatus(HttpStatus.BAD_REQUEST)
                            .build();
                }
                double[] values = column.values();
                double[] dailyValues = Arrays.copyOf(values, Math.min(values.length, DAYS_PER_YEAR));
                TimeSeriesMatrix nodeMatrix = new TimeSeriesMatrix(List.of(new TimeSeriesMatrixColumn(node, dailyValues)));

                String arrowFileName = nasFileService.saveMatrixToNas(nodeMatrix, kind.filePrefix + "_" + node,
                        antaresDataManagerProperties.getHydroMeOutputDirectory());
                log.info("Hydro ME {} series for node {} saved to {}", kind.filePrefix, node, arrowFileName);
                arrowFilesByNode.put(entry.getKey(), arrowFileName);
            }
            return arrowFilesByNode;
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .errorMessageArguments(List.of(kind.filePrefix, tsFile.toString()))
                    .message(ERROR_GENERATE_SERIES_ARROWS_FAILED)
                    .cause(e)
                    .build();
        }
    }

    private static String resolveHorizonSheet(String horizon) {
        if (StringUtils.isBlank(horizon)) {
            return null;
        }
        String[] parts = horizon.split("-");
        return parts[parts.length - 1].trim();
    }
}
