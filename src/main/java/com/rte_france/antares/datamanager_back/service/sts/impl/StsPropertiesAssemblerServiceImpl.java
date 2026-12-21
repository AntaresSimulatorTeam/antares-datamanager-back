package com.rte_france.antares.datamanager_back.service.sts.impl;

import static com.rte_france.antares.datamanager_back.util.AreaNaming.isOthers;
import static com.rte_france.antares.datamanager_back.util.Utils.findAddedTrajectoryFiles;
import static com.rte_france.antares.datamanager_back.util.Utils.findModifiedTrajectoryFiles;
import static com.rte_france.antares.datamanager_back.util.Utils.getFileChecksum;
import static com.rte_france.antares.datamanager_back.util.Utils.getFileNameWithoutExtensionAndWithoutPrefix;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.util.Utils;
import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaClusterKey;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.ExecutionTime;
import com.rte_france.antares.datamanager_back.dto.StsConstraintParameterDTO;
import com.rte_france.antares.datamanager_back.dto.StsGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.mapper.StStorageMapper;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.common.impl.NasFileService;
import com.rte_france.antares.datamanager_back.service.sts.StsGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.service.sts.StsTsFile;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesMatrix;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesMatrixColumn;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Slf4j
@Service
@RequiredArgsConstructor
public class StsPropertiesAssemblerServiceImpl implements StsGenerationAssemblerService {
    private static final String ERROR_STS_MISSING_ALLOW_OVERFLOW = "Allow_overflow is missing for STS area {0}, cluster {1}";
    private static final String ERROR_STS_GENERATE_CONSTRAINTS_SERIES_INTERRUPTED = "Interrupted while generating STS constraints series files";
    private static final String ERROR_STS_GENERATE_CONSTRAINTS_SERIES_FAILED = "Failed to generate STS constraints series files";
    private static final String ERROR_STS_LIST_SERIES_FILES_FAILED = "Failed to list STS series files";
    private static final String ERROR_STS_INVALID_OR_AMBIGUOUS_REQUIRED_SERIES_FILE = "Invalid or ambiguous required STS series file {0} in {1}";
    private static final String ERROR_STS_INVALID_OR_AMBIGUOUS_OPTIONAL_SERIES_FILE = "Invalid or ambiguous optional STS series file {0} in {1}";
    private static final String ERROR_STS_REQUIRED_SERIES_FILE_NOT_FOUND = "Required STS series file not found: {0}";
    private static final String ERROR_STS_GENERATE_SERIES_INTERRUPTED = "Interrupted while generating STS series files";
    private static final String ERROR_STS_GENERATE_SERIES_FAILED = "Failed to generate STS series files";
    private static final String ERROR_STS_SERIES_DETAIL = "{0} for series in {1} for STS {2}";
    private static final String ERROR_STS_CONSTRAINT_INVALID_HOURS_NOT_SET = "Invalid hours for constraint {0}: occurrence/start/end must be set";
    private static final String ERROR_STS_CONSTRAINT_START_AFTER_END = "Invalid hours for constraint {0}: start must be <= end";

    private static final int MAX_CONCURRENT_SERIES_FILES = 4;
    private static final int MAX_CONCURRENT_CONSTRAINTS_FILES = 4;

    private final AntaresDataManagerProperties antaresDataManagerProperties;
    private final NasFileService nasFileService;
    private final TimeSeriesReader timeSeriesReader;
    private final AreaRepository areaRepository;

    /**
     * Builds the series column name of an STS ME cluster: {@code <area>.<cluster>}.
     * The import checks the series files with it, so both sides build it the same way.
     *
     * @param area    the area name, as written; null gives an empty part
     * @param cluster the cluster name, as written; null gives an empty part
     * @return the column name, for example {@code v_me_h2_short_fr.battery}
     */
    public static String meSeriesColumn(String area, String cluster) {
        return Objects.toString(area, "") + "." + Objects.toString(cluster, "");
    }

