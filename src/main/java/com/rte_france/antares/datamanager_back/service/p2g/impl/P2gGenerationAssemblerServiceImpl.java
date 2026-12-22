package com.rte_france.antares.datamanager_back.service.p2g.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.P2gClusterGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.P2gClusterGenerationDTO.AsserviLink;
import com.rte_france.antares.datamanager_back.dto.P2gClusterGenerationDTO.BaseLink;
import com.rte_france.antares.datamanager_back.dto.P2gClusterGenerationDTO.Link;
import com.rte_france.antares.datamanager_back.dto.P2gGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.P2gPropertiesGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.ResClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.P2GCapacityRepository;
import com.rte_france.antares.datamanager_back.repository.P2GCostRepository;
import com.rte_france.antares.datamanager_back.repository.P2GParametersRepository;
import com.rte_france.antares.datamanager_back.repository.model.ResGroupEnum;
import com.rte_france.antares.datamanager_back.repository.model.StudyEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GCapacityEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GCostEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GParametersEntity;
import com.rte_france.antares.datamanager_back.service.adequacy.AdequacySettingsAssemblerService;
import com.rte_france.antares.datamanager_back.service.common.impl.NasFileService;
import com.rte_france.antares.datamanager_back.service.p2g.P2gFilePrefixes;
import com.rte_france.antares.datamanager_back.service.p2g.P2gGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.service.res.ResGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesMatrix;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesReader;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class P2gGenerationAssemblerServiceImpl implements P2gGenerationAssemblerService {

    private static final String TYPE_BASE = "Base";
    private static final String TYPE_MARGINAL = "Marginal";
    private static final String TYPE_METHANATION = "Methanation";
    private static final String TYPE_ASSERVI = "Asservi";

    private static final String ZONE_BASE = "z_p2g_base";
    private static final String ZONE_MARG = "z_p2g_marg";
    private static final String ZONE_METHANATION = "z_p2g_methanation";
    private static final String ZONE_ASSERVI = "z_p2g_asservi";
    private static final String ENERGY_COST_SPILLED = "0.0";
    private static final String ENERGY_COST_UNSUPPLIED = "4000.0";

    private record ZoneCapacityColumns(
            Function<P2GCapacityEntity, Double> nominalCapacityColumn,
            Function<P2GCapacityEntity, Double> linkCapacityColumn
    ) {}

    private static final ZoneCapacityColumns BASE_COLUMNS =
            new ZoneCapacityColumns(P2GCapacityEntity::getBaseEff, P2GCapacityEntity::getBaseCapacity);
    private static final ZoneCapacityColumns MARG_COLUMNS =
            new ZoneCapacityColumns(P2GCapacityEntity::getMargCapacity, P2GCapacityEntity::getMargCapacity);
    private static final ZoneCapacityColumns METHANATION_COLUMNS =
            new ZoneCapacityColumns(P2GCapacityEntity::getMethanationCapacity, P2GCapacityEntity::getMethanationCapacity);
    private static final ZoneCapacityColumns ASSERVI_COLUMNS =
            new ZoneCapacityColumns(P2GCapacityEntity::getAsserviCapacity, P2GCapacityEntity::getAsserviCapacity);
    
    private final P2GCapacityRepository p2gCapacityRepository;
    private final P2GCostRepository p2gCostRepository;
    private final P2GParametersRepository p2gParametersRepository;
    private final AreaRepository areaRepository;
    private final ResGenerationAssemblerService resGenerationAssemblerService;
    private final AdequacySettingsAssemblerService adequacySettingsAssemblerService;
    private final NasFileService nasFileService;
    private final AntaresDataManagerProperties properties;
    private final TimeSeriesReader timeSeriesReader;

    private record P2gRawData(List<P2GCapacityEntity> capacities, Map<String, P2GCostEntity> costsByType,
                               List<P2GParametersEntity> parameters) {}

    @Override
    public P2gGenerationDTO assembleP2g(StudyEntity study, TrajectoryEntity capacityCostTrajectory, TrajectoryEntity marketModulationTrajectory) {
        if (marketModulationTrajectory == null) {
            throw BusinessException.builder()
                    .message("P2G market bid modulation trajectory must be linked to the study when a P2G capacity/cost trajectory is present.")
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        P2gRawData data = loadP2gData(capacityCostTrajectory);
        Set<AreaKey> studyAreas = areaRepository.findAllByStudyId(study.getId(), TrajectoryType.AREA.name()).stream()
                .map(area -> AreaKey.of(area.getName()))
                .collect(Collectors.toSet());
        // A blank area matches no study area: skip it before building the key
        List<P2GCapacityEntity> capacities = data.capacities().stream()
                .filter(capacity -> capacity.getArea() != null && !capacity.getArea().isBlank()
                        && studyAreas.contains(AreaKey.of(capacity.getArea())))
                .toList();
        String trajectoryName = capacityCostTrajectory.getFileName();

        Map<AreaKey, Map<String, ResClusterGenerationDto>> resPropsByArea = assembleResPropertiesForAsservi(study, capacities);
        P2GParametersEntity parameters = requireParameters(data.parameters(), trajectoryName);
        P2gClusterGenerationDTO.AsserviParameters asserviParameters =
                new P2gClusterGenerationDTO.AsserviParameters(parameters.getFcElectrolyseur(), parameters.getFacteurSurdimensionEnr());

        TrajectoryEntity adequacyTrajectory = adequacySettingsAssemblerService.findAdequacyTrajectory(study).orElse(null);
        Map<AreaKey, String> adequacyModeByArea = adequacySettingsAssemblerService.assembleAdequacyModeByArea(study);

        P2gClusterGenerationDTO<BaseLink> base = buildCluster(capacities, requireCost(data.costsByType(), TYPE_BASE, trajectoryName),
                BASE_COLUMNS, (capacity, linkCapacity) -> new BaseLink(linkCapacity, capacity.getBaseFatalBand()), null,
                adequacySettingsAssemblerService.resolveMode(ZONE_BASE, adequacyTrajectory, adequacyModeByArea).orElse(null));
        P2gClusterGenerationDTO<Link> marg = buildCluster(capacities, requireCost(data.costsByType(), TYPE_MARGINAL, trajectoryName),
                MARG_COLUMNS, (capacity, linkCapacity) -> new Link(linkCapacity), null,
                adequacySettingsAssemblerService.resolveMode(ZONE_MARG, adequacyTrajectory, adequacyModeByArea).orElse(null));
        P2gClusterGenerationDTO<Link> methanation = buildCluster(capacities, requireCost(data.costsByType(), TYPE_METHANATION, trajectoryName),
                METHANATION_COLUMNS, (capacity, linkCapacity) -> new Link(linkCapacity), null,
                adequacySettingsAssemblerService.resolveMode(ZONE_METHANATION, adequacyTrajectory, adequacyModeByArea).orElse(null));
        P2gClusterGenerationDTO<AsserviLink> asservi = buildCluster(capacities, requireCost(data.costsByType(), TYPE_ASSERVI, trajectoryName),
                ASSERVI_COLUMNS, (capacity, linkCapacity) -> new AsserviLink(linkCapacity,
                        resolvePartPvMix(capacity.getArea(), resPropsByArea, parameters.getPartPvMix())),
                asserviParameters,
                adequacySettingsAssemblerService.resolveMode(ZONE_ASSERVI, adequacyTrajectory, adequacyModeByArea).orElse(null));
        
        // si aucune modulation n'est spécifiée pour aucun type => pas de génération de fichier arrow
        List<String> modulationColumns = data.costsByType().values().stream()
                .map(P2GCostEntity::getModulation)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(m -> !m.isEmpty())
                .distinct()
                .toList();

        String marketModulation = resolveMarketModulationArrow(study, marketModulationTrajectory, modulationColumns);

        return new P2gGenerationDTO(marketModulation, base, marg, methanation, asservi);
    }

    private P2gRawData loadP2gData(TrajectoryEntity capacityCostTrajectory) {
        List<P2GCapacityEntity> capacities = p2gCapacityRepository.findByTrajectoryId(capacityCostTrajectory.getId());
        List<P2GCostEntity> costs = p2gCostRepository.findByTrajectoryId(capacityCostTrajectory.getId());
        List<P2GParametersEntity> parameters = p2gParametersRepository.findByTrajectoryId(capacityCostTrajectory.getId());
        String trajectoryName = capacityCostTrajectory.getFileName();

        Map<String, P2GCostEntity> costsByType = costs.stream()
                .collect(Collectors.toMap(P2GCostEntity::getType, Function.identity(), (first, duplicate) -> {
                    throw TechnicalException.builder()
                            .errorMessageArguments(List.of(first.getType(), trajectoryName))
                            .message("Duplicate P2G cost entry found for type {0} in trajectory {1}")
                            .build();
                }));

        return new P2gRawData(capacities, costsByType, parameters);
    }

    // for sonar: ToDoubleFunc can't replace Function because we need a nullable double
    // and ToDouble returns primitive
    @SuppressWarnings("java:S4276")
    private <L> P2gClusterGenerationDTO<L> buildCluster(
            List<P2GCapacityEntity> capacities,
            P2GCostEntity cost,
            ZoneCapacityColumns columns,
            BiFunction<P2GCapacityEntity, Double, L> linkFactory,
            P2gClusterGenerationDTO.AsserviParameters parameters,
            String adequacyPatchMode
    ) {
        List<Double> nominalCapacities = capacities.stream()
                .map(columns.nominalCapacityColumn())
                .filter(Objects::nonNull)
                .toList();

        if (nominalCapacities.isEmpty()) {
            return null;
        }

        double nominalCapacity = nominalCapacities.stream()
                .mapToDouble(Double::doubleValue)
                .sum();

        Map<String, L> links = new LinkedHashMap<>();
        for (P2GCapacityEntity capacity : capacities) {
            Double linkCapacity = columns.linkCapacityColumn().apply(capacity);
            if (linkCapacity != null) {
                links.put(capacity.getArea(), linkFactory.apply(capacity, linkCapacity));
            }
        }

        P2gPropertiesGenerationDTO clusterProperties = new P2gPropertiesGenerationDTO(nominalCapacity, cost.getCost(), adequacyPatchMode, ENERGY_COST_SPILLED, ENERGY_COST_UNSUPPLIED);
        return new P2gClusterGenerationDTO<>(clusterProperties, cost.getModulation(), links, parameters);
    }

    private P2GParametersEntity requireParameters(List<P2GParametersEntity> parameters, String trajectoryName) {
        return parameters.stream().findFirst()
                .orElseThrow(() -> TechnicalException.builder()
                        .errorMessageArguments(List.of(trajectoryName))
                        .message("Missing P2G parameters row for trajectory {0}")
                        .build());
    }

    private P2GCostEntity requireCost(Map<String, P2GCostEntity> costsByType, String type, String trajectoryName) {
        P2GCostEntity cost = costsByType.get(type);
        if (cost == null) {
            throw TechnicalException.builder()
                    .errorMessageArguments(List.of(type, trajectoryName))
                    .message("Missing P2G cost entry for type {0} in trajectory {1}")
                    .build();
        }
        return cost;
    }

    // RES assembly reads time series file
    // skip when no area has an asservi capacity
    private Map<AreaKey, Map<String, ResClusterGenerationDto>> assembleResPropertiesForAsservi(StudyEntity study, List<P2GCapacityEntity> capacities) {
        boolean hasAsservi = capacities.stream().anyMatch(capacity -> capacity.getAsserviCapacity() != null);
        return hasAsservi ? resGenerationAssemblerService.assembleResProperties(study) : Map.of();
    }

    // An area with only one of solar PV and wind onshore installed follows only that techno
    private static double resolvePartPvMix(String area, Map<AreaKey, Map<String, ResClusterGenerationDto>> resPropsByArea, double partPvMix) {
        Map<String, ResClusterGenerationDto> areaResProps = resPropsByArea.getOrDefault(AreaKey.of(area), Map.of());
        boolean hasSolarPv = hasInstalledCapacity(areaResProps, ResGroupEnum.SOLAR_PV);
        boolean hasWindOnshore = hasInstalledCapacity(areaResProps, ResGroupEnum.WIND_ONSHORE);
        if (hasSolarPv && hasWindOnshore) {
            return partPvMix;
        }
        if (hasSolarPv) {
            return 1.0;
        }
        if (hasWindOnshore) {
            return 0.0;
        }
        throw BusinessException.builder()
                .errorMessageArguments(List.of(area))
                .message("Impossible to allocate Part_PV_mix for area {0} because it includes neither onshore wind nor solar PV")
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    private static boolean hasInstalledCapacity(Map<String, ResClusterGenerationDto> areaResProps, ResGroupEnum group) {
        return areaResProps.values().stream()
                .map(ResClusterGenerationDto::properties)
                .anyMatch(properties -> group.value().equals(properties.group()) && properties.capacity() > 0d);
    }

    private String resolveMarketModulationArrow(StudyEntity study, TrajectoryEntity marketModulationTrajectory, List<String> columns) {
        if (columns == null || columns.isEmpty() || marketModulationTrajectory == null) {
            return null;
        }
        String horizonYear = extractHorizonYear(study.getHorizon());
        String folderName = marketModulationTrajectory.getFileName();
        String fileName = P2gFilePrefixes.MODULATION_PREFIX + "_" + folderName + "_" + horizonYear + ".csv";

        Path path = buildMarketModulationPath(folderName, fileName);
        String outputDir = properties.getP2gMarketModulationOutputDirectory();
        try {
            TimeSeriesMatrix matrix = timeSeriesReader.readColumnFromCsv(path, columns);
            if (matrix.columns().isEmpty()) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(String.join(", ", columns), fileName, folderName))
                        .message("Column {0} not found in file {1} for P2G market modulation trajectory {2}")
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            return nasFileService.saveMatrixToNas(matrix, fileName, outputDir);
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .errorMessageArguments(List.of(fileName, folderName))
                    .message("Failed to read and save P2G market modulation matrix for file {0} in trajectory {1}")
                    .cause(e)
                    .build();
        }
    }

    private Path buildMarketModulationPath(String folderName, String fileName) {
        Path path = Path.of(properties.getNasDirectory());
        if (properties.getTrajectoryFilePath() != null && !properties.getTrajectoryFilePath().isBlank()) {
            path = path.resolve(properties.getTrajectoryFilePath());
        }
        if (properties.getP2gMarketModulationDirectory() != null && !properties.getP2gMarketModulationDirectory().isBlank()) {
            path = path.resolve(properties.getP2gMarketModulationDirectory());
        }
        return path.resolve(folderName).resolve(fileName);
    }

    private String extractHorizonYear(String horizon) {
        return horizon != null && horizon.contains("-") ? horizon.split("-")[1] : horizon;
    }
}
