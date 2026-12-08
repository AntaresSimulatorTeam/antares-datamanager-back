package com.rte_france.antares.datamanager_back.service.res.impl;

import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.util.ExecutionTime;
import com.rte_france.antares.datamanager_back.dto.ResClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.ResClusterPropertiesDto;
import com.rte_france.antares.datamanager_back.dto.ResFrAggregationDto;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.model.ResClusterCapacityEntity;
import com.rte_france.antares.datamanager_back.repository.model.ResGroupEnum;
import com.rte_france.antares.datamanager_back.repository.model.ResTechnologyDistributionEntity;
import com.rte_france.antares.datamanager_back.repository.model.ResZonalDistributionEntity;
import com.rte_france.antares.datamanager_back.repository.model.StudyEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.common.impl.NasFileService;
import com.rte_france.antares.datamanager_back.service.res.ResGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.stream.Collectors;

import static com.rte_france.antares.datamanager_back.util.AreaNaming.isOthers;
import static com.rte_france.antares.datamanager_back.util.AreaNaming.OTHERS;
import static com.rte_france.antares.datamanager_back.service.res.impl.ResDomainRules.extractBaseArea;

@Slf4j
@Service
@RequiredArgsConstructor
public class ResGenerationAssemblerServiceImpl implements ResGenerationAssemblerService {
    private static final String ERROR_RES_NO_LOAD_FACTOR_SERIES_FOR_AREA_AND_GROUP = "No load-factor series found for area ''{0}'', group ''{1}{2}{3}''. Link a load-factor trajectory that contains a series file for this area and group.";
    private static final String ERROR_RES_GENERATE_ARROW_FILE_FAILED = "Could not generate RES arrow file from ";
    private static final String ERROR_RES_ZONAL_DISTRIBUTION_INVALID_SUM = "Invalid zonal distribution for RES group {0}: PECD zone coeffs sum to {1}, but must be equal to 100%. Check the zonal distribution file for this group and correct the zone percentages so they total 100%.";
    private static final String ERROR_RES_TECHNOLOGY_DISTRIBUTION_INVALID_SUM = "Invalid technology distribution for RES group {0}, cluster {1}, zone {2}: technology coeffs sum to {3}, but must be equal to 100%. Check the technology distribution file for this zone and correct the technology percentages so they total 100%.";
    private static final String ERROR_RES_FR_AGGREGATION_INVALID_OR_MISSING_ZONE = "Invalid or missing zone for FR aggregation (group: {0}, cluster: {1}, tech: {2})";
    private static final String ERROR_RES_FR_AGGREGATION_INVALID_OR_MISSING_GROUP = "Invalid or missing group for FR aggregation (zone: {0}, cluster: {1}, tech: {2})";
    private static final String ERROR_RES_NO_LOAD_FACTOR_SERIES_FOR_FR_ZONE_AND_TECH = "No load-factor series found for FR zone ''{0}{1}{2}'', technology ''{3}''. The load-factor trajectory must include a series file for this zone and technology.";
    private static final String ERROR_RES_MISSING_FR_AGGREGATION_DATA = "Missing FR aggregation data for RES group {0}, cluster {1}";
    private static final String ERROR_RES_MISSING_FR_TECHNOLOGY_MAPPING = "Missing FR technology mapping for zone {0}{1}{2}, cluster {3}";
    private static final String ERROR_RES_LIST_LOAD_TRAJECTORY_FILES_FAILED = "Could not list RES load trajectory files for ";
    private static final String ERROR_RES_INVALID_LOAD_TRAJECTORY_PATH = "Invalid RES load trajectory path: ";
    private static final String ERROR_RES_INVALID_FR_ZONE_KEY = "Invalid FR zone key: ";
    private static final String ERROR_RES_MISSING_WEIGHT = "Missing RES {0} weight for {1}/{2}";
    private static final String ERROR_RES_NEGATIVE_WEIGHT_FORBIDDEN = "Negative RES {0} weight is forbidden for {1}/{2}";
    private static final String ERROR_RES_MULTIPLE_LOAD_FACTOR_SERIES = "Multiple load-factor series found for area ''{0}'', group ''{1}{2}{3}''. Two trajectories linked to this area, group and cluster both contain a series for it: trajectory ''{4}'' and trajectory ''{5}''. Only one trajectory should provide a load-factor series per area, RES group and cluster. (conflicting file: ''{6}'')";

    private static final String IN_RES_GROUP_SUFFIX = " in RES group ";
    // The sum must be exactly 100%, this is just for absorbing float noise
    private static final double COEFF_SUM_TOLERANCE = 1e-9;
    private static final String STRING_CLUSTER = "', cluster '";