    @ExecutionTime("STS")
    @Override
    public Map<AreaClusterKey, StsGenerationDTO> assembleStsProperties(
            StudyEntity studyEntity) {
        if (studyEntity == null || studyEntity.getTrajectories() == null) {
            return Collections.emptyMap();
        }
        List<TrajectoryEntity> stsTrajectories = studyEntity.getTrajectories().stream()
                .filter(Objects::nonNull)
                .filter(t -> TrajectoryType.STS.name().equals(t.getType()))
                .filter(this::isStsTrajectoryWithEntities)
                .toList();

        if (stsTrajectories.isEmpty()) {
            return Collections.emptyMap();
        }

        List<String> modifiedTrajectories = new ArrayList<>();
        List<String> studyAreas = areaRepository.findAllByStudyId(studyEntity.getId(), TrajectoryType.AREA.toString()).stream()
                .map(AreaEntity::getName)
                .toList();
        for (TrajectoryEntity trajectory : stsTrajectories) {
            List<String> modifiedFiles;
            try {
                modifiedFiles = findChangedStsTrajectoryFiles(trajectory, studyAreas);
            } catch (IOException e) {
                throw new UncheckedIOException("Could not check STS trajectory " + trajectory.getFileName(), e);
            }
            if (!modifiedFiles.isEmpty()) {
                modifiedTrajectories.add(trajectory.getFileName() + " (technology " + trajectory.getTechnology()
                        + ", area " + trajectory.getArea() + ", files: " + String.join(", ", modifiedFiles) + ")");
            }
        }
        if (!modifiedTrajectories.isEmpty()) {
            throw BusinessException.builder()
                    .message("STS trajectories have been modified since their import: {0}. Re-import them before generating the study.")
                    .errorMessageArguments(List.of(String.join("; ", modifiedTrajectories)))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        associateStStorageEntities(stsTrajectories);
        return assembleStsStorages(studyEntity, preferSpecificOverOthers(stsTrajectories), false);
    }

    @Override
    public Map<AreaClusterKey, StsGenerationDTO> assembleStsMeProperties(
            StudyEntity studyEntity,
            TrajectoryEntity stsMeTrajectory) {
        if (stsMeTrajectory == null && studyEntity != null && studyEntity.getTrajectories() != null) {
            stsMeTrajectory = studyEntity.getTrajectories().stream()
                    .filter(Objects::nonNull)
                    .filter(t -> TrajectoryType.STS_ME.name().equals(t.getType()))
                    .findFirst()
                    .orElse(null);
        }

        if (stsMeTrajectory == null) {
            return Collections.emptyMap();
        }

        List<TrajectoryEntity> stsMeTrajectories = List.of(stsMeTrajectory);
        associateStStorageEntities(stsMeTrajectories);
        return assembleStsStorages(studyEntity, storagesOf(stsMeTrajectories), true);
    }

    // For the same techno and area, a specific STS trajectory wins over OTHERS at genration time
    private static List<StStorageEntity> preferSpecificOverOthers(List<TrajectoryEntity> trajectories) {
        Set<TechnologyArea> coveredBySpecific = trajectories.stream()
                .filter(t -> !isOthers(t.getArea()) && AreaNaming.trimName(t.getArea()) != null && t.getTechnology() != null)
                .map(t -> TechnologyArea.of(t.getTechnology(), t.getArea()))
                .collect(Collectors.toSet());
        List<StStorageEntity> selected = new ArrayList<>();
        for (TrajectoryEntity trajectory : trajectories) {
            for (StStorageEntity storage : storagesOf(List.of(trajectory))) {
                if (!isCoveredOthersStorage(trajectory, storage, coveredBySpecific)) {
                    selected.add(storage);
                }
            }
        }
        return selected;
    }

    private static boolean isCoveredOthersStorage(TrajectoryEntity trajectory, StStorageEntity storage,
                                                  Set<TechnologyArea> coveredBySpecific) {
        return isOthers(trajectory.getArea())
                && trajectory.getTechnology() != null
                && AreaNaming.trimName(storage.getArea()) != null
                && coveredBySpecific.contains(TechnologyArea.of(trajectory.getTechnology(), storage.getArea()));
    }

    // (techno, area) pair compared with case insensitivity
    private record TechnologyArea(String technology, AreaKey area) {
        static TechnologyArea of(String technology, String areaName) {
            return new TechnologyArea(technology.trim().toLowerCase(Locale.ROOT), AreaKey.of(areaName));
        }
    }

    private static List<StStorageEntity> storagesOf(List<TrajectoryEntity> trajectories) {
        return trajectories.stream()
                .map(TrajectoryEntity::getStStorageEntities)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(Objects::nonNull)
                .toList();
    }

    private Map<AreaClusterKey, StsGenerationDTO> assembleStsStorages(
            StudyEntity studyEntity,
            List<StStorageEntity> storages,
            boolean isMe
    ) {
        List<StStorageEntity> eligibleEntities = storages.stream()
                .filter(StsPropertiesAssemblerServiceImpl::hasClusterIdentity)
                .filter(StsPropertiesAssemblerServiceImpl::hasCapacity)
                .toList();

        if (!isMe) {
            requireAllowOverflow(eligibleEntities);
        }

        List<StorageConstraintsContext> contexts = isMe ? List.of() : buildStorageConstraintsContext(storages);

        Set<AreaKey> allAreas = AreaNaming.toAreaKeys(storages.stream()
                .filter(s -> Boolean.TRUE.equals(s.getConstraintsFlag()))
                .map(StStorageEntity::getArea)
                .toList());

        String studyHorizon = studyEntity != null ? studyEntity.getHorizon() : null;
        String horizon = isMe ? getMeHorizon(studyHorizon) : studyHorizon;
        Map<AreaClusterKey, List<String>> constraintsByCluster = createConstraintsTsFiles(contexts, allAreas, horizon);

        // Pre-compute constraint parameters on the main thread while the Hibernate session is active,
        Map<Integer, Map<String, StsConstraintParameterDTO>> constraintParamsById =
                contexts.stream()
                        .collect(Collectors.toMap(
                                ctx -> ctx.storage().getId(),
                                ctx -> mapConstraintParametersFromContext(ctx, allAreas),
                                (map1, map2) -> {
                                    map1.putAll(map2);
                                    return map1;
                                }
                        ));

        Map<Path, SeriesFileJob> seriesJobs = new LinkedHashMap<>();
        Map<AreaClusterKey, StsGenerationDTO> result =
                buildStsDtos(eligibleEntities, isMe, constraintsByCluster, constraintParamsById, seriesJobs);
        generateSeriesFiles(seriesJobs, horizon);
        return result;
    }

    private Map<AreaClusterKey, StsGenerationDTO> buildStsDtos(
            List<StStorageEntity> eligibleEntities,
            boolean isMe,
            Map<AreaClusterKey, List<String>> constraintsByCluster,
            Map<Integer, Map<String, StsConstraintParameterDTO>> constraintParamsById,
            Map<Path, SeriesFileJob> seriesJobs) {
        Map<AreaClusterKey, StsGenerationDTO> result = new LinkedHashMap<>();
        for (StStorageEntity sts : eligibleEntities) {
            StsGenerationDTO dto = isMe
                    ? StStorageMapper.mapToStsGenerationDTOForMe(sts)
                    : StStorageMapper.mapToStsGenerationDTO(sts);
            List<String> savedFiles = new ArrayList<>();
            dto.setStsTsList(savedFiles);
            addSeriesJobs(sts, savedFiles, seriesJobs);
            AreaClusterKey clusterKey = AreaClusterKey.of(sts.getArea(), sts.getName());
            dto.setStsConstraintsSeriesList(constraintsByCluster.getOrDefault(clusterKey, List.of()));
            dto.setConstraintParameters(constraintParamsById.get(sts.getId()));
            if (result.putIfAbsent(clusterKey, dto) != null) {
                log.warn("STS cluster {} of area {} skipped, an earlier one with the same name already exists", sts.getName(), sts.getArea());
            }
        }
        return result;
    }

    private static boolean hasCapacity(StStorageEntity sts) {
        return toDouble(sts.getInjection()) + toDouble(sts.getWithdrawal()) + toDouble(sts.getStorage()) > 0;
    }

    private static double toDouble(Number value) {
        return value != null ? value.doubleValue() : 0.0;
    }

    private static void requireAllowOverflow(List<StStorageEntity> entities) {
        for (StStorageEntity sts : entities) {
            if (sts.getAllowOverflow() == null) {
                throw BusinessException.builder()
                        .message(ERROR_STS_MISSING_ALLOW_OVERFLOW)
                        .errorMessageArguments(Arrays.asList(sts.getArea(), sts.getName()))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
        }
    }

    // A cluster needs an area and a name (v_me_h2_short_fr.battery)
    private static boolean hasClusterIdentity(StStorageEntity sts) {
        if (AreaNaming.trimName(sts.getArea()) == null || AreaNaming.trimName(sts.getName()) == null) {
            log.warn("STS cluster skipped: blank area or name (area={}, name={})", sts.getArea(), sts.getName());
            return false;
        }
        return true;
    }

    private void associateStStorageEntities(List<TrajectoryEntity> trajectories){
        trajectories.forEach(traj -> {
            if (traj != null && traj.getStStorageEntities() != null) {
                traj.getStStorageEntities().forEach(sts -> {
                    if (sts != null && sts.getTrajectory() == null) {
                        sts.setTrajectory(traj);
                    }
                });
            }
        });
    }

    private String getMeHorizon(String studyHorizon) {
        if (studyHorizon == null || !studyHorizon.contains("-")) {
            return studyHorizon;
        }

        return studyHorizon.split("-")[1];
    }
    /**
     * Lists the stored files of an STS trajectory that were modified or removed since the import, followed by the
     * expected files that were added since then.
     */
    private List<String> findChangedStsTrajectoryFiles(TrajectoryEntity trajectory, List<String> studyAreas) throws IOException {
        List<TrajectoryFileEntity> storedFiles = Optional.ofNullable(trajectory.getTrajectoryFileEntities()).orElse(List.of());
        TrajectoryFileEntity cluster = storedFiles.stream()
                .filter(file -> file.getChecksum() != null)
                .findFirst()
                .orElse(null);
        List<String> changed = new ArrayList<>(findModifiedTrajectoryFiles(storedFiles, file ->
                file == cluster
                        ? Utils.computeStsChecksum(Path.of(file.getFilePath()), trajectory.getHorizon(), trajectory.getArea(), studyAreas)
                        : getFileChecksum(file.getFilePath())));
        Set<String> expectedNames = new HashSet<>();
        StsTsFile.requiredFiles().forEach(file -> expectedNames.add(file.fileName()));
        StsTsFile.optionalFiles().forEach(file -> expectedNames.add(file.fileName()));
        expectedNames.add(StsTsFile.ADDITIONAL_CONSTRAINTS.fileName());
        Optional.ofNullable(cluster)
                .map(c -> getFileNameWithoutExtensionAndWithoutPrefix(c.getFileName(), TrajectoryType.STS.name()) + ".xlsx")
                .ifPresent(expectedNames::add);
        findAddedTrajectoryFiles(storedFiles, expectedNames).forEach(name -> changed.add(name + " (added)"));
        return changed;
    }

    private boolean isStsTrajectoryWithEntities(TrajectoryEntity trajectory) {
        return trajectory != null
                && (TrajectoryType.STS.name().equals(trajectory.getType())
                || TrajectoryType.STS_ME.name().equals(trajectory.getType()))
                && trajectory.getStStorageEntities() != null
                && !trajectory.getStStorageEntities().isEmpty();
    }

    private Map<AreaClusterKey, List<String>> createConstraintsTsFiles(
            List<StorageConstraintsContext> contexts,
            Set<AreaKey> allAreas,
            String horizon
    ) {
        // Group contexts by file path to read each xlsx only once.
        Map<Path, List<ConstraintContextSnapshot>> snapshotsByFile = contexts.stream()
                .collect(Collectors.groupingBy(StorageConstraintsContext::file,
                        Collectors.mapping(ctx -> new ConstraintContextSnapshot(
                                ctx.area(), ctx.parameterNames(), ctx.storage().getName()), Collectors.toList())));

        if (snapshotsByFile.isEmpty()) {
            return Map.of();
        }

        String outputDir = antaresDataManagerProperties.getStsTsOutputDirectory();
        List<Map.Entry<Path, List<ConstraintContextSnapshot>>> entries = List.copyOf(snapshotsByFile.entrySet());
        Map<AreaClusterKey, LinkedHashSet<String>> savedFilesByCluster = new LinkedHashMap<>();

        // Each xlsx file is independent: parse them concurrently, then merge in file order.
        try (var executor = Executors.newFixedThreadPool(Math.min(MAX_CONCURRENT_CONSTRAINTS_FILES, entries.size()))) {
            List<Future<Map<AreaClusterKey, LinkedHashSet<String>>>> futures = entries.stream()
                    .map(entry -> executor.submit(() ->
                            writeConstraintsForFile(entry.getKey(), entry.getValue(), allAreas, horizon, outputDir)))
                    .toList();
            try {
                for (Future<Map<AreaClusterKey, LinkedHashSet<String>>> future : futures) {
                    future.get().forEach((clusterKey, files) ->
                            savedFilesByCluster.computeIfAbsent(clusterKey, ignored -> new LinkedHashSet<>()).addAll(files));
                }
            } catch (InterruptedException e) {
                futures.forEach(future -> future.cancel(true));
                Thread.currentThread().interrupt();
                throw TechnicalException.builder()
                        .message(ERROR_STS_GENERATE_CONSTRAINTS_SERIES_INTERRUPTED)
                        .cause(e)
                        .build();
            } catch (ExecutionException e) {
                futures.forEach(future -> future.cancel(true));
                if (e.getCause() instanceof RuntimeException cause) {
                    throw cause;
                }
                if (e.getCause() instanceof Error cause) {
                    throw cause;
                }
                throw TechnicalException.builder()
                        .message(ERROR_STS_GENERATE_CONSTRAINTS_SERIES_FAILED)
                        .cause(e.getCause())
                        .build();
            }
        }

        Map<AreaClusterKey, List<String>> result = new LinkedHashMap<>();
        savedFilesByCluster.forEach((clusterKey, files) -> result.put(clusterKey, new ArrayList<>(files)));
        return result;
    }

    private Map<AreaClusterKey, LinkedHashSet<String>> writeConstraintsForFile(
            Path file,
            List<ConstraintContextSnapshot> snapshots,
            Set<AreaKey> allAreas,
            String horizon,
            String outputDir
    ) {
        Set<String> requiredColumnsLower = snapshots.stream()
                .flatMap(ctx -> ctx.parameterNames().stream())
                .filter(Objects::nonNull)
                .map(name -> name.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        if (requiredColumnsLower.isEmpty()) {
            return Map.of();
        }

        TimeSeriesMatrix matrix;
        try {
            matrix = timeSeriesReader.readSelectedColumnsFromXlsx(file, horizon, requiredColumnsLower);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        Map<AreaKey, Map<String, TimeSeriesMatrix>> columnsIndexByArea = indexMatrixColumnsByArea(matrix, allAreas);
        Map<AreaClusterKey, LinkedHashSet<String>> savedFilesByCluster = new LinkedHashMap<>();
        Map<ConstraintSeriesKey, String> savedSeriesByKey = new HashMap<>();

        for (ConstraintContextSnapshot ctx : snapshots) {
            writeConstraintsForContext(ctx, file, allAreas, columnsIndexByArea, outputDir, savedFilesByCluster, savedSeriesByKey);
        }
        return savedFilesByCluster;
    }

    private void writeConstraintsForContext(
            ConstraintContextSnapshot ctx,
            Path constraintsFile,
            Set<AreaKey> allAreas,
            Map<AreaKey, Map<String, TimeSeriesMatrix>> columnsIndexByArea,
            String outputDir,
            Map<AreaClusterKey, LinkedHashSet<String>> savedFilesByCluster,
            Map<ConstraintSeriesKey, String> savedSeriesByKey
    ) {
        Set<AreaKey> targetAreas = resolveTargetAreas(ctx.area(), allAreas);
        Set<String> allowedLower = toLowerCaseSet(ctx.parameterNames());

        for (AreaKey area : targetAreas) {
            Map<String, TimeSeriesMatrix> areaColumns = columnsIndexByArea.getOrDefault(area, Map.of());
            for (String paramName : allowedLower) {
                TimeSeriesMatrix singleColMatrix = areaColumns.get(paramName);
                if (singleColMatrix != null) {
                    String colName = singleColMatrix.columns().getFirst().name();
                    ConstraintSeriesKey key = new ConstraintSeriesKey(
                            constraintsFile,
                            area,
                            colName.toLowerCase(Locale.ROOT)
                    );

                    String savedFile = savedSeriesByKey.computeIfAbsent(key, ignoredKey -> {
                        try {
                            byte[] bytes = nasFileService.getWriter().writeToByteArray(singleColMatrix);
                            return nasFileService.saveMatrixBytesToNas(bytes, colName + ".csv", outputDir);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });

                    AreaClusterKey clusterKey = new AreaClusterKey(area, ctx.storageName());
                    savedFilesByCluster.computeIfAbsent(clusterKey, ignored -> new LinkedHashSet<>())
                            .add(savedFile);
                }
            }
        }
    }

    private record ConstraintContextSnapshot(String area, Set<String> parameterNames, String storageName) {
    }

    private record ConstraintSeriesKey(Path constraintsFile, AreaKey area, String columnName) {
    }

    private Set<AreaKey> resolveTargetAreas(String contextArea, Set<AreaKey> allAreas) {
        if (isOthers(contextArea)) {
            return allAreas;
        }
        return AreaNaming.trimName(contextArea) == null ? Set.of() : Set.of(AreaKey.of(contextArea));
    }

    private Set<String> toLowerCaseSet(Set<String> values) {
        return Optional.ofNullable(values)
                .orElse(Set.of())
                .stream()
                .map(name -> name.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    private Map<AreaKey, Map<String, TimeSeriesMatrix>> indexMatrixColumnsByArea(
            TimeSeriesMatrix matrix,
            Set<AreaKey> allAreas
    ) {
        Map<AreaKey, Map<String, TimeSeriesMatrix>> index = new HashMap<>();
        allAreas.forEach(area -> index.put(area, new HashMap<>()));

        for (var column : matrix.columns()) {
            String clusterName = column.name() != null ? column.name().trim() : "";
            if (!clusterName.isEmpty()) {
                String lower = clusterName.toLowerCase(Locale.ROOT);
                findAreaBySuffix(clusterName, allAreas).ifPresent(area -> index.get(area).putIfAbsent(
                        lower,
                        new TimeSeriesMatrix(List.of(new TimeSeriesMatrixColumn(clusterName, column.values())))
                ));
            }
        }

        return index;
    }

    private Optional<AreaKey> findAreaBySuffix(String columnName, Set<AreaKey> areas) {
        String columnKey = columnName.toUpperCase(Locale.ROOT);
        return areas.stream()
                .filter(area -> columnKey.endsWith("_" + area.value()))
                .max(Comparator.comparingInt(area -> area.value().length()));
    }


    private Path buildStsConstraintsBasePath() {
        return Path.of(antaresDataManagerProperties.getNasDirectory())
                .resolve(antaresDataManagerProperties.getTrajectoryFilePath())
                .resolve(antaresDataManagerProperties.getStsDirectory());
    }


    @Override
    public List<String> createMatrixStsTsFiles(StStorageEntity stsEntity, String horizon) {
        List<String> savedFiles = new ArrayList<>();
        Map<Path, SeriesFileJob> seriesJobs = new LinkedHashMap<>();
        addSeriesJobs(stsEntity, savedFiles, seriesJobs);
        generateSeriesFiles(seriesJobs, horizon);
        return savedFiles;
    }

    private void addSeriesJobs(StStorageEntity stsEntity, List<String> savedFiles,
                               Map<Path, SeriesFileJob> seriesJobs) {
        if (stsEntity == null || stsEntity.getTsPath() == null || stsEntity.getTsPath().isBlank()) {
            return;
        }
        Path tsDir = Path.of(stsEntity.getTsPath()).normalize();
        TrajectoryType trajectoryType = resolveTrajectoryType(stsEntity);
        String meKey = trajectoryType == TrajectoryType.STS_ME
                ? meSeriesColumn(stsEntity.getArea(), stsEntity.getName()) : "";
        List<Path> inputPaths = new ArrayList<>();
        for (StsTsFile required : StsTsFile.requiredFiles(trajectoryType)) {
            Path file = resolveSeriesFile(tsDir, required, true);
            if (file != null) inputPaths.add(file);
        }
        if (trajectoryType == TrajectoryType.STS) {
            for (StsTsFile optional : StsTsFile.optionalFiles()) {
                Path file = resolveSeriesFile(tsDir, optional, false);
                if (file != null) inputPaths.add(file);
            }
        }
        for (Path inputPath : inputPaths) {
            SeriesFileJob job = seriesJobs.computeIfAbsent(inputPath,
                    path -> new SeriesFileJob(path, stsEntity.getGroupe(), trajectoryType, new ArrayList<>()));
            job.targets().add(new SeriesTarget(meKey, savedFiles));
        }
    }

    private Path resolveSeriesFile(Path directory, StsTsFile file, boolean required) {
        if (!Files.isDirectory(directory)) {
            return required ? file.resolve(directory) : null;
        }
        List<Path> matches;
        try (var paths = Files.list(directory)) {
            matches = paths.filter(path -> path.getFileName().toString().equalsIgnoreCase(file.fileName())).toList();
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_STS_LIST_SERIES_FILES_FAILED)
                    .cause(e)
                    .build();
        }
        if (matches.size() > 1 || (matches.size() == 1 && !Files.isRegularFile(matches.getFirst()))) {
            throw BusinessException.builder()
                    .message(required ? ERROR_STS_INVALID_OR_AMBIGUOUS_REQUIRED_SERIES_FILE : ERROR_STS_INVALID_OR_AMBIGUOUS_OPTIONAL_SERIES_FILE)
                    .errorMessageArguments(List.of(file.fileName(), directory.toString()))
                    .httpStatus(HttpStatus.BAD_REQUEST).build();
        }
        if (!matches.isEmpty()) return matches.getFirst();
        return required ? file.resolve(directory) : null;
    }

    private record SeriesTarget(String meKey, List<String> savedFiles) {}

    private record SeriesFileJob(Path path, String group, TrajectoryType type, List<SeriesTarget> targets) {}

    /**
     * Reads, serializes and saves each shared series only once per assembly.
     * Workers use file-job metadata rather than Hibernate entities and retain at most four input matrices.
     */
    private void generateSeriesFiles(Map<Path, SeriesFileJob> jobs, String horizon) {
        if (jobs.isEmpty()) {
            return;
        }
        for (Path path : jobs.keySet()) {
            if (!Files.exists(path)) {
                throw BusinessException.builder()
                        .message(ERROR_STS_REQUIRED_SERIES_FILE_NOT_FOUND)
                        .errorMessageArguments(List.of(path.toString()))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
        }
        String outputDir = antaresDataManagerProperties.getStsTsOutputDirectory();
        try (var executor = Executors.newFixedThreadPool(Math.min(MAX_CONCURRENT_SERIES_FILES, jobs.size()))) {
            List<Future<Map<String, String>>> futures = new ArrayList<>();
            for (SeriesFileJob job : jobs.values()) {
                futures.add(executor.submit(() -> generateSeriesFile(job, horizon, outputDir)));
            }
            int index = 0;
            try {
                // Apply results on the caller thread in required-file order.
                for (SeriesFileJob job : jobs.values()) {
                    Map<String, String> savedByKey = futures.get(index++).get();
                    for (SeriesTarget target : job.targets()) {
                        String savedFile = savedByKey.get(target.meKey());
                        if (savedFile != null) {
                            target.savedFiles().add(savedFile);
                        }
                    }
                }
            } catch (InterruptedException e) {
                futures.forEach(future -> future.cancel(true));
                Thread.currentThread().interrupt();
                throw TechnicalException.builder()
                        .message(ERROR_STS_GENERATE_SERIES_INTERRUPTED)
                        .cause(e)
                        .build();
            } catch (ExecutionException e) {
                futures.forEach(future -> future.cancel(true));
                if (e.getCause() instanceof RuntimeException cause) {
                    throw cause;
                }
                if (e.getCause() instanceof Error cause) {
                    throw cause;
                }
                throw TechnicalException.builder()
                        .message(ERROR_STS_GENERATE_SERIES_FAILED)
                        .cause(e.getCause())
                        .build();
            }
        }
    }

    private Map<String, String> generateSeriesFile(SeriesFileJob job, String horizon, String outputDir) {
        Set<String> selectedColumns = job.type() == TrajectoryType.STS_ME
                ? job.targets().stream().map(SeriesTarget::meKey).collect(Collectors.toSet())
                : null;
        TimeSeriesMatrix matrix = getRequiredSeriesMatrix(job.path(), horizon, job.group(), job.type(), selectedColumns);
        if (job.type() != TrajectoryType.STS_ME) {
            return Map.of("", saveSeriesMatrix(job.path(), matrix, outputDir));
        }
        Map<String, TimeSeriesMatrixColumn> columnsByKey = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (matrix != null && matrix.columns() != null) {
            for (TimeSeriesMatrixColumn column : matrix.columns()) {
                if (column.name() != null) {
                    columnsByKey.putIfAbsent(column.name().trim(), column);
                }
            }
        }
        Map<String, String> savedByKey = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (SeriesTarget target : job.targets()) {
            TimeSeriesMatrixColumn column = columnsByKey.get(target.meKey());
            if (column != null) {
                savedByKey.computeIfAbsent(target.meKey(), key ->
                        saveSeriesMatrix(job.path(), new TimeSeriesMatrix(List.of(column)), outputDir));
            }
        }
        return savedByKey;
    }

    private TrajectoryType resolveTrajectoryType(StStorageEntity stsEntity) {
        if (stsEntity.getTrajectory() != null && stsEntity.getTrajectory().getType() != null)
                return TrajectoryType.valueOf(stsEntity.getTrajectory().getType());
        return TrajectoryType.STS;
    }

    private String saveSeriesMatrix(
            Path inputPath,
            TimeSeriesMatrix matrix,
            String outputDir
    ) {
        try {
            byte[] bytes = nasFileService.getWriter().writeToByteArray(matrix);
            String baseName = inputPath.getFileName().toString();
            return nasFileService.saveMatrixBytesToNas(bytes, baseName, outputDir);
        } catch (UncheckedIOException e) {
            throw BusinessException.builder()
                    .message(e.getCause().getMessage())
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        } catch (IOException e) {
            throw BusinessException.builder()
                    .message(e.getMessage())
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private TimeSeriesMatrix getRequiredSeriesMatrix(
            Path inputPath,
            String horizon,
            String groupe,
            TrajectoryType trajectoryType,
            Set<String> selectedColumns
    ) {
        try {
            if (selectedColumns != null && inputPath.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
                return timeSeriesReader.readSelectedColumnsFromXlsx(inputPath, horizon, selectedColumns);
            }
            return nasFileService.readMatrix(inputPath, horizon, trajectoryType.name(), groupe);
        } catch (BusinessException e) {
            String seriesPath = extractSeriesDisplayPath(inputPath);
            throw BusinessException.builder()
                    .message(ERROR_STS_SERIES_DETAIL)
                    .errorMessageArguments(List.of(e.getMessage(), seriesPath, groupe))
                    .httpStatus(e.getHttpStatus())
                    .build();
        } catch (Exception e) {
            throw BusinessException.builder()
                    .message(e.getMessage())
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private static String extractSeriesDisplayPath(Path inputPath) {
        String dir = inputPath.getParent().toString().replace("\\", "/");
        int idx = dir.toLowerCase().indexOf("/series/");
        return idx >= 0 ? dir.substring(idx + "/series/".length()) : dir;
    }

    public record StorageConstraintsContext(
            StStorageEntity storage,
            Path file,
            Set<String> parameterNames,
            String area
    ) {}

    /**
     * Builds the list of {@link StorageConstraintsContext} for the selected STS storage entities
     * that have constraints enabled, a valid constraints file, and non-empty parameter names.
     * Takes only the selected storages. Ex: specific FR Battery + OTHERS Battery with FR -> OTHERS FR lines are skipped.
     */
    private List<StorageConstraintsContext> buildStorageConstraintsContext(List<StStorageEntity> storages) {
        Path basePath = buildStsConstraintsBasePath();

        return storages.stream()
                .filter(s -> Boolean.TRUE.equals(s.getConstraintsFlag()))
                .filter(s -> s.getConstraintsPath() != null)
                .filter(StsPropertiesAssemblerServiceImpl::hasClusterIdentity)
                .map(storage -> {
                    Path file = basePath.resolve(storage.getConstraintsPath()).normalize();
                    Set<String> params = Optional.ofNullable(storage.getParameters())
                            .orElse(List.of())
                            .stream()
                            .map(StConstraintsParameterEntity::getName)
                            .filter(Objects::nonNull)
                            .collect(Collectors.toSet());
                    return new StorageConstraintsContext(storage, file, params, storage.getTrajectory().getArea());
                })
                .filter(ctx -> {
                    if (!Files.exists(ctx.file())) {
                        log.warn("Constraints file not found, skipping: {}", ctx.file());
                        return false;
                    }
                    return true;
                })
                .filter(ctx -> !ctx.parameterNames().isEmpty())
                .toList();
    }
    private Map<String, StsConstraintParameterDTO> mapConstraintParametersFromContext(
            StorageConstraintsContext ctx,
            Set<AreaKey> allAreas
    ) {
        List<StConstraintsParameterEntity> params = ctx.storage().getParameters();
        if (params == null || params.isEmpty()) return Collections.emptyMap();

        Set<AreaKey> targetAreas = resolveTargetAreas(ctx.area(), allAreas);

        Map<String, StsConstraintParameterDTO> result = new LinkedHashMap<>();

        for (StConstraintsParameterEntity param : params) {
            String name = param.getName();
            String zone = param.getZone();
            if (name != null && AreaNaming.trimName(zone) != null && targetAreas.contains(AreaKey.of(zone))) {
                List<List<Integer>> hours = null;
                if (param.getHours() != null && !param.getHours().isEmpty()) {
                    hours = expandHoursPerOccurrence(param);
                }

                result.put(name, StsConstraintParameterDTO.builder()
                        .variable(param.getVariable())
                        .operator(param.getOperator())
                        .enabled(String.valueOf(param.getEnabled()))
                        .hours(hours)
                        .build());
            }
        }

        return result;
    }
    private List<List<Integer>> expandHoursPerOccurrence(StConstraintsParameterEntity param) {
        Map<Integer, List<Integer>> byOccurrence = new LinkedHashMap<>();

        for (var hour : param.getHours()) {
            if (hour.getOccurrence() == null || hour.getStartHour() == null || hour.getEndHour() == null) {
                throw BusinessException.builder()
                        .message(ERROR_STS_CONSTRAINT_INVALID_HOURS_NOT_SET)
                        .errorMessageArguments(List.of(param.getName()))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            if (hour.getStartHour() > hour.getEndHour()) {
                throw BusinessException.builder()
                        .message(ERROR_STS_CONSTRAINT_START_AFTER_END)
                        .errorMessageArguments(List.of(param.getName()))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }

            byOccurrence.computeIfAbsent(hour.getOccurrence(), key -> new ArrayList<>())
                    .addAll(IntStream.rangeClosed(hour.getStartHour(), hour.getEndHour()).boxed().toList());
        }

        int maxOccurrence = byOccurrence.keySet().stream().max(Integer::compareTo).orElse(0);
        List<List<Integer>> expanded = new ArrayList<>(maxOccurrence);
        for (int occurrence = 1; occurrence <= maxOccurrence; occurrence++) {
            expanded.add(byOccurrence.getOrDefault(occurrence, List.of()));
        }
        return expanded;
    }


}
