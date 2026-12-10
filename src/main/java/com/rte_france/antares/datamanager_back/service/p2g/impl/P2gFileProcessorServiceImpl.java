package com.rte_france.antares.datamanager_back.service.p2g.impl;

import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.AreaEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GCapacityEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GCostEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GParametersEntity;
import com.rte_france.antares.datamanager_back.service.common.impl.TrajectoryServiceImpl;
import com.rte_france.antares.datamanager_back.service.p2g.P2gFilePrefixes;
import com.rte_france.antares.datamanager_back.service.p2g.P2gFileProcessorService;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.AreaNaming.StudyAreas;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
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
import java.util.*;

import static com.rte_france.antares.datamanager_back.util.CastCellUtil.castDouble;
import static com.rte_france.antares.datamanager_back.util.Utils.*;
import com.rte_france.antares.datamanager_back.util.Utils;
import com.rte_france.antares.datamanager_back.util.Utils.FormulaAndValue;
import static com.rte_france.antares.datamanager_back.util.Utils.checkMissingColumns;
import static com.rte_france.antares.datamanager_back.util.Utils.getCellValue;
import static com.rte_france.antares.datamanager_back.util.excel_file_validators.ExcelCommonValidator.isRowEmpty;

@Slf4j
@Service
@RequiredArgsConstructor
public class P2gFileProcessorServiceImpl implements P2gFileProcessorService {
    private static final String ERROR_COULD_NOT_PROCESS_P2G_FILE = "Could not process P2G file: ";
    private static final String ERROR_P2G_CAPACITY_MISSING_PARAMETERS_TAB = "Parameters tab does not exist in the P2G Capacity trajectory {0}";
    private static final String ERROR_P2G_CAPACITY_MISSING_HORIZON_TAB = "Horizon tab {0} does not exist in the P2G Capacity trajectory {1}";
    private static final String ERROR_P2G_NO_DATA_IN_TAB = "No data in {0} tab in P2G trajectory {1}";
    private static final String ERROR_P2G_MISSING_REQUIRED_FILES = "Required files are missing: {0} in P2G trajectory {1}";
    private static final String ERROR_P2G_MISSING_TAB = "Missing tab {0} in P2G trajectory {1}";
    private static final String ERROR_P2G_CAPACITY_MISSING_HORIZON_IN_PARAMETERS = "Missing horizon ''{0}'' in parameters tab in P2G Capacity trajectory {1}";
    private static final String ERROR_P2G_CAPACITY_MISSING_PARAMETERS = "Missing parameters {0} in parameters tab in P2G Capacity trajectory {1}";
    private static final String ERROR_P2G_CAPACITY_PARAMETER_VALUE_NOT_NUMERIC = "Parameter Value {0} must be numeric in parameters tab in P2G Capacity trajectory {1}";
    private static final String ERROR_P2G_CAPACITY_NO_AREA_IN_HORIZON_TAB = "No area of the study is present in horizon tab in P2G Capacity trajectory {0}";
    private static final String ERROR_P2G_COLUMN_NOT_NUMERIC_IN_HORIZON_TAB = "Column {0} must be numeric in horizon tab of trajectory {1}";
    private static final String ERROR_P2G_COSTS_MISSING_HORIZON = "Missing horizon ''{0}'' in P2G Costs trajectory {1}";
    private static final String ERROR_P2G_COSTS_TYPE_VALUE_NOT_NUMERIC = "P2G Type Value {0} must be numeric in P2G Costs trajectory {1}";
    private static final String ERROR_P2G_COSTS_MISSING_TYPE = "Missing P2G Type {0} in P2G Costs trajectory {1}";
    private static final String ERROR_P2G_MARKET_BID_MISSING_VALUE = "Missing {0} in P2G Market Bid trajectory {1}";

    private final TrajectoryRepository trajectoryRepository;
    private final AreaRepository areaRepository;
    private final TrajectoryServiceImpl trajectoryService;
    private final PathSecurityUtil pathSecurityUtil;
    private static final String CAPACITY_SUFFIX = "_P2G_capacity.xlsx";
    private static final String COSTS_SUFFIX = "_P2G_costs.xlsx";
    private static final String CAPACITY = "capacity";
    private static final String SHEET_PARAMETERS = "parameters";
    private static final String SHEET_COSTS = "costs";
    private static final Set<String> REQUIRED_PARAMETERS_NAMES = Set.of(
            "FC_electrolyseur",
            "Facteur_surdimension_ENR",
            "Part_PV_mix"
    );
    
