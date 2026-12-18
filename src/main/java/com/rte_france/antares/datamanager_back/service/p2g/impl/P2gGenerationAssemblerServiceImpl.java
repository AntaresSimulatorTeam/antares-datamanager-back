package com.rte_france.antares.datamanager_back.service.p2g.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.P2gClusterGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.P2gGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.P2gPropertiesGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.ResClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.ResClusterPropertiesDto;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class P2gGenerationAssemblerServiceImpl implements P2gGenerationAssemblerService {
    private static final String ERROR_P2G_MARKET_BID_MODULATION_TRAJECTORY_REQUIRED = "P2G market bid modulation trajectory must be linked to the study when a P2G capacity/cost trajectory is present.";
    private static final String ERROR_P2G_DUPLICATE_COST_ENTRY = "Duplicate P2G cost entry found for type {0} in trajectory {1}";
    private static final String ERROR_P2G_MISSING_PARAMETERS_ROW = "Missing P2G parameters row for trajectory {0}";
    private static final String ERROR_P2G_MISSING_COST_ENTRY = "Missing P2G cost entry for type {0} in trajectory {1}";
    private static final String ERROR_P2G_ASSERVI_MISSING_RES_DATA = "P2G asservi is defined for area {0} but RES data is missing for: {1} at this area. " +
            "Check that both a load-factor trajectory and an installed power trajectory are linked for these technologies.";
    private static final String ERROR_P2G_MARKET_MODULATION_COLUMN_NOT_FOUND = "Column {0} not found in file {1} for P2G market modulation trajectory {2}";
    private static final String ERROR_P2G_MARKET_MODULATION_READ_SAVE_FAILED = "Failed to read and save P2G market modulation matrix for file {0} in trajectory {1}";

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
            Function<P2GCapacityEntity, Double> linkCapacityColumn,
            boolean includeFatalBand
    ) {}

    private static final ZoneCapacityColumns BASE_COLUMNS =
            new ZoneCapacityColumns(P2GCapacityEntity::getBaseEff, P2GCapacityEntity::getBaseCapacity, true);
    private static final ZoneCapacityColumns MARG_COLUMNS =
            new ZoneCapacityColumns(P2GCapacityEntity::getMargCapacity, P2GCapacityEntity::getMargCapacity, false);
    private static final ZoneCapacityColumns METHANATION_COLUMNS =
            new ZoneCapacityColumns(P2GCapacityEntity::getMethanationCapacity, P2GCapacityEntity::getMethanationCapacity, false);
    private static final ZoneCapacityColumns ASSERVI_COLUMNS =
            new ZoneCapacityColumns(P2GCapacityEntity::getAsserviCapacity, P2GCapacityEntity::getAsserviCapacity, false);
    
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
                    .message(ERROR_P2G_MARKET_BID_MODULATION_TRAJECTORY_REQUIRED)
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

        validateAsserviResCoverage(study, capacities);

        P2gClusterGenerationDTO.AsserviParameters asserviParameters = buildAsserviParameters(data.parameters(), trajectoryName);

        TrajectoryEntity adequacyTrajectory = adequacySettingsAssemblerService.findAdequacyTrajectory(study).orElse(null);
        Map<AreaKey, String> adequacyModeByArea = adequacySettingsAssemblerService.assembleAdequacyModeByArea(study);

        P2gClusterGenerationDTO base = buildCluster(capacities, requireCost(data.costsByType(), TYPE_BASE, trajectoryName),
                BASE_COLUMNS, null,
                adequacySettingsAssemblerService.resolveMode(ZONE_BASE, adequacyTrajectory, adequacyModeByArea).orElse(null));
        P2gClusterGenerationDTO marg = buildCluster(capacities, requireCost(data.costsByType(), TYPE_MARGINAL, trajectoryName),
                MARG_COLUMNS, null,
                adequacySettingsAssemblerService.resolveMode(ZONE_MARG, adequacyTrajectory, adequacyModeByArea).orElse(null));
        P2gClusterGenerationDTO methanation = buildCluster(capacities, requireCost(data.costsByType(), TYPE_METHANATION, trajectoryName),
                METHANATION_COLUMNS, null,
                adequacySettingsAssemblerService.resolveMode(ZONE_METHANATION, adequacyTrajectory, adequacyModeByArea).orElse(null));
        P2gClusterGenerationDTO asservi = buildCluster(capacities, requireCost(data.costsByType(), TYPE_ASSERVI, trajectoryName),
                ASSERVI_COLUMNS, asserviParameters,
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
                            .message(ERROR_P2G_DUPLICATE_COST_ENTRY)
                            .build();
                }));

        return new P2gRawData(capacities, costsByType, parameters);
    }

    // for sonar: ToDoubleFunc can't replace Function because we need a nullable double
    // and ToDouble returns primitive
    @SuppressWarnings("java:S4276")
    private P2gClusterGenerationDTO buildCluster(
            List<P2GCapacityEntity> capacities,
            P2GCostEntity cost,
            ZoneCapacityColumns columns,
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

        Map<String, P2gClusterGenerationDTO.Link> links = new LinkedHashMap<>();
        for (P2GCapacityEntity capacity : capacities) {
            Double linkCapacity = columns.linkCapacityColumn().apply(capacity);
            if (linkCapacity != null) {
                Double fatalBand = columns.includeFatalBand() ? capacity.getBaseFatalBand() : null;
                links.put(capacity.getArea(), new P2gClusterGenerationDTO.Link(linkCapacity, fatalBand));
            }
        }

        P2gPropertiesGenerationDTO clusterProperties = new P2gPropertiesGenerationDTO(nominalCapacity, cost.getCost(), adequacyPatchMode, ENERGY_COST_SPILLED, ENERGY_COST_UNSUPPLIED);
        return new P2gClusterGenerationDTO(clusterProperties, cost.getModulation(), links, parameters);
    }

    private P2gClusterGenerationDTO.AsserviParameters buildAsserviParameters(List<P2GParametersEntity> parameters, String trajectoryName) {
        P2GParametersEntity entity = parameters.stream().findFirst()
                .orElseThrow(() -> TechnicalException.builder()
                        .errorMessageArguments(List.of(trajectoryName))
                        .message(ERROR_P2G_MISSING_PARAMETERS_ROW)
                        .build());
        return new P2gClusterGenerationDTO.AsserviParameters(entity.getFcElectrolyseur(), entity.getFacteurSurdimensionEnr(), entity.getPartPvMix());
    }

    private P2GCostEntity requireCost(Map<String, P2GCostEntity> costsByType, String type, String trajectoryName) {
        P2GCostEntity cost = costsByType.get(type);
        if (cost == null) {
            throw TechnicalException.builder()
                    .errorMessageArguments(List.of(type, trajectoryName))
                    .message(ERROR_P2G_MISSING_COST_ENTRY)
                    .build();
        }
        return cost;
    }

    private void validateAsserviResCoverage(StudyEntity study, List<P2GCapacityEntity> capacities) {
        List<String> asserviAreas = capacities.stream()
                .filter(c -> c.getAsserviCapacity() != null)
                .map(P2GCapacityEntity::getArea)
                .toList();
        if (asserviAreas.isEmpty()) {
            return;
        }

        Map<AreaKey, Map<String, ResClusterGenerationDto>> resPropsByArea = resGenerationAssemblerService.assembleResProperties(study);
        asserviAreas.forEach(area -> checkAreaHasFcCoverage(area, resPropsByArea.getOrDefault(AreaKey.of(area), Collections.emptyMap())));
    }

    private void checkAreaHasFcCoverage(String area, Map<String, ResClusterGenerationDto> areaResProps) {
        Set<String> groups = areaResProps.values().stream()
                .map(ResClusterGenerationDto::properties)
                .map(ResClusterPropertiesDto::group)
                .collect(Collectors.toSet());

        List<String> missing = new ArrayList<>();
        if (!groups.contains(ResGroupEnum.SOLAR_PV.value())) {
            missing.add(ResGroupEnum.SOLAR_PV.value());
        }
        if (!groups.contains(ResGroupEnum.WIND_ONSHORE.value())) {
            missing.add(ResGroupEnum.WIND_ONSHORE.value());
        }
        if (!missing.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(area, String.join(", ", missing)))
                    .message(ERROR_P2G_ASSERVI_MISSING_RES_DATA)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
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
                        .message(ERROR_P2G_MARKET_MODULATION_COLUMN_NOT_FOUND)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            return nasFileService.saveMatrixToNas(matrix, fileName, outputDir);
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .errorMessageArguments(List.of(fileName, folderName))
                    .message(ERROR_P2G_MARKET_MODULATION_READ_SAVE_FAILED)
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
