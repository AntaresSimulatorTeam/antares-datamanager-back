package com.rte_france.antares.datamanager_back.service.area_link.impl;

import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.LinkRepository;
import com.rte_france.antares.datamanager_back.repository.StudyRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.WarningRepository;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.area_link.LinkFileProcessorService;
import com.rte_france.antares.datamanager_back.service.common.WarningService;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.ExecutionTime;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.ExcelCommonValidator;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.LinksValidator;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.ExcelFileType;
import com.rte_france.antares.datamanager_back.util.excel_file_validators.columns_enum.LinksColumns;
import com.rte_france.antares.datamanager_back.validation.TrajectoryValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static com.rte_france.antares.datamanager_back.util.DecimalUtils.parseDouble;
import static com.rte_france.antares.datamanager_back.util.Utils.*;
import static com.rte_france.antares.datamanager_back.util.excel_file_validators.ExcelCommonValidator.getBooleanCellValue;


/**
 * Service class for processing area files.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LinkFileProcessorServiceImpl implements LinkFileProcessorService {
    private static final String ERROR_LINKS_NOT_ALPHABETICAL = "Error: {0} cannot be imported.\nLinks {1} must be arranged in alphabetical order.";
    private static final String ERROR_HURDLE_COST_NOT_NUMERIC = "Waiting for numeric hurdle_cost value for horizon {0} in parameters sheet";
    private static final String ERROR_BOOLEAN_VALUES_EXPECTED = "Waiting for boolean value(s) in column(s) {0} in {1} trajectory";
    private static final String ERROR_BUILD_LINK_LIST_FAILED = "could not build link list : ";
    private static final String ERROR_HEADER_ROW_MISSING = "Header row is missing in the sheet.";
    private static final String ERROR_HORIZON_NOT_FOUND_IN_HEADER = "Horizon {0} not found in the header row.";
    private static final String ERROR_INVALID_LINK_IN_FILE = "Error: Link {0} in LINKS file is not valid";
    private static final String ERROR_LINK_AREAS_NOT_IN_AREA_TRAJECTORY = "Areas {0} in LINKS file is not present in AREA trajectory";

    private final StudyRepository studyRepository;
    private static final int LINKS_FILE_NAME_MAX_SIZE = TrajectoryValidator.DEFAULT_MAX_LENGTH;
    private final LinkRepository linkRepository;
    private final TrajectoryRepository trajectoryRepository;
    private final WarningService warningService;
    private final WarningRepository warningRepository;
    private final UserService userService;

    /**
     * Processes the given file.
     * If a trajectory with the same file name exists, it updates the trajectory.
     * Otherwise, it creates a new trajectory.
     * It checks also the rules for errors and warnings
     *
     * @param path the path to the file to process
     */
    @Transactional(rollbackFor = {IOException.class})
    public TrajectoryEntity processLinkFile(Path path, String horizon, Integer studyId) throws IOException {
        Set<WarningMessageEntity> warningMessageEntities = new HashSet<>(); // Nouvelle instance locale

        checkIfHorizonExist(path, horizon, TrajectoryType.LINK.name());
        ExcelCommonValidator.checkIfColumnsAreValid(path, ExcelFileType.LINKS, horizon, TrajectoryType.LINK.name(), List.of("parameters"));
        LinksValidator.linksDuplicateAndCellsValuesChecks(path, ExcelFileType.LINKS, horizon);

        Optional<TrajectoryEntity> trajectoryEntity = trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                getFileNameWithoutExtensionAndWithoutPrefix(path.getFileName().toString(), TrajectoryType.LINK.name()), horizon, TrajectoryType.LINK.name()
        );
        String createdBy = userService.getCurrentUserDetails().getNni();

        List<String> areaNames = findListArea(studyId);

        List<LinkEntity> listLink = buildLinkList(path, horizon);

        TrajectoryEntity trajectory;
        if (trajectoryEntity.isPresent() && checkTrajectoryVersion(path, trajectoryEntity.get())) {
            trajectory = buildTrajectory(path, trajectoryEntity.get().getVersion(), horizon, createdBy, TrajectoryType.LINK,null, null, null);
        } else {
            trajectory = buildTrajectory(path, 0, horizon, createdBy, TrajectoryType.LINK,null, null, null);
        }

        validateLinksAlphabeticalOrder(path, horizon, studyId, trajectory);

        TrajectoryEntity secondTrajectory = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.AREA.name(), studyId).stream().findFirst().orElse(null);
        String userNni = findUserNni();

        checkForWarnings(path, horizon, studyId, warningMessageEntities, userNni, trajectory);
        checkConsistencyTrajectoryLinkAndArea(listLink, areaNames, warningMessageEntities, studyId, trajectory.getId(), secondTrajectory, userNni);


        return saveTrajectory(trajectory, listLink, warningMessageEntities);
    }

    private void validateLinksAlphabeticalOrder(Path path, String horizon, Integer studyId, TrajectoryEntity trajectory) {
        List<String> areasSavedForScenario = findListArea(studyId);
        List<String> listLinksAlphabeticalOrder = LinksValidator.checkLinksAlphabeticalOrder(path, horizon, LinksColumns.NAME.getDisplayName(), areasSavedForScenario);
        if (!listLinksAlphabeticalOrder.isEmpty()) {
            var detail = String.join(", ", listLinksAlphabeticalOrder);
            var errorMessage = ERROR_LINKS_NOT_ALPHABETICAL;
            throw BusinessException.builder()
                    .message(errorMessage)
                    .errorMessageArguments(List.of(trajectory.getFileName(), detail))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    /**
     * Check for warnings Isolated Zone, Unilateral link
     * When all values are zero (across both direct and indirect columns) only Isolated Zone
     * warning should be raised
     */
    private void checkForWarnings(Path path, String horizon, Integer studyId, Set<WarningMessageEntity> warningMessageEntities, String userNni, TrajectoryEntity trajectory) {
        List<String> allZeroRows = LinksValidator.checkPowerColumnsForZeroValues(path, horizon);

        List<String> directColumns = LinksColumns.getDirectColumnNames();
        List<String> directUnilateralZeroRows = LinksValidator.areAllValuesZeroInGroup(path, horizon, directColumns);
        directUnilateralZeroRows.removeAll(allZeroRows); // Exclude all-zero rows

        List<String> indirectColumns = LinksColumns.getIndirectColumnNames();
        List<String> indirectUnilateralZeroRows = LinksValidator.areAllValuesZeroInGroup(path, horizon, indirectColumns);
        indirectUnilateralZeroRows.removeAll(allZeroRows); // Exclude all-zero rows

        List<String> allUnilateralZeroRows = new ArrayList<>();
        allUnilateralZeroRows.addAll(directUnilateralZeroRows);
        allUnilateralZeroRows.addAll(indirectUnilateralZeroRows);

        addWarning(warningMessageEntities, allZeroRows, WarningCode.LINKS_ALL_VALUES_ZERO, studyId, userNni, trajectory);
        addWarning(warningMessageEntities, allUnilateralZeroRows, WarningCode.LINKS_UNILATERAL_VALUES_ZERO, studyId, userNni, trajectory);
    }


    private void addWarning(Set<WarningMessageEntity> warningMessages,
                            List<String> warnings,
                            WarningCode warningCode,
                            Integer studyId,
                            String userNni,
                            TrajectoryEntity trajectory) {
        if (warnings.isEmpty()) {
            return;
        }

        String warningContent = String.join(", ", warnings);

        StudyEntity study = studyRepository.findById(studyId).orElseThrow();

        var message = WarningMessageEntity.builder()
                .warningContent(warningService.getMessage(warningCode.value(), warningContent))
                .warningLevel(WarningLevel.WARNING_LEVEL)
                .secondTrajectory(null)
                .warningCode(warningCode)
                .study(study)
                .trajectory(trajectory)
                .creationDate(LocalDateTime.now())
                .createdBy(userNni)
                .isAck(false)
                .build();

        warningMessages.add(message);
    }


    public TrajectoryEntity saveTrajectory(TrajectoryEntity trajectory, List<LinkEntity> linkEntities, Set<WarningMessageEntity> warningMessages) {
        if (trajectory.getFileName() != null) {
            TrajectoryValidator.validateTrajectoryName(trajectory.getFileName(), LINKS_FILE_NAME_MAX_SIZE);
        }

        TrajectoryEntity trajectoryEntity = trajectoryRepository.save(trajectory);
        trajectory.setLinkEntities(linkEntities);
        trajectory.setWarningMessages(warningMessages);
        trajectory.setType(TrajectoryType.LINK.name());

        warningMessages.forEach(warning -> warning.setTrajectory(trajectory));
        warningRepository.saveAll(warningMessages);

        linkEntities.forEach(link -> link.setTrajectory(trajectory));
        linkRepository.saveAll(linkEntities);

        return trajectoryEntity;
    }

    /**
     * Builds a list of area configurations from the given file.
     *
     * @param path the path to the file to process
     * @return a list of area configurations
     */
    private List<LinkEntity> buildLinkList(Path path, String horizon) {
        List<LinkEntity> linkEntities = new ArrayList<>();
        try (InputStream inputStream = Files.newInputStream(path);
             Workbook workbook = WorkbookFactory.create(inputStream)) {

            Sheet parametersSheet = workbook.getSheet("parameters");
            Sheet sLinksSheet = workbook.getSheet(horizon);

            // Get hurdle_cost from the parameters sheet (fixed per horizon)
            int horizonCellIndex = findCellIndexByHorizon(parametersSheet, horizon);
            Row hurdleCostRow = parametersSheet.getRow(1);
            Cell hurdleCostCell = hurdleCostRow != null ? hurdleCostRow.getCell(horizonCellIndex) : null;
            if (hurdleCostCell == null || hurdleCostCell.getCellType() != CellType.NUMERIC) {
                throw BusinessException.builder()
                        .message(ERROR_HURDLE_COST_NOT_NUMERIC)
                        .errorMessageArguments(List.of(horizon))
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            double hurdleCost = hurdleCostCell.getNumericCellValue();

            for (Row row : sLinksSheet) {
                if (row.getRowNum() != 0 && row.getCell(0) != null && !row.getCell(0).getStringCellValue().isEmpty()) {
                    LinkEntity link = LinkEntity.builder()
                            .name(row.getCell(0).getStringCellValue())
                            .winterHpDirectMw(getNumericCellValue(row, 1))
                            .winterHpIndirectMw(getNumericCellValue(row, 2))
                            .winterHcDirectMw(getNumericCellValue(row, 3))
                            .winterHcIndirectMw(getNumericCellValue(row, 4))
                            .summerHpDirectMw(getNumericCellValue(row, 5))
                            .summerHpIndirectMw(getNumericCellValue(row, 6))
                            .summerHcDirectMw(getNumericCellValue(row, 7))
                            .summerHcIndirectMw(getNumericCellValue(row, 8))
                            .flowbasedPerimeter(Optional.ofNullable(getBooleanCellOrDefault(row, 9, false))
                                    .orElseThrow(() -> BusinessException.builder()
                                            .message(ERROR_BOOLEAN_VALUES_EXPECTED)
                                            .errorMessageArguments(List.of(LinksColumns.FLOWBASED_PERIMETER.getDisplayName(), TrajectoryType.LINK.name()))
                                            .httpStatus(HttpStatus.BAD_REQUEST)
                                            .build()))
                            .hvdcMwDirect(getNumericCellValue(row, 10))
                            .hvdcMwIndirect(getNumericCellValue(row, 11))
                            .hvdcNbDirect(getNumericCellValue(row, 12))
                            .hvdcNbIndirect(getNumericCellValue(row, 13))
                            .hvdcFoRateDirect(getNumericCellValue(row, 14))
                            .hvdcFoRateIndirect(getNumericCellValue(row, 15))
                            .hurdleCost(hurdleCost)
                            .build();
                    linkEntities.add(link);

                }
            }
        } catch (IOException e) {
            throw TechnicalException.builder().message(ERROR_BUILD_LINK_LIST_FAILED + e.getMessage()).build();
        }
        return linkEntities;
    }

    private Double getNumericCellValue(Row row, int cellIndex) {
        Cell cell = row.getCell(cellIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (cell == null) {
            return null;
        }
        return switch (cell.getCellType()) {
            case NUMERIC -> cell.getNumericCellValue();
            case STRING -> {
                String value = cell.getStringCellValue().trim();
                yield value.isEmpty() ? null : parseDouble(value);
            }
            default -> null;
        };
    }

    public int findCellIndexByHorizon(Sheet sheet, String horizon) {
        Row headerRow = sheet.getRow(0); // Récupère la ligne 0
        if (headerRow == null) {
            throw BusinessException.builder().message(ERROR_HEADER_ROW_MISSING).build();
        }

        for (Cell cell : headerRow) {
            if (cell.getCellType() == CellType.STRING && horizon.equals(cell.getStringCellValue().trim())) {
                return cell.getColumnIndex(); // Retourne l'index de la colonne
            }
        }

        throw BusinessException.builder()
                .message(ERROR_HORIZON_NOT_FOUND_IN_HEADER)
                .errorMessageArguments(Collections.singletonList(horizon))
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    public void checkConsistencyTrajectoryLinkAndArea(List<LinkEntity> linkEntities, List<String> areaNames, Set<WarningMessageEntity> warningMessages, Integer studyId, Integer trajectoryId, TrajectoryEntity secondTrajectory, String userNni) {
        log.info("areaNames from AREA trajectory: {}", areaNames);
        StudyEntity study = studyRepository.findById(studyId).orElseThrow();
        // Validate each link individually
        for (LinkEntity linkEntity : linkEntities) {
            validateLinkAreas(linkEntity.getName(), areaNames);
        }
        Set<AreaKey> linkedAreas = linkEntities.stream()
                .flatMap(link -> Arrays.stream(link.getName().split("-")))
                .map(AreaKey::of)
                .collect(Collectors.toSet());
        log.info("Linked areas from LINKS file: {}", linkedAreas);

        Set<String> missingAreas = areaNames.stream()
                .filter(area -> !linkedAreas.contains(AreaKey.of(area)))
                .collect(Collectors.toSet());

        if (!missingAreas.isEmpty()) {
            log.info("Missing areas in LINKS file: {}", missingAreas);
            String missingAreasString = String.join(", ", missingAreas.stream().sorted().toList());
            String warningContent = warningService.getMessage(WarningCode.LINKS_AREA_NOT_PRESENT.value(), missingAreasString);
            log.warn("Warning: {}", warningContent);
            boolean warningExists = warningRepository.existsByWarningContentAndTrajectoryIdAndStudyId(warningContent, trajectoryId, study.getId());
            if (!warningExists) {
                warningMessages.add(WarningMessageEntity.builder()
                        .warningCode(WarningCode.LINKS_AREA_NOT_PRESENT)
                        .warningContent(warningContent)
                        .warningLevel(WarningLevel.WARNING_LEVEL)
                        .creationDate(LocalDateTime.now())
                        .createdBy(userNni)
                        .study(study)
                        .secondTrajectory(secondTrajectory)
                        .isAck(false)
                        .build());
            }
        }
    }


    private String findUserNni() {
        return userService.getCurrentUserDetails().getNni();
    }

    /**
     * Validates the link areas by checking if the link contains exactly two areas
     * and if both areas are present in the provided list of area names
     * If an area from the list is not present in the link, an error is throw
     * This method is case-insensitive
     *
     * @param link      the link to validate
     * @param areaNames the list of valid area names
     * @return the validated link
     * @throws BusinessException if the link is not valid or an area is not present
     */
    public String validateLinkAreas(String link, List<String> areaNames) {
        String[] areas = link.split("-");
        if (areas.length != 2) {
            throw BusinessException.builder()
                    .message(ERROR_INVALID_LINK_IN_FILE)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .errorMessageArguments(List.of(link))
                    .build();
        }

        for (String area : areas) {
            boolean found = AreaNaming.containsArea(areaNames, area);
            if (!found) {
                throw BusinessException.builder()
                        .message(ERROR_LINK_AREAS_NOT_IN_AREA_TRAJECTORY)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .errorMessageArguments(List.of(area))
                        .build();
            }
        }

        return link;
    }

    /**
     * Method to fetch areas already associated to study in database
     */
    public List<String> findListArea(Integer studyId) {
        return trajectoryRepository.findByTypeAndStudyId(TrajectoryType.AREA.name(), studyId).stream()
                .flatMap(trajectory -> trajectory.getAreaConfigEntities().stream())
                .map(area -> area.getArea().getName())
                .toList();
    }

    /**
     * Method to fetch areas already associated to study in database
     */
    public List<LinkEntity> findListLink(Integer studyId) {
        return trajectoryRepository.findByTypeAndStudyId(TrajectoryType.LINK.name(), studyId).stream()
                .flatMap(trajectory -> trajectory.getLinkEntities().stream())
                .toList();
    }

}