    private static final Map<String, Integer> NUMERIC_COLUMN_NAMES = new LinkedHashMap<>();

    private static final Map<String, Integer> OPTIONAL_NUMERIC_COLUMN_NAMES = new LinkedHashMap<>(Map.of(
            "P2G_fatalband", 3,
            "P2G_asservi", 4,
            "P2G_marg", 5,
            "P2G_methanation", 6,
            "P2G_base_eff", 7,
            "H2_capacity_total", 8,
            "To_Links_p2G_marg", 9,
            "To_Links_p2G_base (P2G base + fatal)", 10
    ));

    private static final Map<String, Integer> STRING_COLUMN_NAMES = Map.of(
            "area_antares_name",2
    );
    
    private static final Map<String, Integer> REQUIRED_COSTS_COLUMN_NAMES = Map.of(
            "type P2G", 0,
            "modulation",2
    );
    
    private static final Set<String> REQUIRED_TYPE_NAMES = Set.of(
            "Marginal",
            "Base",
            "Asservi",
            "Methanation"
    );

    @Override
    @Transactional(rollbackFor = IOException.class)
    public TrajectoryEntity processCapacityP2gFile(
            String trajectoryToUse,
            String horizon,
            Integer studyId,
            boolean isCivilYear
    ) throws IOException {
        Path directoryPath = trajectoryService.normalizeAndValidateDirectory(TrajectoryType.P2G_CAPACITY_COST, null, null);
        Path trajectoryFilePath = validateAndResolveTrajectoryPath(directoryPath, trajectoryToUse);

        Map<String, Path> files = validateRequiredFiles(trajectoryFilePath, trajectoryToUse);

        // Construire la trajectoire complète AVANT la validation
        TrajectoryEntity trajectory = trajectoryService.buildDirectoryTrajectory(
                TrajectoryType.P2G_CAPACITY_COST.name(),
                trajectoryToUse,
                trajectoryFilePath,
                horizon,
                null,
                null
        );
        
        try (InputStream capacityInputStream = Files.newInputStream(files.get(CAPACITY));
             Workbook capacityWorkbook = WorkbookFactory.create(capacityInputStream);
             InputStream costsInputStream = Files.newInputStream(files.get(SHEET_COSTS));
             Workbook costsWorkbook = WorkbookFactory.create(costsInputStream)) {

            processCapacityAndParameters(capacityWorkbook, trajectory, trajectoryToUse, horizon, studyId);
            processCosts(costsWorkbook, trajectory, trajectoryToUse, horizon);

        } catch (IOException e) {
            throw TechnicalException.builder()
                    .message(ERROR_COULD_NOT_PROCESS_P2G_FILE + e.getMessage())
                    .cause(e)
                    .build();
        }


        // Sauvegarder uniquement si validation OK
        TrajectoryEntity savedTrajectory = trajectoryRepository.save(trajectory);
        trajectoryService.linkTrajectoryToStudy(
                savedTrajectory.getId(),
                studyId,
                TrajectoryType.P2G_CAPACITY_COST
        );
        return savedTrajectory;
    }

    private void processCapacityAndParameters(Workbook workbook, TrajectoryEntity trajectory, String trajectoryToUse, String horizon, Integer studyId) {
        List<String> missingParametersTabs = new ArrayList<>();
        List<P2GParametersEntity> parametersEntities = buildParametersEntities(workbook, trajectory, missingParametersTabs, horizon);

        if (!missingParametersTabs.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectoryToUse))
                    .message(ERROR_P2G_CAPACITY_MISSING_PARAMETERS_TAB)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        
        List<String> missingHorizonTabs = new ArrayList<>();
        List<P2GCapacityEntity> capacityEntities = buildCapacityEntities(workbook, trajectory, missingHorizonTabs, horizon, studyId);

        if (!missingHorizonTabs.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", missingHorizonTabs), trajectoryToUse))
                    .message(ERROR_P2G_CAPACITY_MISSING_HORIZON_TAB)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        if (parametersEntities.isEmpty() || capacityEntities.isEmpty()) {
            String dataMissing = capacityEntities.isEmpty() ? horizon : SHEET_PARAMETERS;
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(dataMissing, trajectoryToUse))
                    .message(ERROR_P2G_NO_DATA_IN_TAB)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        trajectory.setP2gParametersEntities(parametersEntities);
        trajectory.setP2gCapacityEntities(capacityEntities);
    }

