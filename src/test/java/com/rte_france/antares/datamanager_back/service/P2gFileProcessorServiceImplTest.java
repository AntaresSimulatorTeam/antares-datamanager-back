package com.rte_france.antares.datamanager_back.service;

import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.AntaresErrorCode;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.AreaEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GCapacityEntity;
import com.rte_france.antares.datamanager_back.service.common.impl.TrajectoryServiceImpl;
import com.rte_france.antares.datamanager_back.service.p2g.impl.P2gFileProcessorServiceImpl;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import com.rte_france.antares.datamanager_back.util.AreaNaming.StudyAreas;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import com.rte_france.antares.datamanager_back.util.Utils.FormulaAndValue;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class P2gFileProcessorServiceImplTest {
    private static final String ERROR_RESOLVED_PATH_OUTSIDE_ALLOWED_DIRECTORY = "Resolved path is outside of the allowed directory";

    @Mock
    private TrajectoryRepository trajectoryRepository;

    @Mock
    private AreaRepository areaRepository;

    @Mock
    private TrajectoryServiceImpl trajectoryService;

    @Mock
    private PathSecurityUtil pathSecurityUtil;

    private P2gFileProcessorServiceImpl service;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        service = new P2gFileProcessorServiceImpl(
                trajectoryRepository,
                areaRepository,
                trajectoryService,
                pathSecurityUtil
        );
        lenient().when(trajectoryRepository.save(any(TrajectoryEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        
        // Mock PathSecurityUtil to resolve paths safely (simulate what it does)
        lenient().when(pathSecurityUtil.resolveSafePath(any(Path.class), anyString()))
                .thenAnswer(inv -> {
                    Path base = inv.getArgument(0);
                    String segment = inv.getArgument(1);
                    Path resolved = base.resolve(segment).normalize();
                    // Simulate path traversal check
                    if (!resolved.startsWith(base.normalize())) {
                        throw BusinessException.builder()
                                .message(ERROR_RESOLVED_PATH_OUTSIDE_ALLOWED_DIRECTORY)
                                .httpStatus(HttpStatus.BAD_REQUEST)
                                .build();
                    }
                    return resolved;
                });
    }

    // -------------------------------------------------------------------------
    // Tests pour getFormulaAndValue
    // -------------------------------------------------------------------------

    @Test
    void testGetFormulaAndValueWithNullCell() {
        FormulaAndValue result = service.getFormulaAndValue(null);
        assertThat(result).isNotNull();
        assertThat(result.formula()).isNull();
        assertThat(result.value()).isNull();
        assertThat(result.hasFormula()).isFalse();
        assertThat(result.hasValue()).isFalse();
        assertThat(result.getNumericValue()).isNull();
        assertThat(result.getStringValue()).isNull();
        assertThat(result.getBooleanValue()).isNull();
    }

    @Test
    void testGetFormulaAndValueWithNumericCell() throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("Test");
            Row row = sheet.createRow(0);
            Cell cell = row.createCell(0);
            cell.setCellValue(123.45);

            FormulaAndValue result = service.getFormulaAndValue(cell);
            assertThat(result).isNotNull();
            assertThat(result.hasFormula()).isFalse();
            assertThat(result.hasValue()).isTrue();
            assertThat(result.formula()).isNull();
            assertThat(result.value()).isEqualTo(123.45);
            assertThat(result.getNumericValue()).isEqualTo(123.45);
            assertThat(result.getStringValue()).isEqualTo("123.45");
        }
    }

    @Test
    void testGetFormulaAndValueWithStringCell() throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("Test");
            Row row = sheet.createRow(0);
            Cell cell = row.createCell(0);
            cell.setCellValue("hello");

            FormulaAndValue result = service.getFormulaAndValue(cell);
            assertThat(result).isNotNull();
            assertThat(result.hasFormula()).isFalse();
            assertThat(result.hasValue()).isTrue();
            assertThat(result.value()).isEqualTo("hello");
            assertThat(result.getStringValue()).isEqualTo("hello");
            assertThat(result.getNumericValue()).isNull();
        }
    }

    @Test
    void testGetFormulaAndValueWithBooleanCell() throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("Test");
            Row row = sheet.createRow(0);
            Cell cell = row.createCell(0);
            cell.setCellValue(true);

            FormulaAndValue result = service.getFormulaAndValue(cell);
            assertThat(result).isNotNull();
            assertThat(result.hasFormula()).isFalse();
            assertThat(result.hasValue()).isTrue();
            assertThat(result.value()).isEqualTo(true);
            assertThat(result.getBooleanValue()).isTrue();
        }
    }

    @Test
    void testGetFormulaAndValueWithCrossSheetFormula() throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheetParams = wb.createSheet("parameters");
            Row rowParams = sheetParams.createRow(0);
            rowParams.createCell(1).setCellValue(50.0);

            Sheet sheetHorizon = wb.createSheet("2025-2026");
            Row rowHorizon = sheetHorizon.createRow(0);
            rowHorizon.createCell(0).setCellValue(2.0);
            Cell formulaCell = rowHorizon.createCell(3);
            formulaCell.setCellFormula("parameters!B1*A1");

            FormulaAndValue result = service.getFormulaAndValue(formulaCell);
            assertThat(result).isNotNull();
            assertThat(result.hasFormula()).isTrue();
            assertThat(result.hasValue()).isTrue();
            assertThat(result.formula()).isEqualTo("parameters!B1*A1");
            assertThat(result.getNumericValue()).isEqualTo(100.0);
            assertThat(result.value()).isEqualTo(100.0);
        }
    }

    // -------------------------------------------------------------------------
    // Tests pour loadStudyAreas
    // -------------------------------------------------------------------------

    @Test
    void testLoadStudyAreas() {
        AreaEntity area1 = new AreaEntity();
        area1.setName("area_fr");
        AreaEntity area2 = new AreaEntity();
        area2.setName("AREA_DE");

        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(area1, area2));

        StudyAreas areas = service.loadStudyAreas(1);
        assertThat(areas.displayName(AreaKey.of("AREA_FR"))).isEqualTo("area_fr");
        assertThat(areas.displayName(AreaKey.of("area_de"))).isEqualTo("AREA_DE");
    }

    // -------------------------------------------------------------------------
    // Tests pour processModulationP2gFile
    // -------------------------------------------------------------------------

    @Test
    void testProcessModulationP2gFile_Success() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajMod");
        Files.createDirectories(trajectoryDir);

        String csvFileName = "MB_MC_modulation_trajMod_2026.csv";
        Files.createFile(trajectoryDir.resolve(csvFileName));

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_MARKET_MODULATION), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajMod")
                .type(TrajectoryType.P2G_MARKET_MODULATION.name())
                .build();

        when(trajectoryService.buildDirectoryTrajectory(
                eq(TrajectoryType.P2G_MARKET_MODULATION.name()),
                eq("trajMod"),
                eq(trajectoryDir),
                eq("2025-2026"),
                isNull(),
                isNull()
        )).thenReturn(mockTrajectory);

        TrajectoryEntity result = service.processModulationP2gFile("trajMod", "2025-2026", 1, false);

        assertThat(result).isNotNull();
        assertThat(result.getFileName()).isEqualTo("trajMod");
        verify(trajectoryRepository).save(mockTrajectory);
    }

    @Test
    void testProcessModulationP2gFile_MissingFile() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajModMissing");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_MARKET_MODULATION), any(), any()))
                .thenReturn(tempDir);

        assertThatThrownBy(() -> service.processModulationP2gFile("trajModMissing", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Missing")
                .hasFieldOrPropertyWithValue("httpStatus", HttpStatus.BAD_REQUEST);
    }

    // -------------------------------------------------------------------------
    // Tests pour processCapacityP2gFile
    // -------------------------------------------------------------------------

    @Test
    void testProcessCapacityP2gFile_MissingFiles() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapMissing");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapMissing", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Required files are missing: {0} in P2G trajectory {1}")
                .hasFieldOrPropertyWithValue("httpStatus", HttpStatus.BAD_REQUEST);
    }

    @Test
    void testProcessCapacityP2gFile_Success() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapSuccess");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .id(12)
                .fileName("trajCapSuccess")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();

        when(trajectoryService.buildDirectoryTrajectory(
                eq(TrajectoryType.P2G_CAPACITY_COST.name()),
                eq("trajCapSuccess"),
                eq(trajectoryDir),
                eq("2025-2026"),
                isNull(),
                isNull()
        )).thenReturn(mockTrajectory);
        when(trajectoryService.linkTrajectoryToStudy(12, 1, TrajectoryType.P2G_CAPACITY_COST))
                .thenReturn(mockTrajectory);

        AreaEntity areaEntity = new AreaEntity();
        areaEntity.setName("FR");
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(areaEntity));

        writeP2gCapacityFiles(trajectoryDir, "trajCapSuccess", List.of("FR"));

        TrajectoryEntity result = service.processCapacityP2gFile("trajCapSuccess", "2025-2026", 1, false);

        assertThat(result).isNotNull();
        assertThat(result.getP2gParametersEntities()).hasSize(1);
        assertThat(result.getP2gCapacityEntities()).hasSize(1);
        assertThat(result.getP2gCapacityEntities().get(0).getBaseFatalBand()).isEqualTo(0.8);
        assertThat(result.getP2gCostEntities()).hasSize(4);
        verify(trajectoryRepository).save(mockTrajectory);
        verify(trajectoryService).linkTrajectoryToStudy(12, 1, TrajectoryType.P2G_CAPACITY_COST);
    }

    // Writes the capacity and costs files of a P2G trajectory, one horizon row per area
    private static void writeP2gCapacityFiles(Path trajectoryDir, String name, List<String> areas) throws IOException {
        // 1. Créer P2G_capacity.xlsx
        Path capacityFile = trajectoryDir.resolve(name + "_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            // Onglet parameters
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");

            String[] params = {"FC_electrolyseur", "Facteur_surdimension_ENR", "Part_PV_mix"};
            for (int i = 0; i < params.length; i++) {
                Row r = paramsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(params[i]);
                r.createCell(1).setCellValue(0.8 + i);
            }

            // Onglet horizon "2025-2026" avec une formule cross-sheet vers "parameters"
            Sheet horizonSheet = wbCap.createSheet("2025-2026");
            Row headerHorizon = horizonSheet.createRow(0);
            headerHorizon.createCell(2).setCellValue("area_antares_name");
            headerHorizon.createCell(3).setCellValue("P2G_fatalband");
            headerHorizon.createCell(4).setCellValue("P2G_asservi");
            headerHorizon.createCell(6).setCellValue("P2G_methanation");
            headerHorizon.createCell(7).setCellValue("P2G_base_eff");
            headerHorizon.createCell(9).setCellValue("To_Links_p2G_marg");
            headerHorizon.createCell(10).setCellValue("To_Links_p2G_base (P2G base + fatal)");

            for (int i = 0; i < areas.size(); i++) {
                Row dataRow = horizonSheet.createRow(i + 1);
                dataRow.createCell(2).setCellValue(areas.get(i));
                // Formule cross-sheet : lit parameters!B2
                Cell fatalCell = dataRow.createCell(3);
                fatalCell.setCellFormula("parameters!B2");
                dataRow.createCell(4).setCellValue(20.0);
                dataRow.createCell(6).setCellValue(30.0);
                dataRow.createCell(7).setCellValue(40.0);
                dataRow.createCell(9).setCellValue(50.0);
                dataRow.createCell(10).setCellValue(60.0);
            }

            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }

        // 2. Créer P2G_costs.xlsx
        Path costsFile = trajectoryDir.resolve(name + "_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            Sheet costsSheet = wbCost.createSheet("costs");
            Row headerCosts = costsSheet.createRow(0);
            headerCosts.createCell(0).setCellValue("type P2G");
            headerCosts.createCell(1).setCellValue("other");
            headerCosts.createCell(2).setCellValue("modulation");
            headerCosts.createCell(3).setCellValue("2026");

            String[] types = {"Marginal", "Base", "Asservi", "Methanation"};
            for (int i = 0; i < types.length; i++) {
                Row r = costsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(types[i]);
                r.createCell(2).setCellValue("mod_" + types[i]);
                r.createCell(3).setCellValue(15.5 * (i + 1));
            }

            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }
    }

    @Test
    void testProcessCapacityP2gFile_AreasCaseInsensitivity(){
        AreaEntity areaEntity = new AreaEntity();
        areaEntity.setName("FR");

        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString()))
                .thenReturn(List.of(areaEntity));

        StudyAreas studyAreas = service.loadStudyAreas(1);

        assertThat(studyAreas.displayName(AreaKey.of("FR"))).isEqualTo("FR");

        String[] excelAreas = {"Fr", "FR", "fr"};
        for(var excelArea : excelAreas){
            assertThat(studyAreas.contains(AreaKey.of(excelArea))).isTrue();
        }
    }

    @Test
    void testProcessCapacityP2gFile_ImportsAreasWhateverTheCaseAndStoresTheAreaFileName() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapCase");
        Files.createDirectories(trajectoryDir);
        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);
        TrajectoryEntity trajectory = TrajectoryEntity.builder()
                .fileName("trajCapCase")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();
        when(trajectoryService.buildDirectoryTrajectory(eq(TrajectoryType.P2G_CAPACITY_COST.name()), eq("trajCapCase"),
                eq(trajectoryDir), eq("2025-2026"), isNull(), isNull())).thenReturn(trajectory);
        AreaEntity itca = new AreaEntity();
        itca.setName("ITca");
        AreaEntity nos = new AreaEntity();
        nos.setName("NOs");
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(itca, nos));
        writeP2gCapacityFiles(trajectoryDir, "trajCapCase", List.of("ITca", " nos "));

        TrajectoryEntity result = service.processCapacityP2gFile("trajCapCase", "2025-2026", 1, false);

        assertThat(result.getP2gCapacityEntities())
                .extracting(P2GCapacityEntity::getArea)
                .containsExactly("ITca", "NOs");
    }

    @Test
    void testProcessCapacityP2gFile_MissingHorizonTab() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapMissingHorizon");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapMissingHorizon")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();

        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        Path capacityFile = trajectoryDir.resolve("trajCapMissingHorizon_P2G_capacity.xlsx");
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet paramsSheet = wb.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");
            String[] params = {"FC_electrolyseur", "Facteur_surdimension_ENR", "Part_PV_mix"};
            for (int i = 0; i < params.length; i++) {
                Row r = paramsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(params[i]);
                r.createCell(1).setCellValue(0.8 + i);
            }
            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wb.write(fos);
            }
        }

        Path costsFile = trajectoryDir.resolve("trajCapMissingHorizon_P2G_costs.xlsx");
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet costsSheet = wb.createSheet("costs");
            Row headerCosts = costsSheet.createRow(0);
            headerCosts.createCell(0).setCellValue("type P2G");
            headerCosts.createCell(1).setCellValue("other");
            headerCosts.createCell(2).setCellValue("modulation");
            headerCosts.createCell(3).setCellValue("2026");
            String[] types = {"Marginal", "Base", "Asservi", "Methanation"};
            for (int i = 0; i < types.length; i++) {
                Row r = costsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(types[i]);
                r.createCell(2).setCellValue("mod_" + types[i]);
                r.createCell(3).setCellValue(15.5 * (i + 1));
            }
            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wb.write(fos);
            }
        }

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapMissingHorizon", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("does not exist in the P2G Capacity trajectory")
                .hasFieldOrPropertyWithValue("httpStatus", HttpStatus.BAD_REQUEST);
    }

    @Test
    void testProcessCapacityP2gFile_NoAreaPresent() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapNoArea");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapNoArea")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();

        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of());

        Path capacityFile = trajectoryDir.resolve("trajCapNoArea_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");
            String[] params = {"FC_electrolyseur", "Facteur_surdimension_ENR", "Part_PV_mix"};
            for (int i = 0; i < params.length; i++) {
                Row r = paramsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(params[i]);
                r.createCell(1).setCellValue(0.8 + i);
            }

            Sheet horizonSheet = wbCap.createSheet("2025-2026");
            Row headerHorizon = horizonSheet.createRow(0);
            headerHorizon.createCell(2).setCellValue("area_antares_name");
            headerHorizon.createCell(3).setCellValue("P2G_fatalband");
            headerHorizon.createCell(4).setCellValue("P2G_asservi");
            headerHorizon.createCell(6).setCellValue("P2G_methanation");
            headerHorizon.createCell(7).setCellValue("P2G_base_eff");
            headerHorizon.createCell(9).setCellValue("To_Links_p2G_marg");
            headerHorizon.createCell(10).setCellValue("To_Links_p2G_base (P2G base + fatal)");

            Row dataRow = horizonSheet.createRow(1);
            dataRow.createCell(2).setCellValue("UNKNOWN_AREA");
            dataRow.createCell(3).setCellValue(10.0);
            dataRow.createCell(4).setCellValue(20.0);
            dataRow.createCell(6).setCellValue(30.0);
            dataRow.createCell(7).setCellValue(40.0);
            dataRow.createCell(9).setCellValue(50.0);
            dataRow.createCell(10).setCellValue(60.0);

            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }

        Path costsFile = trajectoryDir.resolve("trajCapNoArea_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            Sheet costsSheet = wbCost.createSheet("costs");
            Row headerCosts = costsSheet.createRow(0);
            headerCosts.createCell(0).setCellValue("type P2G");
            headerCosts.createCell(1).setCellValue("other");
            headerCosts.createCell(2).setCellValue("modulation");
            headerCosts.createCell(3).setCellValue("2026");
            String[] types = {"Marginal", "Base", "Asservi", "Methanation"};
            for (int i = 0; i < types.length; i++) {
                Row r = costsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(types[i]);
                r.createCell(2).setCellValue("mod_" + types[i]);
                r.createCell(3).setCellValue(15.5 * (i + 1));
            }
            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapNoArea", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("No area of the study is present")
                .hasFieldOrPropertyWithValue("httpStatus", HttpStatus.BAD_REQUEST);
    }

    @Test
    void testProcessCapacityP2gFile_NonNumericColumnInHorizon() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapNonNumericHorizon");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapNonNumericHorizon")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();

        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        AreaEntity areaEntity = new AreaEntity();
        areaEntity.setName("FR");
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(areaEntity));

        Path capacityFile = trajectoryDir.resolve("trajCapNonNumericHorizon_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");
            String[] params = {"FC_electrolyseur", "Facteur_surdimension_ENR", "Part_PV_mix"};
            for (int i = 0; i < params.length; i++) {
                Row r = paramsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(params[i]);
                r.createCell(1).setCellValue(0.8 + i);
            }

            Sheet horizonSheet = wbCap.createSheet("2025-2026");
            Row headerHorizon = horizonSheet.createRow(0);
            headerHorizon.createCell(2).setCellValue("area_antares_name");
            headerHorizon.createCell(3).setCellValue("P2G_fatalband");
            headerHorizon.createCell(4).setCellValue("P2G_asservi");
            headerHorizon.createCell(6).setCellValue("P2G_methanation");
            headerHorizon.createCell(7).setCellValue("P2G_base_eff");
            headerHorizon.createCell(9).setCellValue("To_Links_p2G_marg");
            headerHorizon.createCell(10).setCellValue("To_Links_p2G_base (P2G base + fatal)");

            Row dataRow = horizonSheet.createRow(1);
            dataRow.createCell(2).setCellValue("FR");
            dataRow.createCell(3).setCellValue("NOT_A_NUMBER");
            dataRow.createCell(4).setCellValue(20.0);
            dataRow.createCell(6).setCellValue(30.0);
            dataRow.createCell(7).setCellValue(40.0);
            dataRow.createCell(9).setCellValue(50.0);
            dataRow.createCell(10).setCellValue(60.0);

            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }

        Path costsFile = trajectoryDir.resolve("trajCapNonNumericHorizon_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            Sheet costsSheet = wbCost.createSheet("costs");
            Row headerCosts = costsSheet.createRow(0);
            headerCosts.createCell(0).setCellValue("type P2G");
            headerCosts.createCell(1).setCellValue("other");
            headerCosts.createCell(2).setCellValue("modulation");
            headerCosts.createCell(3).setCellValue("2026");
            String[] types = {"Marginal", "Base", "Asservi", "Methanation"};
            for (int i = 0; i < types.length; i++) {
                Row r = costsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(types[i]);
                r.createCell(2).setCellValue("mod_" + types[i]);
                r.createCell(3).setCellValue(15.5 * (i + 1));
            }
            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapNonNumericHorizon", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must be numeric in horizon tab")
                .hasFieldOrPropertyWithValue("httpStatus", HttpStatus.BAD_REQUEST);
    }

    @Test
    void testProcessCapacityP2gFile_MissingParametersTab() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapMissingParamsTab");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapMissingParamsTab")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();
        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        Path capacityFile = trajectoryDir.resolve("trajCapMissingParamsTab_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            wbCap.createSheet("2025-2026");
            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }
        Path costsFile = trajectoryDir.resolve("trajCapMissingParamsTab_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            wbCost.createSheet("costs");
            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapMissingParamsTab", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Parameters tab does not exist")
                .hasFieldOrPropertyWithValue("httpStatus", HttpStatus.BAD_REQUEST);
    }

    @Test
    void testProcessCapacityP2gFile_MissingHorizonInParametersTab() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapMissingHorizonInParams");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapMissingHorizonInParams")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();
        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        Path capacityFile = trajectoryDir.resolve("trajCapMissingHorizonInParams_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2030-2031");
            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }
        Path costsFile = trajectoryDir.resolve("trajCapMissingHorizonInParams_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            wbCost.createSheet("costs");
            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        BusinessException exception = assertThrows(BusinessException.class, () -> service.processCapacityP2gFile("trajCapMissingHorizonInParams", "2025-2026", 1, false));

        assertAll(
                () -> assertTrue(exception.getMessage().contains("Missing horizon ''{0}'' in parameters tab")),
                () -> assertTrue(exception.getErrorMessageArguments().contains("2025-2026")),
                () -> assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus())
        );
    }

    @Test
    void testProcessCapacityP2gFile_NonNumericParameterValue() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapNonNumericParam");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapNonNumericParam")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();
        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        Path capacityFile = trajectoryDir.resolve("trajCapNonNumericParam_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");
            Row r = paramsSheet.createRow(1);
            r.createCell(0).setCellValue("FC_electrolyseur");
            r.createCell(1).setCellValue("NOT_A_NUMBER");

            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }
        Path costsFile = trajectoryDir.resolve("trajCapNonNumericParam_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            wbCost.createSheet("costs");
            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapNonNumericParam", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must be numeric in parameters tab")
                .hasFieldOrPropertyWithValue("httpStatus", HttpStatus.BAD_REQUEST);
    }

    @Test
    void testProcessCapacityP2gFile_MissingRequiredParameters() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapMissingReqParams");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapMissingReqParams")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();
        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        Path capacityFile = trajectoryDir.resolve("trajCapMissingReqParams_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");
            Row r = paramsSheet.createRow(1);
            r.createCell(0).setCellValue("FC_electrolyseur");
            r.createCell(1).setCellValue(1.0);

            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }
        Path costsFile = trajectoryDir.resolve("trajCapMissingReqParams_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            wbCost.createSheet("costs");
            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapMissingReqParams", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Missing parameters")
                .hasFieldOrPropertyWithValue("httpStatus", HttpStatus.BAD_REQUEST);
    }

    @Test
    void testProcessCapacityP2gFile_MissingColumnsInHorizonSheet() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapMissingColsHorizon");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapMissingColsHorizon")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();
        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        Path capacityFile = trajectoryDir.resolve("trajCapMissingColsHorizon_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");
            String[] params = {"FC_electrolyseur", "Facteur_surdimension_ENR", "Part_PV_mix"};
            for (int i = 0; i < params.length; i++) {
                Row r = paramsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(params[i]);
                r.createCell(1).setCellValue(1.0);
            }

            Sheet horizonSheet = wbCap.createSheet("2025-2026");
            Row headerHorizon = horizonSheet.createRow(0);
            headerHorizon.createCell(0).setCellValue("area");

            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }
        Path costsFile = trajectoryDir.resolve("trajCapMissingColsHorizon_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            wbCost.createSheet("costs");
            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapMissingColsHorizon", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Missing columns");
    }

    @Test
    void testProcessCapacityP2gFile_MissingCostsTab() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapMissingCostsTab");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapMissingCostsTab")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();
        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        AreaEntity areaEntity = new AreaEntity();
        areaEntity.setName("FR");
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(areaEntity));

        Path capacityFile = trajectoryDir.resolve("trajCapMissingCostsTab_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");
            String[] params = {"FC_electrolyseur", "Facteur_surdimension_ENR", "Part_PV_mix"};
            for (int i = 0; i < params.length; i++) {
                Row r = paramsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(params[i]);
                r.createCell(1).setCellValue(1.0);
            }

            Sheet horizonSheet = wbCap.createSheet("2025-2026");
            Row headerHorizon = horizonSheet.createRow(0);
            headerHorizon.createCell(2).setCellValue("area_antares_name");
            headerHorizon.createCell(3).setCellValue("P2G_fatalband");
            headerHorizon.createCell(4).setCellValue("P2G_asservi");
            headerHorizon.createCell(6).setCellValue("P2G_methanation");
            headerHorizon.createCell(7).setCellValue("P2G_base_eff");
            headerHorizon.createCell(9).setCellValue("To_Links_p2G_marg");
            headerHorizon.createCell(10).setCellValue("To_Links_p2G_base (P2G base + fatal)");

            Row dataRow = horizonSheet.createRow(1);
            dataRow.createCell(2).setCellValue("FR");
            dataRow.createCell(3).setCellValue(10.0);
            dataRow.createCell(4).setCellValue(20.0);
            dataRow.createCell(6).setCellValue(30.0);
            dataRow.createCell(7).setCellValue(40.0);
            dataRow.createCell(9).setCellValue(50.0);
            dataRow.createCell(10).setCellValue(60.0);

            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }

        Path costsFile = trajectoryDir.resolve("trajCapMissingCostsTab_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            wbCost.createSheet("other_tab");
            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapMissingCostsTab", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Missing tab {0}")
                .hasFieldOrPropertyWithValue("httpStatus", HttpStatus.BAD_REQUEST);
    }

    @Test
    void testProcessCapacityP2gFile_MissingColumnsInCostsSheet() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapMissingColsCosts");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapMissingColsCosts")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();
        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        AreaEntity areaEntity = new AreaEntity();
        areaEntity.setName("FR");
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(areaEntity));

        Path capacityFile = trajectoryDir.resolve("trajCapMissingColsCosts_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");
            String[] params = {"FC_electrolyseur", "Facteur_surdimension_ENR", "Part_PV_mix"};
            for (int i = 0; i < params.length; i++) {
                Row r = paramsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(params[i]);
                r.createCell(1).setCellValue(1.0);
            }

            Sheet horizonSheet = wbCap.createSheet("2025-2026");
            Row headerHorizon = horizonSheet.createRow(0);
            headerHorizon.createCell(2).setCellValue("area_antares_name");
            headerHorizon.createCell(3).setCellValue("P2G_fatalband");
            headerHorizon.createCell(4).setCellValue("P2G_asservi");
            headerHorizon.createCell(6).setCellValue("P2G_methanation");
            headerHorizon.createCell(7).setCellValue("P2G_base_eff");
            headerHorizon.createCell(9).setCellValue("To_Links_p2G_marg");
            headerHorizon.createCell(10).setCellValue("To_Links_p2G_base (P2G base + fatal)");

            Row dataRow = horizonSheet.createRow(1);
            dataRow.createCell(2).setCellValue("FR");
            dataRow.createCell(3).setCellValue(10.0);
            dataRow.createCell(4).setCellValue(20.0);
            dataRow.createCell(6).setCellValue(30.0);
            dataRow.createCell(7).setCellValue(40.0);
            dataRow.createCell(9).setCellValue(50.0);
            dataRow.createCell(10).setCellValue(60.0);

            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }

        Path costsFile = trajectoryDir.resolve("trajCapMissingColsCosts_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            Sheet costsSheet = wbCost.createSheet("costs");
            Row headerCosts = costsSheet.createRow(0);
            headerCosts.createCell(0).setCellValue("type P2G");

            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapMissingColsCosts", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Missing columns");
    }

    @Test
    void testProcessCapacityP2gFile_MissingHorizonYearInCostsSheet() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapMissingHorizonYearInCosts");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapMissingHorizonYearInCosts")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();
        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        AreaEntity areaEntity = new AreaEntity();
        areaEntity.setName("FR");
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(areaEntity));

        Path capacityFile = trajectoryDir.resolve("trajCapMissingHorizonYearInCosts_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");
            String[] params = {"FC_electrolyseur", "Facteur_surdimension_ENR", "Part_PV_mix"};
            for (int i = 0; i < params.length; i++) {
                Row r = paramsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(params[i]);
                r.createCell(1).setCellValue(1.0);
            }

            Sheet horizonSheet = wbCap.createSheet("2025-2026");
            Row headerHorizon = horizonSheet.createRow(0);
            headerHorizon.createCell(2).setCellValue("area_antares_name");
            headerHorizon.createCell(3).setCellValue("P2G_fatalband");
            headerHorizon.createCell(4).setCellValue("P2G_asservi");
            headerHorizon.createCell(6).setCellValue("P2G_methanation");
            headerHorizon.createCell(7).setCellValue("P2G_base_eff");
            headerHorizon.createCell(9).setCellValue("To_Links_p2G_marg");
            headerHorizon.createCell(10).setCellValue("To_Links_p2G_base (P2G base + fatal)");

            Row dataRow = horizonSheet.createRow(1);
            dataRow.createCell(2).setCellValue("FR");
            dataRow.createCell(3).setCellValue(10.0);
            dataRow.createCell(4).setCellValue(20.0);
            dataRow.createCell(6).setCellValue(30.0);
            dataRow.createCell(7).setCellValue(40.0);
            dataRow.createCell(9).setCellValue(50.0);
            dataRow.createCell(10).setCellValue(60.0);

            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }

        Path costsFile = trajectoryDir.resolve("trajCapMissingHorizonYearInCosts_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            Sheet costsSheet = wbCost.createSheet("costs");
            Row headerCosts = costsSheet.createRow(0);
            headerCosts.createCell(0).setCellValue("type P2G");
            headerCosts.createCell(2).setCellValue("modulation");
            headerCosts.createCell(3).setCellValue("2030");

            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        BusinessException exception = assertThrows(BusinessException.class, () ->  service.processCapacityP2gFile("trajCapMissingHorizonYearInCosts", "2025-2026", 1, false));

        assertAll(
                () -> assertTrue(exception.getMessage().contains("Missing horizon ''{0}'' in P2G Costs trajectory")),
                () -> assertTrue(exception.getErrorMessageArguments().contains("2026")),
                () -> assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus())
        );
    }

    @Test
    void testProcessCapacityP2gFile_NonNumericCostValue() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapNonNumericCost");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapNonNumericCost")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();
        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        AreaEntity areaEntity = new AreaEntity();
        areaEntity.setName("FR");
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(areaEntity));

        Path capacityFile = trajectoryDir.resolve("trajCapNonNumericCost_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");
            String[] params = {"FC_electrolyseur", "Facteur_surdimension_ENR", "Part_PV_mix"};
            for (int i = 0; i < params.length; i++) {
                Row r = paramsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(params[i]);
                r.createCell(1).setCellValue(1.0);
            }

            Sheet horizonSheet = wbCap.createSheet("2025-2026");
            Row headerHorizon = horizonSheet.createRow(0);
            headerHorizon.createCell(2).setCellValue("area_antares_name");
            headerHorizon.createCell(3).setCellValue("P2G_fatalband");
            headerHorizon.createCell(4).setCellValue("P2G_asservi");
            headerHorizon.createCell(6).setCellValue("P2G_methanation");
            headerHorizon.createCell(7).setCellValue("P2G_base_eff");
            headerHorizon.createCell(9).setCellValue("To_Links_p2G_marg");
            headerHorizon.createCell(10).setCellValue("To_Links_p2G_base (P2G base + fatal)");

            Row dataRow = horizonSheet.createRow(1);
            dataRow.createCell(2).setCellValue("FR");
            dataRow.createCell(3).setCellValue(10.0);
            dataRow.createCell(4).setCellValue(20.0);
            dataRow.createCell(6).setCellValue(30.0);
            dataRow.createCell(7).setCellValue(40.0);
            dataRow.createCell(9).setCellValue(50.0);
            dataRow.createCell(10).setCellValue(60.0);

            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }

        Path costsFile = trajectoryDir.resolve("trajCapNonNumericCost_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            Sheet costsSheet = wbCost.createSheet("costs");
            Row headerCosts = costsSheet.createRow(0);
            headerCosts.createCell(0).setCellValue("type P2G");
            headerCosts.createCell(2).setCellValue("modulation");
            headerCosts.createCell(3).setCellValue("2026");

            Row r = costsSheet.createRow(1);
            r.createCell(0).setCellValue("Marginal");
            r.createCell(2).setCellValue("mod_Marginal");
            r.createCell(3).setCellValue("NOT_NUMERIC");

            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapNonNumericCost", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must be numeric in P2G Costs trajectory");
    }

    @Test
    void testProcessCapacityP2gFile_MissingRequiredP2gType() throws IOException {
        Path trajectoryDir = tempDir.resolve("trajCapMissingReqP2gType");
        Files.createDirectories(trajectoryDir);

        when(trajectoryService.normalizeAndValidateDirectory(eq(TrajectoryType.P2G_CAPACITY_COST), any(), any()))
                .thenReturn(tempDir);

        TrajectoryEntity mockTrajectory = TrajectoryEntity.builder()
                .fileName("trajCapMissingReqP2gType")
                .type(TrajectoryType.P2G_CAPACITY_COST.name())
                .build();
        when(trajectoryService.buildDirectoryTrajectory(any(), any(), any(), any(), any(), any()))
                .thenReturn(mockTrajectory);

        AreaEntity areaEntity = new AreaEntity();
        areaEntity.setName("FR");
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(areaEntity));

        Path capacityFile = trajectoryDir.resolve("trajCapMissingReqP2gType_P2G_capacity.xlsx");
        try (Workbook wbCap = new XSSFWorkbook()) {
            Sheet paramsSheet = wbCap.createSheet("parameters");
            Row headerParams = paramsSheet.createRow(0);
            headerParams.createCell(0).setCellValue("parameter");
            headerParams.createCell(1).setCellValue("2025-2026");
            String[] params = {"FC_electrolyseur", "Facteur_surdimension_ENR", "Part_PV_mix"};
            for (int i = 0; i < params.length; i++) {
                Row r = paramsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(params[i]);
                r.createCell(1).setCellValue(1.0);
            }

            Sheet horizonSheet = wbCap.createSheet("2025-2026");
            Row headerHorizon = horizonSheet.createRow(0);
            headerHorizon.createCell(2).setCellValue("area_antares_name");
            headerHorizon.createCell(3).setCellValue("P2G_fatalband");
            headerHorizon.createCell(4).setCellValue("P2G_asservi");
            headerHorizon.createCell(6).setCellValue("P2G_methanation");
            headerHorizon.createCell(7).setCellValue("P2G_base_eff");
            headerHorizon.createCell(9).setCellValue("To_Links_p2G_marg");
            headerHorizon.createCell(10).setCellValue("To_Links_p2G_base (P2G base + fatal)");

            Row dataRow = horizonSheet.createRow(1);
            dataRow.createCell(2).setCellValue("FR");
            dataRow.createCell(3).setCellValue(10.0);
            dataRow.createCell(4).setCellValue(20.0);
            dataRow.createCell(6).setCellValue(30.0);
            dataRow.createCell(7).setCellValue(40.0);
            dataRow.createCell(9).setCellValue(50.0);
            dataRow.createCell(10).setCellValue(60.0);

            try (FileOutputStream fos = new FileOutputStream(capacityFile.toFile())) {
                wbCap.write(fos);
            }
        }

        Path costsFile = trajectoryDir.resolve("trajCapMissingReqP2gType_P2G_costs.xlsx");
        try (Workbook wbCost = new XSSFWorkbook()) {
            Sheet costsSheet = wbCost.createSheet("costs");
            Row headerCosts = costsSheet.createRow(0);
            headerCosts.createCell(0).setCellValue("type P2G");
            headerCosts.createCell(2).setCellValue("modulation");
            headerCosts.createCell(3).setCellValue("2026");

            String[] partialTypes = {"Marginal", "Base"};
            for (int i = 0; i < partialTypes.length; i++) {
                Row r = costsSheet.createRow(i + 1);
                r.createCell(0).setCellValue(partialTypes[i]);
                r.createCell(2).setCellValue("mod_" + partialTypes[i]);
                r.createCell(3).setCellValue(15.5 * (i + 1));
            }

            try (FileOutputStream fos = new FileOutputStream(costsFile.toFile())) {
                wbCost.write(fos);
            }
        }

        assertThatThrownBy(() -> service.processCapacityP2gFile("trajCapMissingReqP2gType", "2025-2026", 1, false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Missing P2G Type");
    }

}