    private final NasFileService nasFileService;
    private final AntaresDataManagerProperties antaresDataManagerProperties;
    private final PathSecurityUtil pathSecurityUtil;

    private record TrajectoryCollections(
            Map<AreaKey, List<ResClusterCapacityEntity>> capacities,
            Map<AreaKey, List<ResTechnologyDistributionEntity>> technologies,
            Map<AreaKey, List<ResZonalDistributionEntity>> zonals
    ) {}

    private record SeriesLookup<K>(Map<K, ResSeriesRef> index, Map<Path, String> arrowCache) {}

    // Key of a load factor series (not FR) area, group and cluster
    private record AreaSeriesKey(AreaKey area, String group, String cluster) {}

    private record FrAggregationAccumulator(
            Map<String, Double> zoneWeights,
            Map<String, Map<String, Double>> techWeightsByZone,
            Map<String, Map<String, String>> seriesByZoneAndTech
    ) {}

    private record ClusterAggregationContext(
            String area,
            List<ResTechnologyDistributionEntity> techDistributions,
            List<ResZonalDistributionEntity> zonalDistributions,
            SeriesLookup<String> frLookup,
            SeriesLookup<AreaSeriesKey> nonFrLookup
    ) {}

    private record ResSeriesRef(String trajectoryFileName, String sourceKey, Path filePath, String area, String group, String cluster, String zone, String technology, boolean fromTechnoTrajectory, boolean fromOthersArea, String horizon) { }

    private record SeriesScanContext(String trajectoryFileName, boolean fromTechnoTrajectory, boolean fromOthersArea, String linkedArea, String linkedTech, String horizon) { }

    private record ParsedSeriesKey(String area, String group, String cluster, String zone, String technology) { }

    private record ClusterGroupKey(String group, String cluster) {}

    @ExecutionTime("RES")
    @Override
    public Map<AreaKey, Map<String, ResClusterGenerationDto>> assembleResProperties(StudyEntity studyEntity) {
        var trajectories = studyEntity.getTrajectories();
        if (trajectories == null || trajectories.isEmpty()) {
            return Collections.emptyMap();
        }

        var collections = collectTrajectoriesSinglePass(studyEntity);
        var capacities = collections.capacities();

        if (capacities.isEmpty()) {
            return Collections.emptyMap();
        }

        var series = collectResLoadSeriesRefs(studyEntity);
        var arrowCache = new HashMap<Path, String>();
        var frLookup = new SeriesLookup<>(indexFrSeries(series), arrowCache);
        var nonFrLookup = new SeriesLookup<>(indexNonFrSeries(series), arrowCache);

        return processAreaClusters(capacities, collections, frLookup, nonFrLookup);
    }

    private String resolveIndexedSingleSeries(String area, String group, String cluster, SeriesLookup<AreaSeriesKey> nonFrLookup) {
        var lookupKey = new AreaSeriesKey(AreaKey.of(area), toKey(group).toUpperCase(Locale.ROOT), cluster.toUpperCase(Locale.ROOT));
        var match = nonFrLookup.index().get(lookupKey);

        if (match != null) {
            return convertSeriesToArrowIfAbsent(match, nonFrLookup.arrowCache());
        }

        throw BusinessException.builder()
                .errorMessageArguments(List.of(area, group, STRING_CLUSTER, cluster))
                .message(ERROR_RES_NO_LOAD_FACTOR_SERIES_FOR_AREA_AND_GROUP)
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    private String convertSeriesToArrowIfAbsent(ResSeriesRef ref, Map<Path, String> arrowCache) {
        return arrowCache.computeIfAbsent(ref.filePath(), filePath -> {
            try {
                return nasFileService.readAndSaveMatrixToNas(filePath, antaresDataManagerProperties.getResTsOutputDirectory(), null, true);
            } catch (IOException e) {
                throw TechnicalException.builder()
                        .message(ERROR_RES_GENERATE_ARROW_FILE_FAILED + filePath)
                        .cause(e)
                        .build();
            }
        });
    }

    private Map<AreaKey, Map<String, ResClusterGenerationDto>> processAreaClusters(
            Map<AreaKey, List<ResClusterCapacityEntity>> capacities,
            TrajectoryCollections collections,
            SeriesLookup<String> frLookup,
            SeriesLookup<AreaSeriesKey> nonFrLookup
    ) {
        return capacities.entrySet().stream().collect(Collectors.toMap(
                Map.Entry::getKey,
                entry -> {
                    var area = entry.getKey();
                    var techs = collections.technologies().getOrDefault(area, Collections.emptyList());
                    var zonals = collections.zonals().getOrDefault(area, Collections.emptyList());
                    var context = new ClusterAggregationContext(area.value(), techs, zonals, frLookup, nonFrLookup);
                    return buildClustersForArea(entry.getValue(), context);
                },
                (a, b) -> a,
                LinkedHashMap::new
        ));
    }

    private Map<String, ResClusterGenerationDto> buildClustersForArea(List<ResClusterCapacityEntity> capacities, ClusterAggregationContext context) {
        var byGroupAndCluster = capacities.stream()
                .collect(Collectors.groupingBy(
                        e -> new ClusterGroupKey(normalizeGroup(e.getGroupe()), e.getCluster()),
                        LinkedHashMap::new, Collectors.toList()));

        var clusterNamesSharedAcrossGroups = byGroupAndCluster.keySet().stream()
                .collect(Collectors.groupingBy(ClusterGroupKey::cluster, Collectors.mapping(ClusterGroupKey::group, Collectors.toSet())))
                .entrySet().stream()
                .filter(e -> e.getValue().size() > 1)
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());

        return byGroupAndCluster.entrySet().stream()
                .collect(Collectors.toMap(
                        entry -> clusterNamesSharedAcrossGroups.contains(entry.getKey().cluster())
                                ? entry.getKey().cluster() + "_" + entry.getKey().group()
                                : entry.getKey().cluster(),
                        entry -> buildClusterEntry(entry.getKey().cluster(), entry.getValue(), context),
                        (a, b) -> a,
                        LinkedHashMap::new
                ));
    }

