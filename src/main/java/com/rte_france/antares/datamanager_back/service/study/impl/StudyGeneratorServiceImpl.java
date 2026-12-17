package com.rte_france.antares.datamanager_back.service.study.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.*;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.mapper.AreaMapper;
import com.rte_france.antares.datamanager_back.repository.StudyRepository;
import com.rte_france.antares.datamanager_back.repository.model.StudyEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.common.impl.NasFileService;
import com.rte_france.antares.datamanager_back.repository.model.settings.AdequacySettingsEntity;
import com.rte_france.antares.datamanager_back.service.adequacy.AdequacySettingsAssemblerService;
import com.rte_france.antares.datamanager_back.service.dsr.DsrGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.service.multi_energy.MultiEnergyService;
import com.rte_france.antares.datamanager_back.service.nuclear.NuclearAvailabilityAssemblerService;
import com.rte_france.antares.datamanager_back.service.nuclear.NuclearAvailabilityAssemblyResult;
import com.rte_france.antares.datamanager_back.service.nuclear.NuclearBindingConstraintAssemblerService;
import com.rte_france.antares.datamanager_back.service.nuclear.NuclearClusterNames;
import com.rte_france.antares.datamanager_back.service.p2g.P2gGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.service.hydro.HydroGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.service.misc.MiscGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.service.res.ResGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.service.sts.StsGenerationAssemblerService;
import com.rte_france.antares.datamanager_back.service.study.*;
import com.rte_france.antares.datamanager_back.service.thermal.AreaClusterRefKey;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalPropertiesAssemblerService;
import com.rte_france.antares.datamanager_back.service.thermal.ThermalSpecificFileProcessorService;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.AreaNaming.StudyAreas;
import com.rte_france.antares.datamanager_back.util.ExecutionTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.text.MessageFormat;
import java.util.*;
import java.util.stream.Collectors;


@Slf4j
@Service
@RequiredArgsConstructor
public class StudyGeneratorServiceImpl implements StudyGeneratorService {
    private static final String ERROR_GENERATING_JSON_FILE_SPACE_COLON = "Error when generating JSON file : ";
    private static final String ERROR_STUDY_NOT_FOUND_WITH_ID_COLON = "Study not found with ID: ";
    private static final String ERROR_NO_TRAJECTORIES_FOUND_FOR_STUDY_CANNOT_BUILD_AREAS_LINKS = "No trajectories found for study id={0}; cannot build areas/links";
    private static final String ERROR_UNHANDLED_TRAJECTORY_FOR_GENERATION_COLON = "Unhandled trajectory for generation: ";
    private static final String ERROR_MISSING_THERMAL_TRAJECTORY_TYPES_COLON = "Missing THERMAL trajectories {0} in study {1} ";
    private static final Set<TrajectoryType> THERMAL_REQUIRED_TYPES = EnumSet.of(
            TrajectoryType.THERMAL_CAPACITY,
            TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER,
            TrajectoryType.THERMAL_TECHNICAL_MODULATION_PARAMETER,
            TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER,
            TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER,
            TrajectoryType.THERMAL_ECONOMIC_PARAMETER);
    private static final String ERROR_CALL_GENERATE_STUDY_FROM_GENERATOR = "Error while call Generate study from generator {0}: {1}";

    private final NasFileService nasFileService;

    private final LoadToJsonService loadToJsonService;
    private final LinksToJsonService linksToJsonService;
    private final StsToJsonService stsToJsonService;
    private final DsrToJsonService dsrToJsonService;
    private final MiscToJsonService miscToJsonService;
    private final ResToJsonService resToJsonService;
    private final ThermalToJsonService thermalToJsonService;
    private final HydroToJsonService hydroToJsonService;
    private final StudyRepository studyRepository;
    private final FlowbasedToJsonService flowbasedToJsonService;

    private final WebClient webClient;

    private final AntaresDataManagerProperties antaresDataManagerProperties;

    private final ThermalPropertiesAssemblerService thermalPropertiesAssemblerService;
    private final StsGenerationAssemblerService stPropertiesAssemblerService;
    private final DsrGenerationAssemblerService dsrPropertiesAssemblerService;
    private final MiscGenerationAssemblerService miscPropertiesAssemblerService;
    private final ResGenerationAssemblerService resGenerationAssemblerService;
    private final HydroGenerationAssemblerService hydroGenerationAssemblerService;
    private final NuclearBindingConstraintAssemblerService nuclearBindingConstraintAssemblerService;
    private final AdequacySettingsAssemblerService adequacySettingsAssemblerService;
    private final AdequacySettingsToJsonService adequacySettingsToJsonService;
    private final NuclearAvailabilityAssemblerService nuclearAvailabilityAssemblerService;
    private final SettingsToJsonService settingsToJsonService;
    private final ScenarioBuilderToJsonService scenarioBuilderToJsonService;
    private final MultiEnergyService multiEnergyService;
    private final P2gGenerationAssemblerService p2gGenerationAssemblerService;
    private final ThermalSpecificFileProcessorService thermalSpecificFileProcessorService;

