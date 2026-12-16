package com.rte_france.antares.datamanager_back.service.common.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.*;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.mapper.AreaMapper;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.mapper.LinkMapper;
import com.rte_france.antares.datamanager_back.mapper.StStorageMapper;
import com.rte_france.antares.datamanager_back.mapper.TrajectoryMapper;
import com.rte_france.antares.datamanager_back.repository.*;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.area_link.AreaFileProcessorService;
import com.rte_france.antares.datamanager_back.service.area_link.LinkFileProcessorService;
import com.rte_france.antares.datamanager_back.service.area_link.LinkMeCoherenceCheckService;
import com.rte_france.antares.datamanager_back.service.area_link.impl.LinkMeProcessorServiceImpl;
import com.rte_france.antares.datamanager_back.service.common.DefaultConfigService;
import com.rte_france.antares.datamanager_back.service.common.TrajectoryService;
import com.rte_france.antares.datamanager_back.service.dsr.DsrCapacityModulationFileProcessorService;
import com.rte_france.antares.datamanager_back.service.flowbased.FlowbasedFileProcessorService;
import com.rte_france.antares.datamanager_back.service.hydro.HydroCoherenceCheckService;
import com.rte_france.antares.datamanager_back.service.hydro.HydroParametersMeFileProcessorService;
import com.rte_france.antares.datamanager_back.service.load.LoadFileProcessorService;
import com.rte_france.antares.datamanager_back.service.load.impl.LoadFileProcessorServiceImpl;
import com.rte_france.antares.datamanager_back.service.misc.impl.MiscFileProcessorServiceImpl;
import com.rte_france.antares.datamanager_back.service.multi_energy.MultiEnergyCoherenceCheckService;
import com.rte_france.antares.datamanager_back.service.res.impl.ResCoherenceCheckService;
import com.rte_france.antares.datamanager_back.service.thermal.*;
import com.rte_france.antares.datamanager_back.service.thermal.impl.ThermalControlsServiceImpl;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.rte_france.antares.datamanager_back.util.AreaNaming.isOthers;
import static com.rte_france.antares.datamanager_back.util.AreaNaming.OTHERS;
import static com.rte_france.antares.datamanager_back.dto.TrajectoryType.*;
import static com.rte_france.antares.datamanager_back.service.hydro.impl.HydroFileProcessorServiceImpl.HYDRO_TYPES;
import static com.rte_france.antares.datamanager_back.service.thermal.impl.ThermalEconomicServiceImpl.SHEET_CO2;
import static com.rte_france.antares.datamanager_back.service.thermal.impl.ThermalEconomicServiceImpl.SHEET_ENR;
import static com.rte_france.antares.datamanager_back.util.TrajectoryPrefixes.*;
import static com.rte_france.antares.datamanager_back.util.Utils.*;


@Slf4j
@Service
@RequiredArgsConstructor
public class TrajectoryServiceImpl implements TrajectoryService {
    private static final String ERROR_TRAJECTORY_IDS_MUST_NOT_BE_EMPTY = "trajectoryIds must not be empty";
    private static final String ERROR_BATCH_DETACH_TRAJECTORIES_FAILED = "Batch detach of trajectories {0} failed";
    private static final String ERROR_NO_LINKS_FOUND = "No links found";
    private static final String ERROR_TRAJECTORY_TYPE_NOT_SUPPORTED = "TrajectoryType {0} is not supported.";
    private static final String ERROR_PROVIDED_TRAJECTORY_TYPE_NOT_SUPPORTED = "The provided trajectory type is not supported.";
    private static final String ERROR_THERMAL_CAPACITY_FILE_NAME_PREFIX = "The trajectory file name must start with '" + THERMAL_CAPACITY_PREFIX + "'";
    private static final String ERROR_NO_VALID_THERMAL_CLUSTER_CAPACITY = "No valid thermal cluster capacity found in the trajectory {0} for area: {1} and horizon: {2}";
    private static final String ERROR_NO_VALID_THERMAL_COMMON_PARAMETER = "No valid thermal common parameter found in the trajectory {0} for area: {1} and horizon: {2}";
    private static final String ERROR_NO_VALID_THERMAL_SPECIFIC_PARAMETER = "No valid thermal specific parameter found in the trajectory {0} for area: {1} and horizon: {2}";
    private static final String ERROR_THERMAL_SPECIFIC_PARAM_AREA_NOT_IN_NODE_COLUMN = "Selected area {0} is not present in the 'node' column of THERMAL Specific Param trajectory {1}";
    private static final String ERROR_STUDY_NOT_FOUND_WITH_ID = "Study not found with id: ";
    private static final String ERROR_NO_CM_AND_MR_TRAJECTORIES_FOUND = "No CM and MR trajectories found in trajectory {0} for horizon {1}";
    private static final String ERROR_MISSING_COST_MODULATION_FILE = "Missing Cost Modulation file in trajectory {0} for horizon {1}";
    private static final String ERROR_MISSING_MUST_RUN_FILE = "Missing Must Run file in trajectory {0} for horizon {1}";
    private static final String ERROR_THERMAL_ECONOMIC_NO_DATA_IN_ENER_CONTENT = "No data in THERMAL Economic trajectory {0} in ener_content tab ";
    private static final String ERROR_MISSING_CO2_EMISSIONS_OR_ENER_CONTENT_DATA = "Missing CO2_emissions /ener_content data in trajectory {0}";
    private static final String ERROR_MISSING_CO2_EMISSIONS_DATA = "Missing CO2_emissions data in trajectory {0}";
    private static final String ERROR_MISSING_ENER_CONTENT_DATA = "Missing ener_content data in trajectory {0}";
    private static final String ERROR_COULD_NOT_FIND_DIRECTORY = "Could not find directory: ";
    private static final String ERROR_STUDY_NOT_FOUND = "Study not found";
    private static final String ERROR_TRAJECTORY_NOT_FOUND = "Trajectory not found";
    private static final String ERROR_LINK_NOT_FOUND = "Link not found";
    private static final String ERROR_AREA_TRAJECTORY_NAME_AND_HORIZON_NOT_NULL = "Area, trajectory name, and horizon must not be null";
    private static final String ERROR_USER_NNI_COULD_NOT_BE_DETERMINED = "User NNI could not be determined";
    private static final String ERROR_TRAJECTORY_NAME_AND_HORIZON_NOT_NULL = "Trajectory name and horizon must not be null";
    private static final String ERROR_ANTARES_PATH_CONFIG_INCOMPLETE = "Antares path configuration is incomplete";
    private static final String ERROR_NO_VALID_LOAD_FILES_FOR_AREA_AND_HORIZON = "No valid load files found in the trajectory path for area: {0} and horizon: {1}";
    private static final String ERROR_NO_VALID_LOAD_FILES_FOR_HORIZON = "No valid load files found in the trajectory path for horizon: {0}";
    private static final String ERROR_LOAD_ME_AREA_NOT_IN_AREA_ME_TRAJECTORY = "No area from the LOAD_ME trajectory is present in AREA_ME trajectory {0}";
    private static final String LOG_NO_AREA_ME_TRAJECTORY_LINKED_SKIP_VALIDATION = "No AREA_ME trajectory linked to study ID: {}. Skipping LOAD_ME area validation.";
    private static final String ERROR_NO_AREAS_FOUND_IN_AREA_ME_TRAJECTORY = "No areas found in AREA_ME trajectory for study ID: {}\"";
    private static final String ERROR_AREA_NOT_FOUND_FOR_STUDY_ID = "Area not found for studyId: {0} ";
    private static final String ERROR_CANT_READ_TRAJECTORY_FILE = "Can't read trajectory file";
    private static final String ERROR_INVALID_TRAJECTORY_TYPE = "Invalid TrajectoryType: ";
    private static final String ERROR_TRAJECTORY_TYPE_NOT_SUPPORTED_NO_DOT = "Trajectory type {0} is not supported";
    private static final String ERROR_VERIFY_PARAM_MODULATION_TRAJECTORY_FAILED = "could not verify param modulation trajectory on selection";
    private static final String ERROR_AREAS_IN_LINKS_FILE_NOT_IN_AREA_TRAJECTORY = "Areas {0} in LINKS file is not present in AREA trajectory";
    private static final String ERROR_OTHER_TRAJECTORIES_LINKED_CONFIRMATION_REQUIRED = "Other trajectories are linked. Confirmation required";
    private static final String ERROR_LOAD_FACTOR_TRAJECTORY_MISSING_EXPECTED_AREA = "Load factor trajectory {0} for area {1} does not contain the expected area {2} for group {3}";

    private final AreaFileProcessorService areaFileProcessorService;

    private final LinkFileProcessorService linkFileProcessorService;

    private final FlowbasedFileProcessorService flowbasedFileProcessorService;

    private final LinkMeProcessorServiceImpl linkMeProcessorServiceImpl;

    private final AntaresDataManagerProperties antaresDataManagerProperties;

    private final TrajectoryRepository trajectoryRepository;

    private final ThermalFileProcessorService thermalFileProcessorService;

    private final ThermalEconomicService thermalEconomicService;

    private final ThermalControlService thermalControlService;

    private final ThermalSpecificFileProcessorService thermalSpecificProcessorService;

    private final ThermalEconomicCostAndRateService thermalEconomicCostAndRateService;

    private final LoadFileProcessorService loadFileProcessorService;

    private final MultiEnergyCoherenceCheckService multiEnergyCoherenceCheckService;

    private final StudyRepository studyRepository;

    private final StudyTrajectoryRepository studyTrajectoryRepository;

    private final DsrCapacityModulationFileProcessorService dsrCapacityModulationFileProcessorService;

    private final AreaConfigRepository areaConfigRepository;

    private final AreaRepository areaRepository;

    private final LinkRepository linkRepository;

    private final WarningRepository warningRepository;

    private final UserService userService;

    private final LoadRepository loadRepository;

    private final StStorageRepository stStorageRepository;

    private final ThermalParamModulationService thermalParamModulationService;

    private final MiscClusterCapacityRepository miscClusterCapacityRepository;

    private final DefaultConfigService defaultConfigService;

    private final ResCoherenceCheckService resCoherenceCheckService;

    private final HydroCoherenceCheckService hydroCoherenceCheckService;

    private final LinkMeCoherenceCheckService linkMeCoherenceCheckService;

    private final HydroParametersMeFileProcessorService hydroParametersMeFileProcessorService;



    private static final String FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT = "File already processed with same content {0}";
    private static final String NUCLEAR_EPR_FOLDER = "epr";
    private static final String NUCLEAR_SMR_FOLDER = "smr";
    private final LoadFileProcessorServiceImpl loadFileProcessorServiceImpl;

    @Transactional(rollbackFor = {IOException.class})
    @Override
    public TrajectoryEntity processLoadTrajectory(String area, String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        return saveLoadTrajectoriesInDb(area, trajectoryToUse, horizon, studyId);
    }

    @Transactional(rollbackFor = {IOException.class})
    @Override
    public TrajectoryEntity processLoadMeTrajectory(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        return saveLoadMeTrajectoriesInDb(trajectoryToUse, horizon, studyId);
    }


    @Override
    @Transactional
    public void unlinkBatchTrajectoriesFromStudy(Integer studyId, List<Integer> trajectoryIds) {
        Objects.requireNonNull(trajectoryIds);

        var ids = trajectoryIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_TRAJECTORY_IDS_MUST_NOT_BE_EMPTY)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        validateFlowbasedDependenciesAfterLinkRemoval(studyId, ids);

        var requiresCmUnlink = isRemovingLastDsrWithTimeSeries(studyId, ids);
        var cmTrajectories = requiresCmUnlink
                ? trajectoryRepository.findByTypeAndStudyId(TrajectoryType.DSR_CAPACITY_MODULATION.name(), studyId)
                : List.<TrajectoryEntity>of();

        var deleted = studyTrajectoryRepository.deleteByStudyIdAndTrajectoryIds(studyId, ids);
        if (deleted != ids.size()) {
            throw BusinessException.builder()
                    .message(ERROR_BATCH_DETACH_TRAJECTORIES_FAILED)
                    .errorMessageArguments(List.of(ids.toString()))
                    .httpStatus(HttpStatus.CONFLICT)
                    .build();
        }