    private ResClusterGenerationDto buildClusterEntry(String clusterName, List<ResClusterCapacityEntity> entities, ClusterAggregationContext context) {
        var installedPower = entities.stream()
                .map(ResClusterCapacityEntity::getCapacityByYear)
                .filter(Objects::nonNull)
                .mapToDouble(BigDecimal::doubleValue)
                .sum();

        var groupKey = normalizeGroup(entities.getFirst().getGroupe());
        var clusterProperties = new ResClusterPropertiesDto(installedPower, groupKey);

        if (AreaNaming.sameArea(ResDomainRules.FR_AREA, context.area())) {
            var frAggregation = buildFrAggregation(
                    groupKey, clusterName, installedPower, context.techDistributions(), context.zonalDistributions(), context.frLookup()
            );
            return new ResClusterGenerationDto(clusterProperties, Collections.emptyList(), frAggregation);
        } else {
            var seriesPath = resolveIndexedSingleSeries(context.area(), groupKey, clusterName, context.nonFrLookup());
            return new ResClusterGenerationDto(clusterProperties, List.of(seriesPath), null);
        }
    }

    private ResFrAggregationDto buildFrAggregation(
            String normalizedGroup,
            String cluster,
            double installedPower,
            List<ResTechnologyDistributionEntity> technologyDistributions,
            List<ResZonalDistributionEntity> zonalDistributions,
            SeriesLookup<String> frLookup
    ) {
        var zoneWeights = calculateZoneWeights(normalizedGroup, zonalDistributions);
        if (installedPower > 0d) {
            validateZonalCoefficientSum(normalizedGroup, zoneWeights);
        }

        var accumulator = new FrAggregationAccumulator(zoneWeights, new LinkedHashMap<>(), new LinkedHashMap<>());

        technologyDistributions.stream()
                .filter(entity -> normalizedGroup.equals(normalizeGroup(entity.getGroupe())))
                .filter(entity -> cluster.equalsIgnoreCase(entity.getCluster()))
                .forEach(entity -> processTechnologyEntity(entity, normalizedGroup, cluster, accumulator, frLookup));

        if (installedPower > 0d) {
            validateTechnologyCoefficientSums(normalizedGroup, cluster, accumulator.techWeightsByZone());
        }
        validateFrAggregation(normalizedGroup, cluster, installedPower, accumulator);

        return new ResFrAggregationDto(accumulator.zoneWeights(), accumulator.techWeightsByZone(), accumulator.seriesByZoneAndTech());
    }

    private Map<String, Double> calculateZoneWeights(
            String normalizedGroup,
            List<ResZonalDistributionEntity> zonalDistributions
    ) {
        return zonalDistributions.stream()
                .filter(e -> normalizedGroup.equals(normalizeGroup(e.getGroupe())))
                .collect(Collectors.toMap(
                        e -> canonicalFrZone(e.getPecdZone()),
                        e -> normalizeWeight(e.getCapacityByYear(), "zonal", e.getPecdZone(), e.getGroupe()),
                        Double::sum,
                        LinkedHashMap::new
                ));
    }

