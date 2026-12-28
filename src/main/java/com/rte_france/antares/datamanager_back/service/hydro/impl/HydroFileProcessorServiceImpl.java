package com.rte_france.antares.datamanager_back.service.hydro.impl;

import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.dto.HydroSeriesType;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.*;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.common.impl.TrajectoryServiceImpl;
import com.rte_france.antares.datamanager_back.service.hydro.*;
import com.rte_france.antares.datamanager_back.service.res.*;
import com.rte_france.antares.datamanager_back.util.Utils;
import com.rte_france.antares.datamanager_back.util.DecimalUtils;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.ExcelCommonValidator;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.HydroAllocationColumns;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.HydroParameterColumns;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static com.rte_france.antares.datamanager_back.util.AreaNaming.isOthers;
import static com.rte_france.antares.datamanager_back.util.DecimalUtils.parseDecimal;
import static com.rte_france.antares.datamanager_back.util.Utils.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class HydroFileProcessorServiceImpl implements HydroFileProcessorService {
    private static final String ERROR_MISSING_FILES_IN_TRAJECTORY = "Missing files in {0} trajectory";
    private static final String ERROR_COULD_NOT_PROCESS_TRAJECTORY = "Could not process {0} trajectory";
    private static final String ERROR_MISSING_MAXPOWER_FILE_WITH_HORIZON = "Missing maxpower file (maxpower_{1}) in {0} trajectory {1}";
    private static final String ERROR_INVALID_TRAJECTORY_PATH_FOR_MAXPOWER = "Invalid trajectory path for maxpower";
    private static final String ERROR_INVALID_TRAJECTORY_PATH = "Invalid trajectory path {0}";
    private static final String ERROR_MISSING_TECHNICAL_PARAMETERS_FILE = "Missing {0} file in {1} trajectory {2}";
    private static final String ERROR_MISSING_FOLDER_IN_TRAJECTORY = "Missing folder {0} in {1} trajectory {2}";
    private static final String ERROR_FOLDER_PATH_OUT_OF_TRAJECTORY_DIRECTORY = "Path for folder {0} is out of trajectory directory in {1} trajectory {2}";
    private static final String ERROR_MISSING_MAXPOWER_FILE_IN_TRAJECTORY = "Missing maxpower file in {0} trajectory";
    private static final String ERROR_PSP_VIRTUAL_MAXPOWER_INVALID_COLUMN = "Invalid column {0} in PSP_Virtual maxpower trajectory {1}. Expected columns like <AREA>_generating or <AREA>_pumping";
    private static final String ERROR_FILE_PATH_NOT_VALID = "{0} file path is not valid";
    private static final String ERROR_TRAJECTORY_VALUE_MUST_BE = "{0} in the {1} trajectory {2} must be {3}";
    private static final String ERROR_TRAJECTORY_VALUE_BETWEEN_1_AND_12 = "{0} value must be between 1 and 12 in {1} trajectory {2}";
    private static final String ERROR_MISSING_MOD_FILES_FOR_AREAS = "Missing mod files for areas {0} in {1} trajectory {2}";
    private static final String ERROR_MISSING_MOD_AREAS_IN_MAXPOWER = "Missing mod areas {0} in maxpower file in {1} trajectory {2}";

    private final TrajectoryRepository trajectoryRepository;
    private final TrajectoryServiceImpl trajectoryService;
    private final AreaRepository areaRepository;
    private final HydroCoherenceCheckService hydroCoherenceCheckService;

    protected static final String HYDRO_SERIES_PREFIX_MAX_POWER = "maxpower_";
    protected static final String HYDRO_SERIES_INFLOWS = "inflows";
    protected static final String HYDRO_SERIES_INFLOWS_ROR = "ror";
    protected static final String HYDRO_SERIES_INFLOWS_MOD = "mod";
    protected static final String HYDRO_SERIES_MINGEN = "mingen";
    protected static final String HYDRO_SERIES_RESERVOIR_LEVELS = "reservoir_levels";
    public record SeriesConfig(HydroSeriesType type, List<String> prefixes) {}
    protected static final Map<String, SeriesConfig> REQUIRED_SERIES = Map.of(
            HYDRO_SERIES_INFLOWS,
            new SeriesConfig(HydroSeriesType.INFLOWS, List.of(HYDRO_SERIES_INFLOWS_ROR, HYDRO_SERIES_INFLOWS_MOD)),

            HYDRO_SERIES_MINGEN,
            new SeriesConfig(HydroSeriesType.MINGEN, List.of(HYDRO_SERIES_MINGEN)),

            HYDRO_SERIES_RESERVOIR_LEVELS,
            new SeriesConfig(HydroSeriesType.RESERVOIR_LEVELS, List.of(HYDRO_SERIES_RESERVOIR_LEVELS))
    );

    public static final  TrajectoryType[] HYDRO_TYPES = {TrajectoryType.HYDRO_ALLOCATION, TrajectoryType.HYDRO_PARAMETERS};
    protected static final String HYDRO_TECHNICAL_PREFIX_ALLOCATION = "hydroAllocation_";

    protected static final String HYDRO_TECHNICAL_PREFIX_PARAMETERS = "hydroParameters_";

    public record TechnicalParametersProcessingContext(
            Path filePath,
            String trajectoryToUse,
            String horizon,
            String areaParam,
            List<String> studyAreas,
            TrajectoryType trajectoryType,
            TrajectoryType parentTrajectoryType,
            Integer studyId
    ) {}

    @Override
    public TrajectoryEntity processHydroSeriesFile(
            TrajectoryType trajectoryType,
            String trajectoryToUse,
            String horizon,
            Integer studyId,
            String areaParam,
            boolean isCivilYear
    ) throws IOException {

        Path directoryPath = trajectoryService.normalizeAndValidateDirectory(trajectoryType, areaParam, null);
        Path trajectoryFilePath = validateAndResolveTrajectoryPath(directoryPath, trajectoryToUse);

        TrajectoryEntity trajectory = trajectoryService.buildDirectoryTrajectory(
                trajectoryType.name(),
                trajectoryToUse,
                trajectoryFilePath,
                horizon,
                areaParam,
                null
        );

        List<String> studyAreas = loadStudyAreas(studyId);
        List<HydroSeriesEntity> entities = new ArrayList<>();
        List<String> filesNameFinal = new ArrayList<>();

        boolean isPsp = HydroTypeHelper.isPsp(trajectoryType);
        var areaList = isOthers(areaParam) ? studyAreas : List.of(areaParam);
        var hasOnlyRorFile = true;
        List<String> missingModAreas = new ArrayList<>();

        for (var area : areaList) {
            var filesName = processRequiredSeries(trajectoryFilePath, horizon, area, studyAreas, isPsp);
            boolean isRorOnly = checkHydroFileConsistency(filesName, area, missingModAreas);
            if (isRorOnly) {
                filesName.stream()
                        .filter(f -> startsWithIgnoreCase(f, HYDRO_SERIES_INFLOWS_ROR + '_'))
                        .forEach(filesNameFinal::add);
            } else {
                hasOnlyRorFile = false;
                filesNameFinal.addAll(filesName);
            }
        }

        String maxPowerFileName = null;
        if (!hasOnlyRorFile) {
            validateModAreas(missingModAreas, trajectoryToUse, isPsp);
            List<String> areasInHydroSeriesModFiles = filesNameFinal.stream()
                    .filter(file -> startsWithIgnoreCase(file, HYDRO_SERIES_INFLOWS_MOD))
                    .map(s -> s.split("_")[1])
                    .toList();
            maxPowerFileName = processMaxPowerFile(trajectoryType, trajectoryFilePath, trajectoryToUse, horizon, areaParam, areasInHydroSeriesModFiles, studyAreas);
            if (studyId != null) {
                hydroCoherenceCheckService.checkHydroSeriesTrajectoriesConsistency(studyId, areasInHydroSeriesModFiles, areaParam, trajectoryType.name());
            }
        }

        if (filesNameFinal.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(HydroTypeHelper.getSeriesLabel(isPsp)))
                    .message(ERROR_MISSING_FILES_IN_TRAJECTORY)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        filesNameFinal.stream().map(this::buildHydroSeriesEntity).forEach(entities::add);
        if (maxPowerFileName != null) {
            entities.add(buildHydroSeriesEntity(maxPowerFileName));
        }

        trajectory.setHydroSeriesEntities(entities);
        entities.forEach(entity -> entity.setTrajectory(trajectory));
        return trajectoryRepository.save(trajectory);
    }

    @Override
    public TrajectoryEntity processHydroTechnicalParametersFile(
            TrajectoryType trajectoryType,
            String trajectoryToUse,
            String horizon,
            Integer studyId,
            String areaParam,
            boolean isCivilYear
    ) throws IOException {

        Path directoryPath = trajectoryService.normalizeAndValidateDirectory(trajectoryType, areaParam, null);
        Path trajectoryFilePath = validateAndResolveTrajectoryPath(directoryPath, trajectoryToUse);

        TrajectoryEntity trajectory = trajectoryService.buildDirectoryTrajectory(
                trajectoryType.name(),
                trajectoryToUse,
                trajectoryFilePath,
                horizon,
                areaParam,
                null
        );

        boolean isPsp = HydroTypeHelper.isPsp(trajectoryType);
        Map<TrajectoryType, Path> pathFiles = findHydroFiles(trajectoryFilePath, isPsp);

        List<HydroAllocationEntity> allocationEntities;
        List<HydroParametersEntity> parametersEntities;

        List<String> studyAreas = loadStudyAreas(studyId);
        for (var type : HYDRO_TYPES) {
            var ctx = new TechnicalParametersProcessingContext(
                    pathFiles.get(type), trajectoryToUse, horizon, areaParam,
                    studyAreas, type, trajectoryType, studyId
            );
            var result = processTechnicalParametersFile(ctx);
            switch (result) {
                case HydroAllocationRowProcessingResult allocation -> {
                    allocationEntities = allocation.entities();
                    allocationEntities.forEach(entity -> entity.setTrajectory(trajectory));
                    trajectory.setHydroAllocationEntities(allocationEntities);
                }
                case HydroParametersRowProcessingResult parameters -> {
                    parametersEntities = parameters.entities();
                    parametersEntities.forEach(entity -> entity.setTrajectory(trajectory));
                    trajectory.setHydroParametersEntities(parametersEntities);
                }
                case null ->
                        throw BusinessException.builder()
                                .errorMessageArguments(List.of(HydroTypeHelper.getTechnicalParametersLabel(isPsp)))
                                .message(ERROR_COULD_NOT_PROCESS_TRAJECTORY)
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build();
            }
        }
        return trajectoryRepository.save(trajectory);
    }

    private String processMaxPowerFile(
            TrajectoryType trajectoryType,
            Path trajectoryFilePath,
            String trajectoryToUse,
            String horizon,
            String areaParam,
            List<String> areasInHydroSeriesModFiles,
            List<String> studyAreas
    ) throws IOException {

        boolean isPsp = HydroTypeHelper.isPsp(trajectoryType);
        Path fileMaxPowerPath = findMaxPowerFile(trajectoryFilePath, isPsp);

        validateMaxPowerFile(trajectoryType, fileMaxPowerPath, trajectoryToUse, horizon, areaParam, studyAreas, areasInHydroSeriesModFiles);
        return fileMaxPowerPath.getFileName().toString();
    }

    private Path findMaxPowerFile(Path trajectoryFilePath, boolean isPsp) throws BusinessException {
        String trajectoryToUse = trajectoryFilePath.getFileName().toString();
        try (Stream<Path> stream = Files.list(trajectoryFilePath)) {
            List<Path> files = stream
                .filter(p -> startsWithIgnoreCase(p.getFileName().toString(), HYDRO_SERIES_PREFIX_MAX_POWER + trajectoryToUse))
                .toList();

            if (files.isEmpty()) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(HydroTypeHelper.getSeriesLabel(isPsp), trajectoryToUse))
                        .message(ERROR_MISSING_MAXPOWER_FILE_WITH_HORIZON)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            return files.getFirst();
        } catch (IOException e) {
            throw BusinessException.builder()
                    .message(ERROR_INVALID_TRAJECTORY_PATH_FOR_MAXPOWER)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private Map<TrajectoryType, Path> findHydroFiles(Path trajectoryFilePath, boolean isPsp) throws BusinessException {
        Map<TrajectoryType, Path> result = new EnumMap<>(TrajectoryType.class);

        try (Stream<Path> stream = Files.list(trajectoryFilePath)) {
            List<Path> allFiles = stream.toList();

            for (var type : HYDRO_TYPES) {
                String prefix = type == TrajectoryType.HYDRO_ALLOCATION
                        ? HYDRO_TECHNICAL_PREFIX_ALLOCATION
                        : HYDRO_TECHNICAL_PREFIX_PARAMETERS;

                String expectedPrefix = prefix + trajectoryFilePath.getFileName().toString();
                Path match = allFiles.stream()
                        .filter(p -> startsWithIgnoreCase(p.getFileName().toString(), expectedPrefix))
                        .findFirst()
                        .orElse(null);

                result.put(type, match);
            }

        } catch (IOException e) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryFilePath.toString()))
                    .message(ERROR_INVALID_TRAJECTORY_PATH)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        for (var type : HYDRO_TYPES) {
            if (result.get(type) == null) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(technicalParametersFileLabel(type), HydroTypeHelper.getTechnicalParametersLabel(isPsp), trajectoryFilePath.getFileName().toString()))
                        .message(ERROR_MISSING_TECHNICAL_PARAMETERS_FILE)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
        }

        return result;
    }

    private static String technicalParametersFileLabel(TrajectoryType type) {
        return type == TrajectoryType.HYDRO_ALLOCATION ? "hydroAllocation" : "hydroParameters";
    }

    private List<String> processRequiredSeries(
            Path trajectoryFilePath,
            String horizon,
            String areaParam,
            List<String> studyAreas,
            boolean isPsp
    ) throws IOException, BusinessException {

        Path realTrajectoryFilePath = trajectoryFilePath.toRealPath();
        List<String> filesName = new ArrayList<>(List.of());

        for (var entry : REQUIRED_SERIES.entrySet()) {
            String directory = entry.getKey();
            SeriesConfig config = entry.getValue();

            Path seriesDirectoryPath = trajectoryFilePath.resolve(directory).normalize();
            if (!Files.isDirectory(seriesDirectoryPath)) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(directory, HydroTypeHelper.getSeriesLabel(isPsp), trajectoryFilePath.getFileName().toString()))
                        .message(ERROR_MISSING_FOLDER_IN_TRAJECTORY)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            Path realSeriesDirectoryPath = seriesDirectoryPath.toRealPath();

            if (!isPathWithinDirectory(realTrajectoryFilePath, realSeriesDirectoryPath)) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(directory, HydroTypeHelper.getSeriesLabel(isPsp), trajectoryFilePath.getFileName().toString()))
                        .message(ERROR_FOLDER_PATH_OUT_OF_TRAJECTORY_DIRECTORY)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }

            List<Path> pathFiles = findSeriesFiles(realSeriesDirectoryPath, horizon, areaParam, config, studyAreas);
            if (pathFiles.isEmpty()) {
                continue;
            }

            List<String> filesNameString = pathFiles.stream()
                    .map(f -> f.getFileName().toString())
                    .toList();
            filesName.addAll(filesNameString);
        }
        return filesName;
    }

    private boolean checkHydroFileConsistency(List<String> filesName, String area, List<String> missingModAreas) {
        boolean hasMingen = filesName.stream().anyMatch(f -> startsWithIgnoreCase(f, HYDRO_SERIES_MINGEN + '_' + area));
        boolean hasReservoirLevels = filesName.stream().anyMatch(f -> startsWithIgnoreCase(f, HYDRO_SERIES_RESERVOIR_LEVELS + '_' + area));
        boolean hasMod = filesName.stream().anyMatch(f -> startsWithIgnoreCase(f, HYDRO_SERIES_INFLOWS_MOD + '_' + area));

        if ((hasMingen || hasReservoirLevels) && !hasMod) {
            missingModAreas.add(area);
        }

        // true = only ror.
        // mod is valid on its own, so any mod, mingen or reservoir_levels file needs the maxpower checks
        return !hasMod && !hasMingen && !hasReservoirLevels;
    }

    private boolean isPathWithinDirectory(Path parentDirectoryRealPath, Path childRealPath) {
        return childRealPath.startsWith(parentDirectoryRealPath);
    }

    private List<Path> findSeriesFiles(
            Path realPath,
            String horizon,
            String areaParam,
            SeriesConfig config,
            List<String> studyAreas
    ) throws IOException {

        try (Stream<Path> stream = Files.walk(realPath, 1)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> isValidSeriesFile(p.getFileName().toString(), horizon, areaParam, config.prefixes(), studyAreas))
                    .sorted()
                    .toList();
        }
    }

    private boolean isValidSeriesFile(String name, String horizon, String areaParam, List<String> prefixes, List<String> studyAreas) {
        if (!name.matches("^[^_]+(?:_[^_]+){1,2}_\\d+-\\d+\\.csv$")) {
            return false;
        }

        String base = name.substring(0, name.length() - 4);
        String[] parts = base.split("_");

        String horizonFile = parts[parts.length - 1];
        String area = parts[parts.length - 2];
        String prefix = String.join("_", Arrays.copyOf(parts, parts.length - 2));

        boolean areaMatches = (areaParam != null && isOthers(areaParam))
                ? AreaNaming.containsArea(studyAreas, area)
                : AreaNaming.sameArea(areaParam, area);

        return prefixes.stream().anyMatch(p -> p.equalsIgnoreCase(prefix))
                && areaMatches
                && horizon.equals(horizonFile);
    }
    
    private String getFiletype(String fileName) {
        if (startsWithIgnoreCase(fileName, HYDRO_SERIES_INFLOWS_MOD) || startsWithIgnoreCase(fileName, HYDRO_SERIES_INFLOWS_ROR)) {
            return HydroSeriesType.INFLOWS.name();
        }
        if (startsWithIgnoreCase(fileName, HYDRO_SERIES_MINGEN)) {
            return HydroSeriesType.MINGEN.name();
        }
        if (startsWithIgnoreCase(fileName, HYDRO_SERIES_RESERVOIR_LEVELS)) {
            return HydroSeriesType.RESERVOIR_LEVELS.name();
        }
        return null;
    }

    private HydroSeriesEntity buildHydroSeriesEntity(String fileName) {
        HydroSeriesEntity entity = new HydroSeriesEntity();
        entity.setType(getFiletype(fileName));
        entity.setTsName(fileName);
        return entity;
    }

    public void validateMaxPowerFile(
            TrajectoryType trajectoryType,
            Path filePath,
            String trajectoryToUse,
            String horizon,
            String areaParam,
            List<String> studyAreas,
            List<String> areasInHydroSeriesModFiles
    ) throws IOException {

        // Validate that the file path is trusted and points to a regular file
        if (filePath == null || !Files.isRegularFile(filePath)) {
            boolean isPsp = HydroTypeHelper.isPsp(trajectoryType);
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(HydroTypeHelper.getSeriesLabel(isPsp)))
                    .message(ERROR_MISSING_MAXPOWER_FILE_IN_TRAJECTORY)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        // Normalize the path to avoid traversal or symlink tricks
        Path normalizedFile = filePath.toRealPath();

        try (InputStream is = Files.newInputStream(normalizedFile);
             Workbook workbook = WorkbookFactory.create(is)) {

            Sheet sheet = getRequiredSheet(workbook, horizon, trajectoryToUse, trajectoryType.name());
            Row header = getHeaderOrThrow(sheet, filePath, trajectoryType);
            List<String> headerAreas = new ArrayList<>();

            DataFormatter formatter = new DataFormatter();
            boolean isPsp = HydroTypeHelper.isPsp(trajectoryType);

            for (int i = 1; i < header.getLastCellNum(); i++) {
                Cell cell = header.getCell(i);
                String value = formatter.formatCellValue(cell).trim();

                if (value.isEmpty()) {
                    continue;
                }

                headerAreas.add(extractAreaFromMaxPowerColumn(value, isPsp, trajectoryToUse));
            }

            validateTrajectoryAreasPresence(studyAreas, headerAreas, trajectoryType, trajectoryToUse);
            if (areaParam != null) {
                List<String> modAreas = isOthers(areaParam) ? areasInHydroSeriesModFiles : List.of(areaParam);
                validateModAreasInMaxPower(modAreas, headerAreas, trajectoryToUse, isPsp);
            }
        }
    }

    private void validateModAreasInMaxPower(List<String> modAreas, List<String> headerAreas, String trajectoryToUse, boolean isPsp) {
        List<String> missingAreas = modAreas.stream()
                .filter(area -> !AreaNaming.containsArea(headerAreas, area))
                .toList();
        if (!missingAreas.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", missingAreas), HydroTypeHelper.getSeriesLabel(isPsp), trajectoryToUse))
                    .message(ERROR_MISSING_MOD_AREAS_IN_MAXPOWER)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private static final List<String> PSP_MAXPOWER_SUFFIXES = List.of("_GENERATING", "_PUMPING");

    private String extractAreaFromMaxPowerColumn(String value, boolean isPsp, String trajectoryToUse) {
        if (!isPsp) {
            return value;
        }

        String upper = value.toUpperCase(Locale.ROOT);
        String suffix = PSP_MAXPOWER_SUFFIXES.stream().filter(upper::endsWith).findFirst().orElse(null);
        boolean hasNoWhitespace = value.chars().noneMatch(Character::isWhitespace);
        boolean isValid = suffix != null && suffix.length() < upper.length() && hasNoWhitespace;

        if (!isValid) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(value, trajectoryToUse))
                    .message(ERROR_PSP_VIRTUAL_MAXPOWER_INVALID_COLUMN)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        return value.substring(0, value.length() - suffix.length());
    }

    public HydroTechnicalParametersRowProcessingResult processTechnicalParametersFile(
            TechnicalParametersProcessingContext ctx
    ) throws IOException {

        // Validate that the file path is trusted and points to a regular file
        if (ctx.filePath() == null || !Files.isRegularFile(ctx.filePath())) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(ctx.trajectoryType().name()))
                    .message(ERROR_FILE_PATH_NOT_VALID)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        // Normalize the path to avoid traversal or symlink tricks
        Path normalizedFile = ctx.filePath().toRealPath();
        var context = ResRowProcessingContext.builder().studyAreas(ctx.studyAreas()).areaParam(ctx.areaParam()).trajectoryToUse(ctx.trajectoryToUse()).trajectoryType(ctx.trajectoryType()).build();
        String[] requiredColumns = ctx.trajectoryType() == TrajectoryType.HYDRO_ALLOCATION ? HydroAllocationColumns.getAllColumnNames() : HydroParameterColumns.getAllColumnNames();
        boolean isPsp = HydroTypeHelper.isPsp(ctx.parentTrajectoryType());
        String label = getErrorMessageLabelFromType(ctx.trajectoryType().name());

        try (InputStream is = Files.newInputStream(normalizedFile);
             Workbook workbook = WorkbookFactory.create(is)) {

            Sheet sheet;
            try {
                sheet = getRequiredSheet(workbook, ctx.horizon(), ctx.trajectoryToUse(), ctx.trajectoryType().name());
                checkMissingColumns(sheet, requiredColumns, ctx.trajectoryToUse(), ctx.trajectoryType());
            } catch (BusinessException e) {
                throw applyPspLabel(e, label, isPsp);
            }

            HydroTechnicalParametersRowProcessingResult result = processRows(sheet, context, ctx);

            if (ctx.trajectoryType() != TrajectoryType.HYDRO_ALLOCATION) {
                try {
                    validateAreas(ctx.studyAreas(), ctx.areaParam(), result.fileAreas(), ctx.trajectoryToUse(), ctx.trajectoryType());
                } catch (BusinessException e) {
                    throw applyPspLabel(e, label, isPsp);
                }
            }

            return result;
        }
    }

    private static BusinessException applyPspLabel(BusinessException e, String label, boolean isPsp) {
        if (!isPsp) return e;

        String pspLabel = HydroTypeHelper.getFileLabel(label, true);
        List<String> args = new ArrayList<>(e.getErrorMessageArguments());
        args.replaceAll(arg -> label.equals(arg) ? pspLabel : arg);
        return BusinessException.builder()
                .message(e.getMessage())
                .errorMessageArguments(args)
                .httpStatus(e.getHttpStatus())
                .build();
    }

    private HydroTechnicalParametersRowProcessingResult processRows(
            Sheet sheet, ResRowProcessingContext context,
            TechnicalParametersProcessingContext ctx
    ) {
        HydroTechnicalParametersRowProcessingResult result = getHydroRowProcessingResult(ctx.trajectoryType());

        Iterator<Row> rows = sheet.rowIterator();
        rows.next(); // skip header

        List<Row> nonEmptyRows = new ArrayList<>();
        while (rows.hasNext()) {
            Row row = rows.next();
            if (!ExcelCommonValidator.isRowEmpty(row)) {
                String area = getStringCell(row, 0);

                if (!result.fileAreas().contains(area)) {
                    result.addArea(area);
                }

                nonEmptyRows.add(row);
            }
        }

        if (ctx.studyId() != null) {
            hydroCoherenceCheckService.checkHydroTPTrajectoriesConsistency(ctx.studyId(), result.fileAreas(), ctx.areaParam(), ctx.trajectoryToUse(), ctx.parentTrajectoryType().name());
        }

        boolean isPsp = HydroTypeHelper.isPsp(ctx.parentTrajectoryType());

        for (Row row : nonEmptyRows) {
            if (ctx.trajectoryType() == TrajectoryType.HYDRO_ALLOCATION) {
                processHydroAllocationRow(context, (HydroAllocationRowProcessingResult) result, row, isPsp);
            } else {
                processHydroParametersRow(context, (HydroParametersRowProcessingResult) result, row, isPsp);
            }
        }

        try {
            validateEmptyRows(nonEmptyRows.isEmpty(), ctx.trajectoryType(), context.getTrajectoryToUse());
        } catch (BusinessException e) {
            throw applyPspLabel(e, getErrorMessageLabelFromType(ctx.trajectoryType().name()), isPsp);
        }

        return result;
    }

    private void processHydroAllocationRow(
            ResRowProcessingContext context,
            HydroAllocationRowProcessingResult result,
            Row row,
            boolean isPsp
    ) {
        if (ExcelCommonValidator.isRowEmpty(row)) return;

        // Lecture des colonnes
        String area = getStringCell(row, 0);
        String load = getStringCell(row, 1);
        String allocation = getStringNumberCell(row, 2);

        if (!shouldProcessArea(context, area)) return;

        Object[] values = new Object[] { allocation };

        validateEmptyRequiredColumns(context, new String[]{HydroAllocationColumns.ALLOCATION.getDisplayName()}, true, isPsp, values);

        HydroAllocationEntity entity = HydroAllocationEntity.builder()
                .hydro(area)
                .load(load)
                .allocation(parseDecimal(allocation))
                .build();

        result.addEntity(entity);

        result.getChecksumBuilder()
                .append(area).append("|")
                .append(load).append("|")
                .append(allocation).append("|");
    }

    private void processHydroParametersRow(
            ResRowProcessingContext context,
            HydroParametersRowProcessingResult result,
            Row row,
            boolean isPsp
    ) {
        if (ExcelCommonValidator.isRowEmpty(row)) return;

        // Lecture des colonnes
        String area = getStringCell(row, 0);
        String interDailyBreakdown = getStringNumberCell(row, 1);
        String interDailyModulation = getStringNumberCell(row, 2);
        String interMonthlyBreakdown = getStringNumberCell(row, 3);
        String initializeReservoirDate = getStringNumberCell(row, 4);
        String pumpingEfficiency = getStringNumberCell(row, 5);
        Boolean reservoir = Utils.getBooleanCellOrNull(row,6);
        String reservoirCapacity = getStringNumberCell(row, 7);
        Boolean followLoad = Utils.getBooleanCellOrNull(row,8);
        Boolean useWater = Utils.getBooleanCellOrNull(row,9);

        if (!shouldProcessArea(context, area)) return;

        Object[] numericValues = new Object[] { interDailyBreakdown, interDailyModulation, interMonthlyBreakdown, pumpingEfficiency, reservoirCapacity };
        Object[] booleanValues = new Object[] { reservoir, followLoad, useWater };

        validateEmptyRequiredColumns(context, HydroParameterColumns.getNumericColumnNames(), true, isPsp, numericValues);
        validateEmptyRequiredColumns(context, HydroParameterColumns.getBooleanColumnNames(), false, isPsp, booleanValues);
        validateIntegerColumns(context, HydroParameterColumns.getIntegerColumnNames(), isPsp, initializeReservoirDate);
        validateInterval(context, isPsp, initializeReservoirDate);

        BigDecimal reservoirCapacityValue = parseDecimal(reservoirCapacity);

        HydroParametersEntity entity = HydroParametersEntity.builder()
                .node(area)
                .interDailyBreakdown(parseDecimal(interDailyBreakdown))
                .interDailyModulation(parseDecimal(interDailyModulation))
                .interMonthlyBreakdown(parseDecimal(interMonthlyBreakdown))
                .initializeReservoirDate(Integer.valueOf(initializeReservoirDate))
                .pumpingEfficiency(parseDecimal(pumpingEfficiency))
                .reservoir(reservoir)
                .reservoirCapacity(reservoirCapacityValue)
                .followLoad(followLoad)
                .useWater(useWater)
                .build();

        result.addEntity(entity);

        result.getChecksumBuilder()
                .append(area).append("|")
                .append(interDailyBreakdown).append("|")
                .append(interDailyModulation).append("|")
                .append(interMonthlyBreakdown).append("|")
                .append(initializeReservoirDate).append("|")
                .append(pumpingEfficiency).append("|")
                .append(reservoir).append("|")
                .append(followLoad).append("|")
                .append(useWater).append("|");                
    }

    public static boolean isInteger(String s) {
        if (s == null) return false;
        try {
            Integer.parseInt(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public static boolean isValueWithinInterval(String s) {
        if (s == null) return false;
        try {
            int number = Integer.parseInt(s);
            return number >= 1 && number <= 12;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private boolean isBooleanStringValue(String value) {
        if (value == null) {
            return false;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return "true".equals(normalized)
                || "false".equals(normalized);
    }

    public void validateEmptyRequiredColumns(
            ResRowProcessingContext context,
            String[] requiredColumns,
            boolean isNumeric,
            boolean isPsp,
            Object... values
    ) {
        Predicate<String> validator = isNumeric ? DecimalUtils::isDecimal : this::isBooleanStringValue;
        String columnsLabel = getColumnsLabel(context.getTrajectoryType(), isNumeric);
        String valuesLabel = isNumeric ? "filled and of numeric type" : "boolean values";
        validateColumns(context, requiredColumns, columnsLabel, validator, valuesLabel, isPsp, values);
    }

    private void validateIntegerColumns(ResRowProcessingContext context, String[] requiredColumns, boolean isPsp, Object... values) {
        String columnsLabel = String.join(", ", requiredColumns);
        validateColumns(context, requiredColumns, columnsLabel, HydroFileProcessorServiceImpl::isInteger, "an integer", isPsp, values);
    }

    private void validateColumns(ResRowProcessingContext context, String[] requiredColumns, String columnsLabel, Predicate<String> validator, String valuesLabel, boolean isPsp, Object... values) {
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < requiredColumns.length; i++) {
            if (isValueInvalid(values, i, validator)) missing.add(requiredColumns[i]);
        }
        if (!missing.isEmpty()) {
            String typeLabel = getTypeLabel(context.getTrajectoryType(), isPsp);
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(columnsLabel, typeLabel, context.getTrajectoryToUse(), valuesLabel))
                    .message(ERROR_TRAJECTORY_VALUE_MUST_BE)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private void validateInterval(ResRowProcessingContext context, boolean isPsp, String initializeReservoirDate) {
        if (!isValueWithinInterval(initializeReservoirDate)) {
            String typeLabel = getTypeLabel(context.getTrajectoryType(), isPsp);
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(HydroParameterColumns.INITIALIZE_RESERVOIR_DATE.getDisplayName(), typeLabel, context.getTrajectoryToUse()))
                    .message(ERROR_TRAJECTORY_VALUE_BETWEEN_1_AND_12)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private boolean isValueInvalid(Object[] values, int i, Predicate<String> validator) {
        if (i >= values.length || values[i] == null) return true;
        return switch (values[i]) {
            case String s -> !validator.test(s);
            default -> false;
        };
    }

    private String getColumnsLabel(TrajectoryType trajectoryType, boolean isNumeric) {
        if (trajectoryType == TrajectoryType.HYDRO_ALLOCATION) {
            return "Allocation column";
        }
        return isNumeric ? "Column(s) 2 to 4, 6 and 8" : "Column(s) 7, 9 and 10";
    }

    private String getTypeLabel(TrajectoryType trajectoryType, boolean isPsp) {
        return HydroTypeHelper.getFileLabel(getErrorMessageLabelFromType(trajectoryType.name()), isPsp);
    }

    private @NonNull HydroTechnicalParametersRowProcessingResult getHydroRowProcessingResult(TrajectoryType trajectoryType) {
        HydroTechnicalParametersRowProcessingResult result;
        if (TrajectoryType.HYDRO_ALLOCATION.equals(trajectoryType)) {
            result = new HydroAllocationRowProcessingResult(new ArrayList<>(),
                    new StringBuilder(),
                    new ArrayList<>());
        } else{
            result = new HydroParametersRowProcessingResult(
                    new ArrayList<>(),
                    new StringBuilder(),
                    new ArrayList<>());
        }
        return result;
    }

    public List<String> loadStudyAreas(Integer studyId) {
        return areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA.toString())
                .stream()
                .map(AreaEntity::getName)
                .toList();
    }

    private boolean shouldProcessArea(ResRowProcessingContext context, String area) {

        String areaParam = context.getAreaParam();

        // 1. Filtre par area
        if (areaParam != null) {

            // Cas normal : areaParam != OTHERS
            if (!isOthers(areaParam)
                    && !AreaNaming.sameArea(areaParam, area)) {
                return false;
            }

            // Cas OTHERS : area doit être dans studyAreas
            if (isOthers(areaParam)
                    && !AreaNaming.containsArea(context.getStudyAreas(), area)) {
                return false;
            }
        }
        
        return true;
    }
    
    /**
     * Rejects the import when areas with mingen or reservoir_levels files have no mod file.
     *
     * @param missingModAreas areas with mingen or reservoir_levels but no mod file; empty means nothing is missing
     * @param trajectoryToUse name of the hydro series trajectory, for the message
     * @param isPsp           true for a PSP_Virtual series trajectory, for the message label
     * @throws BusinessException (400) when {@code missingModAreas} is not empty
     */
    public void validateModAreas(List<String> missingModAreas, String trajectoryToUse, boolean isPsp) {
        if (!missingModAreas.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", missingModAreas), HydroTypeHelper.getSeriesLabel(isPsp), trajectoryToUse))
                    .message(ERROR_MISSING_MOD_FILES_FOR_AREAS)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }
}