    private Map<String, Path> validateRequiredFiles(Path trajectoryFilePath, String trajectoryName) {
        List<String> missingFiles = new ArrayList<>();
        Map<String, Path> paths = new HashMap<>();

        String capacityFileName = trajectoryName + CAPACITY_SUFFIX;
        String costsFileName = trajectoryName + COSTS_SUFFIX;
        String[] requiredFiles = {capacityFileName, costsFileName};

        for (String fileName : requiredFiles) {
            Path filePath = pathSecurityUtil.resolveSafePath(trajectoryFilePath, fileName);
            if (!Files.exists(filePath)) {
                missingFiles.add(fileName);
            } else {
                String type = fileName.contains(CAPACITY) ? CAPACITY : SHEET_COSTS;
                paths.put(type, filePath);
            }
        }

        if (!missingFiles.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", missingFiles), trajectoryFilePath.getFileName().toString()))
                    .message(ERROR_P2G_MISSING_REQUIRED_FILES)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        return paths;
    }

    private void processCosts(Workbook workbook, TrajectoryEntity trajectory, String trajectoryToUse, String horizon) {
        List<String> missingCostsTabs = new ArrayList<>();
        List<P2GCostEntity> costEntities = buildCostsEntities(workbook, trajectory, missingCostsTabs, horizon);

        if (!missingCostsTabs.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(SHEET_COSTS, trajectoryToUse))
                    .message(ERROR_P2G_MISSING_TAB)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        trajectory.setP2gCostEntities(costEntities);
    }

    private List<P2GParametersEntity> buildParametersEntities(Workbook workbook, TrajectoryEntity trajectory, List<String> missingTabs, String horizon) {
        Sheet sheet = workbook.getSheet(SHEET_PARAMETERS);
        if (sheet == null) {
            missingTabs.add(SHEET_PARAMETERS);
            return Collections.emptyList();
        }
        
        Row header = sheet.getRow(0);
        if (header == null) {
            missingTabs.add(SHEET_PARAMETERS);
            return Collections.emptyList();
        }
        int lastCol = header.getLastCellNum();
        int yearColIndex = -1;
        yearColIndex = getYearColIndex(1, lastCol, header, horizon, yearColIndex);
        if (yearColIndex == -1) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(horizon, trajectory.getFileName()))
                    .message(ERROR_P2G_CAPACITY_MISSING_HORIZON_IN_PARAMETERS)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
      
        List<P2GParametersEntity> parameters = new ArrayList<>();
        List<String> requiredParameters = new ArrayList<>();
        Map<String, Double> parametersMap = new HashMap<>();
        FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
        for (Row row : sheet) {
            processRowParameters(row, evaluator, yearColIndex, requiredParameters, parametersMap, trajectory);
       }

        if (requiredParameters.size() != REQUIRED_PARAMETERS_NAMES.size()) {
            var missingParameters = REQUIRED_PARAMETERS_NAMES.stream()
                    .filter(param -> !requiredParameters.contains(param))
                    .toList();
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", missingParameters), trajectory.getFileName()))
                    .message(ERROR_P2G_CAPACITY_MISSING_PARAMETERS)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        } 

        P2GParametersEntity parametersEntity = P2GParametersEntity.builder()
                .fcElectrolyseur(parametersMap.get("FC_electrolyseur"))
                .facteurSurdimensionEnr(parametersMap.get("Facteur_surdimension_ENR"))
                .partPvMix(parametersMap.get("Part_PV_mix"))
                .trajectory(trajectory)
                .build();

        parameters.add(parametersEntity);
                
        return parameters;
    }

