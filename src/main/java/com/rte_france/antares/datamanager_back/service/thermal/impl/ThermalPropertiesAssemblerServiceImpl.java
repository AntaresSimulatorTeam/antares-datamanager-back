package com.rte_france.antares.datamanager_back.service.thermal.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaClusterKey;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.dto.*;
import com.rte_france.antares.datamanager_back.mapper.ThermalMeMapper;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.thermal.AreaClusterRefKey;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalParamModulationService;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalPropertiesAssemblerService;
import com.rte_france.antares.datamanager_back.util.ExecutionTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.rte_france.antares.datamanager_back.dto.TrajectoryType.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ThermalPropertiesAssemblerServiceImpl implements ThermalPropertiesAssemblerService {
    private static final String ERROR_THERMAL_ME_CREATE_MODULATION_ARROW_FILES = "Failed to create thermal ME modulation arrow files";
    private static final String ERROR_FAILED_TO_GENERATE_STUDY_ZERO_UNIT_COUNT = "Failed to generate study. unit count must not be zero for thermal cluster: {0} in trajectory: {1}";
    private static final String ERROR_CONFLICTING_THERMAL_FUELS = "Failed to generate study. Conflicting fuels for thermal cluster {0} in area {1}: {2}";

    private final ThermalParamModulationService thermalParamModulationService;

    private final ThermalCostAssembler thermalCostAssembler;

    private final AntaresDataManagerProperties antaresDataManagerProperties;

    private static final String TIMESTEP_HOURLY = "hourly";
    private static final String FILE_EXTENSION_XLSX = ".xlsx";

    /**
     * Builds thermal properties by {@code (area, cluster_ref)} from the given trajectories.
     * Uses {@code THERMAL_CAPACITY} rows (grouped by capacity.area + cluster_ref) and aggregates with
     * {@code THERMAL_PARAMETER} by cluster_ref
     *
     * @param study input study containing trajectories
     * @return map with {@link AreaClusterRefKey} as keys and {@link ThermalClusterGenerationDto} values
     * @throws NullPointerException     if {@code trajectories} is null
     * @throws IllegalArgumentException if a trajectory has an invalid {@link TrajectoryType}
     */
    @ExecutionTime("THERMAL")
    public Map<AreaClusterRefKey, ThermalClusterGenerationDto> assembleThermalForTrajectories(StudyEntity study) {
        if (study == null) {
            return Collections.emptyMap();
        }
        Set<TrajectoryEntity> trajectories = study.getTrajectories();
        Objects.requireNonNull(trajectories);

        Map<AreaClusterRefKey, ThermalClusterGenerationDto> thermalClusterGenerationOutput = new LinkedHashMap<>();

            var capacityTrajectories = trajectories.stream()
                    .filter(Objects::nonNull)
                    .filter(t -> THERMAL_CAPACITY.equals(TrajectoryType.valueOf(t.getType())))
                    .toList();

            var commonTrajectories = trajectories.stream()
                    .filter(Objects::nonNull)
                    .filter(t -> THERMAL_TECHNICAL_COMMON_PARAMETER.equals(TrajectoryType.valueOf(t.getType())))
                    .toList();
            var economicTrajectories = trajectories.stream()
                    .filter(Objects::nonNull)
                    .filter(t -> THERMAL_ECONOMIC_PARAMETER.equals(TrajectoryType.valueOf(t.getType())))
                    .toList();
            var economicCostTrajectories = trajectories.stream()
                    .filter(Objects::nonNull)
                    .filter(t -> THERMAL_ECONOMIC_COST_PARAMETER.equals(TrajectoryType.valueOf(t.getType())))
                    .toList();

            var specificTrajectories = trajectories.stream()
                    .filter(Objects::nonNull)
                    .filter(t -> THERMAL_TECHNICAL_SPECIFIC_PARAMETER.equals(TrajectoryType.valueOf(t.getType())))
                    .toList();

            // modulation param ts files ts
            List<String> splitCmAndMrParamModulationTsFiles = thermalParamModulationService.createMatrixParamModulationTsFiles(study);

            //clusterRef IP: name, NA, 1
            var capacitiesByAreaRef = extractThermalCapacitiesByAreaClusterRef(capacityTrajectories); //by  area_cluster_ref (area + cluster ref)
            //clusterRef common: name, namePEMMDB, null
            var commonsParamByClusterName = extractCommonParamsByClusterRef(commonTrajectories); // by cluster name

            for (var entry : capacitiesByAreaRef.entrySet()) {
                AreaClusterRefKey areaClusterRefKey = entry.getKey();
                ThermalClusterRef thermalClusterRef = areaClusterRefKey.thermalClusterRef();
                String capacityClusterName = thermalClusterRef != null ? thermalClusterRef.getName() : null;

                List<ThermalCommonParameterEntity> commonsForRef = capacityClusterName == null ? List.of() : commonsParamByClusterName.getOrDefault(capacityClusterName, List.of());
                //get list of specific param for the cluster ref : by matching name and technology is null
                List<ThermalSpecificParametersEntity> specificForRef = specificTrajectories.stream()
                        .flatMap(t -> Optional.ofNullable(t.getThermalSpecificParameters()).orElseGet(List::of).stream())
                        .filter(specific -> specific.getCluster() != null
                               && Objects.equals(specific.getCluster(), capacityClusterName)
                               && (specific.getArea() == null || specific.getArea().isBlank() || areaClusterRefKey.area().equals(AreaKey.of(specific.getArea())))
                        )
                .toList();

                List<ThermalClusterCapacityEntity> thermalCapacities = entry.getValue();

                var economicTrajectory = selectEconomicTrajectory(economicTrajectories, study, areaClusterRefKey,
                        THERMAL_ECONOMIC_PARAMETER);
                var economicCostTrajectory = selectEconomicTrajectory(economicCostTrajectories, study, areaClusterRefKey,
                        THERMAL_ECONOMIC_COST_PARAMETER);
                ThermalClusterGenerationDto thermalClusterGenerationDto = computeClusterProperties(study, areaClusterRefKey,
                        thermalCapacities, commonsForRef, specificForRef, economicTrajectory, economicCostTrajectory);

                List<String> modulationParamTsFiles = extractModulationParamTsFilesByAreaClusterRefKey(splitCmAndMrParamModulationTsFiles, areaClusterRefKey);
                thermalClusterGenerationDto.setParamModulationTsList(modulationParamTsFiles);

                thermalClusterGenerationOutput.put(areaClusterRefKey, thermalClusterGenerationDto);
            }

        return thermalClusterGenerationOutput;
    }

    private TrajectoryEntity selectEconomicTrajectory(List<TrajectoryEntity> trajectories, StudyEntity study,
                                                       AreaClusterRefKey key, TrajectoryType type) {
        if (trajectories.size() > 1) {
            var context = new ThermalCostCalculationContext(study.getName(), study.getHorizon(), key.area().value(),
                    key.thermalClusterRef() == null ? null : key.thermalClusterRef().getName(), null, null);
            throw context.invalid(null, "ambiguous " + type + " trajectory");
        }
        return trajectories.isEmpty() ? null : trajectories.getFirst();
    }

    @Override
    public Map<AreaClusterKey, ThermalMEClusterGenerationDto> assembleThermalMeProperties(TrajectoryEntity trajectoryEntity) {
        if (trajectoryEntity == null || trajectoryEntity.getThermalMeEntities() == null) {
            return Collections.emptyMap();
        }

        String trajectoryFileName = trajectoryEntity.getFileName();
        List<ThermalMeEntity> thermalMeEntities = trajectoryEntity.getThermalMeEntities();

        Path baseDirectory = Path.of(
                antaresDataManagerProperties.getNasDirectory(),
                antaresDataManagerProperties.getTrajectoryFilePath(),
                antaresDataManagerProperties.getThermalMeDirectory()
        );

        Map<AreaClusterKey, ThermalMEClusterGenerationDto> dtosByCluster = new LinkedHashMap<>();
        // Modulation files name their columns with the full cluster name
        Map<String, AreaClusterKey> clusterByModulationColumn = new HashMap<>();
        Map<Path, List<String>> modulationFilesToClusters = new LinkedHashMap<>();

        for (ThermalMeEntity entity : thermalMeEntities) {
            if (AreaNaming.trimName(entity.getNode()) == null || AreaNaming.trimName(entity.getClusterName()) == null) {
                log.warn("Thermal ME cluster skipped: blank node or cluster name (node={}, cluster={})", entity.getNode(), entity.getClusterName());
                continue;
            }
            AreaClusterKey clusterKey = AreaClusterKey.of(entity.getNode(), entity.getClusterName());
            dtosByCluster.put(clusterKey, ThermalMeMapper.mapToThermalMeGenerationDTO(entity));
            String modulationColumn = AreaNaming.clusterName(entity.getNode(), entity.getClusterName());
            clusterByModulationColumn.put(modulationColumn, clusterKey);

            buildThermalMeClusterDto(modulationFilesToClusters, entity, modulationColumn, trajectoryFileName, baseDirectory);
        }
        String horizon = extractHorizonYear(trajectoryEntity.getHorizon());
        try {
            for (Map.Entry<Path, List<String>> entry : modulationFilesToClusters.entrySet()) {
                Map<String, List<String>> clusterArrowFiles = thermalParamModulationService.createThermalMeModulationArrowFile(horizon, entry.getValue(), entry.getKey(), trajectoryFileName);
                clusterArrowFiles.forEach((column, arrowFiles) ->
                        addTsFiles(dtosByCluster.get(clusterByModulationColumn.get(column)), arrowFiles));
            }
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_THERMAL_ME_CREATE_MODULATION_ARROW_FILES)
                    .cause(e)
                    .build();
        }

        return dtosByCluster;
    }

    private static void addTsFiles(ThermalMEClusterGenerationDto dto, List<String> arrowFiles) {
        if (dto == null || arrowFiles == null || arrowFiles.isEmpty()) {
            return;
        }
        if (dto.getTsList() == null) {
            dto.setTsList(new ArrayList<>());
        }
        dto.getTsList().addAll(arrowFiles);
    }

    private Map<Path, List<String>> buildThermalMeClusterDto(
            Map<Path, List<String>> modulationFilesToClusters,
            ThermalMeEntity entity,
            String clusterName,
            String trajectoryFileName,
            Path baseDirectory
    ) {
        boolean isMarginalCostHourly = TIMESTEP_HOURLY.equalsIgnoreCase(entity.getMarginalCostTimestep());
        boolean isMarketBidCostHourly = TIMESTEP_HOURLY.equalsIgnoreCase(entity.getMarketBidCostTimestep());
        boolean isCapacityHourly = TIMESTEP_HOURLY.equalsIgnoreCase(entity.getCmTimestep());
        boolean isMinGenHourly = TIMESTEP_HOURLY.equalsIgnoreCase(entity.getMrTimestep());

        if (isMarginalCostHourly) {
            String folder = antaresDataManagerProperties.getThermalMeMarginalCostModulationDirectory();
            Path fullPath = resolveModulationFullPath(baseDirectory, folder, trajectoryFileName);
            if (fullPath != null) {
                modulationFilesToClusters.computeIfAbsent(fullPath, k -> new ArrayList<>()).add(clusterName);
            }
        }

        if (isMarketBidCostHourly) {
            String folder = antaresDataManagerProperties.getThermalMeMarketBidCostModulationDirectory();
            Path fullPath = resolveModulationFullPath(baseDirectory, folder, trajectoryFileName);
            if (fullPath != null) {
                modulationFilesToClusters.computeIfAbsent(fullPath, k -> new ArrayList<>()).add(clusterName);
            }
        }

        if (isCapacityHourly) {
            String folder = antaresDataManagerProperties.getThermalMeCapacityModulationDirectory();
            Path fullPath = resolveModulationFullPath(baseDirectory, folder, trajectoryFileName);
            if (fullPath != null) {
                modulationFilesToClusters.computeIfAbsent(fullPath, k -> new ArrayList<>()).add(clusterName);
            }
        }

        if (isMinGenHourly) {
            String folder = antaresDataManagerProperties.getThermalMeMustRunModulationDirectory();
            Path fullPath = resolveModulationFullPath(baseDirectory, folder, trajectoryFileName);
            if (fullPath != null) {
                modulationFilesToClusters.computeIfAbsent(fullPath, k -> new ArrayList<>()).add(clusterName);
            }
        }

        return modulationFilesToClusters;
    }

    private String extractHorizonYear(String horizon) {
        return horizon != null && horizon.contains("-") ? horizon.split("-")[1] : horizon;
    }

    /**
     * Vérifie l'existence du fichier dans le répertoire cible et renvoie son nom (ou null s'il n'existe pas).
     */
    private Path resolveModulationFullPath(Path baseDirectory, String folderName, String trajectoryFileName) {
        if (folderName == null || trajectoryFileName == null) {
            return null;
        }
        String expectedFileName = folderName + "_" + trajectoryFileName + FILE_EXTENSION_XLSX;
        Path fullPath = baseDirectory.resolve(folderName).resolve(expectedFileName);

        return Files.exists(fullPath) ? fullPath : null;
    }

    public static List<String> extractModulationParamTsFilesByAreaClusterRefKey(List<String> splitedTsFileNameList, AreaClusterRefKey areaClusterRefKey) {

        //example file name: MR_BP23_T2_2022_dsr_AFL_2026-2027_BE_Other Gas conventional old 2.csv.6401800f-8425-49d5-a42b-e89cb1e8a293.arrow
        //area : BE
        //cluster name: Other Gas conventional old 2
        String targetSegment = "_" + areaClusterRefKey.area().value() + "_" + (areaClusterRefKey.thermalClusterRef() != null ? areaClusterRefKey.thermalClusterRef().getName() : "null") + ".csv";
        String targetSegmentLower = targetSegment.toLowerCase();

        return splitedTsFileNameList.stream()
                .filter(fileName -> {
                    String fileNameLower = fileName.toLowerCase();
                    return fileNameLower.contains(targetSegmentLower);
                })
                .toList();
    }

    private static LinkedHashMap<String, List<ThermalCommonParameterEntity>> extractCommonParamsByClusterRef(List<TrajectoryEntity> parameterTrajectories) {
        log.info("Extracting common parameters by cluster ref from {} trajectories", parameterTrajectories.size());
        return parameterTrajectories.stream()
                .flatMap(t -> Optional.ofNullable(t.getThermalCommonParameters()).orElseGet(List::of).stream())
                .filter(common -> {
                    ThermalClusterRef ref = common.getThermalClusterRef();
                    if (ref == null) return false;
                    String namePemmdb = ref.getNamePemmdb();
                    return (namePemmdb == null || !"NA".equalsIgnoreCase(namePemmdb.trim())) && ref.getThermalTechnology() == null;
                })
                .filter(common -> common.getThermalClusterRef().getName() != null)
                .collect(Collectors.groupingBy(
                        common -> common.getThermalClusterRef().getName(),
                        LinkedHashMap::new,
                        Collectors.toList()
                ));
    }

    public static LinkedHashMap<AreaClusterRefKey, List<ThermalClusterCapacityEntity>> extractThermalCapacitiesByAreaClusterRef(List<TrajectoryEntity> capacityTrajs) {
        if (capacityTrajs == null || capacityTrajs.isEmpty()) {
            return new LinkedHashMap<>();
        }
        log.info("Extracting thermal capacities by area and cluster ref from {} trajectories", capacityTrajs.size());

        Map<AreaKey, Set<String>> specificTechnologiesByArea = extractSpecificTechnologiesByArea(capacityTrajs);

        return filterCapacityTrajectoriesByArea(capacityTrajs, specificTechnologiesByArea);
    }

    private static Map<AreaKey, Set<String>> extractSpecificTechnologiesByArea(List<TrajectoryEntity> capacityTrajs) {
        Map<AreaKey, Set<String>> specificTechnologiesByArea = new HashMap<>();
        for (TrajectoryEntity traj : capacityTrajs) {
            registerSpecificTechnologies(traj, specificTechnologiesByArea);
        }
        return specificTechnologiesByArea;
    }

    private static void registerSpecificTechnologies(TrajectoryEntity traj, Map<AreaKey, Set<String>> specificTechnologiesByArea) {
        if (traj == null || traj.getTechnology() == null || traj.getTechnology().isBlank()) {
            return;
        }
        String tech = traj.getTechnology().trim().toUpperCase(Locale.ROOT);
        extractAreas(traj).forEach(area ->
                specificTechnologiesByArea.computeIfAbsent(area, k -> new HashSet<>()).add(tech)
        );
    }

    private static Stream<AreaKey> extractAreas(TrajectoryEntity traj) {
        Stream<String> capacityAreas = Optional.ofNullable(traj.getThermalClusterCapacities())
                .orElseGet(List::of)
                .stream()
                .filter(Objects::nonNull)
                .map(ThermalClusterCapacityEntity::getArea);

        Stream<String> trajArea = Stream.ofNullable(traj.getArea());

        return Stream.concat(capacityAreas, trajArea)
                .filter(area -> area != null && !area.isBlank())
                .map(AreaKey::of);
    }

    private static LinkedHashMap<AreaClusterRefKey, List<ThermalClusterCapacityEntity>> filterCapacityTrajectoriesByArea(List<TrajectoryEntity> capacityTrajectories, Map<AreaKey, Set<String>> specificTechnologiesByArea) {

        return capacityTrajectories.stream()
                .filter(Objects::nonNull)
                .flatMap(t -> {
                    boolean isGlobalTrajectory = (t.getTechnology() == null || t.getTechnology().isBlank());
                    List<ThermalClusterCapacityEntity> caps = t.getThermalClusterCapacities();
                    if (caps == null) {
                        return Stream.empty();
                    }
                    return caps.stream()
                            .filter(Objects::nonNull)
                            // A blank area can't be a study area: skip it before building the key
                            .filter(cap -> cap.getArea() != null && !cap.getArea().isBlank())
                            .filter(cap -> {
                                if (!isGlobalTrajectory) {
                                    return true;
                                }
                                Set<String> specificTechs = specificTechnologiesByArea.get(AreaKey.of(cap.getArea()));
                                if (specificTechs == null || specificTechs.isEmpty()) {
                                    return true;
                                }
                                String capTech = extractTechnology(cap);
                                return capTech == null || !specificTechs.contains(capTech.trim().toUpperCase(Locale.ROOT));
                            })
                            .map(cap -> Map.entry(AreaClusterRefKey.of(cap.getArea(), cap.getThermalClusterRef()), cap));
                })
                .collect(Collectors.groupingBy(
                        Map.Entry::getKey,
                        LinkedHashMap::new,
                        Collectors.mapping(Map.Entry::getValue, Collectors.toList())
                ));
    }

    private static String extractTechnology(ThermalClusterCapacityEntity cap) {
        if (cap == null || cap.getThermalClusterRef() == null || cap.getThermalClusterRef().getThermalTechnology() == null) {
            return null;
        }
        return cap.getThermalClusterRef().getThermalTechnology().getName();
    }

    /**
     * Renvoie le premier Double non-null de la collection, converti en double.
     * NPE-safe (collection null, éléments null, valeur mappée null).
     */
    private static <T> OptionalDouble firstNonNullDouble(Collection<T> source, Function<T, Double> mapper) {
        return firstNonNullValue(source, mapper).stream().mapToDouble(Double::doubleValue).findFirst();
    }

    private static <T, R> Optional<R> firstNonNullValue(Collection<T> source, Function<T, R> mapper) {
        if (source == null || source.isEmpty()) return Optional.empty();

        return source.stream()
                .filter(Objects::nonNull)
                .map(mapper)
                .filter(Objects::nonNull)
                .findFirst();
    }

    private ThermalClusterGenerationDto computeClusterProperties(
            StudyEntity study,
            AreaClusterRefKey areaClusterRefKey,
            List<ThermalClusterCapacityEntity> thermalClusterCapacities,
            List<ThermalCommonParameterEntity> thermalCommonParameters,
            List<ThermalSpecificParametersEntity> thermalSpecificParameters,
            TrajectoryEntity economicTrajectory,
            TrajectoryEntity economicCostTrajectory
    ) {
        ThermalClusterGenerationDto.ThermalClusterGenerationDtoBuilder thermalClusterGenerationDtoBuilder = ThermalClusterGenerationDto.builder();

        Double nominalCapacity = buildFromClusterCapacity(areaClusterRefKey, thermalClusterCapacities, thermalClusterGenerationDtoBuilder);
        buildFromCommonParameters(thermalCommonParameters, thermalClusterGenerationDtoBuilder);
        buildFromSpecificParameters(thermalCommonParameters, thermalSpecificParameters, thermalClusterGenerationDtoBuilder);

        ThermalClusterGenerationDto dto = computeCostsForGenerationDto(study, areaClusterRefKey, thermalClusterCapacities,
                thermalSpecificParameters, economicTrajectory, economicCostTrajectory, thermalClusterGenerationDtoBuilder,
                thermalCommonParameters, nominalCapacity);

        return dto;
    }

    private ThermalClusterGenerationDto computeCostsForGenerationDto(StudyEntity study,
                                                                     AreaClusterRefKey areaClusterRefKey,
                                                                     List<ThermalClusterCapacityEntity> thermalClusterCapacities,
                                                                     List<ThermalSpecificParametersEntity> specificParams,
                                                                     TrajectoryEntity economicTrajectory,
                                                                     TrajectoryEntity economicCostTrajectory,
                                                                     ThermalClusterGenerationDto.ThermalClusterGenerationDtoBuilder thermalClusterGenerationDtoBuilder,
                                                                     List<ThermalCommonParameterEntity> commonParams,
                                                                     Double nominalCapacity) {
        ThermalClusterGenerationDto dto = thermalClusterGenerationDtoBuilder.build();

        thermalCostAssembler.computeStudyCosts(dto, commonParams, specificParams, thermalClusterCapacities,
                economicTrajectory, economicCostTrajectory, study.getName(), study.getHorizon(),
                areaClusterRefKey.area().value(),
                areaClusterRefKey.thermalClusterRef() == null ? null : areaClusterRefKey.thermalClusterRef().getName(),
                nominalCapacity);

        thermalCostAssembler.computeMarketBidCost(dto, commonParams, specificParams);
        return dto;
    }


    private Double buildFromClusterCapacity(AreaClusterRefKey areaClusterRefKey, List<ThermalClusterCapacityEntity> thermalClusterCapacities, ThermalClusterGenerationDto.ThermalClusterGenerationDtoBuilder builder) {
        log.info("Building cluster properties from {} thermal capacities", thermalClusterCapacities.size());
        // max POWER capacity
        OptionalDouble maxPowerOpt = thermalClusterCapacities.stream()
                .filter(Objects::nonNull)
                .filter(cap -> cap.getCategory() == CategoryEnum.POWER)
                .map(ThermalClusterCapacityEntity::getValue)
                .filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue)
                .max();

        // max unit count
        OptionalDouble unitCountOpt = thermalClusterCapacities.stream()
                .filter(Objects::nonNull)
                .filter(cap -> cap.getCategory() == CategoryEnum.NUMBER)
                .map(ThermalClusterCapacityEntity::getValue)
                .filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue)
                .max();

        // nominal capacity (max POWER / unitCount) ---
        Double nominalCapacity = null;
        if (maxPowerOpt.isPresent()) {
            double maxPower = maxPowerOpt.getAsDouble();

            validatedUnitCountMax(thermalClusterCapacities, unitCountOpt);

            nominalCapacity = maxPower / unitCountOpt.getAsDouble();
            builder.nominalCapacity(Math.round(nominalCapacity * 10.0) / 10.0);
        }
        // enabled
        boolean enabled = maxPowerOpt.isPresent()
                && maxPowerOpt.getAsDouble() != 0.0
                && thermalClusterCapacities.stream()
                .anyMatch(cap -> Boolean.TRUE.equals(cap.getToUse()));

        builder.enabled(enabled);

        // unit_count
        unitCountOpt.ifPresent(unitCount -> builder.unitCount((int) unitCount));

        //group (fuel) - check that all fuels are the same for the cluster
        List<String> fuels = thermalClusterCapacities.stream()
                .filter(Objects::nonNull)
                .map(ThermalClusterCapacityEntity::getFuel)
                .filter(fuel -> fuel != null && !fuel.isBlank())
                .distinct()
                .toList();
        if (!fuels.isEmpty()) {
            String firstFuel = fuels.getFirst();
            if (fuels.stream().anyMatch(fuel -> !fuel.strip().equalsIgnoreCase(firstFuel.strip()))) {
                String clusterName = Optional.ofNullable(areaClusterRefKey.thermalClusterRef())
                        .map(ThermalClusterRef::getName)
                        .orElse("unknown");
                throw BusinessException.builder()
                        .message(ERROR_CONFLICTING_THERMAL_FUELS)
                        .errorMessageArguments(List.of(clusterName, areaClusterRefKey.area().value(), String.join(", ", fuels)))
                        .build();
            }
            builder.group(firstFuel);
        }
        return nominalCapacity;
    }

    private static void validatedUnitCountMax(List<ThermalClusterCapacityEntity> thermalClusterCapacities, OptionalDouble unitCountOpt) {
        if (unitCountOpt.isEmpty() || unitCountOpt.getAsDouble() == 0.0) {
            String clusterRefName = thermalClusterCapacities.stream()
                    .map(ThermalClusterCapacityEntity::getThermalClusterRef)
                    .filter(Objects::nonNull)
                    .map(ThermalClusterRef::getName)
                    .findFirst()
                    .orElse("unknown");
            String trajectoryName = thermalClusterCapacities.stream()
                    .map(ThermalClusterCapacityEntity::getTrajectory)
                    .filter(Objects::nonNull)
                    .map(TrajectoryEntity::getFileName)
                    .findFirst()
                    .orElse("unknown");
            throw BusinessException.builder()
                    .message(ERROR_FAILED_TO_GENERATE_STUDY_ZERO_UNIT_COUNT)
                    .errorMessageArguments(List.of(clusterRefName, trajectoryName))
                    .build();
        }
    }

    private void buildFromCommonParameters(List<ThermalCommonParameterEntity> thermalCommonParameters, ThermalClusterGenerationDto.ThermalClusterGenerationDtoBuilder builder) {

        log.info("Building cluster properties from {} common parameter entries", thermalCommonParameters.size());
        // min_stable_power
        var nominalCapacity = builder.build().getNominalCapacity();

        if (nominalCapacity != null) {
            firstNonNullDouble(thermalCommonParameters, ThermalCommonParameterEntity::getMinStableGenerationDefault)
                    .ifPresent(minStableGen -> builder.minStablePower(
                            BigDecimal.valueOf(minStableGen).multiply(BigDecimal.valueOf(nominalCapacity))));
        }

        // min_up_time
        firstNonNullDouble(thermalCommonParameters, ThermalCommonParameterEntity::getMinUpTime)
                .ifPresent(minUpTime -> builder.minUpTime((int) minUpTime));

        // min_down_time
        firstNonNullDouble(thermalCommonParameters, ThermalCommonParameterEntity::getMinDownTime)
                .ifPresent(minDownTime -> builder.minDownTime((int) minDownTime));

        // efficiency (convert to percentage)
        firstNonNullDouble(thermalCommonParameters, p ->
                p.getEfficiencyDefault() == null ? null : p.getEfficiencyDefault() * 100
        ).ifPresent(efficiency -> builder.efficiency(efficiency));

        // variable_o_m_cost
        firstNonNullDouble(thermalCommonParameters, ThermalCommonParameterEntity::getOmCost)
                .ifPresent(omCost -> builder.variableOMCost(round(omCost)));

        // FO rate
        firstNonNullValue(thermalCommonParameters, ThermalCommonParameterEntity::getFoRateDefault)
                .ifPresent(foRate -> builder.foCommonRate(foRate.doubleValue()));

        // FO duration
        firstNonNullDouble(thermalCommonParameters, ThermalCommonParameterEntity::getFoDurationDefault)
                .ifPresent(foDuration -> builder.foCommonDuration(round(foDuration)));

        // PO rate
        firstNonNullDouble(thermalCommonParameters, ThermalCommonParameterEntity::getPoWinterDefault)
                .ifPresent(poRate -> builder.poCommonRate(round(poRate)));

        // PO duration
        firstNonNullDouble(thermalCommonParameters, ThermalCommonParameterEntity::getPoDurationDefault)
                .ifPresent(poDuration -> builder.poCommonDuration(round(poDuration)));
    }

    private void buildFromSpecificParameters(List<ThermalCommonParameterEntity> thermalCommonParameters, List<ThermalSpecificParametersEntity> thermalSpecificParameters, ThermalClusterGenerationDto.ThermalClusterGenerationDtoBuilder builder) {

        log.info("Building cluster properties from {} specific parameter entries", thermalSpecificParameters.size());
        // min_stable_power
        var nominalCapacity = builder.build().getNominalCapacity();
        if (nominalCapacity != null) {
            thermalSpecificParameters.stream()
                    .map(ThermalSpecificParametersEntity::getMinStableGeneration)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .ifPresent(minStableGen -> builder.minStablePower(
                            minStableGen.multiply(BigDecimal.valueOf(nominalCapacity))));
        }
        //spinning
        thermalSpecificParameters.stream()
                .map(ThermalSpecificParametersEntity::getSpinning)
                .filter(Objects::nonNull)
                .findFirst()
                .ifPresent(spinning -> builder.spinning(round(spinning * 100)));
        //efficiency
        thermalSpecificParameters.stream()
                .map(ThermalSpecificParametersEntity::getEfficiency)
                .filter(Objects::nonNull)
                .findFirst()
                //round takes 3 digits after the decimal point, efficiency is multiply by 100 to get the percentage
                .ifPresent(efficiency -> builder.efficiency(efficiency.movePointRight(2).doubleValue()));

        //FO duration
        thermalSpecificParameters.stream()
                .map(ThermalSpecificParametersEntity::getFoDuration)
                .filter(Objects::nonNull)
                .findFirst()
                .ifPresentOrElse(foDuration -> builder.foDuration(round(foDuration)),
                        () -> firstNonNullDouble(thermalCommonParameters, ThermalCommonParameterEntity::getFoDurationDefault)
                                .ifPresent(foDuration -> builder.foDuration(round(foDuration))));

        //PO duration
        thermalSpecificParameters.stream()
                .map(ThermalSpecificParametersEntity::getPoDuration)
                .filter(Objects::nonNull)
                .findFirst()
                .ifPresentOrElse(poDuration -> builder.poDuration(BigDecimal.valueOf(poDuration)),
                        () -> firstNonNullDouble(thermalCommonParameters, ThermalCommonParameterEntity::getPoDurationDefault)
                                .ifPresent(poDuration -> builder.poDuration(BigDecimal.valueOf(poDuration))));
        //FO Monthly rate
        thermalSpecificParameters.stream()
                .findFirst()
                .ifPresentOrElse(param -> {
                    if (param.getF1() != null) {
                        List<BigDecimal> forcedOutageMonthly = Arrays.asList(
                                param.getF1(), param.getF2(), param.getF3(), param.getF4(),
                                param.getF5(), param.getF6(), param.getF7(), param.getF8(),
                                param.getF9(), param.getF10(), param.getF11(), param.getF12()
                        );
                        builder.foMonthlyRate(forcedOutageMonthly);
                    } else {
                        firstNonNullValue(thermalCommonParameters, ThermalCommonParameterEntity::getFoRateDefault)
                                .ifPresent(foRate -> builder.foMonthlyRate(Collections.nCopies(12, foRate)));
                    }
                }, () -> firstNonNullValue(thermalCommonParameters, ThermalCommonParameterEntity::getFoRateDefault)
                        .ifPresent(foRate -> builder.foMonthlyRate(Collections.nCopies(12, foRate))));

        //PO Monthly rate
        thermalSpecificParameters.stream()
                .findFirst()
                .ifPresentOrElse(param -> {
                    if (param.getP1() != null) {
                        List<BigDecimal> plannedOutageMonthly = Arrays.asList(
                                param.getP1(), param.getP2(), param.getP3(), param.getP4(),
                                param.getP5(), param.getP6(), param.getP7(), param.getP8(),
                                param.getP9(), param.getP10(), param.getP11(), param.getP12()
                        );
                        builder.poMonthlyRate(plannedOutageMonthly);
                    } else {
                        firstNonNullDouble(thermalCommonParameters, ThermalCommonParameterEntity::getPoWinterDefault)
                                .ifPresent(poRate -> builder.poMonthlyRate(Collections.nCopies(12, BigDecimal.valueOf(poRate))));
                    }
                }, () -> firstNonNullDouble(thermalCommonParameters, ThermalCommonParameterEntity::getPoWinterDefault)
                        .ifPresent(poRate -> builder.poMonthlyRate(Collections.nCopies(12, BigDecimal.valueOf(poRate)))));
        //NPO_MAX_winter
        thermalSpecificParameters.stream()
                .map(ThermalSpecificParametersEntity::getNpoMaxWinter)
                .filter(Objects::nonNull)
                .findFirst()
                .ifPresent(npoMaxWinter -> builder.npoMaxWinter(round(npoMaxWinter.doubleValue())));
        //NPO_MAX_summer
        thermalSpecificParameters.stream()
                .map(ThermalSpecificParametersEntity::getNpoMaxSummer)
                .filter(Objects::nonNull)
                .findFirst()
                .ifPresent(npoMaxSummer -> builder.npoMaxSummer(round(npoMaxSummer.doubleValue())));
        //nb_unit
        thermalSpecificParameters.stream()
                .map(ThermalSpecificParametersEntity::getNbUnit)
                .filter(Objects::nonNull)
                .findFirst()
                .ifPresent(builder::nbUnit);

    }

    private Double round(Double value) {
        if (value == null) {
            return null;
        }
        return java.math.BigDecimal.valueOf(value).setScale(3, java.math.RoundingMode.HALF_UP).doubleValue();
    }
}