    private void validateZonalCoefficientSum(String normalizedGroup, Map<String, Double> zoneWeights) {
        double sum = sumCoefficients(zoneWeights);
        if (!isHundredPercent(sum)) {
            throw BusinessException.builder()
                    .message(ERROR_RES_ZONAL_DISTRIBUTION_INVALID_SUM)
                    .errorMessageArguments(List.of(normalizedGroup, formatAsPercentage(sum)))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private void validateTechnologyCoefficientSums(String normalizedGroup, String cluster, Map<String, Map<String, Double>> techWeightsByZone) {
        techWeightsByZone.forEach((zone, techWeights) -> {
            double sum = sumCoefficients(techWeights);
            if (!isHundredPercent(sum)) {
                throw BusinessException.builder()
                        .message(ERROR_RES_TECHNOLOGY_DISTRIBUTION_INVALID_SUM)
                        .errorMessageArguments(List.of(normalizedGroup, cluster, zone, formatAsPercentage(sum)))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
        });
    }

    private double sumCoefficients(Map<String, Double> weights) {
        return weights.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    private boolean isHundredPercent(double sum) {
        return Math.abs(sum - 1d) < COEFF_SUM_TOLERANCE;
    }

    private String formatAsPercentage(double fraction) {
        return BigDecimal.valueOf(fraction * 100d).round(new MathContext(12)).stripTrailingZeros().toPlainString() + "%";
    }

    private void processTechnologyEntity(
            ResTechnologyDistributionEntity entity,
            String normalizedGroup,
            String cluster,
            FrAggregationAccumulator accumulator,
            SeriesLookup<String> frLookup
    ) {
        var zone = canonicalFrZone(entity.getPecdZone());
        var zoneWeight = accumulator.zoneWeights().getOrDefault(zone, 0d);

        if (zoneWeight <= 0d) {
            return;
        }

        var technology = toKey(entity.getPecdTechnology());
        var weight = normalizeWeight(entity.getCapacityByYear(), "technology", zone, entity.getPecdTechnology());

        accumulator.techWeightsByZone().computeIfAbsent(zone, k -> new LinkedHashMap<>()).put(technology, weight);

        var arrowPath = resolveIndexedFrSeries(zone, normalizedGroup, cluster, technology, frLookup);
        accumulator.seriesByZoneAndTech().computeIfAbsent(zone, k -> new LinkedHashMap<>()).put(technology, arrowPath);
    }

    private String resolveIndexedFrSeries(
            String zone,
            String group,
            String cluster,
            String technology,
            SeriesLookup<String> frLookup
    ) {
        if (zone == null) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(group, cluster, technology))
                    .message(ERROR_RES_FR_AGGREGATION_INVALID_OR_MISSING_ZONE)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        String normGroup = toKey(group);
        if (normGroup == null) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(zone, cluster, technology))
                    .message(ERROR_RES_FR_AGGREGATION_INVALID_OR_MISSING_GROUP)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        String normTechnology = toKey(technology);
        var candidateKeys = buildFrTechnologyCandidateKeys(normGroup, normTechnology);

        for (var candidateKey : candidateKeys) {
            var lookupKey = zone.toUpperCase(Locale.ROOT) + "_" + normGroup.toUpperCase(Locale.ROOT) + "_"
                    + toKey(cluster).toUpperCase(Locale.ROOT) + "_" + toKey(candidateKey).toUpperCase(Locale.ROOT);
            var match = frLookup.index().get(lookupKey);
            if (match != null) {
                return convertSeriesToArrowIfAbsent(match, frLookup.arrowCache());
            }
        }

        throw BusinessException.builder()
                .errorMessageArguments(List.of(zone, STRING_CLUSTER, cluster, technology))
                .message(ERROR_RES_NO_LOAD_FACTOR_SERIES_FOR_FR_ZONE_AND_TECH)
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    private void validateFrAggregation(
            String normalizedGroup,
            String cluster,
            double installedPower,
            FrAggregationAccumulator accumulator
    ) {
        if (installedPower <= 0d) {
            return;
        }

        if (accumulator.zoneWeights().isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(normalizedGroup, cluster))
                    .message(ERROR_RES_MISSING_FR_AGGREGATION_DATA)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        accumulator.zoneWeights().forEach((zone, weight) ->
                validateZoneAggregation(normalizedGroup, cluster, zone, weight, accumulator));
    }

    private void validateZoneAggregation(
            String normalizedGroup,
            String cluster,
            String zone,
            Double zoneWeight,
            FrAggregationAccumulator accumulator
    ) {
        if (zoneWeight != null && zoneWeight > 0d) {
            Map<String, Double> techWeights = accumulator.techWeightsByZone().get(zone);

            // A zone with zoneWeight > 0 must have technology distribution rows.
            if (techWeights == null || techWeights.isEmpty()) {
                if (log.isDebugEnabled()) {
                    log.debug("Missing FR technology rows for active zone {} in RES group {}, cluster {}", zone, normalizedGroup, cluster);
                }
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(zone, IN_RES_GROUP_SUFFIX, normalizedGroup, cluster))
                        .message(ERROR_RES_MISSING_FR_TECHNOLOGY_MAPPING)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }

            if (log.isDebugEnabled()) {
                Map<String, String> techSeries = accumulator.seriesByZoneAndTech().get(zone);
                log.debug("Validated FR tech rows for zone {} in RES group {}, cluster {}: techCount={}, techSum={}, seriesCount={}",
                        zone,
                        normalizedGroup,
                        cluster,
                        techWeights.size(),
                        techWeights.values().stream().mapToDouble(Double::doubleValue).sum(),
                        techSeries == null ? 0 : techSeries.size());
            }
        } else if (log.isDebugEnabled()) {
            log.debug("Zone {} has zoneWeight={}, skipping tech/series validation", zone, zoneWeight);
        }
    }

    private Set<String> buildFrTechnologyCandidateKeys(String group, String technology) {
        String normalizedGroup = toKey(group);
        String normalizedTechnology = toKey(technology);

        Set<String> candidates = new LinkedHashSet<>();
        candidates.add(normalizedTechnology);

        if (!normalizedTechnology.isEmpty()) {
            String groupPrefix = normalizedGroup + "_";
            if (normalizedTechnology.startsWith(groupPrefix) && normalizedTechnology.length() > groupPrefix.length()) {
                candidates.add(normalizedTechnology.substring(groupPrefix.length()));
            }
        }

        return candidates;
    }

    private List<ResSeriesRef> collectResLoadSeriesRefs(StudyEntity studyEntity) {
        List<TrajectoryEntity> resLoadTrajectories = studyEntity.getTrajectories().stream()
                .filter(Objects::nonNull)
                .filter(t -> TrajectoryType.RES_LOAD.name().equals(t.getType()))
                .filter(t -> Objects.equals(studyEntity.getHorizon(), t.getHorizon()))
                .toList();

        if (resLoadTrajectories.isEmpty()) {
            return Collections.emptyList();
        }

        Path base = Path.of(antaresDataManagerProperties.getNasDirectory())
                .resolve(antaresDataManagerProperties.getTrajectoryFilePath())
                .resolve(antaresDataManagerProperties.getResLoadDirectory())
                .normalize();

        List<ResSeriesRef> result = new ArrayList<>();
        Set<String> processedLinks = new HashSet<>();
        resLoadTrajectories.forEach(t -> processResLoadLink(t, base, result, processedLinks));
        return result;
    }

    private void processResLoadLink(TrajectoryEntity trajectory, Path base, List<ResSeriesRef> result, Set<String> processedLinks) {
        String fileName = trajectory.getFileName();
        if (fileName == null || fileName.isBlank()) return;

        String normalizedArea = toKey(trajectory.getArea());
        String normalizedTech = toKey(trajectory.getTechnology());
        String linkKey = fileName + "|" + normalizedArea + "|" + normalizedTech + "|" + trajectory.getHorizon();

        boolean fromOthersArea = isOthers(normalizedArea);
        boolean isNewLink = processedLinks.add(linkKey);
        log.debug("RES load link: file='{}' area=[{}] tech=[{}] linkKey='{}' new={}",
                fileName, trajectory.getArea(), trajectory.getTechnology(), linkKey, isNewLink);
        if (isNewLink) {
            var scanContext = new SeriesScanContext(fileName, !normalizedTech.isBlank(), fromOthersArea,
                    normalizedArea, normalizedTech.toUpperCase(Locale.ROOT), trajectory.getHorizon());
            resolveSeriesInTrajectory(scanContext, base, result);
        }
    }

    private void resolveSeriesInTrajectory(SeriesScanContext scanContext, Path base, List<ResSeriesRef> result) {
        try {
            Path trajectoryRoot = resolveExistingTrajectoryRoot(scanContext, base);

            try (var walk = Files.walk(trajectoryRoot)) {
                walk.filter(file -> {
                            try {
                                return ResDomainRules.isBaselineTrajectoryFile(file, Files.readAttributes(file, BasicFileAttributes.class));
                            } catch (IOException e) {
                                log.warn("Could not read attributes for RES load file {}, skipping", file, e);
                                return false;
                            }
                        })
                        .forEach(file -> createSeriesFromFile(file, trajectoryRoot, scanContext, result));
            }
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_RES_LIST_LOAD_TRAJECTORY_FILES_FAILED + scanContext.trajectoryFileName())
                    .cause(e)
                    .build();
        }
    }

    private Path resolveExistingTrajectoryRoot(SeriesScanContext scanContext, Path base) {
        Path trajectoryRoot;
        try {
            trajectoryRoot = pathSecurityUtil.resolveSafePath(base, scanContext.trajectoryFileName());
        } catch (BusinessException e) {
            throw TechnicalException.builder()
                    .message(ERROR_RES_INVALID_LOAD_TRAJECTORY_PATH + scanContext.trajectoryFileName())
                    .cause(e)
                    .build();
        }

        if (!Files.exists(trajectoryRoot)) {
            throw BusinessException.builder()
                    .message(ERROR_RES_INVALID_LOAD_TRAJECTORY_PATH + scanContext.trajectoryFileName())
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        return trajectoryRoot;
    }

    private void createSeriesFromFile(Path file, Path trajectoryRoot, SeriesScanContext scanContext, List<ResSeriesRef> result) {
        String horizon = scanContext.horizon();
        if (horizon != null && !horizon.isBlank()) {
            String fileName = file.getFileName().toString();
            int ext = fileName.lastIndexOf('.');
            String baseName = ext > 0 ? fileName.substring(0, ext) : fileName;
            if (!toKey(baseName).endsWith("_" + toKey(horizon))) {
                log.debug("Skipping RES load file {}: expected horizon {}", file, horizon);
                return;
            }
        }
        String rel = trajectoryRoot.relativize(file).toString();
        parseSeriesKeyFromRelativePath(rel).ifPresent(parsedKey -> {
            if (!scanContext.fromOthersArea() && scanContext.linkedArea() != null && !scanContext.linkedArea().isBlank() && !AreaNaming.sameArea(scanContext.linkedArea(), parsedKey.area())) {
                return;
            }
            if (scanContext.linkedTech() != null && !scanContext.linkedTech().isBlank() && !toKey(scanContext.linkedTech()).equalsIgnoreCase(parsedKey.group())) {
                return;
            }
            result.add(new ResSeriesRef(
                    scanContext.trajectoryFileName(),
                    toKey(rel.replace('\\', '/')),
                    file,
                    parsedKey.area(),
                    parsedKey.group(),
                    parsedKey.cluster(),
                    parsedKey.zone(),
                    parsedKey.technology(),
                    scanContext.fromTechnoTrajectory(),
                    scanContext.fromOthersArea(),
                    scanContext.horizon()
            ));
        });
    }

    private Optional<ParsedSeriesKey> parseSeriesKeyFromRelativePath(String relativePath) {
        Path rel = Path.of(relativePath.replace('\\', '/'));
        if (rel.getNameCount() < 3) return Optional.empty();

        String groupFolder = rel.getName(0).toString();
        String clusterFolder = rel.getName(1).toString();
        String normalizedGroup;
        try {
            normalizedGroup = normalizeGroup(groupFolder);
        } catch (BusinessException ignored) {
            return Optional.empty();
        }

        String fileName = rel.getFileName().toString();
        int ext = fileName.lastIndexOf('.');
        String baseName = ext > 0 ? fileName.substring(0, ext) : fileName;

        String[] clusterTokens = toKey(clusterFolder).split("_");
        String[] allTokens = toKey(baseName).split("_");

        if (allTokens.length < clusterTokens.length) return Optional.empty();
        for (int i = 0; i < clusterTokens.length; i++) {
            if (!clusterTokens[i].equals(allTokens[i])) return Optional.empty();
        }

        List<String> remaining = Arrays.stream(allTokens, clusterTokens.length, allTokens.length)
                .filter(t -> !t.isBlank())
                .toList();
        if (remaining.isEmpty()) return Optional.empty();

        String areaOrZone = remaining.get(0).toUpperCase(Locale.ROOT);
        String baseArea = extractBaseArea(areaOrZone);

        if (ResDomainRules.isZonalArea(baseArea)) {
            if (areaOrZone.equals(baseArea)) {
                log.warn("Malformed zonal series skipped. Expected zone (like: {}01), but found global zone: {}", baseArea, relativePath);
                return Optional.empty();
            }
            List<String> techTokens = trimTrailingYearTokens(remaining.subList(1, remaining.size()));
            if (techTokens.isEmpty()) return Optional.empty();
            return Optional.of(new ParsedSeriesKey(baseArea, normalizedGroup, clusterFolder, areaOrZone, String.join("_", techTokens)));
        }

        return Optional.of(new ParsedSeriesKey(areaOrZone, normalizedGroup, clusterFolder, null, null));
    }

    private List<String> trimTrailingYearTokens(List<String> tokens) {
        List<String> trimmed = new ArrayList<>(tokens);
        if (hasTrailingHorizonPair(trimmed)) {
            trimmed.remove(trimmed.size() - 1);
            trimmed.remove(trimmed.size() - 1);
        }
        return trimmed;
    }

    private boolean hasTrailingHorizonPair(List<String> tokens) {
        if (tokens.size() < 2) {
            return false;
        }
        String last = tokens.get(tokens.size() - 1);
        String previous = tokens.get(tokens.size() - 2);
        return isYearToken(previous) && isYearToken(last);
    }

    private boolean isYearToken(String token) {
        return token != null && token.matches("\\d{4}");
    }

    private String normalizeGroup(String group) {
        try {
            return ResGroupEnum.normalizeForGenerator(group);
        } catch (IllegalArgumentException ex) {
            throw BusinessException.builder()
                    .message(ex.getMessage())
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private String canonicalFrZone(String zone) {
        String normalized = zone == null ? "" : zone.trim().toUpperCase(Locale.ROOT);
        if (normalized.isBlank() || !normalized.matches("FR\\d+")) {
            throw BusinessException.builder()
                    .message(ERROR_RES_INVALID_FR_ZONE_KEY + zone)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return normalized;
    }


    private double normalizeWeight(Number rawWeight, String weightType, String zone, String key) {
        if (rawWeight == null) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(weightType, zone, key))
                    .message(ERROR_RES_MISSING_WEIGHT)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        double weight = rawWeight.doubleValue();
        if (weight < 0) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(weightType, zone, key))
                    .message(ERROR_RES_NEGATIVE_WEIGHT_FORBIDDEN)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return weight > 1d ? weight / 100d : weight;
    }

    private String toKey(String value) {
        return Objects.toString(value, "").trim()
                .toLowerCase(Locale.ROOT)
                .replace('-', '_')
                .replaceAll("\\s+", "_");
    }

    private Map<AreaSeriesKey, ResSeriesRef> indexNonFrSeries(List<ResSeriesRef> series) {
        return series.stream()
                .filter(ref -> !AreaNaming.sameArea(ResDomainRules.FR_AREA, ref.area()))
                .collect(Collectors.toMap(
                        ref -> new AreaSeriesKey(AreaKey.of(ref.area()), toKey(ref.group()).toUpperCase(Locale.ROOT), toKey(ref.cluster()).toUpperCase(Locale.ROOT)),
                        ref -> ref,
                        this::mergeSeriesRefs
                ));
    }

    /**
     * Priority: specific area > OTHERS; area-techno > area-level.
     * - specific+techno=3, specific+area=2, others+techno=1, others+area=0.
     * If priority is equal, ther's a conflict
     */
    private ResSeriesRef mergeSeriesRefs(ResSeriesRef existing, ResSeriesRef replacement) {
        int ep = seriesPriority(existing);
        int rp = seriesPriority(replacement);
        if (rp > ep) return replacement;
        if (ep > rp) return existing;
        throw BusinessException.builder()
                .errorMessageArguments(List.of(existing.area(), existing.group(), STRING_CLUSTER, existing.cluster(), existing.trajectoryFileName(),
                        replacement.trajectoryFileName(), existing.sourceKey()))
                .message(ERROR_RES_MULTIPLE_LOAD_FACTOR_SERIES)
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    private int seriesPriority(ResSeriesRef ref) {
        return (ref.fromOthersArea() ? 0 : 2) + (ref.fromTechnoTrajectory() ? 1 : 0);
    }

    private Map<String, ResSeriesRef> indexFrSeries(List<ResSeriesRef> series) {
        return series.stream()
                .filter(ref -> AreaNaming.sameArea(ResDomainRules.FR_AREA, ref.area()))
                .collect(Collectors.toMap(
                        ref -> toKey(ref.zone()).toUpperCase(Locale.ROOT) + "_" + toKey(ref.group()).toUpperCase(Locale.ROOT) + "_" + toKey(ref.cluster()).toUpperCase(Locale.ROOT) + "_" + toKey(ref.technology()).toUpperCase(Locale.ROOT),
                        ref -> ref,
                        this::mergeSeriesRefs
                ));
    }

    private TrajectoryCollections collectTrajectoriesSinglePass(StudyEntity studyEntity) {
        var areaCapacities = new LinkedHashMap<AreaKey, List<ResClusterCapacityEntity>>();
        var technoCapacities = new LinkedHashMap<AreaKey, List<ResClusterCapacityEntity>>();
        var technologies = new LinkedHashMap<AreaKey, List<ResTechnologyDistributionEntity>>();
        var zonals = new LinkedHashMap<AreaKey, List<ResZonalDistributionEntity>>();

        studyEntity.getTrajectories().stream()
                .filter(Objects::nonNull)
                .forEach(trajectory -> routeTrajectoryData(trajectory, areaCapacities, technoCapacities, technologies, zonals));

        return new TrajectoryCollections(mergeCapacities(areaCapacities, technoCapacities), technologies, zonals);
    }

    private void routeTrajectoryData(
            TrajectoryEntity trajectory,
            Map<AreaKey, List<ResClusterCapacityEntity>> areaCapacities,
            Map<AreaKey, List<ResClusterCapacityEntity>> technoCapacities,
            Map<AreaKey, List<ResTechnologyDistributionEntity>> technologies,
            Map<AreaKey, List<ResZonalDistributionEntity>> zonals
    ) {
        var type = TrajectoryType.valueOf(trajectory.getType());
        boolean isTechno = trajectory.getTechnology() != null && !trajectory.getTechnology().isBlank();

        switch (type) {
            case RES_CAPACITY -> extractCapacities(trajectory, isTechno ? technoCapacities : areaCapacities);
            case RES_TECHNOLOGY_DISTRIBUTION -> extractTechnologies(trajectory, technologies);
            case RES_ZONAL_DISTRIBUTION -> extractZonals(trajectory, zonals);
            default -> { /* ignore */ }
        }
    }

    /**
     * Produces the final capacity map with area-techno and area logic:
     *   Start with area-techno capacities
     *   Then for each area that also has area capacity, add only the groups not already in area-techno
     * @param areaOnly
     * @param technoSpecific
     * @return the final capacity entities for each area
     */
    private Map<AreaKey, List<ResClusterCapacityEntity>> mergeCapacities(
            Map<AreaKey, List<ResClusterCapacityEntity>> areaOnly,
            Map<AreaKey, List<ResClusterCapacityEntity>> technoSpecific
    ) {
        if (technoSpecific.isEmpty()) return areaOnly;
        if (areaOnly.isEmpty()) return technoSpecific;

        var merged = new LinkedHashMap<>(technoSpecific);

        areaOnly.forEach((area, areaEntities) -> {
            if (!merged.containsKey(area)) {
                merged.put(area, areaEntities);
            } else {
                var technoGroups = merged.get(area).stream()
                        .map(e -> normalizeGroup(e.getGroupe()))
                        .collect(Collectors.toSet());

                var combined = new ArrayList<>(merged.get(area));
                areaEntities.stream()
                        .filter(e -> !technoGroups.contains(normalizeGroup(e.getGroupe())))
                        .forEach(combined::add);
                merged.put(area, combined);
            }
        });

        return merged;
    }

    private void extractCapacities(
            TrajectoryEntity trajectory,
            Map<AreaKey, List<ResClusterCapacityEntity>> accumulator
    ) {
        var entities = trajectory.getResClusterCapacityEntities();
        if (entities == null) return;

        entities.stream()
                .filter(this::isValidCapacityEntity)
                .forEach(e -> accumulateByArea(e, e.getArea(), accumulator));
    }

    private void extractTechnologies(
            TrajectoryEntity trajectory,
            Map<AreaKey, List<ResTechnologyDistributionEntity>> accumulator
    ) {
        var entities = trajectory.getResTechnologyDistributionCapacityEntities();
        if (entities == null) return;

        entities.stream()
                .filter(this::isValidTechnologyEntity)
                .forEach(e -> accumulateByArea(e, e.getArea(), accumulator));
    }

    private boolean isValidTechnologyEntity(ResTechnologyDistributionEntity e) {
        return e != null && e.getArea() != null && e.getGroupe() != null
                && e.getPecdZone() != null && e.getPecdTechnology() != null;
    }

    private void extractZonals(
            TrajectoryEntity trajectory,
            Map<AreaKey, List<ResZonalDistributionEntity>> accumulator
    ) {
        var entities = trajectory.getResZonalDistributionCapacityEntities();
        if (entities == null) return;

        entities.stream()
                .filter(this::isValidZonalEntity)
                .forEach(e -> accumulateByArea(e, e.getArea(), accumulator));
    }

    private boolean isValidZonalEntity(ResZonalDistributionEntity e) {
        return e != null && e.getArea() != null
                && e.getGroupe() != null && e.getPecdZone() != null;
    }

    private boolean isValidCapacityEntity(ResClusterCapacityEntity e) {
        return e != null && Boolean.TRUE.equals(e.getToUse())
                && e.getArea() != null && e.getGroupe() != null && e.getCluster() != null;
    }

    private <T> void accumulateByArea(T entity, String rawArea, Map<AreaKey, List<T>> map) {
        if (rawArea.isBlank()) return;
        map.computeIfAbsent(AreaKey.of(rawArea), k -> new ArrayList<>()).add(entity);
    }
}