    private void processRowParameters(Row row, FormulaEvaluator evaluator, int yearColIndex, List<String> requiredParameters, Map<String, Double> parametersMap, TrajectoryEntity trajectory){
        if (row.getRowNum() == 0 || isRowEmpty(row)) return;
        String parameterName = Objects.toString(getCellValue(row, 0, evaluator), null);
        Cell parameterCell = row.getCell(yearColIndex);
        if (parameterName != null && REQUIRED_PARAMETERS_NAMES.contains(parameterName)) {
            requiredParameters.add(parameterName);
        }
        if (!isNumericCellAndNotBlank(parameterCell)) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(parameterName != null ? parameterName : "", trajectory.getFileName()))
                    .message(ERROR_P2G_CAPACITY_PARAMETER_VALUE_NOT_NUMERIC)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        parametersMap.put(parameterName, parameterCell.getNumericCellValue());
    }

    private List<P2GCapacityEntity> buildCapacityEntities(Workbook workbook, TrajectoryEntity trajectory, List<String> missingTabs, String horizon, Integer studyId) {
        Sheet sheet = workbook.getSheet(horizon);
        if (sheet == null) {
            missingTabs.add(horizon);
            return Collections.emptyList();
        }
        Map<String, Integer> allColumns = new LinkedHashMap<>();
        allColumns.putAll(STRING_COLUMN_NAMES);
        allColumns.putAll(NUMERIC_COLUMN_NAMES);
        checkMissingColumns(sheet, allColumns.keySet().toArray(new String[0]), trajectory.getFileName(), TrajectoryType.P2G_CAPACITY_COST);

        List<P2GCapacityEntity> capacities = new ArrayList<>();
        StudyAreas studyAreas = loadStudyAreas(studyId);
        List<String> areaNames = new ArrayList<>();
        FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
        for (Row row : sheet) {
            processRowCapacity(row, evaluator, trajectory, studyAreas, areaNames, capacities);
        }

        if (areaNames.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(trajectory.getFileName()))
                    .message(ERROR_P2G_CAPACITY_NO_AREA_IN_HORIZON_TAB)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        
        return capacities;
    }

    private void processRowCapacity(Row row, FormulaEvaluator evaluator, TrajectoryEntity trajectory, StudyAreas studyAreas, List<String> areaNames, List<P2GCapacityEntity> capacities){
        if (isRowEmpty(row) || row.getRowNum() == 0) {
            return;
        }

        String rawArea = AreaNaming.trimName(Objects.toString(getCellValue(row, 2, evaluator), null));
        if (rawArea != null && studyAreas.contains(AreaKey.of(rawArea))) {
            // Stored as written in the AREA file
            String areaName = studyAreas.displayName(AreaKey.of(rawArea));
            areaNames.add(areaName);

            Map<String, Double> capacityMap = new HashMap<>();

            // Process optional numeric columns
            for (Map.Entry<String, Integer> column : OPTIONAL_NUMERIC_COLUMN_NAMES.entrySet()) {
                Cell capacityCell = row.getCell(column.getValue());
                Double numVal = null;

                if (capacityCell != null) {
                    if (capacityCell.getCellType() == CellType.BLANK) {
                        // Cell is empty - keep numVal as null
                    } else if (isNumericCellWithFormula(capacityCell, evaluator)) {
                        FormulaAndValue formulaAndValue = getFormulaAndValue(capacityCell, evaluator);
                        numVal = formulaAndValue.getNumericValue();
                    } else {
                        // Cell is not empty but not numeric - this is an error
                        throw BusinessException.builder()
                                .errorMessageArguments(List.of(column.getKey(), trajectory.getFileName()))
                                .message(ERROR_P2G_COLUMN_NOT_NUMERIC_IN_HORIZON_TAB)
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build();
                    }
                }

                capacityMap.put(column.getKey(), numVal);
            }

            P2GCapacityEntity capacityEntity = P2GCapacityEntity.builder()
                    .area(areaName)
                    .baseFatalBand(capacityMap.get("P2G_fatalband"))
                    .baseEff(capacityMap.get("P2G_base_eff"))
                    .baseCapacity(capacityMap.get("To_Links_p2G_base (P2G base + fatal)"))
                    .margCapacity(capacityMap.get("To_Links_p2G_marg"))
                    .methanationCapacity(capacityMap.get("P2G_methanation"))
                    .asserviCapacity(capacityMap.get("P2G_asservi"))
                    .trajectory(trajectory)
                    .build();

            capacities.add(capacityEntity);
        }
    }

    private List<P2GCostEntity> buildCostsEntities(Workbook workbook, TrajectoryEntity trajectory, List<String> missingTabs, String horizon) {
        Sheet sheet = workbook.getSheet(SHEET_COSTS);
        if (sheet == null) {
            missingTabs.add(horizon);
            return Collections.emptyList();
        }

        checkMissingColumns(sheet, REQUIRED_COSTS_COLUMN_NAMES.keySet().toArray(new String[0]), trajectory.getFileName(), TrajectoryType.P2G_CAPACITY_COST);

        Row header = sheet.getRow(0);
        int lastCol = header.getLastCellNum();
        int yearColIndex = -1;
        String horizonYear = horizon.split("-")[1];
        yearColIndex = getYearColIndex(1, lastCol, header, horizonYear, yearColIndex);
        if (yearColIndex == -1) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(horizonYear, trajectory.getFileName()))
                    .message(ERROR_P2G_COSTS_MISSING_HORIZON)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        List<P2GCostEntity> costsEntities = new ArrayList<>();
        List<String> requiredTypes = new ArrayList<>();
        FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
        for (int r = 0; r <= 4; r++) {
            Row row = sheet.getRow(r);
            if (row == null || isRowEmpty(row)|| row.getRowNum() == 0) continue;

            String typeName = Objects.toString(getCellValue(row, 0, evaluator), null);
            String modulationValue = Objects.toString(getCellValue(row, 2, evaluator), null);
            Cell costCell = row.getCell(yearColIndex);

            if (typeName != null && REQUIRED_TYPE_NAMES.contains(typeName)) {
                requiredTypes.add(typeName);
            }
            
            if (!isNumericCellAndNotBlank(costCell)) {
                throw BusinessException.builder()
                        .errorMessageArguments(List.of(typeName != null ? typeName : "", trajectory.getFileName()))
                        .message(ERROR_P2G_COSTS_TYPE_VALUE_NOT_NUMERIC)
                        .httpStatus(HttpStatus.BAD_REQUEST)
                        .build();
            }
            
            P2GCostEntity costEntity = P2GCostEntity.builder()
                    .type(typeName)
                    .modulation(modulationValue)
                    .cost(castDouble(costCell.getNumericCellValue(), typeName, r))
                    .trajectory(trajectory)
                    .build();

            costsEntities.add(costEntity);
        }

        if (requiredTypes.size() != REQUIRED_TYPE_NAMES.size()) {
            var missingType = REQUIRED_TYPE_NAMES.stream()
                    .filter(param -> !requiredTypes.contains(param))
                    .toList();
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", missingType), trajectory.getFileName()))
                    .message(ERROR_P2G_COSTS_MISSING_TYPE)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
        

        return costsEntities;
    }

    public StudyAreas loadStudyAreas(Integer studyId) {
        return StudyAreas.of(areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA.toString()).stream()
                .map(AreaEntity::getName)
                .toList());
    }
    
    @Override
    public TrajectoryEntity processModulationP2gFile(
            String trajectoryToUse,
            String horizon,
            Integer studyId,
            boolean isCivilYear
    ) throws IOException {
        Path directoryPath = trajectoryService.normalizeAndValidateDirectory(TrajectoryType.P2G_MARKET_MODULATION, null, null);
        Path trajectoryFilePath = validateAndResolveTrajectoryPath(directoryPath, trajectoryToUse);
        String horizonYear = horizon.split("-")[1];
        String modulationFileName = P2gFilePrefixes.MODULATION_PREFIX+"_"+trajectoryToUse+"_"+horizonYear+".csv";
        
        Path modulationFilePath = pathSecurityUtil.resolveSafePath(trajectoryFilePath, modulationFileName);
        
        if (Files.notExists(modulationFilePath)) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(modulationFileName, trajectoryToUse))
                    .message(ERROR_P2G_MARKET_BID_MISSING_VALUE)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        // Construire la trajectoire complète AVANT la validation
        TrajectoryEntity trajectory = trajectoryService.buildDirectoryTrajectory(
                TrajectoryType.P2G_MARKET_MODULATION.name(),
                trajectoryToUse,
                trajectoryFilePath,
                horizon,
                null,
                null
        );
        
        // Sauvegarder uniquement si validation OK
        return trajectoryRepository.save(trajectory);
    }

    public FormulaAndValue getFormulaAndValue(Cell cell) {
        return Utils.getFormulaAndValue(cell);
    }

    public FormulaAndValue getFormulaAndValue(Cell cell, FormulaEvaluator evaluator) {
        return Utils.getFormulaAndValue(cell, evaluator);
    }
    
}