    private static final String PROPERTIES = "properties";
    private static final String ADEQUACY_PATCH_MODE = "adequacy_patch_mode";


    @Override
    @ExecutionTime("PEGASE_BACK_GENERATION")
    public void buildJsonForStudyGeneration(Integer studyId) throws TechnicalException {
        Map<String, Object> jsonStudyDataForGeneration = buildJsonStudyDataForGeneration(studyId);
        ObjectMapper objectMapper = new ObjectMapper();
        try {
            String generatorJson = objectMapper.writeValueAsString(jsonStudyDataForGeneration);
            String studyJsonDir = antaresDataManagerProperties.getStudyJsonOutputDirectory();
            nasFileService.saveFile(studyId + ".json", generatorJson.getBytes(), studyJsonDir);
            log.info("JSON pour l'étude {} sauvegardé avec succès", studyId);
            log.info("JSON {}", generatorJson);
        } catch (IOException e) {
            log.error("Error when generating study {} : {}", studyId, e.getMessage());
            throw TechnicalException.builder()
                    .message(ERROR_GENERATING_JSON_FILE_SPACE_COLON + e)
                    .cause(e)
                    .build();
        }
    }

    private Map<String, Object> buildJsonStudyDataForGeneration(Integer studyId) throws BusinessException, TechnicalException {

        Optional<StudyEntity> studyEntity = studyRepository.findById(studyId);
        if (studyEntity.isEmpty()) {
            log.error("Study not found with ID: {}", studyId);
            throw TechnicalException.builder()
                    .message(ERROR_STUDY_NOT_FOUND_WITH_ID_COLON + studyId)
                    .build();
        }

        StudyEntity study = studyEntity.get();
        Set<TrajectoryEntity> trajectories = study.getTrajectories();
        log.info("Study found id={} name={} with {} trajectories", studyId, study.getName(), trajectories != null ? trajectories.size() : 0);

        if (trajectories == null || trajectories.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(Integer.toString(studyId)))
                    .message(ERROR_NO_TRAJECTORIES_FOUND_FOR_STUDY_CANNOT_BUILD_AREAS_LINKS)
                    .build();
        }

        validateThermalTrajectoriesPresence(trajectories, study);

        // Get thermal cluster generation DTOs for all trajectories in the study
        var thermalClusterProps = thermalPropertiesAssemblerService.assembleThermalForTrajectories(study);

        // Must run before dispatchTrajectories/area JSON assembly because it produces a result keyed by cluster
        // that both the FR node and y_nuc_modulation node need
        NuclearAvailabilityAssemblyResult nuclearAvailability = nuclearAvailabilityAssemblerService.assembleNuclearAvailability(
                study, thermalClusterProps);

        TrajectoryDispatchResult dispatchResult = dispatchTrajectories(study, trajectories, thermalClusterProps, nuclearAvailability);

        // y_nuc_modulation is a virtual node that only contains nuclear clusters
        dispatchResult.trajectoryOfType(TrajectoryType.NUCLEAR_FR_MODULATION).ifPresent(traj ->
                dispatchResult.areasMap().put("y_nuc_modulation", buildYNucModulationAreaMap(thermalClusterProps, nuclearAvailability)));

        Map<String, Object> innerGeneratorMap = buildInnerGeneratorMap(study, dispatchResult, thermalClusterProps);
        assembleAdequacyModeForStudyAreas(study, innerGeneratorMap);