        if (requiresCmUnlink) {
            cmTrajectories.forEach(cm -> processCmTrajectoryUnlinking(cm, studyId));
        }
    }

    @Override
    @Transactional
    public void unlinkAllTrajectoriesFromStudy(Integer studyId) {
        var links = studyTrajectoryRepository.findById_ScenarioId(studyId);
        if (links.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_NO_LINKS_FOUND)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        var cmTrajectories = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.DSR_CAPACITY_MODULATION.name(), studyId);
        studyTrajectoryRepository.deleteAll(links);
        cmTrajectories.forEach(cm -> processCmTrajectoryUnlinking(cm, studyId));
    }

    @Override
    public List<TrajectoryDataDTO> getTrajectoryDataByTypeAndId(TrajectoryType trajectoryType, Integer trajectoryId) {
        return switch (trajectoryType) {
            case AREA -> areaConfigRepository.findAreaConfigByTrajectoryId(trajectoryId)
                    .stream()
                    .<TrajectoryDataDTO>map(AreaMapper::toAreaTrajectoryDataDTO)
                    .toList();

            case LINK -> linkRepository.findLinkEntitiesByTrajectoryIdIs(trajectoryId)
                    .stream()
                    .<TrajectoryDataDTO>map(LinkMapper::toLinkTrajectoryDataDTO)
                    .toList();

            case STS -> stStorageRepository.findStStorageEntitiesByTrajectoryId(trajectoryId)
                    .stream()
                    .<TrajectoryDataDTO>map(StStorageMapper::toStStorageTrajectoryDataDTO)
                    .toList();

            default -> throw TechnicalException.builder()
                    .message(ERROR_TRAJECTORY_TYPE_NOT_SUPPORTED)
                    .errorMessageArguments(List.of(trajectoryType.name()))
                    .build();
        };
    }

    @Override
    public Map<String, Integer> countWarningMessage(Integer studyId) {
        return trajectoryRepository.findByTypeAndStudyId(null, studyId).stream()
                .map(trajectory -> {
                    trajectory.setWarningMessages(filterWarningMessages(studyId, trajectory.getWarningMessages()));
                    return trajectory;
                })
                .collect(Collectors.groupingBy(
                        TrajectoryEntity::getType,
                        Collectors.summingInt(trajectory -> trajectory.getWarningMessages() != null ? trajectory.getWarningMessages().size() : 0)
                ));
    }


    /**
     * Processes a trajectory file based on the given type, file name, horizon, and study ID.
     *
     * @param trajectoryType  the type of the trajectory
     * @param trajectoryToUse the name of the trajectory file to use
     * @param horizon         the horizon period in the format yyyy-yyyy
     * @param studyId         the ID of the study
     * @return the processed TrajectoryEntity
     * @throws IOException if an I/O error occurs
     */
    public TrajectoryEntity processTrajectory(TrajectoryType trajectoryType, String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        Path trajectoryFilePath = getTrajectoryFilePath(trajectoryType, trajectoryToUse, "");

        return switch (trajectoryType) {
            case AREA, AREA_ME -> areaFileProcessorService.processAreaFile(trajectoryFilePath, horizon, trajectoryType);
            case LINK -> linkFileProcessorService.processLinkFile(trajectoryFilePath, horizon, studyId);
            case LINK_ME -> linkMeProcessorServiceImpl.processLinkMeFile(trajectoryToUse, horizon, studyId);
            default ->
                    throw TechnicalException.builder()
                            .message(ERROR_PROVIDED_TRAJECTORY_TYPE_NOT_SUPPORTED)
                            .build();
        };
    }

    /**
     * Processes a trajectory file based on the given type, file name, horizon, and study ID.
     *
     * @param trajectoryToUse the name of the trajectory file to use
     * @param horizon         the horizon period in the format yyyy-yyyy
     * @param studyId         the ID of the study
     * @return the processed TrajectoryEntity
     * @throws IOException if an I/O error occurs
     */
    @Transactional(rollbackFor = {IOException.class})
    public TrajectoryEntity processThermalCapacityTrajectory(String trajectoryToUse, String horizon, Integer studyId, boolean isCivilYear, String area, String technology) throws IOException {
        if (trajectoryToUse == null || !trajectoryToUse.toLowerCase().startsWith(THERMAL_CAPACITY_PREFIX)) {
            throw BusinessException.builder()
                    .message(ERROR_THERMAL_CAPACITY_FILE_NAME_PREFIX)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        Path trajectoryFilePath = getTrajectoryFilePath(TrajectoryType.THERMAL_CAPACITY, trajectoryToUse, area);
        ThermalClusterCapacityDto thermalClusterCapacityDto = thermalFileProcessorService.buildThermalClusterCapacityValuesList(trajectoryFilePath, horizon, isCivilYear, area, technology, studyId);
        if (CollectionUtils.isEmpty(thermalClusterCapacityDto.getThermalClusterCapacities())) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryToUse, area, horizon))
                    .message(ERROR_NO_VALID_THERMAL_CLUSTER_CAPACITY)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return thermalFileProcessorService.processThermalCapacityFile(trajectoryFilePath, horizon, thermalClusterCapacityDto, TrajectoryType.THERMAL_CAPACITY, area, technology);

    }

    @Transactional(rollbackFor = {IOException.class})
    @Override
    public TrajectoryEntity processThermalCommonParameterTrajectory(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        Path trajectoryFilePath = getTrajectoryFilePath(TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER, trajectoryToUse, "");
        var params = thermalFileProcessorService.buildThermalCommonParameterValuesList(trajectoryFilePath, horizon, studyId);
        if (CollectionUtils.isEmpty(params)) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryToUse, horizon))
                    .message(ERROR_NO_VALID_THERMAL_COMMON_PARAMETER)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return thermalFileProcessorService.processThermalCommonParameterFile(trajectoryFilePath, horizon, params, TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER);
    }

    /**
     * Processes a thermal-specific parameter trajectory by validating the input data, filtering parameters,
     * and building the corresponding trajectory entity.
     * <p>
     * This method validates the horizon data for the provided trajectory file, filters out invalid or
     * unassociated parameters based on the study areas, and generates a trajectory entity. If required, a
     * warning message is also created to flag missing areas from the trajectory file.
     *
     * @param trajectoryName the name of the trajectory to be processed
     * @param horizon        the specific horizon for which this trajectory applies
     * @param area           the area identifier for which the trajectory pertains
     * @param studyId        the identifier of the study to which this trajectory is linked
     * @return the created and saved trajectory entity
     * @throws IOException if an issue occurs while accessing the trajectory file
     */
    @Transactional(rollbackFor = {IOException.class})
    @Override
    public TrajectoryEntity processThermalSpecificParameterTrajectory(String trajectoryName, String horizon, String area, Integer studyId) throws IOException {
        Path trajectoryFilePath = getTrajectoryFilePath(TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER, trajectoryName, "");
        var params = thermalSpecificProcessorService.buildThermalSpecificParameterValueList(trajectoryName, trajectoryFilePath, horizon, area, studyId);
        if (CollectionUtils.isEmpty(params)) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryName, horizon))
                    .message(ERROR_NO_VALID_THERMAL_SPECIFIC_PARAMETER)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        // Filter out rows whose area is not present in the study AREA trajectory
        List<String> studyAreas = areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA.toString())
                .stream()
                .map(AreaEntity::getName)
                .toList();
        List<String> fileAreas = params.stream()
                .map(ThermalSpecificParametersEntity::getNode)
                .toList();

        // The selected area must be present in the file's 'node' column, except when area equals OTHERS
        if (area != null && !area.isBlank() && !isOthers(area) && !AreaNaming.containsArea(fileAreas, area)) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(area, trajectoryName))
                    .message(ERROR_THERMAL_SPECIFIC_PARAM_AREA_NOT_IN_NODE_COLUMN)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        String createdBy = userService.getCurrentUserDetails() != null ? userService.getCurrentUserDetails().getNni() : "UNKNOWN__USER";

        TrajectoryEntity trajectory = buildTrajectory(trajectoryFilePath, 0, horizon, createdBy, TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER, area, null, null);

        Optional<TrajectoryEntity> existingOpt = trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaAndTechnologyIgnoreCaseOrderByVersionDesc(
                trajectory.getFileName(),
                TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER.name(),
                horizon,
                area,
                null
        );
        if (existingOpt.isPresent() && checkTrajectoryVersion(trajectoryFilePath, existingOpt.get())) {
            trajectory.setVersion(existingOpt.get().getVersion() + 1);
        }

        List<String> missingAreas = studyAreas.stream()
                .filter(sa -> !AreaNaming.containsArea(fileAreas, sa))
                .toList();
        if (!missingAreas.isEmpty()) {
            String message = "Area(s) " + String.join(", ", missingAreas)
                    + " in AREA trajectory is not present in THERMAL Specific Param trajectory "
                    + trajectoryName;
            WarningMessageEntity warning = WarningMessageEntity.builder()
                    .warningContent(message)
                    .warningLevel(WarningLevel.WARNING_LEVEL)
                    .warningCode(WarningCode.THERMAL_SPECIFIC_PARAM_MISSING_AREAS)
                    .study(studyRepository.findById(studyId)
                            .orElseThrow(() -> BusinessException.builder()
                                    .message(ERROR_STUDY_NOT_FOUND_WITH_ID + studyId)
                                    .httpStatus(HttpStatus.NOT_FOUND)
                                    .build()))
                    .creationDate(LocalDateTime.now())
                    .createdBy(createdBy)
                    .isAck(false)
                    .trajectory(trajectory)
                    .build();
            trajectory.setWarningMessages(Set.of(warning));
        }

        return thermalSpecificProcessorService.saveThermalSpecificTrajectory(trajectory, params, TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER);

    }

    @Override
    public TrajectoryEntity processThermalModulationParameterTrajectory(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        Path trajectoryFilePath = buildTrajectoryPath(trajectoryToUse, TrajectoryType.THERMAL_TECHNICAL_MODULATION_PARAMETER);

        String cmFileName = "CM_" + trajectoryToUse + "_" + horizon + ".csv";
        String mrFileName = "MR_" + trajectoryToUse + "_" + horizon + ".csv";

        Path cmFile = findFile(trajectoryFilePath, cmFileName).orElse(null);
        Path mrFile = findFile(trajectoryFilePath, mrFileName).orElse(null);

        if (cmFile == null && mrFile == null) {
            throw BusinessException.builder()
                    .message(ERROR_NO_CM_AND_MR_TRAJECTORIES_FOUND)
                    .errorMessageArguments(List.of(trajectoryToUse, horizon))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        if (cmFile == null) {
            throw BusinessException.builder()
                    .message(ERROR_MISSING_COST_MODULATION_FILE)
                    .errorMessageArguments(List.of(trajectoryToUse, horizon))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        if (mrFile == null) {
            throw BusinessException.builder()
                    .message(ERROR_MISSING_MUST_RUN_FILE)
                    .errorMessageArguments(List.of(trajectoryToUse, horizon))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        List<ThermalModulationParameterEntity> thermalModulationParameters = new ArrayList<>();

        thermalParamModulationService.processThermalModulationSingleFile(trajectoryToUse, horizon,
                studyId, trajectoryFilePath.resolve(cmFileName), cmFileName, thermalModulationParameters, cmFile, "CM");

        thermalParamModulationService.processThermalModulationSingleFile(trajectoryToUse, horizon,
                studyId, trajectoryFilePath.resolve(mrFileName), mrFileName, thermalModulationParameters, mrFile, "MR");

        return thermalParamModulationService.processThermalModulationParameterFile(trajectoryFilePath, horizon, thermalModulationParameters, TrajectoryType.THERMAL_TECHNICAL_MODULATION_PARAMETER);
    }

    @Override
    public TrajectoryEntity processThermalEconomicCostTrajectory(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        Path trajectoryFilePath = getTrajectoryFilePath(TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER, trajectoryToUse, "");
        String oneYearHorizon = horizon.split("-")[1];
        thermalControlService.verifyCostsTrajectory(oneYearHorizon, trajectoryFilePath, trajectoryToUse, studyId);
        var thermalCostTypeEntities = thermalEconomicCostAndRateService.buildThermalEconomicCostValueList(trajectoryToUse, trajectoryFilePath, oneYearHorizon, studyId);
        var thermalRateEntities = thermalEconomicCostAndRateService.buildThermalEconomicRateValueList(trajectoryToUse, trajectoryFilePath, oneYearHorizon, studyId);
        if (CollectionUtils.isEmpty(thermalCostTypeEntities)) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryToUse, horizon))
                    .message(ERROR_NO_VALID_THERMAL_COMMON_PARAMETER)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        return thermalFileProcessorService.processThermalEconomicCostsAndRatesFile(trajectoryFilePath, horizon, thermalCostTypeEntities, thermalRateEntities, TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER);
    }

    @Override
    public TrajectoryEntity processThermalEconomicParameterTrajectory(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        Path trajectoryFilePath = getTrajectoryFilePath(TrajectoryType.THERMAL_ECONOMIC_PARAMETER, trajectoryToUse, "");
        final String fileName = trajectoryFilePath.getFileName().toString();

        try (InputStream inputStream = Files.newInputStream(trajectoryFilePath);
             Workbook workbook = WorkbookFactory.create(inputStream)) {
            Sheet sheetEnr = findHorizonSheet(workbook, SHEET_ENR);
            Sheet sheetCo2 = findHorizonSheet(workbook, SHEET_CO2);
            verifyExistingEconomicSheet(trajectoryToUse, sheetCo2, sheetEnr);

            var economicsCo2Param = thermalEconomicService.buildThermalEconomicCo2ParameterValuesList(fileName, horizon, studyId, sheetCo2);
            var economicsEnerContentParam = thermalEconomicService.buildThermalEconomicEnerContentParameterValuesList(fileName, horizon, studyId, sheetEnr);

            if (CollectionUtils.isEmpty(economicsEnerContentParam)) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(trajectoryToUse))
                        .message(ERROR_THERMAL_ECONOMIC_NO_DATA_IN_ENER_CONTENT)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            return thermalEconomicService.processThermalEconomicParameterFile(trajectoryFilePath, horizon, economicsCo2Param, economicsEnerContentParam, TrajectoryType.THERMAL_ECONOMIC_PARAMETER);
        }
    }

    public static void verifyExistingEconomicSheet(String trajectoryToUse, Sheet sheetCo2, Sheet sheetEnr) {
        if (sheetCo2 == null && sheetEnr == null) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryToUse))
                    .message(ERROR_MISSING_CO2_EMISSIONS_OR_ENER_CONTENT_DATA)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        if (sheetCo2 == null) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryToUse))
                    .message(ERROR_MISSING_CO2_EMISSIONS_DATA)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        if (sheetEnr == null) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryToUse))
                    .message(ERROR_MISSING_ENER_CONTENT_DATA)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();


        }
    }

    public List<TrajectoryEntity> findTrajectoriesByTypeAndFileNameContainsFromDB(TrajectoryType trajectoryType, String horizon, String fileNameContains, String area, String technology) {
        return trajectoryRepository.findTrajectoriesFileNameByTypeAndHorizonAndFileNameContains(trajectoryType.name(), horizon, fileNameContains, area, technology);
    }

    /**
     * Finds trajectories by type from the NAS directory.
     *
     * @param trajectoryType  the type of the trajectory
     * @param area            the area (optional, may be null)
     * @param technology      the technology (optional, may be null)
     * @param fileNameContains filter criteria for file names (optional, may be null)
     * @return a list of FsTrajectoryDTO representing the trajectories
     * @throws BusinessException if business validation fails
     * @throws TechnicalException if technical error occurs
     * @throws IOException if I/O error occurs
     */
    public List<FsTrajectoryDTO> findTrajectoriesByType(TrajectoryType trajectoryType, String area, String technology, String fileNameContains) throws BusinessException, TechnicalException, IOException {
        Path directory = normalizeAndValidateDirectory(trajectoryType, area, technology);
        try (var stream = Files.list(directory.normalize())) {
            return stream
                    .filter(path -> isValidTrajectoryPath(path, trajectoryType, area, technology))
                    .filter(path -> isLoadMeDirectoryValid(trajectoryType, path))
                    .flatMap(path -> getFsTrajectoryDTO(trajectoryType, path).stream())
                    .filter(dto -> fileNameMatches(dto, fileNameContains))
                    .collect(Collectors.groupingBy(FsTrajectoryDTO::getFileName, Collectors.maxBy(Comparator.comparing(FsTrajectoryDTO::getLastModifiedDate))))
                    .values().stream()
                    .flatMap(Optional::stream)
                    .sorted(Comparator.comparing(FsTrajectoryDTO::getLastModifiedDate).reversed())
                    .toList();

        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_COULD_NOT_FIND_DIRECTORY + directory)
                    .build();
        }
    }

    /**
     * Checks if the file name matches the expected prefix for the given trajectory type and technology.
     */
    private boolean matchesPrefix(Path path, TrajectoryType trajectoryType, String technology, String area) {
        String fileName = path.getFileName().toString().toLowerCase();
        String technologyPrefix = (technology == null ? "" : technology.toLowerCase() + "_");
        return switch (trajectoryType) {
            case THERMAL_CAPACITY -> fileName.startsWith(THERMAL_CAPACITY_PREFIX);
            case THERMAL_TECHNICAL_SPECIFIC_PARAMETER -> fileName.startsWith(THERMAL_SPECIFIC_PREFIX);
            case THERMAL_TECHNICAL_COMMON_PARAMETER -> fileName.startsWith(THERMAL_COMMON_PREFIX);
            case LOAD, LOAD_ME, MISC_LOAD, RES_LOAD, THERMAL_TECHNICAL_MODULATION_PARAMETER, HYDRO_SERIES,
                 HYDRO_TECHNICAL_PARAMETERS, HYDRO_PSP_SERIES, HYDRO_PSP_TECHNICAL_PARAMETERS, NUCLEAR_FR_MODULATION,
                 NUCLEAR_FR_TS_LONG_TERM, HYDRO_RESERVOIR_LEVELS_ME, HYDRO_TIME_SERIES_ME, HYDRO_WATER_VALUES_ME -> Files.isDirectory(path);
            case THERMAL_ECONOMIC_COST_PARAMETER -> fileName.startsWith(THERMAL_ECONOMIC_COST_PREFIX);
            case THERMAL_ECONOMIC_PARAMETER -> fileName.startsWith(THERMAL_ECONOMIC_PREFIX);
            case DSR -> fileName.startsWith(DSR_PREFIX);
            case DSR_CAPACITY_MODULATION -> fileName.startsWith(DSR_CAPACITY_PREFIX);
            case STS -> fileName.matches("^" + Pattern.quote(STS_PREFIX) + "(?i:" + Pattern.quote(technology) + ")_.*");
            case MISC_CAPACITY -> fileName.startsWith(MISC_CAPACITY_PREFIX);
            case RES_CAPACITY ->
                    isDefaultArea(area) ? Files.isDirectory(path) : fileName.startsWith(RES_CAPACITY_PREFIX);
            case RES_ZONAL_DISTRIBUTION -> fileName.startsWith(RES_ZONAL_DISTRIBUTION_PREFIX);
            case RES_TECHNOLOGY_DISTRIBUTION ->
                    fileName.startsWith(RES_TECHNOLOGY_DISTRIBUTION_PREFIX + technologyPrefix);
            case LINK -> fileName.startsWith(LINKS_PREFIX);
            case AREA_ME, LINK_ME, CONSTRAINT_ME, EFFICIENCY_ME -> true;
            case NUCLEAR_FR_TALON -> fileName.startsWith(NUCLEAR_TALON_PREFIX);
            case NUCLEAR_FR_TS_ERP -> fileName.startsWith(NUCLEAR_EPR_PREFIX);
            case NUCLEAR_FR_TS_SMR -> fileName.startsWith(NUCLEAR_SMR_PREFIX);
            case SETTINGS -> fileName.startsWith(SETTINGS_PREFIX);
            case SCENARIO_BUILDER -> fileName.startsWith(SCENARIO_BUILDER_PREFIX);
            default -> true;
        };
    }

    /**
     * Validates if a path is a valid trajectory based on type and configuration.
     * A path is valid if it's either a directory trajectory or a relevant file that matches the prefix.
     */
    private boolean isValidTrajectoryPath(Path path, TrajectoryType trajectoryType, String area, String technology) {
        return (isDirectoryTrajectory(path, trajectoryType, area) ||
                (isRelevantFile(path, trajectoryType) && matchesPrefix(path, trajectoryType, technology, area)));
    }

    /**
     * Validates LOAD_ME specific requirements.
     * LOAD_ME directories must contain at least one load_*.csv file.
     */
    private boolean isLoadMeDirectoryValid(TrajectoryType trajectoryType, Path path) {
        if (trajectoryType == TrajectoryType.LOAD_ME && Files.isDirectory(path)) {
            return hasLoadMeCsvFiles(path);
        }
        return true;
    }


    @Override
    public List<TrajectoryDTO> findTrajectoriesByTypeAndStudyId(String trajectoryType, Integer studyId) {
        List<TrajectoryEntity> trajectoryEntities = trajectoryRepository.findByTypeAndStudyId(trajectoryType, studyId).stream()
                .map(trajectory -> {
                    trajectory.setWarningMessages(filterWarningMessages(studyId, trajectory.getWarningMessages()));
                    return trajectory;
                })
                .toList();
        return TrajectoryMapper.toTrajectoryDtos(trajectoryEntities);
    }

    private Set<WarningMessageEntity> filterWarningMessages(Integer
                                                                    studyId, Set<WarningMessageEntity> warningMessages) {
        if (warningMessages == null) {
            return new LinkedHashSet<>();
        }
        return warningMessages.stream()
                .filter(warning -> warning.getStudy().getId().equals(studyId) && isStudyTrajectoryExistById(studyId, warning))
                .sorted(Comparator
                        .comparing(WarningMessageEntity::getIsAck) // ack = true
                        .thenComparing(WarningMessageEntity::getCreationDate, Comparator.reverseOrder()) // decreasing order by date
                )
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }


    @Transactional(rollbackFor = {IOException.class})
    public TrajectoryEntity linkTrajectoryToStudy(Integer trajectoryId, Integer studyId, TrajectoryType type) throws IOException {
        Set<WarningMessageEntity> warningMessageEntities = new HashSet<>();

        StudyEntity study = studyRepository.findById(studyId)
                .orElseThrow(() -> BusinessException.builder()
                        .message(ERROR_STUDY_NOT_FOUND)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build());

        TrajectoryEntity trajectory = trajectoryRepository.findById(trajectoryId)
                .orElseThrow(() -> BusinessException.builder()
                        .message(ERROR_TRAJECTORY_NOT_FOUND)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build());

        Set<TrajectoryType> singleLinkTypes = Set.of(
                TrajectoryType.AREA,
                TrajectoryType.LINK,
                TrajectoryType.LOAD_ME,
                TrajectoryType.AREA_ME,
                TrajectoryType.LINK_ME,
                TrajectoryType.STS_ME,
                TrajectoryType.THERMAL_TECHNICAL_MODULATION_PARAMETER,
                TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER,
                TrajectoryType.THERMAL_ECONOMIC_PARAMETER,
                TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER,
                TrajectoryType.DSR_CAPACITY_MODULATION,
                TrajectoryType.NUCLEAR_FR_MODULATION,
                TrajectoryType.NUCLEAR_FR_TALON,
                TrajectoryType.NUCLEAR_FR_TS_ERP,
                TrajectoryType.NUCLEAR_FR_TS_LONG_TERM,
                TrajectoryType.NUCLEAR_FR_TS_SMR,
                TrajectoryType.P2G_CAPACITY_COST,
                TrajectoryType.SETTINGS,
                TrajectoryType.FLOWBASED,
                TrajectoryType.SCENARIO_BUILDER,
                TrajectoryType.CONSTRAINT_ME,
                TrajectoryType.EFFICIENCY_ME,
                TrajectoryType.HYDRO_RESERVOIR_LEVELS_ME,
                TrajectoryType.HYDRO_TIME_SERIES_ME,
                TrajectoryType.HYDRO_WATER_VALUES_ME,
                TrajectoryType.HYDRO_CAPACITY_ME,
                TrajectoryType.HYDRO_PARAMETERS_ME
        );

        Optional<StudyTrajectoryEntity> existingLink = Optional.empty();
        if (singleLinkTypes.contains(type) && study.getStudyTrajectoryEntities() != null) {
            existingLink = study.getStudyTrajectoryEntities().stream()
                    .filter(st -> st.getTrajectory() != null
                            && st.getTrajectory().getType() != null
                            && st.getTrajectory().getType().equals(trajectory.getType()))
                    .findFirst();
        }

        String userNni = userService.getCurrentUserDetails().getNni();

        Set<TrajectoryType> supportedTypes = Set.of(
                TrajectoryType.AREA,
                TrajectoryType.AREA_ME,
                TrajectoryType.LINK,
                TrajectoryType.LINK_ME,
                TrajectoryType.LOAD_ME,
                TrajectoryType.LOAD,
                TrajectoryType.THERMAL_CAPACITY,
                TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER,
                TrajectoryType.THERMAL_TECHNICAL_MODULATION_PARAMETER,
                TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER,
                TrajectoryType.THERMAL_ECONOMIC_PARAMETER,
                TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER,
                TrajectoryType.MISC_CAPACITY,
                TrajectoryType.MISC_LOAD,
                TrajectoryType.DSR_CAPACITY_MODULATION,
                TrajectoryType.RES_CAPACITY,
                TrajectoryType.RES_LOAD,
                TrajectoryType.RES_ZONAL_DISTRIBUTION,
                TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION,
                TrajectoryType.HYDRO_SERIES,
                TrajectoryType.HYDRO_TECHNICAL_PARAMETERS,
                TrajectoryType.HYDRO_PSP_SERIES,
                TrajectoryType.HYDRO_PSP_TECHNICAL_PARAMETERS,
                TrajectoryType.HYDRO_PARAMETERS_ME,
                TrajectoryType.CONSTRAINT_ME
        );
        if (supportedTypes.contains(TrajectoryType.valueOf(trajectory.getType()))) {
            checkTrajectoryCoherence(studyId, warningMessageEntities, trajectory, userNni);
        }

        String trajectoryType = trajectory.getType();

        if (TrajectoryType.FLOWBASED.name().equals(trajectoryType)) {
            flowbasedFileProcessorService.validateAreasExistInStudy(trajectory.getFlowbasedAreas(), studyId);
            flowbasedFileProcessorService.validateVirtualNodesHvdcLinks(trajectory.getFlowbasedVirtualNodes(), studyId);
        }

        if (TrajectoryType.LINK.name().equals(trajectoryType)) {
            validateSelectedFlowbasedHvdcLinks(studyId, trajectory.getLinkEntities(), List.of());
        }

        // Validation de cohérence entre Hydro Series et Hydro Parameters déjà sélectionnée
        if (TrajectoryType.HYDRO_SERIES.name().equals(trajectoryType) || TrajectoryType.HYDRO_PSP_SERIES.name().equals(trajectoryType)) {
            hydroCoherenceCheckService.validateHydroSeriesCoherence(studyId, trajectory);
        }

        // Validation de cohérence entre Hydro Parameters et Hydro Series déjà sélectionnée
        if (TrajectoryType.HYDRO_TECHNICAL_PARAMETERS.name().equals(trajectoryType) || TrajectoryType.HYDRO_PSP_TECHNICAL_PARAMETERS.name().equals(trajectoryType)) {
            for (var hydroType : HYDRO_TYPES) {
                hydroCoherenceCheckService.validateHydroTechnicalParametersCoherence(studyId, trajectory, hydroType);
            }
        }

        if (TrajectoryType.LOAD_ME.name().equals(trajectoryType)) {
            validateLoadMeAreasAgainstAreaMe(trajectory, studyId);
        }

        if (TrajectoryType.STS_ME.name().equals(trajectoryType) || TrajectoryType.HYDRO_CAPACITY_ME.name().equals(trajectoryType) || TrajectoryType.THERMAL_CAPACITY_ME.name().equals(trajectoryType) || TrajectoryType.EFFICIENCY_ME.name().equals(trajectoryType)) {
            multiEnergyCoherenceCheckService.checkAreaMETrajectoryConsistency(studyId, trajectoryType, trajectory);
        }

        existingLink.ifPresent(studyTrajectoryRepository::delete);

        StudyTrajectoryEntity newLink = StudyTrajectoryEntity.builder()
                .id(StudyTrajectoryKey.builder()
                        .trajectoryId(trajectoryId)
                        .scenarioId(studyId)
                        .build())
                .studyEntity(study)
                .trajectory(trajectory)
                .build();

        StudyTrajectoryEntity saved = studyTrajectoryRepository.save(newLink);
        return saved.getTrajectory();
    }


    @Override
    @Transactional
    public void unlinkTrajectoryFromStudy(Integer trajectoryId, Integer studyId) {
        validateAreaTrajectoryDeletion(trajectoryId, studyId);

        var key = StudyTrajectoryKey.builder()
                .trajectoryId(trajectoryId)
                .scenarioId(studyId)
                .build();

        var studyTrajectory = studyTrajectoryRepository.findById(key)
                .orElseThrow(() -> BusinessException.builder()
                        .message(ERROR_LINK_NOT_FOUND)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build());

        if (TrajectoryType.LINK.name().equals(studyTrajectory.getTrajectory().getType())) {
            validateFlowbasedDependenciesAfterLinkRemoval(studyId, List.of(trajectoryId));
        }

        // First delete associated LINK_ME trajectories if this is AREA_ME
        if (studyTrajectory.getTrajectory().getType().equals(AREA_ME.name())) {
            unlinkLinkMeTrajectoriesToAreaMe(studyId);
        } else {
            // Then delete the main link
            var requiresCmUnlink = isRemovingLastDsrWithTimeSeries(studyId, List.of(trajectoryId));
            var cmTrajectories = requiresCmUnlink
                    ? trajectoryRepository.findByTypeAndStudyId(TrajectoryType.DSR_CAPACITY_MODULATION.name(), studyId)
                    : List.<TrajectoryEntity>of();

            studyTrajectoryRepository.delete(studyTrajectory);

            // Handle CM unlink if needed
            if (requiresCmUnlink) {
                cmTrajectories.forEach(cm -> processCmTrajectoryUnlinking(cm, studyId));
            }
        }
    }

    private void validateFlowbasedDependenciesAfterLinkRemoval(Integer studyId, List<Integer> trajectoryIds) {
        var linkTrajectories = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.LINK.name(), studyId);
        if (linkTrajectories.stream().noneMatch(trajectory -> trajectoryIds.contains(trajectory.getId()))) {
            return;
        }
        var remainingLinks = linkTrajectories.stream()
                .filter(trajectory -> !trajectoryIds.contains(trajectory.getId()))
                .flatMap(trajectory -> trajectory.getLinkEntities().stream())
                .toList();
        validateSelectedFlowbasedHvdcLinks(studyId, remainingLinks, trajectoryIds);
    }

    private void validateSelectedFlowbasedHvdcLinks(Integer studyId, List<LinkEntity> links, List<Integer> removedTrajectoryIds) {
        trajectoryRepository.findByTypeAndStudyId(TrajectoryType.FLOWBASED.name(), studyId).stream()
                .filter(trajectory -> !removedTrajectoryIds.contains(trajectory.getId()))
                .forEach(trajectory -> flowbasedFileProcessorService.validateVirtualNodesHvdcLinks(
                        trajectory.getFlowbasedVirtualNodes(), links));
    }

    /**
     * Unlinks all LINK_ME trajectories from a study when AREA_ME is removed.
     * Retrieves all trajectories linked to the study and removes those of type LINK_ME.
     *
     */
    public void unlinkLinkMeTrajectoriesToAreaMe(Integer studyId) {
        // Get all trajectories linked to the study
        var allStudyTrajectories = studyTrajectoryRepository.findById_ScenarioId(studyId);

        // Filter and unlink ONLY LINK_ME trajectories
        allStudyTrajectories.stream()
                .filter(st -> TrajectoryType.LINK_ME.name().equals(st.getTrajectory().getType()) || AREA_ME.name().equals(st.getTrajectory().getType()))
                .forEach(studyTrajectoryRepository::delete);
    }

    private boolean isRemovingLastDsrWithTimeSeries(Integer studyId, List<Integer> trajectoryIdsToRemove) {
        var currentDsrTs = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.DSR.name(), studyId).stream()
                .filter(this::isDsrWithTimeSeries)
                .map(TrajectoryEntity::getId)
                .toList();

        return !currentDsrTs.isEmpty() && new HashSet<>(trajectoryIdsToRemove).containsAll(currentDsrTs);
    }

    private boolean isDsrWithTimeSeries(TrajectoryEntity trajectory) {
        return trajectory != null
                && TrajectoryType.DSR.name().equals(trajectory.getType())
                && Boolean.TRUE.equals(trajectory.getHasTimeSeries());
    }

    private void processCmTrajectoryUnlinking(TrajectoryEntity cmTrajectory, Integer studyId) {
        var key = StudyTrajectoryKey.builder()
                .trajectoryId(cmTrajectory.getId())
                .scenarioId(studyId)
                .build();

        studyTrajectoryRepository.findById(key).ifPresent(studyTrajectoryRepository::delete);
        log.info("Unlinked CM trajectory: {} from study: {}", cmTrajectory.getFileName(), studyId);
    }

    //********************** Private and utils Methods *****************************//
    //***************************************************************************//
    //***************************************************************************//


    public boolean isStudyTrajectoryExistById(Integer studyId, WarningMessageEntity warning) {
        return warning.getSecondTrajectory() == null || studyTrajectoryRepository.findById(StudyTrajectoryKey.builder()
                        .trajectoryId(warning.getSecondTrajectory().getId())
                        .scenarioId(studyId)
                        .build())
                .isPresent();
    }

    /**
     * Processes a load trajectory file based on the given area, trajectory name, and horizon.
     *
     * @param area            the area of the trajectory
     * @param trajectoryToUse the name of the trajectory file to use
     * @param horizon         the horizon period in the format yyyy-yyyy
     * @return the processed TrajectoryEntity
     * @throws IOException if an I/O error occurs
     */
    public TrajectoryEntity saveLoadTrajectoriesInDb(String area, String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        Set<WarningMessageEntity> warningMessageEntities = new HashSet<>();
        if (area == null || trajectoryToUse == null || horizon == null) {
            throw
                    BusinessException.builder()
                            .message(ERROR_AREA_TRAJECTORY_NAME_AND_HORIZON_NOT_NULL)
                            .httpStatus(HttpStatus.BAD_REQUEST)
                            .build();

        }

        if (!isOthers(area)) {
            checkIfAreaIsLinkedToStudy(studyId, area);
        }

        String userNni = Optional.ofNullable(userService.getCurrentUserDetails())
                .map(UserInfoDto::getNni)
                .orElseThrow(() ->
                        BusinessException.builder()
                                .message(ERROR_USER_NNI_COULD_NOT_BE_DETERMINED)
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build());

        // Build and normalize the trajectory path
        Path trajectoryPath = buildTrajectoryPath(trajectoryToUse, TrajectoryType.LOAD);


        // Try to find an existing trajectory
        Optional<TrajectoryEntity> existingTrajectoryOpt = trajectoryRepository
                .findFirstByFileNameAndHorizonAndAreaOrderByVersionDesc(trajectoryToUse, horizon, area);

        if (existingTrajectoryOpt.isPresent()) {
            TrajectoryEntity existingTrajectory = existingTrajectoryOpt.get();
            if ((isSameTrajectory(trajectoryPath, existingTrajectory) && !isOthers(area))
                    || (isOthers(area)
                    && isSameVersionOfOtherLoadTrajectory(existingTrajectory, studyId, trajectoryPath, horizon)
            )
            ) {
                throw BusinessException.builder()
                        .message(FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT)
                        .errorMessageArguments(List.of(trajectoryToUse))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();

            }

            // Update a version and save a new trajectory
            TrajectoryEntity newTrajectory = buildNewLoadTrajectory(trajectoryToUse, horizon, trajectoryPath, userNni);
            newTrajectory.setVersion(existingTrajectory.getVersion() + 1);
            return buildAndSaveLoadTrajectory(area, horizon, trajectoryPath, newTrajectory, studyId, null);
        }

        // No existing trajectory: create and save new
        TrajectoryEntity newTrajectory = buildNewLoadTrajectory(trajectoryToUse, horizon, trajectoryPath, userNni);
        if (isOthers(area)) {
            warningMessageEntities = loadFileProcessorServiceImpl.checkForMissingLoadFiles(trajectoryPath, horizon, studyId, userNni, newTrajectory);
        }
        return buildAndSaveLoadTrajectory(area, horizon, trajectoryPath, newTrajectory, studyId, warningMessageEntities);
    }

    public TrajectoryEntity saveLoadMeTrajectoriesInDb(String trajectoryToUse, String horizon, Integer studyId) throws IOException {
        if (trajectoryToUse == null || horizon == null) {
            throw BusinessException.builder()
                    .message(ERROR_TRAJECTORY_NAME_AND_HORIZON_NOT_NULL)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        String userNni = Optional.ofNullable(userService.getCurrentUserDetails())
                .map(UserInfoDto::getNni)
                .orElseThrow(() ->
                        BusinessException.builder()
                                .message(ERROR_USER_NNI_COULD_NOT_BE_DETERMINED)
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build());

        // Build and normalize the trajectory path
        Path trajectoryPath = buildTrajectoryPath(trajectoryToUse, TrajectoryType.LOAD_ME);

        // Try to find an existing trajectory
        Optional<TrajectoryEntity> existingTrajectoryOpt = trajectoryRepository
                .findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(trajectoryToUse, horizon, TrajectoryType.LOAD_ME.name());

        if (existingTrajectoryOpt.isPresent()) {
            TrajectoryEntity existingTrajectory = existingTrajectoryOpt.get();
            if (isSameTrajectory(trajectoryPath, existingTrajectory)) {
                throw BusinessException.builder()
                        .message(FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT)
                        .errorMessageArguments(List.of(trajectoryToUse))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }

            // Update version and save a new trajectory
            TrajectoryEntity newTrajectory = buildNewLoadMeTrajectory(trajectoryToUse, horizon, trajectoryPath, userNni);
            newTrajectory.setVersion(existingTrajectory.getVersion() + 1);
            return buildAndSaveLoadMeTrajectory(horizon, trajectoryPath, newTrajectory, studyId);
        }

        // No existing trajectory: create and save new
        TrajectoryEntity newTrajectory = buildNewLoadMeTrajectory(trajectoryToUse, horizon, trajectoryPath, userNni);
        return buildAndSaveLoadMeTrajectory(horizon, trajectoryPath, newTrajectory, studyId);
    }

    private boolean isSameVersionOfOtherLoadTrajectory(TrajectoryEntity existingTrajectory, Integer studyId, Path trajectoryPath, String horizon) {
        List<String> studyAreas = areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA.toString()).stream()
                .map(AreaEntity::getName)
                .toList();

        log.info("Study Areas: {}", studyAreas);
        Set<String> importedAreas = existingTrajectory.getLoadEntities().stream()
                .map(load -> {
                    String[] parts = load.getFileName().split("_");
                    return parts.length > 1 ? parts[1] : "";
                })
                .collect(Collectors.toSet());
        log.info("Imported areas: {}", importedAreas);

        for (String area : studyAreas) {
            if (!AreaNaming.containsArea(importedAreas, area)) {
                String fileName = "load_" + AreaNaming.fileToken(area) + "_" + horizon + ".txt";
                if (Files.exists(trajectoryPath.resolve(fileName))) {
                    log.info("at least one load is not  missing in the file system for area : {}", area);
                    return false;
                }
            }
        }
        log.info("All areas in the study are already imported in the existing trajectory: {}", existingTrajectory.getFileName());

        return true;
    }

    // Utility method to build a trajectory path with checks
    public Path buildTrajectoryPath(String trajectoryToUse, TrajectoryType type) throws IOException {
        String nasDir = antaresDataManagerProperties.getNasDirectory();
        String trajFilePath = antaresDataManagerProperties.getTrajectoryFilePath();
        String directoryByType = getDirectoryByTrajectoryType(type, null, null);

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

        Path trajectoryFilePath = baseDirectory.resolve(trajectoryToUse).normalize();
        if (!trajectoryFilePath.startsWith(baseDirectory)) {
            throw new IOException("Path is outside of the target directory");
        }

        return trajectoryFilePath;
    }


    private TrajectoryEntity buildNewLoadTrajectory(String trajectoryToUse, String horizon, Path trajectoryPath, String userNni) throws IOException {
        //build a new trajectory
        return TrajectoryEntity.builder()
                .fileName(trajectoryToUse)
                .fileSize(Files.size(trajectoryPath))
                .createdBy(userNni)
                .version(1)
                .lastModificationContentDate(Files.getLastModifiedTime(trajectoryPath).toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime())
                .horizon(horizon)
                .checksum("NA")
                .type(TrajectoryType.LOAD.name())
                .creationDate(LocalDateTime.now())
                .build();
    }

    private TrajectoryEntity buildAndSaveLoadTrajectory(String area, String horizon, Path trajectoryPath, TrajectoryEntity loadTrajectory, Integer studyId, Set<WarningMessageEntity> warningMessageEntities) throws IOException {
        List<String> listCustomLoadFilesAlreadyChoosed = new ArrayList<>();
        if (isOthers(area)) {
            listCustomLoadFilesAlreadyChoosed = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.LOAD.name(), studyId)
                    .stream()
                    .map(TrajectoryEntity::getArea)
                    .filter(loadArea -> !isOthers(loadArea))
                    .toList();
        }
        List<String> areaWithStudy = areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA.toString()).stream().map(AreaEntity::getName).toList();

        List<String> loadsFile = getValidLoadFileNamesWithHorizon(trajectoryPath, area, horizon, listCustomLoadFilesAlreadyChoosed, areaWithStudy);
        if (loadsFile.isEmpty()) {

            throw BusinessException.builder()
                    .errorMessageArguments(List.of(area, horizon))
                    .message(ERROR_NO_VALID_LOAD_FILES_FOR_AREA_AND_HORIZON)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        Set<LoadEntity> loadEntities = new HashSet<>();
        for (String loadFileName : loadsFile) {
            // Vérification d'existence par nom de fichier et nom de trajectoire
            Optional<LoadEntity> existingLoad = loadRepository.findByFileNameAndTrajectoryFileName(loadFileName, loadTrajectory.getFileName());
            LoadEntity loadEntity;
            loadEntity = existingLoad.orElseGet(() -> {
                String areaName = extractAreaFromFileName(loadFileName);
                return LoadEntity.builder()
                        .fileName(loadFileName)
                        .area(areaName)
                        .build();
            });

            loadEntity.addTrajectoryEntity(loadTrajectory);
            loadEntities.add(loadEntity);
        }
        loadTrajectory.setLoadEntities(loadEntities);
        loadTrajectory.setArea(area);
        loadTrajectory.setWarningMessages(warningMessageEntities);
        return trajectoryRepository.save(loadTrajectory);
    }

    private TrajectoryEntity buildNewLoadMeTrajectory(String trajectoryToUse, String horizon, Path trajectoryPath, String userNni) throws IOException {
        return TrajectoryEntity.builder()
                .fileName(trajectoryToUse)
                .fileSize(Files.size(trajectoryPath))
                .createdBy(userNni)
                .version(1)
                .lastModificationContentDate(Files.getLastModifiedTime(trajectoryPath).toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime())
                .horizon(horizon)
                .checksum("NA")
                .type(TrajectoryType.LOAD_ME.name())
                .creationDate(LocalDateTime.now())
                .build();
    }

    private TrajectoryEntity buildAndSaveLoadMeTrajectory(String horizon, Path trajectoryPath, TrajectoryEntity loadMeTrajectory, Integer studyId) throws IOException {
        Map<String, String> loadsFileWithAreas = getValidLoadMeFileNamesWithAreas(trajectoryPath, horizon);
        if (loadsFileWithAreas.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(horizon))
                    .message(ERROR_NO_VALID_LOAD_FILES_FOR_HORIZON)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        // Validate that at least one area from AREA_ME is present in LOAD_ME files
        Map<String, String> loadFileWithAreaMe = validateLoadMeAreasAgainstAreaMe(loadsFileWithAreas, loadMeTrajectory.getFileName(), studyId);

        Set<LoadEntity> loadEntities = new HashSet<>();
        for (Map.Entry<String, String> entry : loadFileWithAreaMe.entrySet()) {
            String loadFileName = entry.getKey();
            String area = entry.getValue();

            Optional<LoadEntity> existingLoad = loadRepository.findByFileNameAndTrajectoryFileName(loadFileName, loadMeTrajectory.getFileName());
            LoadEntity loadEntity;
            loadEntity = existingLoad.orElseGet(() -> LoadEntity.builder()
                        .fileName(loadFileName)
                        .area(area)
                        .build());

            loadEntity.addTrajectoryEntity(loadMeTrajectory);
            loadEntities.add(loadEntity);
        }
        if (loadEntities.isEmpty()) {
            throw BusinessException.builder()
                    .message(ERROR_LOAD_ME_AREA_NOT_IN_AREA_ME_TRAJECTORY)
                    .errorMessageArguments(List.of(loadMeTrajectory.getFileName()))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        loadMeTrajectory.setLoadEntities(loadEntities);
        return trajectoryRepository.save(loadMeTrajectory);
    }

    private Map<String, String> getValidLoadMeFileNamesWithAreas(Path dir, String expectedHorizon) throws IOException {
        // Pattern: load_<area>_<horizon>.csv
        Pattern pattern = Pattern.compile("load_([a-zA-Z0-9_]+)_([0-9]{4}-[0-9]{4})\\.csv");
        Map<String, String> loadsFileWithAreas = new LinkedHashMap<>();

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.csv")) {
            for (Path file : stream) {
                String fileName = file.getFileName().toString().toLowerCase();
                Matcher matcher = pattern.matcher(fileName);
                if (matcher.matches()) {
                    String area = matcher.group(1);
                    String horizon = matcher.group(2);
                    if (horizon.equals(expectedHorizon)) {
                        loadsFileWithAreas.put(fileName, area);
                    }
                }
            }
        }
        return loadsFileWithAreas;
    }

    /**
     * Validates LOAD_ME trajectory areas against AREA_ME trajectory areas during attach.
     * Extracts areas from the LoadEntities of the trajectory being attached.
     *
     * @param studyId     the ID of the study
     * @param trajectory  the LOAD_ME trajectory being attached with its LoadEntities
     */
    private void validateLoadMeAreasAgainstAreaMeForTrajectory(Integer studyId, TrajectoryEntity trajectory) {
        // Extract areas from LoadEntities
        if (trajectory.getLoadEntities() == null || trajectory.getLoadEntities().isEmpty()) {
           log.debug("No load entities found in LOAD_ME trajectory: {}", trajectory.getFileName());
           return;
        }

        // Reuse existing validation logic
        validateLoadMeAreasAgainstAreaMe(trajectory, studyId);
    }

    private Map<String, String> validateLoadMeAreasAgainstAreaMe(TrajectoryEntity trajectory, Integer studyId) {
        Map<String, String> loadsFileWithAreas = new HashMap<>();
        if (trajectory.getLoadEntities() != null) {
            for (LoadEntity load : trajectory.getLoadEntities()) {
                if (load.getArea() != null) {
                    loadsFileWithAreas.put(load.getFileName(), load.getArea());
                }
            }
        }

        if (loadsFileWithAreas.isEmpty()) {
            log.debug("No valid areas found in LOAD_ME trajectory: {}", trajectory.getFileName());
            return Collections.emptyMap();
        }

        return validateLoadMeAreasAgainstAreaMe(loadsFileWithAreas, trajectory.getFileName(), studyId);
    }

    private Map<String, String> validateLoadMeAreasAgainstAreaMe(Map<String, String> loadsFileWithAreas, String trajectoryName, Integer studyId) {
        // Get AREA_ME trajectories for the study
        List<TrajectoryEntity> areaMeTrajectories = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.AREA_ME.name(), studyId);

        if (areaMeTrajectories.isEmpty()) {
            // If no AREA_ME trajectory exists, skip validation
            log.debug(LOG_NO_AREA_ME_TRAJECTORY_LINKED_SKIP_VALIDATION, studyId);
            throw BusinessException.builder()
                    .message(LOG_NO_AREA_ME_TRAJECTORY_LINKED_SKIP_VALIDATION)
                    .errorMessageArguments(List.of(trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        // Extract area names from AREA_ME trajectory
        Set<AreaKey> areaMeNames = extractAreaKeysFromAreaConfigs(areaMeTrajectories);

        if (areaMeNames.isEmpty()) {
            log.debug("No areas found in AREA_ME trajectory for study ID: {}", studyId);
            throw BusinessException.builder()
                    .message(ERROR_NO_AREAS_FOUND_IN_AREA_ME_TRAJECTORY)
                    .errorMessageArguments(List.of(trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        // Filter load me file against area me name
        Map<String, String> loadFiles = loadsFileWithAreas.entrySet().stream()
                .filter(entry -> AreaNaming.hasArea(areaMeNames, entry.getValue()))
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue
                ));

        if (loadFiles.isEmpty()) {
            log.error("No area from LOAD_ME trajectory is present in AREA_ME trajectory");
            throw BusinessException.builder()
                    .message(ERROR_LOAD_ME_AREA_NOT_IN_AREA_ME_TRAJECTORY)
                    .errorMessageArguments(List.of(trajectoryName))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        return loadFiles;
    }

    private void checkIfAreaIsLinkedToStudy(Integer studyId, String area) {
        areaRepository.findAreaByNameAndStudyId(area, studyId).orElseThrow(() ->
                BusinessException.builder()
                        .message(ERROR_AREA_NOT_FOUND_FOR_STUDY_ID)
                        .errorMessageArguments(List.of(studyId.toString()))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build());
    }

    public Path getTrajectoryFilePath(TrajectoryType trajectoryType, String trajectoryToUse, String area) throws IOException {
        //build the file path
        Path baseDirectory = Path.of(antaresDataManagerProperties.getNasDirectory())
                .resolve(antaresDataManagerProperties.getTrajectoryFilePath())
                .resolve(getDirectoryByTrajectoryType(trajectoryType, area, null))
                .normalize();

        if (!baseDirectory.endsWith("/")) {
            baseDirectory = baseDirectory.resolve("");
        }

        //download the file
        Path trajectoryFilePath = baseDirectory.resolve(trajectoryToUse + ".xlsx").normalize();
        if (!trajectoryFilePath.startsWith(baseDirectory)) {
            throw new IOException("Path is outside of the target directory");
        }
        return trajectoryFilePath;
    }


    private List<FsTrajectoryDTO> getFsTrajectoryDTO(TrajectoryType trajectoryType, Path path) {
        if (trajectoryType == THERMAL_TECHNICAL_MODULATION_PARAMETER) {
            try {
                return List.of(FsTrajectoryDTO.builder()
                        .fileName(path.getFileName().toString())
                        .type(trajectoryType.name())
                        .lastModifiedDate(Files.getLastModifiedTime(path)
                                .toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime())
                        .build());
            } catch (IOException e) {
                throw TechnicalException.builder()
                        .message(ERROR_CANT_READ_TRAJECTORY_FILE)
                        .cause(e)
                        .build();
            }
        } else {
            List<Path> subdirectories = trajectoryType == FLOWBASED ? listChildDirectories(path) : List.of(path);
            if (!subdirectories.isEmpty()) {
                return createFsTrajectoryDTO(subdirectories, trajectoryType);
            }
        }
        return List.of();
    }


    public Path normalizeAndValidateDirectory(TrajectoryType trajectoryType, String area, String technology) throws IOException {
        String basePath = antaresDataManagerProperties.getNasDirectory();
        String subPath = antaresDataManagerProperties.getTrajectoryFilePath();
        Path baseDirectory = Path.of(basePath).resolve(subPath)
                .resolve(getDirectoryByTrajectoryType(trajectoryType, area, technology))
                .normalize();

        if (!baseDirectory.endsWith("/")) {
            baseDirectory = baseDirectory.resolve("");
        }

        return baseDirectory.normalize();
    }

    private boolean isRelevantFile(Path path, TrajectoryType trajectoryType) {
        return Files.isRegularFile(path) && isValidTrajectoryFile(path, trajectoryType);
    }

    private boolean isRelevantNuclearDirectory(Path path) {
        return !path.getFileName().toString().equalsIgnoreCase(NUCLEAR_EPR_FOLDER) && !path.getFileName().toString().equalsIgnoreCase(NUCLEAR_SMR_FOLDER);
    }

    public boolean isDirectoryTrajectory(Path path, TrajectoryType trajectoryType, String area) {
        return Files.isDirectory(path) &&
                !isDirectoryEmpty(path) &&
                (trajectoryType == TrajectoryType.LOAD
                        || trajectoryType == TrajectoryType.LOAD_ME
                        || trajectoryType == RES_CAPACITY && isDefaultArea(area)
                        || trajectoryType == THERMAL_TECHNICAL_MODULATION_PARAMETER
                        || trajectoryType == TrajectoryType.MISC_LOAD
                        || trajectoryType == TrajectoryType.RES_LOAD
                        || trajectoryType == TrajectoryType.HYDRO_SERIES
                        || trajectoryType == TrajectoryType.HYDRO_TECHNICAL_PARAMETERS
                        || trajectoryType == TrajectoryType.HYDRO_PSP_SERIES
                        || trajectoryType == TrajectoryType.HYDRO_PSP_TECHNICAL_PARAMETERS
                        || trajectoryType == TrajectoryType.NUCLEAR_FR_MODULATION
                        || trajectoryType == TrajectoryType.NUCLEAR_FR_TS_LONG_TERM && isRelevantNuclearDirectory(path)
                        || trajectoryType == TrajectoryType.ADEQUACY_PATCH
                        || trajectoryType == FLOWBASED
                        || trajectoryType == P2G_CAPACITY_COST
                        || trajectoryType == P2G_MARKET_MODULATION
                        || trajectoryType == HYDRO_PARAMETERS_ME
                        || trajectoryType == TrajectoryType.HYDRO_RESERVOIR_LEVELS_ME
                        || trajectoryType == TrajectoryType.HYDRO_TIME_SERIES_ME
                        || trajectoryType == TrajectoryType.HYDRO_WATER_VALUES_ME);
    }

    /**
     * Checks if a directory is empty.
     *
     * @param path the directory path
     * @return true if the directory is empty, false otherwise
     */
    public boolean isDirectoryEmpty(Path path) {
        try {
            return Files.list(path).findFirst().isEmpty();
        } catch (IOException e) {
            log.debug("Error checking if directory is empty: {}", path, e);
            return true; // Consider directory as empty if we can't read it
        }
    }

    /**
     * Checks if a directory contains at least one load_*.csv file for LOAD_ME trajectories.
     *
     * @param path the directory path
     * @return true if at least one load_*.csv file exists, false otherwise
     */
    private boolean hasLoadMeCsvFiles(Path path) {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(path, "load_*.csv")) {
            return stream.iterator().hasNext();
        } catch (IOException e) {
            log.debug("Error checking for load_*.csv files in directory: {}", path, e);
            return false;
        }
    }

    private boolean fileNameMatches(FsTrajectoryDTO dto, String fileNameContains) {
        return fileNameContains == null ||
                dto.getFileName().toLowerCase().contains(fileNameContains.toLowerCase());
    }


    private List<FsTrajectoryDTO> createFsTrajectoryDTO(List<Path> paths, TrajectoryType trajectoryType) {
        return paths.stream()
                .map(path -> {
                    try {
                        return FsTrajectoryDTO.builder()
                                .fileName(trajectoryType == FLOWBASED ? path.getParent().getFileName() + "/" + path.getFileName() : path.getFileName().toString())
                                .lastModifiedDate(Files.getLastModifiedTime(path)
                                        .toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime())
                                .type(trajectoryType.name())
                                .build();
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                })
                .toList();
    }

    /**
     * Checks if the file name matches the required prefix for the given TrajectoryType.
     */
    private boolean isValidTrajectoryFile(Path path, TrajectoryType trajectoryType) {
        String fileName = path.getFileName().toString().toLowerCase();

        // Reject temporary Excel files (locked files starting with ~$)
        if (fileName.startsWith("~$")) {
            return false;
        }

        boolean isXlsx = fileName.endsWith(".xlsx");

        return switch (trajectoryType) {
            case AREA -> isXlsx && fileName.startsWith(AREAS_PREFIX);
            case AREA_ME, LINK_ME, CONSTRAINT_ME, EFFICIENCY_ME -> isXlsx;
            case LINK -> isXlsx && fileName.startsWith(LINKS_PREFIX);
            case NUCLEAR_FR_TALON -> isXlsx && fileName.startsWith(NUCLEAR_TALON_PREFIX);
            case NUCLEAR_FR_TS_ERP -> isXlsx && fileName.startsWith(NUCLEAR_EPR_PREFIX);
            case NUCLEAR_FR_TS_SMR -> isXlsx && fileName.startsWith(NUCLEAR_SMR_PREFIX);
            case ADEQUACY_PATCH -> isXlsx;
            default -> isXlsx; // for all other types, only accept .xlsx files
        };
    }


    public String getDirectoryByTrajectoryType(TrajectoryType trajectoryType, String area, String technology) throws IOException {
        return switch (trajectoryType) {
            case AREA -> antaresDataManagerProperties.getAreaDirectory();
            case AREA_ME -> antaresDataManagerProperties.getAreaMeDirectory();
            case LINK -> antaresDataManagerProperties.getLinkDirectory();
            case LINK_ME -> antaresDataManagerProperties.getLinkMeDirectory();
            case LOAD -> antaresDataManagerProperties.getLoadDirectory();
            case LOAD_ME -> antaresDataManagerProperties.getLoadMeDirectory();
            case THERMAL_CAPACITY -> getThermalCapacityDirectory(area);
            case THERMAL_TECHNICAL_SPECIFIC_PARAMETER,
                 THERMAL_TECHNICAL_COMMON_PARAMETER -> antaresDataManagerProperties.getThermalParameterDirectory();
            case THERMAL_ECONOMIC_COST_PARAMETER -> antaresDataManagerProperties.getThermalCostDirectory();
            case THERMAL_ECONOMIC_PARAMETER -> antaresDataManagerProperties.getThermalEconomicDirectory();
            case THERMAL_TECHNICAL_MODULATION_PARAMETER ->
                    antaresDataManagerProperties.getThermalModulationParameterDirectory();
            case DSR -> antaresDataManagerProperties.getDsrDirectory();
            case DSR_CAPACITY_MODULATION -> antaresDataManagerProperties.getDsrCapacityDirectory();
            case STS -> findChildDirectoryIgnoreCase(Path.of(antaresDataManagerProperties.getNasDirectory())
                    .resolve(antaresDataManagerProperties.getTrajectoryFilePath())
                    .resolve(antaresDataManagerProperties.getStsDirectory()), technology).resolve("clusters").toString();
            case MISC_CAPACITY -> antaresDataManagerProperties.getMiscCapacityDirectory();
            case MISC_LOAD -> antaresDataManagerProperties.getMiscLoadDirectory();
            case RES_CAPACITY -> getResCapacityDirectory(area);
            case RES_LOAD -> antaresDataManagerProperties.getResLoadDirectory();
            case RES_ZONAL_DISTRIBUTION, RES_TECHNOLOGY_DISTRIBUTION ->
                    antaresDataManagerProperties.getResDistributionDirectory();
            case HYDRO_SERIES -> antaresDataManagerProperties.getHydroSeriesDirectory();
            case HYDRO_TECHNICAL_PARAMETERS -> antaresDataManagerProperties.getHydroParametersDirectory();
            case HYDRO_PSP_SERIES -> antaresDataManagerProperties.getPspSeriesDirectory();
            case HYDRO_PSP_TECHNICAL_PARAMETERS -> antaresDataManagerProperties.getPspParametersDirectory();
            case HYDRO_CAPACITY_ME -> antaresDataManagerProperties.getHydroCapacityMeDirectory();
            case HYDRO_PARAMETERS_ME -> antaresDataManagerProperties.getHydroParametersMeDirectory();
            case HYDRO_RESERVOIR_LEVELS_ME -> antaresDataManagerProperties.getHydroReservoirLevelsMeDirectory();
            case HYDRO_TIME_SERIES_ME -> antaresDataManagerProperties.getHydroTimeSeriesMeDirectory();
            case HYDRO_WATER_VALUES_ME -> antaresDataManagerProperties.getHydroWaterValuesMeDirectory();
            case NUCLEAR_FR_MODULATION -> antaresDataManagerProperties.getNuclearModulationDirectory();
            case NUCLEAR_FR_TALON -> antaresDataManagerProperties.getNuclearTalonDirectory();
            case NUCLEAR_FR_TS_ERP -> antaresDataManagerProperties.getNuclearEprDirectory();
            case NUCLEAR_FR_TS_LONG_TERM -> antaresDataManagerProperties.getNuclearLtDirectory();
            case NUCLEAR_FR_TS_SMR -> antaresDataManagerProperties.getNuclearSmrDirectory();
            case ADEQUACY_PATCH -> antaresDataManagerProperties.getAdequacyDirectory();
            case SETTINGS -> antaresDataManagerProperties.getTrajectorySettingsDirectory();
            case FLOWBASED -> antaresDataManagerProperties.getFlowbasedDirectory();
            case SCENARIO_BUILDER -> antaresDataManagerProperties.getScenarioBuilderDirectory();
            case P2G_CAPACITY_COST -> antaresDataManagerProperties.getP2gDirectory();
            case P2G_MARKET_MODULATION -> antaresDataManagerProperties.getP2gMarketModulationDirectory();
            case STS_ME -> antaresDataManagerProperties.getStsMeDirectory();
            case CONSTRAINT_ME -> antaresDataManagerProperties.getConstraintMeDirectory();
            case EFFICIENCY_ME -> antaresDataManagerProperties.getEfficiencyMeDirectory();
            case THERMAL_CAPACITY_ME -> antaresDataManagerProperties.getThermalMeDirectory();
            default -> throw TechnicalException.builder()
                    .message(ERROR_INVALID_TRAJECTORY_TYPE + trajectoryType)
                    .build();
        };
    }

    private String getResCapacityDirectory(String area) {
        Path directory = Path.of(antaresDataManagerProperties.getResCapacityDirectory());
        return findDefaultArea(area).map(directory::resolve).orElse(directory).toString();
    }

    private boolean isDefaultArea(String area) {
        return findDefaultArea(area).isPresent();
    }

    // A default area has its own directory, named as in the default configuration
    private Optional<String> findDefaultArea(String area) {
        return defaultConfigService.fetchAllDefaults().stream()
                .map(DefaultLoadDTO::getName)
                .filter(name -> AreaNaming.sameArea(name, area))
                .findFirst();
    }

    private String getThermalCapacityDirectory(String area) {
        Path directory = Path.of(antaresDataManagerProperties.getThermalCapacityDirectory());
        return findDefaultArea(area).map(directory::resolve).orElse(directory).toString();
    }


    public void checkTrajectoryCoherence(Integer studyId, Set<WarningMessageEntity> warningMessages, TrajectoryEntity trajectory, String userNni) throws IOException {
        String type = trajectory.getType();
        log.info("Coherence check started: studyId={}, trajectoryId={}, type={}, user={}", studyId, trajectory.getId(), type, userNni);

        switch (type) {
            case "LINK" -> {
                log.info("Coherence case LINK: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                checkLinkCoherence(studyId, warningMessages, trajectory, userNni);
            }
            case "LINK_ME" -> {
                log.info("Coherence case LINK_ME: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                linkMeCoherenceCheckService.validateLinkMeCoherence(studyId, trajectory);
            }
            case "AREA" -> {
                log.info("Coherence case AREA: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                checkAreaCoherence(studyId, warningMessages, trajectory, userNni);
            }
            case "LOAD" -> {
                log.info("Coherence case LOAD: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                warningMessages = verifyLoad(studyId, warningMessages, trajectory, userNni);
            }
            case "THERMAL_CAPACITY" -> {
                log.info("Coherence case THERMAL_CAPACITY: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                verifyThermalCapacity(studyId, trajectory);
            }
            case "THERMAL_TECHNICAL_COMMON_PARAMETER" -> {
                log.info("Coherence case THERMAL_TECHNICAL_COMMON_PARAMETER: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                verifyThermalCommonParameter(studyId, trajectory);
            }
            case "THERMAL_TECHNICAL_SPECIFIC_PARAMETER" -> {
                log.info("Coherence case THERMAL_TECHNICAL_SPECIFIC_PARAMETER: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                verifyThermalSpecificParameter(studyId, trajectory);
            }
            case "THERMAL_ECONOMIC_COST_PARAMETER" -> {
                log.info("Coherence case THERMAL_ECONOMIC_COST_PARAMETER: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                verifyThermalEconomicCostParameter(studyId, trajectory);
            }
            case "THERMAL_ECONOMIC_PARAMETER" -> {
                log.info("Coherence case THERMAL_ECONOMIC_PARAMETER: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                verifyThermalEconomicParameter(studyId, trajectory);
            }
            case "THERMAL_TECHNICAL_MODULATION_PARAMETER" -> {
                log.info("Coherence case THERMAL_TECHNICAL_MODULATION_PARAMETER: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                verifyParamModulation(studyId, trajectory);
            }
            case "MISC_CAPACITY" -> {
                log.info("Coherence case MISC_CAPACITY: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                controlesMiscOnSelectInstalledPowerTrajectory(studyId, trajectory);
            }
            case "MISC_LOAD" -> {
                log.info("Coherence case MISC_LOAD: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                controlesMiscOnSelectLoadFactorTrajectory(studyId, trajectory);
            }
            case "DSR_CAPACITY_MODULATION" -> {
                log.info("Coherence case DSR_CAPACITY_MODULATION: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                verifyDsrCapacityModulation(studyId, trajectory);
            }
            case "RES_TECHNOLOGY_DISTRIBUTION" -> {
                log.info("Coherence case RES_TECHNOLOGY_DISTRIBUTION: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                resCoherenceCheckService.validateIPTDCoherence(studyId, trajectory);
                resCoherenceCheckService.validateLFDTCoherence(studyId, trajectory);
                resCoherenceCheckService.validateDTDZCoherence(studyId, trajectory);
            }
            case "RES_CAPACITY" -> {
                log.info("Coherence case RES_CAPACITY: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                resCoherenceCheckService.validateIPTDCoherence(studyId, trajectory);
                resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, trajectory);
                resCoherenceCheckService.validateLFDTCoherence(studyId, trajectory);
            }
            case "RES_LOAD" -> {
                log.info("Coherence case RES_LOAD: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, trajectory);
                resCoherenceCheckService.validateLFDTCoherence(studyId, trajectory);
            }
            case "RES_ZONAL_DISTRIBUTION" -> {
                log.info("Coherence case RES_ZONAL_DISTRIBUTION: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                resCoherenceCheckService.validateDTDZCoherence(studyId, trajectory);
            }
            case "LOAD_ME" -> {
                log.info("Coherence case LOAD_ME: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                validateLoadMeAreasAgainstAreaMeForTrajectory(studyId, trajectory);
            }
            case "STS_ME", "THERMAL_CAPACITY_ME", "EFFICIENCY_ME", "HYDRO_CAPACITY_ME" -> {
                log.info("Coherence case {}: studyId={}, trajectoryId={}", type, studyId, trajectory.getId());
                multiEnergyCoherenceCheckService.checkAreaMETrajectoryConsistency(studyId, type, trajectory);
            }
            case "HYDRO_SERIES", "HYDRO_PSP_SERIES", "HYDRO_TECHNICAL_PARAMETERS", "HYDRO_PSP_TECHNICAL_PARAMETERS",
                 "HYDRO_ALLOCATION", "HYDRO_PARAMETERS",
                 "NUCLEAR_FR_MODULATION", "NUCLEAR_FR_TALON", "NUCLEAR_FR_TS_ERP", "NUCLEAR_FR_TS_LONG_TERM",
                 "NUCLEAR_FR_TS_SMR",
                 "DSR", "STS", "ADEQUACY_PATCH", "FLOWBASED", "SETTINGS", "SCENARIO_BUILDER", "AREA_ME",
                 "P2G_CAPACITY_COST", "P2G_MARKET_MODULATION", "HYDRO_RESERVOIR_LEVELS_ME", "HYDRO_TIME_SERIES_ME", "HYDRO_WATER_VALUES_ME" -> {
                log.info("Coherence case {}: studyId={}, trajectoryId={}", type, studyId, trajectory.getId());
                // No additional coherence checks needed here; validation is done in linkTrajectoryToStudy
                log.info("No additional coherence check for Hydro trajectory type {} yet", type);
            }
            case "CONSTRAINT_ME" -> {
                log.info("Coherence case CONSTRAINT_ME: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                multiEnergyCoherenceCheckService.validateConstraintMeCoherence(studyId, trajectory);
            }
            case "HYDRO_PARAMETERS_ME" -> {
                log.info("Coherence case HYDRO_PARAMETERS_ME: studyId={}, trajectoryId={}", studyId, trajectory.getId());
                hydroParametersMeFileProcessorService.validateHydroParametersMeCoherence(studyId, trajectory);
            }

            default -> {
                log.info("Coherence case default (unsupported type): studyId={}, trajectoryId={}, type={}", studyId, trajectory.getId(), type);
                throw TechnicalException.builder()
                        .message(ERROR_TRAJECTORY_TYPE_NOT_SUPPORTED_NO_DOT)
                        .errorMessageArguments(List.of(type))
                        .build();
            }
        }

        warningMessages.forEach(warning -> warning.setTrajectory(trajectory));
        warningRepository.saveAll(warningMessages);
        log.info("Coherence check completed: studyId={}, trajectoryId={}, type={}, warningCount={}",
                studyId, trajectory.getId(), type, warningMessages.size());
    }

    /**
     * Validates load factor trajectory on selection.
     * Checks that for each installed power trajectory (specific area or OTHERS),
     * there are corresponding load factor trajectories.
     */
    private void controlesMiscOnSelectLoadFactorTrajectory(Integer studyId, TrajectoryEntity trajectory) throws IOException {
        // Get all installed power trajectories for this study
        List<TrajectoryEntity> installedPowerTrajectories = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.MISC_CAPACITY.name(), studyId);

        if (installedPowerTrajectories.isEmpty()) {
            return;
        }

        // Add the trajectory currently being selected
        List<TrajectoryEntity> allLoadFactorTrajectories = new ArrayList<>(
                trajectoryRepository.findByTypeAndStudyId(TrajectoryType.MISC_LOAD.name(), studyId)
        );
        allLoadFactorTrajectories.add(trajectory);

        // Validate each installed power trajectory against available load factors
        for (TrajectoryEntity installedPowerTraj : installedPowerTrajectories) {
            validateInstalledPowerAgainstLoadFactors(studyId, installedPowerTraj, allLoadFactorTrajectories, trajectory.getHorizon());
        }
    }

    /**
     * Validates installed power trajectory on selection.
     * Checks that for each group/cluster in the installed power trajectory,
     * there are corresponding load factor trajectories.
     */
    private void controlesMiscOnSelectInstalledPowerTrajectory(Integer studyId, TrajectoryEntity trajectory) throws IOException {
        List<GroupAreaMiscCapacity> additionalCapacities = miscClusterCapacityRepository.findByTrajectoryId(trajectory.getId());
        controlesMiscInstalledPower(studyId, additionalCapacities, trajectory.getArea(), trajectory.getHorizon());
    }

    /**
     * Validates installed power on import.
     * Checks that for each group/cluster in the installed power trajectory,
     * there are corresponding load factor trajectories.
     */
    public void controlesMiscOnImportInstalledPower(Integer studyId, List<MiscClusterCapacityEntity> miscClusterCapacityEntities, String area) throws IOException {
        Set<GroupAreaMiscCapacity> additionalCapacities = mapToGroupAreaMiscCapacity(miscClusterCapacityEntities);
        controlesMiscInstalledPower(studyId, new ArrayList<>(additionalCapacities), area, null);
    }

    /**
     * Validates load factor on import.
     * Checks that for each group/cluster in the load factor trajectory,
     * there are corresponding installed power trajectories.
     */
    public void controlesMiscOnImportLoadFactor(Integer studyId, String area, String horizon) throws IOException {
        // Get all installed power trajectories for this study
        List<TrajectoryEntity> installedPowerTrajectories = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.MISC_CAPACITY.name(), studyId);

        if (installedPowerTrajectories.isEmpty()) {
            return; // No installed power trajectories yet, import is free
        }

        // Get all load factor trajectories (we're adding a new one during import)
        List<TrajectoryEntity> allLoadFactorTrajectories = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.MISC_LOAD.name(), studyId);

        // Validate each installed power trajectory against available load factors (including the one being imported)
        for (TrajectoryEntity installedPowerTraj : installedPowerTrajectories) {
            validateInstalledPowerAgainstLoadFactors(studyId, installedPowerTraj, allLoadFactorTrajectories, horizon);
        }
    }

    private Set<WarningMessageEntity> verifyLoad(Integer studyId, Set<WarningMessageEntity> warningMessages, TrajectoryEntity trajectory, String userNni) throws IOException {
        if (isOthers(trajectory.getArea())) {
            warningMessages = loadFileProcessorService.checkForMissingLoadByAreaFromDb(
                    trajectory.getHorizon(), studyId, userNni, trajectory);
        }
        return warningMessages;
    }

    private void verifyThermalEconomicParameter(Integer studyId, TrajectoryEntity trajectory) throws IOException {
        var listTechno = trajectory.getThermalEconomicCo2s().stream().map(ThermalEconomicCo2Entity::getFuel).map(String::toLowerCase).collect(Collectors.toSet());
        thermalControlService.verifyThermalFuel(studyId, trajectory.getHorizon(), trajectory.getFileName(), listTechno, TrajectoryType.THERMAL_ECONOMIC_PARAMETER);
    }

    public void verifyThermalEconomicCostParameter(Integer studyId, TrajectoryEntity trajectory) throws IOException {
        var listTechno = trajectory.getThermalCosts().stream().map(cost -> cost.getThermalType().getFuel()).map(String::toLowerCase).collect(Collectors.toSet());
        thermalControlService.verifyThermalFuel(studyId, trajectory.getHorizon(), trajectory.getFileName(), listTechno, TrajectoryType.THERMAL_ECONOMIC_COST_PARAMETER);
    }

    private void verifyThermalCommonParameter(Integer studyId, TrajectoryEntity trajectory) {
        Set<String> commonClusters = trajectory.getThermalCommonParameters().stream()
                .map(param -> param.getThermalClusterRef().getName())
                .collect(Collectors.toSet());
        thermalControlService.checkMissingClusters(
                studyId, trajectory.getHorizon(), commonClusters, TrajectoryType.THERMAL_TECHNICAL_COMMON_PARAMETER, null);
    }

    private void verifyThermalSpecificParameter(Integer studyId, TrajectoryEntity trajectory) {
        Set<String> specificClusters = trajectory.getThermalSpecificParameters().stream()
                .map(param -> ThermalControlsServiceImpl.clusterAreaKey(param.getCluster(), param.getArea()))
                .collect(Collectors.toSet());
        thermalControlService.checkMissingClusters(
                studyId, trajectory.getHorizon(), specificClusters, TrajectoryType.THERMAL_TECHNICAL_SPECIFIC_PARAMETER, trajectory.getArea());
    }

    private void verifyThermalCapacity(Integer studyId, TrajectoryEntity trajectory) {
        thermalControlService.verifyClustersInCommonParamTrajectory(studyId, trajectory.getHorizon(), trajectory.getThermalClusterCapacities());
        thermalControlService.verifyClustersInSpecificParamTrajectory(studyId, trajectory.getHorizon(), trajectory.getThermalClusterCapacities(), trajectory.getArea());

    }

    private void verifyDsrCapacityModulation(Integer studyId, TrajectoryEntity trajectory) throws IOException {
        dsrCapacityModulationFileProcessorService.validateDsrCapacityModulationCoherence(
                trajectory,
                studyId
        );
    }

    public void verifyParamModulation(Integer studyId, TrajectoryEntity trajectory) throws IOException {
        var pathToParamModulation = buildTrajectoryPath(trajectory.getFileName(), TrajectoryType.THERMAL_TECHNICAL_MODULATION_PARAMETER);
        trajectory.getThermalModulationParameters().stream()
                .map(ThermalModulationParameterEntity::getTsName)
                .forEach(paramModulationFileName -> {
                    try {
                        thermalParamModulationService.verifyExistingSpecificClustersOfParamModulation(trajectory.getHorizon(), studyId, pathToParamModulation.resolve(Path.of(paramModulationFileName)), trajectory.getFileName(), paramModulationFileName.startsWith("CM") ? "CM" : "MR");
                    } catch (IOException e) {
                        throw TechnicalException.builder()
                                .message(ERROR_VERIFY_PARAM_MODULATION_TRAJECTORY_FAILED + e.getMessage())
                                .cause(e)
                                .build();

                    }
                });
    }

    public void checkLinkCoherence(Integer studyId, Set<WarningMessageEntity> warningMessageEntities, TrajectoryEntity trajectory, String userNni) {
        var listLink = trajectory.getLinkEntities();
        List<String> areasSavedForScenario = linkFileProcessorService.findListArea(studyId);
        if (!areasSavedForScenario.isEmpty()) {

            Set<String> allMissingAreas = new HashSet<>();
            for (LinkEntity link : listLink) {
                String[] areas = link.getName().split("-");
                for (String area : areas) {
                    if (areasSavedForScenario.stream()
                            .noneMatch(existingArea -> AreaNaming.sameArea(existingArea, area))) {
                        allMissingAreas.add(area);
                    }
                }
            }

            if (!allMissingAreas.isEmpty()) {
                String missingAreasString = String.join(", ", allMissingAreas);
                throw BusinessException.builder()
                        .message(ERROR_AREAS_IN_LINKS_FILE_NOT_IN_AREA_TRAJECTORY)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .errorMessageArguments(List.of(missingAreasString))
                        .build();
            }

            TrajectoryEntity secondTrajectory = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.AREA.name(), studyId)
                    .stream().findFirst().orElse(null);
            linkFileProcessorService.checkConsistencyTrajectoryLinkAndArea(listLink, areasSavedForScenario,
                    warningMessageEntities, studyId, trajectory.getId(), secondTrajectory, userNni);
        }
    }

    private void checkAreaCoherence(Integer
                                            studyId, Set<WarningMessageEntity> warningMessageEntities, TrajectoryEntity trajectory, String userNni) {
        List<String> areasSavedForScenario = trajectory.getAreaConfigEntities().stream()
                .map(area -> area.getArea().getName())
                .toList();
        List<LinkEntity> listLink = linkFileProcessorService.findListLink(studyId);
        if (!listLink.isEmpty()) {
            listLink.forEach(link -> linkFileProcessorService.validateLinkAreas(link.getName(), areasSavedForScenario));
            TrajectoryEntity secondTrajectory = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.LINK.name(), studyId).stream().findFirst().orElse(null);
            linkFileProcessorService.checkConsistencyTrajectoryLinkAndArea(listLink, areasSavedForScenario, warningMessageEntities, studyId, trajectory.getId(), secondTrajectory, userNni);
        }
    }


    private List<TrajectoryEntity> getOtherTrajectoriesLinkedToStudy(Integer studyId, Integer excludedTrajectoryId) {
        return trajectoryRepository.findByTypeAndStudyId(null, studyId)
                .stream()
                .filter(t -> !t.getId().equals(excludedTrajectoryId))
                .toList();
    }


    public void validateAreaTrajectoryDeletion(Integer trajectoryId, Integer studyId) {
        var trajectory = trajectoryRepository.findById(trajectoryId)
                .orElseThrow(() -> BusinessException.builder()
                        .message(ERROR_TRAJECTORY_NOT_FOUND)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build());

        if (trajectory.getType().equals(TrajectoryType.AREA.name())) {
            var others = getOtherTrajectoriesLinkedToStudy(studyId, trajectoryId);
            if (!others.isEmpty()) {
                throw BusinessException.builder()
                        .message(ERROR_OTHER_TRAJECTORIES_LINKED_CONFIRMATION_REQUIRED)
                        .httpStatus(HttpStatus.CONFLICT)
                        .build();
            }
        }
    }

    /**
     * Main validation logic for installed power trajectories.
     * For each group/cluster in installed power:
     * - If area != OTHERS: Look for load factor with same area, fallback to OTHERS
     * - If area = OTHERS: Look for load factor with specific areas and OTHERS
     * If no load factor found, import/selection is free (no exception thrown)
     */
    public void controlesMiscInstalledPower(Integer studyId, List<GroupAreaMiscCapacity> additionalCapacities, String area, String horizon) throws IOException {
        List<TrajectoryEntity> loadFactorTrajectories = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.MISC_LOAD.name(), studyId);

        if (loadFactorTrajectories.isEmpty()) {
            return; // No load factor trajectories yet, selection is free
        }

        List<GroupAreaMiscCapacity> capacities = new ArrayList<>(miscClusterCapacityRepository.findByStudyIdAndArea(studyId, area));
        capacities.addAll(additionalCapacities);

        if (capacities.isEmpty()) {
            return; // No capacities to validate
        }

        // Build the installed power map: GroupClusterKey -> Set<Area>
        Map<MiscFileProcessorServiceImpl.GroupClusterKey, Set<String>> installedPowerMap = buildCapacityAreasMap(capacities);

        // Validate each group/cluster in installed power against load factor trajectories
        for (Map.Entry<MiscFileProcessorServiceImpl.GroupClusterKey, Set<String>> entry : installedPowerMap.entrySet()) {
            MiscFileProcessorServiceImpl.GroupClusterKey groupCluster = entry.getKey();
            Set<String> areasInInstalledPower = entry.getValue();

            validateGroupClusterAreasAgainstLoadFactors(groupCluster, areasInInstalledPower, area, loadFactorTrajectories, horizon);
        }
    }

    /**
     * Validates that for a specific group/cluster in installed power,
     * corresponding load factors exist.
     */
    private void validateGroupClusterAreasAgainstLoadFactors(
            MiscFileProcessorServiceImpl.GroupClusterKey groupCluster, Set<String> areasInInstalledPower, String installedPowerArea,
            List<TrajectoryEntity> loadFactorTrajectories, String horizon)
            throws IOException {

        if (isOthers(installedPowerArea)) {
            // For OTHERS installed power: check specific areas + OTHERS in load factor
            validateOthersInstalledPowerAreasAgainstLoadFactors(groupCluster, areasInInstalledPower, loadFactorTrajectories, horizon);
        } else {
            // For specific area installed power: check same area + fallback to OTHERS
            validateSpecificAreaInstalledPowerAgainstLoadFactors(groupCluster, installedPowerArea, loadFactorTrajectories, horizon);
        }
    }

    /**
     * Validates specific area installed power against load factors.
     * For each area in installed power:
     * 1. Try to find load factor with same area
     * 2. If not found, try to find load factor with OTHERS
     * 3. If neither exists, import/selection is free
     */
    private void validateSpecificAreaInstalledPowerAgainstLoadFactors(
            MiscFileProcessorServiceImpl.GroupClusterKey groupCluster,
            String installedPowerArea,
            List<TrajectoryEntity> loadFactorTrajectories,
            String horizon) throws IOException {

        // Try to find load factor with the same area
        TrajectoryEntity loadFactorWithArea = findLoadFactorForAreaAndGroup(
                loadFactorTrajectories, installedPowerArea, horizon
        );

        if (loadFactorWithArea != null) {
            // Found load factor with same area - verify it
            verifyLoadFactorAreaHeaders(loadFactorWithArea, installedPowerArea, groupCluster, horizon);
        } else {
            // No load factor with same area, try OTHERS
            TrajectoryEntity loadFactorOthers = findLoadFactorForAreaAndGroup(
                    loadFactorTrajectories, OTHERS, horizon
            );

            if (loadFactorOthers != null) {
                // Found OTHERS load factor - verify it
                verifyLoadFactorAreaHeaders(loadFactorOthers, installedPowerArea, groupCluster, horizon);
            }
            // If neither exists, import/selection is free

        }
    }

    /**
     * Validates OTHERS installed power against load factors.
     * For each area in installed power:
     * Check if there's a load factor with that specific area OR the OTHERS load factor
     */
    public void validateOthersInstalledPowerAreasAgainstLoadFactors(
            MiscFileProcessorServiceImpl.GroupClusterKey groupCluster, Set<String> areasInInstalledPower, List<TrajectoryEntity> loadFactorTrajectories, String horizon) throws IOException {

        for (String area : areasInInstalledPower) {
            // Try to find load factor with the specific area
            TrajectoryEntity loadFactorWithArea = findLoadFactorForAreaAndGroup(loadFactorTrajectories, area, horizon);

            //check specific load factor trajectory
            if (loadFactorWithArea != null) {
                verifyLoadFactorAreaHeaders(loadFactorWithArea, area, groupCluster, horizon);
            } else {
                // Try the OTHERS load factor
                TrajectoryEntity loadFactorOthers = findLoadFactorForAreaAndGroup(
                        loadFactorTrajectories, OTHERS, horizon
                );

                if (loadFactorOthers != null) {
                    verifyLoadFactorAreaHeaders(loadFactorOthers, area, groupCluster, horizon);
                }
                // If neither exists, import/selection is free
            }
        }
    }

    /**
     * Finds a load factor trajectory for a specific area and group/cluster.
     */
    private TrajectoryEntity findLoadFactorForAreaAndGroup(
            List<TrajectoryEntity> loadFactorTrajectories,
            String area,
            String horizon) {

        return loadFactorTrajectories.stream()
                .filter(t -> AreaNaming.sameArea(t.getArea(), area))
                .filter(t -> t.getHorizon().equals(horizon) || horizon == null)
                .findFirst()
                .orElse(null);
    }

    /**
     * Verifies that a load factor trajectory contains the expected area header.
     */
    public void verifyLoadFactorAreaHeaders(TrajectoryEntity loadFactorTrajectory, String expectedArea, MiscFileProcessorServiceImpl.GroupClusterKey groupCluster, String horizon)
            throws IOException {

        if (horizon == null) {
            horizon = loadFactorTrajectory.getHorizon();
        }

        Path loadFactorPath = buildTrajectoryPath(loadFactorTrajectory.getFileName(), TrajectoryType.MISC_LOAD);
        List<String> headers = MiscFileProcessorServiceImpl.readHeaderAreas(horizon, loadFactorPath, groupCluster);

        if (!AreaNaming.containsArea(headers, expectedArea)) {
            throw BusinessException.builder()
                    .message(ERROR_LOAD_FACTOR_TRAJECTORY_MISSING_EXPECTED_AREA)
                    .errorMessageArguments(List.of(
                            loadFactorTrajectory.getFileName(),
                            loadFactorTrajectory.getArea(),
                            expectedArea,
                            groupCluster.groupe()
                    ))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    /**
     * Validates installed power trajectory for the given installed power trajectory.
     */
    public void validateInstalledPowerAgainstLoadFactors(
            Integer studyId,
            TrajectoryEntity installedPowerTraj,
            List<TrajectoryEntity> allLoadFactorTrajectories,
            String horizon) throws IOException {

        List<GroupAreaMiscCapacity> capacities = miscClusterCapacityRepository.findByTrajectoryId(installedPowerTraj.getId());

        if (capacities.isEmpty()) {
            return;
        }

        Map<MiscFileProcessorServiceImpl.GroupClusterKey, Set<String>> installedPowerMap = buildCapacityAreasMap(capacities);

        for (Map.Entry<MiscFileProcessorServiceImpl.GroupClusterKey, Set<String>> entry : installedPowerMap.entrySet()) {
            MiscFileProcessorServiceImpl.GroupClusterKey groupCluster = entry.getKey();
            Set<String> areasInInstalledPower = entry.getValue();

            validateGroupClusterAreasAgainstLoadFactors(
                    groupCluster, areasInInstalledPower, installedPowerTraj.getArea(),
                    allLoadFactorTrajectories, horizon
            );
        }
    }

    private static Set<GroupAreaMiscCapacity> mapToGroupAreaMiscCapacity(List<MiscClusterCapacityEntity> miscClusterCapacityEntities) {
        return miscClusterCapacityEntities.stream().map(capacity ->

                new GroupAreaMiscCapacity() {
                    public String getGroupe() {
                        return capacity.getGroupe();
                    }

                    public String getArea() {
                        return capacity.getArea();
                    }

                    public String getCluster() {
                        return capacity.getCluster();
                    }
                }).collect(Collectors.toSet());
    }

    private Map<MiscFileProcessorServiceImpl.GroupClusterKey, Set<String>> buildCapacityAreasMap(List<GroupAreaMiscCapacity> capacities) {

        return capacities.stream()
                .collect(Collectors.groupingBy(
                        e -> new MiscFileProcessorServiceImpl.GroupClusterKey(e.getGroupe(), e.getCluster()),
                        // A blank area can't be a study area: skip it before building the key
                        Collectors.filtering(e -> e.getArea() != null && !e.getArea().isBlank(),
                                Collectors.mapping(e -> AreaKey.of(e.getArea()).value(), Collectors.toSet()))
                ));
    }

    public TrajectoryEntity buildDirectoryTrajectory(String type, String trajectoryToUse, Path trajectoryFilePath, String horizon, String area, String technology) throws IOException, BusinessException {
        String createdBy = Optional.ofNullable(userService.getCurrentUserDetails())
                .map(UserInfoDto::getNni)
                .orElse("UNKNOWN_USER");
        String checksum = "";
        if (P2G_CAPACITY_COST.name().equals(type)) {
            Map<String, List<String>> filesWithSheets = Map.of(
                    trajectoryToUse + "_P2G_capacity.xlsx", List.of("parameters", horizon),
                    trajectoryToUse + "_P2G_costs.xlsx", List.of("costs")
            );
            checksum = calculateDirectoryChecksumWithSpecificSheets(trajectoryFilePath, filesWithSheets);
        } else {
            checksum = calculateDirectoryChecksum(trajectoryFilePath);
        }

        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .fileName(trajectoryToUse)
                .fileSize(Files.size(trajectoryFilePath))
                .creationDate(LocalDateTime.now())
                .createdBy(createdBy)
                .checksum(checksum)
                .lastModificationContentDate(LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(Files.getLastModifiedTime(trajectoryFilePath).toMillis()),
                        ZoneId.systemDefault()))
                .horizon(civilToChevalHorizon(horizon))
                .area(area)
                .technology(technology)
                .type(type)
                .hasTimeSeries(false)
                .build();

        var existingTrajectory = trajectoryRepository.findFirstByFileNameAndTypeAndHorizonAndAreaAndTechnologyIgnoreCaseOrderByVersionDesc(
                trajectoryToUse,
                type,
                horizon,
                area,
                technology);

        if (existingTrajectory.isPresent()) {
            if (existingTrajectory.get().getChecksum().equals(checksum)) {
                throw BusinessException.builder()
                        .message(FILE_ALREADY_PROCESSED_WITH_SAME_CONTENT)
                        .errorMessageArguments(List.of(trajectoryFilePath.getFileName().toString()))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            } else {
                trajectory.setVersion(existingTrajectory.get().getVersion() + 1);
            }
        } else {
            trajectory.setVersion(1);
        }

        return trajectory;
    }
}