        Map<String, Object> jsonForGenerator = new TreeMap<>();
        jsonForGenerator.put(study.getName(), innerGeneratorMap);
        return jsonForGenerator;
    }

    /**
     * If at least one thermal trajectory is present, every thermal type in {@link #THERMAL_REQUIRED_TYPES}
     * must be present at least once in the study.
     */
    private void validateThermalTrajectoriesPresence(Set<TrajectoryEntity> trajectories, StudyEntity study) throws BusinessException {
        Set<TrajectoryType> presentTypes = trajectories.stream()
                .map(trajectory -> TrajectoryType.valueOf(trajectory.getType()))
                .filter(THERMAL_REQUIRED_TYPES::contains)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(TrajectoryType.class)));
        if (presentTypes.isEmpty()) {
            return;
        }
        Set<TrajectoryType> requiredTypes = EnumSet.copyOf(THERMAL_REQUIRED_TYPES);
        if (!thermalSpecificFileProcessorService.isParamModulationRequired(study.getHorizon(), study.getId())) {
            requiredTypes.remove(TrajectoryType.THERMAL_TECHNICAL_MODULATION_PARAMETER);
        }
        Set<TrajectoryType> missingTypes = EnumSet.copyOf(requiredTypes);
        missingTypes.removeAll(presentTypes);
        if (!missingTypes.isEmpty()) {
            throw BusinessException.builder()
                    .message(MessageFormat.format(ERROR_MISSING_THERMAL_TRAJECTORY_TYPES_COLON, missingTypes, study.getName()))
                    .build();
        }
    }

    /**
     * {@code singleTrajectoryByType} holds trajectory types that are unique in the study and
     * consumed later like (settings, flowbased, scenario builder, nuclear
     * modulation/talon, P2G capacity-cost/market-modulation). Unlike AREA/LINK which are processed as
     * they are encountered
     */
    private record TrajectoryDispatchResult(Map<String, Object> areasMap, Map<String, Object> linksMap,
                                             Map<TrajectoryType, TrajectoryEntity> singleTrajectoryByType) {

        Optional<TrajectoryEntity> trajectoryOfType(TrajectoryType type) {
            return Optional.ofNullable(singleTrajectoryByType.get(type));
        }
    }

    private TrajectoryDispatchResult dispatchTrajectories(StudyEntity study, Set<TrajectoryEntity> trajectories,
                                                           Map<AreaClusterRefKey, ThermalClusterGenerationDto> thermalClusterProps,
                                                           NuclearAvailabilityAssemblyResult nuclearAvailability) {
        Map<String, Object> areasMap = new TreeMap<>();
        Map<String, Object> linksMap = new TreeMap<>();
        Map<TrajectoryType, TrajectoryEntity> singleTrajectoryByType = new EnumMap<>(TrajectoryType.class);

        for (TrajectoryEntity trajectory : trajectories) {
            var trajectoryType = TrajectoryType.valueOf(trajectory.getType());
            log.info("Processing trajectory fileName={} type={} area={}", trajectory.getFileName(), trajectory.getType(), trajectory.getArea());

            switch (trajectoryType) {
                case AREA -> buildAreasDataMap(study, trajectory, areasMap, thermalClusterProps, nuclearAvailability);
                case LINK -> linksToJsonService.buildLinksDataMap(trajectory, linksMap, study);
                case ADEQUACY_PATCH -> log.warn("Adequacy patch trajectory type is managed in AREA  trajectory: {}", trajectory.getFileName());
                case LOAD ->
                        log.warn("Load trajectory type is managed in AREA  trajectory: {}", trajectory.getFileName());
                case THERMAL_CAPACITY, THERMAL_TECHNICAL_COMMON_PARAMETER, THERMAL_ECONOMIC_COST_PARAMETER,
                     THERMAL_ECONOMIC_PARAMETER,
                     THERMAL_TECHNICAL_SPECIFIC_PARAMETER, THERMAL_TECHNICAL_MODULATION_PARAMETER ->
                        log.warn("Thermal trajectories are managed in AREA  trajectory: {}", trajectory.getFileName());
                case STS ->
                        log.warn("STS trajectories are managed in AREA  trajectory: {}", trajectory.getFileName());
                case DSR, DSR_CAPACITY_MODULATION ->
                        log.warn("DSR trajectories are managed in AREA  trajectory: {}", trajectory.getFileName());
                case MISC_CAPACITY, MISC_LOAD ->
                        log.warn("MISC trajectories are managed in AREA  trajectory: {}", trajectory.getFileName());
                case RES_CAPACITY, RES_LOAD, RES_ZONAL_DISTRIBUTION, RES_TECHNOLOGY_DISTRIBUTION ->
                        log.warn("RES trajectories are managed in AREA trajectory: {}", trajectory.getFileName());
                case HYDRO_TECHNICAL_PARAMETERS, HYDRO_SERIES, HYDRO_PARAMETERS, HYDRO_ALLOCATION ->
                        log.warn("HYDRO trajectories are managed in AREA trajectory: {}", trajectory.getFileName());
                case HYDRO_PSP_SERIES, HYDRO_PSP_TECHNICAL_PARAMETERS ->
                        log.warn("HYDRO PSP trajectories are managed in AREA trajectory: {}", trajectory.getFileName());
                case NUCLEAR_FR_TS_ERP, NUCLEAR_FR_TS_LONG_TERM, NUCLEAR_FR_TS_SMR ->
                        log.warn("NUCLEAR trajectory assembled separately: {}", trajectory.getFileName());
                case SETTINGS, SCENARIO_BUILDER, NUCLEAR_FR_MODULATION, NUCLEAR_FR_TALON, FLOWBASED,
                     P2G_CAPACITY_COST, P2G_MARKET_MODULATION, AREA_ME, LINK_ME, LOAD_ME, STS_ME, EFFICIENCY_ME,
                     CONSTRAINT_ME, HYDRO_CAPACITY_ME, HYDRO_PARAMETERS_ME, HYDRO_RESERVOIR_LEVELS_ME,
                     HYDRO_TIME_SERIES_ME, HYDRO_WATER_VALUES_ME, THERMAL_CAPACITY_ME ->
                        singleTrajectoryByType.put(trajectoryType, trajectory);
                default -> {
                    log.error("Unhandled trajectory type {} for trajectory {}", trajectoryType, trajectory.getFileName());
                    throw TechnicalException.builder()
                            .message(ERROR_UNHANDLED_TRAJECTORY_FOR_GENERATION_COLON + trajectoryType)
                            .build();
                }
            }
        }

        return new TrajectoryDispatchResult(areasMap, linksMap, singleTrajectoryByType);
    }

    private Map<String, Object> buildScenarioBuilderDataMap(TrajectoryEntity trajectory) {
        return scenarioBuilderToJsonService.buildScenarioBuilderMap(trajectory.getId());

    }

    @ExecutionTime
    private Map<String, Object> buildInnerGeneratorMap(StudyEntity study, TrajectoryDispatchResult dispatchResult,
                                                         Map<AreaClusterRefKey, ThermalClusterGenerationDto> thermalClusterProps) {
        Map<String, Object> areasMap = dispatchResult.areasMap();
        Map<String, Object> innerGeneratorMap = new LinkedHashMap<>();
        innerGeneratorMap.put("version", "9.3");

        Map<String, Object> settingsMap = new LinkedHashMap<>();
        Optional<TrajectoryEntity> settingsTrajectory = dispatchResult.trajectoryOfType(TrajectoryType.SETTINGS);
        if (settingsTrajectory.isPresent()) {
            settingsMap.putAll(settingsToJsonService.buildSettingsMap(settingsTrajectory.get().getId()));
        }
        Optional<AdequacySettingsEntity> adequacySettings = adequacySettingsAssemblerService.assembleAdequacySettings(study);
        settingsMap.putAll(adequacySettingsToJsonService.buildAdequacySettingsMap(adequacySettings));
        Optional<TrajectoryEntity> flowbasedTrajectory = dispatchResult.trajectoryOfType(TrajectoryType.FLOWBASED);
        Map<String, Object> flowbasedMap = new TreeMap<>();
        if (flowbasedTrajectory.isPresent()) {
            flowbasedMap = flowbasedToJsonService.buildFlowbasedMap(flowbasedTrajectory.get(), study.getRecalculate());
        }

        Optional<TrajectoryEntity> scenarioBuilderTrajectory = dispatchResult.trajectoryOfType(TrajectoryType.SCENARIO_BUILDER);
        if (scenarioBuilderTrajectory.isPresent()) {
            Map<String, Object> scenarioBuilderMap = buildScenarioBuilderDataMap(scenarioBuilderTrajectory.get());
            if (!scenarioBuilderMap.isEmpty()) {
                settingsMap.put("scenariobuilder", scenarioBuilderMap);
            }
        }

        innerGeneratorMap.put("settings", settingsMap);
        // TODO: get input for random generation flag, maybe also move them somewhere else
        innerGeneratorMap.put("enable_random_ts", true);
        innerGeneratorMap.put("areas", areasMap);
        innerGeneratorMap.put("links", dispatchResult.linksMap());
        innerGeneratorMap.put("flowbased", flowbasedMap);

        dispatchResult.trajectoryOfType(TrajectoryType.P2G_CAPACITY_COST).ifPresent(capacityCostTraj ->
                innerGeneratorMap.put("p2g", p2gGenerationAssemblerService.assembleP2g(
                        study, capacityCostTraj, dispatchResult.trajectoryOfType(TrajectoryType.P2G_MARKET_MODULATION).orElse(null))));

        Map<String, Object> bindingConstraints = buildBindingConstraintsMap(study, dispatchResult, thermalClusterProps);
        if (!bindingConstraints.isEmpty()) {
            innerGeneratorMap.put("binding_constraints", bindingConstraints);
        }

        Optional<TrajectoryEntity> areaMeTrajectory =
                dispatchResult.trajectoryOfType(TrajectoryType.AREA_ME);
        Optional<TrajectoryEntity> efficiencyMeTrajectory =
                dispatchResult.trajectoryOfType(TrajectoryType.EFFICIENCY_ME);
        Optional<TrajectoryEntity> constraintMeTrajectory =
                dispatchResult.trajectoryOfType(TrajectoryType.CONSTRAINT_ME);
        Optional<TrajectoryEntity> hydroCapacityMeTrajectory =
                dispatchResult.trajectoryOfType(TrajectoryType.HYDRO_CAPACITY_ME);
        Optional<TrajectoryEntity> hydroParametersMeTrajectory =
                dispatchResult.trajectoryOfType(TrajectoryType.HYDRO_PARAMETERS_ME);
        Optional<TrajectoryEntity> hydroReservoirLevelsMeTrajectory =
                dispatchResult.trajectoryOfType(TrajectoryType.HYDRO_RESERVOIR_LEVELS_ME);
        Optional<TrajectoryEntity> hydroTimeSeriesMeTrajectory =
                dispatchResult.trajectoryOfType(TrajectoryType.HYDRO_TIME_SERIES_ME);
        Optional<TrajectoryEntity> hydroWaterValuesMeTrajectory =
                dispatchResult.trajectoryOfType(TrajectoryType.HYDRO_WATER_VALUES_ME);

        if (areaMeTrajectory.isPresent() || efficiencyMeTrajectory.isPresent() || constraintMeTrajectory.isPresent()
                || hydroCapacityMeTrajectory.isPresent()) {
            Optional<TrajectoryEntity> linkMeTrajectory =
                    dispatchResult.trajectoryOfType(TrajectoryType.LINK_ME);
            Optional<TrajectoryEntity> loadMeTrajectory =
                    dispatchResult.trajectoryOfType(TrajectoryType.LOAD_ME);
            Optional<TrajectoryEntity> stsMeTrajectory =
                    dispatchResult.trajectoryOfType(TrajectoryType.STS_ME);
            Optional<TrajectoryEntity> thermalMeTrajectory =
                    dispatchResult.trajectoryOfType(TrajectoryType.THERMAL_CAPACITY_ME);

            Map<String, Object> meMap = multiEnergyService.buildMultiEnergyMapWithThermalClusterProps(
                    study,
                    thermalClusterProps,
                    areaMeTrajectory.orElse(null),
                    linkMeTrajectory.orElse(null),
                    loadMeTrajectory.orElse(null),
                    stsMeTrajectory.orElse(null),
                    efficiencyMeTrajectory.orElse(null),
                    constraintMeTrajectory.orElse(null),
                    thermalMeTrajectory.orElse(null),
                    constraintMeTrajectory.orElse(null),
                    hydroCapacityMeTrajectory.orElse(null),
                    hydroParametersMeTrajectory.orElse(null),
                    hydroReservoirLevelsMeTrajectory.orElse(null),
                    hydroTimeSeriesMeTrajectory.orElse(null),
                    hydroWaterValuesMeTrajectory.orElse(null));

            if (meMap != null && !meMap.isEmpty()) {
                innerGeneratorMap.put("ME", meMap);
            }
        }
        return innerGeneratorMap;
    }

    private Map<String, Object> buildBindingConstraintsMap(StudyEntity study, TrajectoryDispatchResult dispatchResult,
                                                             Map<AreaClusterRefKey, ThermalClusterGenerationDto> thermalClusterProps) {
        Map<String, Object> bindingConstraints = new LinkedHashMap<>();
        dispatchResult.trajectoryOfType(TrajectoryType.NUCLEAR_FR_MODULATION).ifPresent(traj ->
                bindingConstraints.put("nuclear_modulation",
                        nuclearBindingConstraintAssemblerService.assembleModulationBindingConstraints(
                                study, traj, extractFrNuclearClusterNames(thermalClusterProps))));
        dispatchResult.trajectoryOfType(TrajectoryType.NUCLEAR_FR_TALON).ifPresent(traj ->
                bindingConstraints.put("nuclear_talon",
                        nuclearBindingConstraintAssemblerService.assembleTalonBindingConstraint(
                                study, traj, extractFrNuclearClusterNames(thermalClusterProps))));
        return bindingConstraints;
    }


    private void buildAreasDataMap(StudyEntity studyEntity, TrajectoryEntity trajectory, Map<String, Object> areasMap,
                                   Map<AreaClusterRefKey, ThermalClusterGenerationDto> thermalClusterProps,
                                   NuclearAvailabilityAssemblyResult nuclearAvailability) throws BusinessException {
        log.info("Construction des areas data pour trajectory={} area={}", trajectory.getFileName(), trajectory.getArea());

        List<AreaDTO> areaDTOs = trajectory.getAreaConfigEntities().stream()
                .map(AreaMapper::toAreaDto)
                .toList();
        StudyAreas studyAreas = StudyAreas.of(areaDTOs.stream().map(AreaDTO::getName).toList());

        // Get LOAD files by area from all study trajectories
        Map<AreaKey, List<String>> listArrowLoadFilesByArea = loadToJsonService.getListArrowLoadFilesByAreaFromStudy(studyEntity);
        log.info("Number of zones LOAD found: {}", listArrowLoadFilesByArea != null ? listArrowLoadFilesByArea.size() : 0);


        var areaStsClusterGenerationDtoMap = stPropertiesAssemblerService.assembleStsProperties(studyEntity);
        log.info("STS cluster props {} entries", areaStsClusterGenerationDtoMap != null ? areaStsClusterGenerationDtoMap.size() : 0);

        var areaDsrClusterGenerationDtoMap = dsrPropertiesAssemblerService.assembleDsrProperties(studyEntity);
        log.info("DSR cluster props {} entries", areaDsrClusterGenerationDtoMap != null ? areaDsrClusterGenerationDtoMap.size() : 0);

        Map<AreaKey, List<MiscGenerationDTO>> areaMiscGenerationDtoMap = miscPropertiesAssemblerService.assembleMiscProperties(studyEntity);
        log.info("Misc generation {} entries", areaMiscGenerationDtoMap != null ? areaMiscGenerationDtoMap.size() : 0);

        var areaResGenerationMap = resGenerationAssemblerService.assembleResProperties(studyEntity);
        log.info("RES generation {} entries", areaResGenerationMap != null ? areaResGenerationMap.size() : 0);

        Map<AreaKey, HydroAreaGenerationDTO> areaHydroGenerationMap = hydroGenerationAssemblerService.assembleHydroProperties(studyEntity);
        log.info("HYDRO generation {} entries", areaHydroGenerationMap != null ? areaHydroGenerationMap.size() : 0);

        AreasGenerationContextDTO context = AreasGenerationContextDTO.builder()
                .arrowLoadFilesByArea(listArrowLoadFilesByArea)
                .clusterPropsByArea(thermalClustersByArea(thermalClusterProps, studyAreas))
                .stsClusterProps(areaStsClusterGenerationDtoMap)
                .dsrClusterProps(areaDsrClusterGenerationDtoMap)
                .miscProps(areaMiscGenerationDtoMap)
                .resProps(areaResGenerationMap)
                .hydroProps(areaHydroGenerationMap)
                .nuclearSeriesByClusterKey(projectByClusterName(nuclearAvailability.seriesByCluster(), studyAreas))
                .nuclearSmrMixageByClusterKey(projectByClusterName(nuclearAvailability.smrMixageByCluster(), studyAreas))
                .build();

        Map<String, Map<String, Object>> areasDataMap = areaDTOs.stream()
                .collect(Collectors.toMap(
                        AreaDTO::getName,
                        areaDTO -> areasMapGenerator(areaDTO, context)
                ));

        areasMap.putAll(areasDataMap);
        log.info("Areas data with {} entries", areasDataMap.size());
    }

    // Thermal clusters of each study area, by the cluster name (DEkf_gas)
    private Map<AreaKey, Map<String, ThermalClusterGenerationDto>> thermalClustersByArea(
            Map<AreaClusterRefKey, ThermalClusterGenerationDto> thermalClusterProps, StudyAreas studyAreas) {
        Map<AreaKey, Map<String, ThermalClusterGenerationDto>> result = new LinkedHashMap<>();
        Optional.ofNullable(thermalClusterProps).orElse(Collections.emptyMap()).forEach((key, dto) ->
                thermalClusterName(key, studyAreas).ifPresent(name ->
                        result.computeIfAbsent(key.area(), area -> new LinkedHashMap<>()).putIfAbsent(name, dto)));
        return result;
    }

    private <T> Map<String, T> projectByClusterName(Map<AreaClusterRefKey, T> byRefKey, StudyAreas studyAreas) {
        Map<String, T> result = new LinkedHashMap<>();
        byRefKey.forEach((key, value) -> thermalClusterName(key, studyAreas).ifPresent(name -> result.put(name, value)));
        return result;
    }

    // Clusters of an area missing from the study are not written in the JSON
    private static Optional<String> thermalClusterName(AreaClusterRefKey key, StudyAreas studyAreas) {
        return studyAreas.contains(key.area())
                ? Optional.of(studyAreas.clusterDisplayName(key.area(), key.thermalClusterRef().getName()))
                : Optional.empty();
    }

    private List<String> extractFrNuclearClusterNames(Map<AreaClusterRefKey, ThermalClusterGenerationDto> thermalClusterProps) {
        return thermalClusterProps.entrySet().stream()
                .filter(entry -> NuclearClusterNames.NUCLEAR_AREA.equals(entry.getKey().area())
                        && NuclearClusterNames.isNuclear(entry.getKey().thermalClusterRef().getName()) && entry.getValue().getEnabled())
                .map(entry -> entry.getKey().thermalClusterRef().getName())
                .distinct()
                .toList();
    }

    private Map<String, Object> buildYNucModulationAreaMap(Map<AreaClusterRefKey, ThermalClusterGenerationDto> thermalClusterProps,
                                                            NuclearAvailabilityAssemblyResult nuclearAvailability) {
        Map<String, ThermalClusterGenerationDto> nonPeakNuclearClusters = new LinkedHashMap<>();
        Map<String, String> yNucSeriesByClusterKey = new LinkedHashMap<>();
        Map<String, NuclearSMRMixageDTO> yNucSmrMixageByClusterKey = new LinkedHashMap<>();

        for (var entry : thermalClusterProps.entrySet()) {
            AreaClusterRefKey key = entry.getKey();
            String name = key.thermalClusterRef().getName();
            if (!NuclearClusterNames.NUCLEAR_AREA.equals(key.area()) || !NuclearClusterNames.isNuclear(name) || NuclearClusterNames.isPeak(name)) {
                continue;
            }
            String yNucKey = "y_nuc_modulation_" + name.toLowerCase(Locale.ROOT);
            nonPeakNuclearClusters.putIfAbsent(yNucKey, entry.getValue());
            Optional.ofNullable(nuclearAvailability.seriesByCluster().get(key))
                    .ifPresent(series -> yNucSeriesByClusterKey.put(yNucKey, series));
            Optional.ofNullable(nuclearAvailability.smrMixageByCluster().get(key))
                    .ifPresent(mixage -> yNucSmrMixageByClusterKey.put(yNucKey, mixage));
        }

        Map<String, Object> areaMap = new LinkedHashMap<>();
        areaMap.put("nuclear", Map.of("clusters",
                thermalToJsonService.thermalsMapGenerator(nonPeakNuclearClusters, yNucSeriesByClusterKey, yNucSmrMixageByClusterKey)));
        return areaMap;
    }

    private void assembleAdequacyModeForStudyAreas(StudyEntity study, Map<String, Object> studyMap) throws BusinessException {
        TrajectoryEntity adequacyTrajectory = adequacySettingsAssemblerService.findAdequacyTrajectory(study).orElse(null);
        Map<AreaKey, String> adequacyModeByArea = adequacySettingsAssemblerService.assembleAdequacyModeByArea(study);

        if (studyMap.get("areas") instanceof Map<?, ?> areasMap) {
            applyAdequacyModeToAreas(areasMap, adequacyTrajectory, adequacyModeByArea);
        }
        if (studyMap.get("ME") instanceof Map<?, ?> multiEnergyMap
                && multiEnergyMap.get("area_me") instanceof Map<?, ?> areasMeMap) {
            applyAdequacyModeToAreas(areasMeMap, adequacyTrajectory, adequacyModeByArea);
        }
    }

    private void applyAdequacyModeToAreas(Map<?, ?> areasMap, TrajectoryEntity adequacyTrajectory,
                                          Map<AreaKey, String> adequacyModeByArea) {
        for (Map.Entry<?, ?> areaEntry : areasMap.entrySet()) {
            String areaName = (String) areaEntry.getKey();
            if (areaEntry.getValue() instanceof Map<?, ?> rawAreaData) {
                Map<String, Object> propertiesMap = getPropertiesMap((Map<String, Object>) rawAreaData);
                adequacySettingsAssemblerService.resolveMode(areaName, adequacyTrajectory, adequacyModeByArea)
                        .ifPresent(mode -> propertiesMap.put(ADEQUACY_PATCH_MODE, mode));
            }
        }
    }

    private static @NonNull Map<String, Object> getPropertiesMap(Map<String, Object> rawAreaData) {
        @SuppressWarnings("unchecked")
        Map<String, Object> areaData = rawAreaData;
        Object propertiesObj = areaData.get(PROPERTIES);
        Map<String, Object> propertiesMap;
        if (propertiesObj instanceof Map<?, ?> propertiesMapRaw) {
            @SuppressWarnings("unchecked")
            Map<String, Object> casted = (Map<String, Object>) propertiesMapRaw;
            propertiesMap = casted;
        } else {
            propertiesMap = new HashMap<>();
            areaData.put(PROPERTIES, propertiesMap);
        }
        return propertiesMap;
    }

    private Map<String, Object> areasMapGenerator(AreaDTO areaDTO, AreasGenerationContextDTO context) {
        log.info("areasMapGenerator invoked for area={}", areaDTO.getName());
        Map<String, Object> areaMap = new HashMap<>();
        Map<String, Object> areaUi = new HashMap<>();
        if (areaDTO.getX() != null) {
            areaUi.put("x", areaDTO.getX().intValue());
        }
        if (areaDTO.getY() != null) {
            areaUi.put("y", Double.valueOf(areaDTO.getY()).intValue());
        }
        List<Integer> colorRgb = new ArrayList<>();
        if (areaDTO.getR() != null) {
            colorRgb.add(Double.valueOf(areaDTO.getR()).intValue());
        }
        if (areaDTO.getG() != null) {
            colorRgb.add(Double.valueOf(areaDTO.getG()).intValue());
        }
        if (areaDTO.getB() != null) {
            colorRgb.add(Double.valueOf(areaDTO.getB()).intValue());
        }
        if (colorRgb.size() == 3) {
            areaUi.put("color_rgb", colorRgb);
        }
        areaMap.put("ui", areaUi);

        Map<String, Object> areaProperties = new HashMap<>();
        areaProperties.put("energy_cost_unsupplied", areaDTO.getUnsuppliedEnergyCost());
        areaProperties.put("energy_cost_spilled", areaDTO.getSpilledEnergyCost());
        areaMap.put(PROPERTIES, areaProperties);

        Map<String, ThermalClusterGenerationDto> allClusters = context.getClusterPropsByArea().get(AreaKey.of(areaDTO.getName()));
        Map<String, ThermalClusterGenerationDto> nonNuclearClusters = new LinkedHashMap<>();
        Map<String, ThermalClusterGenerationDto> nuclearClusters = new LinkedHashMap<>();
        if (allClusters != null) {
            allClusters.forEach((key, dto) -> {
                if (NuclearClusterNames.isNuclear(key)) {
                    nuclearClusters.put(key, dto);
                } else {
                    nonNuclearClusters.put(key, dto);
                }
            });
        }

        Map<String, Object> thermalsMap = thermalToJsonService.thermalsMapGenerator(nonNuclearClusters);
        Map<String, Object> nuclearClustersMap = thermalToJsonService.thermalsMapGenerator(
                nuclearClusters, context.getNuclearSeriesByClusterKey(), context.getNuclearSmrMixageByClusterKey());
        Map<String, Object> stsMap = stsToJsonService.stsMapGenerator(areaDTO.getName(), context.getStsClusterProps());
        Map<String, Object> dsrMap = dsrToJsonService.buildDsrDataMap(areaDTO.getName(), context.getDsrClusterProps());
        Map<String, Object> miscMap = miscToJsonService.buildMiscDataMap(areaDTO.getName(), context.getMiscProps());
        var resMap = resToJsonService.buildResDataMap(areaDTO.getName(), context.getResProps());
        Map<String, Object> hydroMap = hydroToJsonService.buildHydroDataMap(areaDTO.getName(), context.getHydroProps());

        List<String> arrowLoadFiles = context.getArrowLoadFilesByArea().get(AreaKey.of(areaDTO.getName()));
        areaMap.put("loads", arrowLoadFiles != null && !arrowLoadFiles.isEmpty() ? arrowLoadFiles : "No LOAD files for this area");
        areaMap.put("thermals", thermalsMap);
        areaMap.put("nuclear", Map.of("clusters", nuclearClustersMap));
        areaMap.put("sts", stsMap);
        areaMap.put("dsr", dsrMap);
        areaMap.put("misc", miscMap);
        areaMap.put("res", resMap);
        areaMap.put("hydro", hydroMap);

        return areaMap;
    }


    @ExecutionTime("PEGASE_GENERATOR_GENERATION")
    public void callGenerateStudyService(Integer studyId) throws BusinessException {
        log.info("Calling generation service for study id={}", studyId);
        String url = antaresDataManagerProperties.getGeneratorHostUrl() + "/generate_study/?study_id=" + studyId;

        try {
            webClient.post()
                    .uri(url)
                    .exchangeToMono(resp -> {
                        if (resp.statusCode().equals(HttpStatus.OK)) {
                            log.info("Study {} has been successfully generated", studyId);
                            return resp.bodyToMono(String.class);
                        } else {
                            return resp.bodyToMono(String.class)
                                    .defaultIfEmpty("(empty response body)")
                                    .flatMap(body -> {

                                        String msg = String.format("Error while generating study %d: %s", studyId, body);
                                        //remove ({\"detail\":\"Internal Error:) and (\"}) from msg
                                        msg = msg.replaceAll("\\{\"detail\":\"Internal Error: ?", "")
                                                .replace("\"}", "")
                                                .trim();
                                        log.error(msg);
                                        return Mono.error(BusinessException.builder().message(msg).build());
                                    });
                        }
                    })
                    .block();
        } catch (TechnicalException | BusinessException te) {
            throw te;
        } catch (RuntimeException ex) {
            log.error("Erreur lors de l'appel au générateur pour l'étude {} : {}", studyId, ex.getMessage());
            throw TechnicalException.builder()
                    .errorMessageArguments(List.of(Integer.toString(studyId),  ex.getMessage()))
                    .message(ERROR_CALL_GENERATE_STUDY_FROM_GENERATOR)
                    .cause(ex)
                    .build();
        }
    }

}
