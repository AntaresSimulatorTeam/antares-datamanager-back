package com.rte_france.antares.datamanager_back.service.hydro.impl;

import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.dto.UserInfoDto;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.HydroAllocationMeRepository;
import com.rte_france.antares.datamanager_back.repository.HydroParametersMeRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.AreaEntity;
import com.rte_france.antares.datamanager_back.repository.model.HydroAllocationMeEntity;
import com.rte_france.antares.datamanager_back.repository.model.HydroParametersMeEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.TestConstants;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("HydroParametersMeFileProcessorServiceImpl Tests")
class HydroParametersMeFileProcessorServiceImplTest {

    @Mock
    private TrajectoryRepository trajectoryRepository;

    @Mock
    private HydroParametersMeRepository hydroParametersMeRepository;

    @Mock
    private HydroAllocationMeRepository hydroAllocationMeRepository;

    @Mock
    private AreaRepository areaRepository;

    @Mock
    private UserService userService;

    @Mock
    private PathSecurityUtil pathSecurityUtil;

    @InjectMocks
    private HydroParametersMeFileProcessorServiceImpl service;

    private Path tempDir;
    private String trajectoryName;
    private String horizon;
    private String horizonYear;
    private Integer trajectoryId;
    private UserInfoDto userInfoDto;

    @BeforeEach
    void setUp() throws IOException {
        trajectoryName = "test_trajectory";
        horizon = "2024-2025";
        horizonYear = "2025";
        trajectoryId = 1;
        userInfoDto = UserInfoDto.builder().nni("USER123").build();

        // Create temp directory
        tempDir = Files.createTempDirectory("hydro_test_");

        when(userService.getCurrentUserDetails()).thenReturn(userInfoDto);
        stubAreaMe("node_1", "node_2", "area_1");
        when(pathSecurityUtil.resolveSafePath(any(java.util.function.Function.class))).thenReturn(tempDir);
    }

    @AfterEach
    void tearDown() throws IOException {
        if (tempDir != null && Files.exists(tempDir)) {
            Files.walk(tempDir)
                    .sorted(java.util.Comparator.reverseOrder())
                    .forEach(path -> {
                        try {
                            Files.delete(path);
                        } catch (IOException e) {
                            // Ignore
                        }
                    });
        }
    }

    // ==================== File Validation Tests ====================

    @Test
    @DisplayName("Should throw exception when param_hydro_ME.xlsx is missing")
    void testMissingParamHydroFile() throws IOException {
        createHydroAllocationMeFile();

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertNotNull(exception);
    }

    @Test
    @DisplayName("Should throw exception when hydroAllocation_ME.xlsx is missing")
    void testMissingHydroAllocationFile() throws IOException {
        createParamHydroMeFile();

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertNotNull(exception);
    }

    // ==================== Horizon Validation Tests ====================

    @Test
    @DisplayName("Should throw exception when horizon sheet is missing in param_hydro_ME.xlsx")
    void testMissingHorizonSheetInParamHydro() throws IOException {
        createParamHydroMeFileWithHorizon("2026");
        createHydroAllocationMeFile();

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().contains("Missing horizon"));
    }

    // ==================== Node Column Validation Tests ====================

    @Test
    @DisplayName("Should throw exception when Node column is empty in param_hydro_ME.xlsx")
    void testEmptyNodeColumn() throws IOException {
        createParamHydroMeFileWithEmptyNode();
        createHydroAllocationMeFile();

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().toLowerCase().contains("node"));
    }

    @Test
    @DisplayName("Should throw exception when Node name exceeds 60 characters")
    void testNodeNameExceeds60Chars() throws IOException {
        createParamHydroMeFileWithLongNodeName();
        createHydroAllocationMeFile();

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().contains("60"));
    }

    // ==================== Numeric Column Validation Tests ====================

    @Test
    @DisplayName("Should throw exception when numeric column contains non-numeric value")
    void testInvalidNumericColumn() throws IOException {
        createParamHydroMeFileWithInvalidNumeric();
        createHydroAllocationMeFile();

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().contains("numeric"));
    }

    @Test
    @DisplayName("Should throw exception when numeric column cell is missing (null)")
    void testNumericColumnNullCell() throws IOException {
        createParamHydroMeFileWithCellOverride(5, null);
        createHydroAllocationMeFile();
        mockNewTrajectorySave();

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().contains("must not be null or empty"));
        assertEquals(List.of("initialize.reservoir.date", trajectoryName), exception.getErrorMessageArguments());
    }

    @Test
    @DisplayName("Should throw exception when numeric column cell is an empty string")
    void testNumericColumnEmptyCell() throws IOException {
        createParamHydroMeFileWithCellOverride(1, "");
        createHydroAllocationMeFile();
        mockNewTrajectorySave();

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().contains("must not be null or empty"));
        assertEquals(List.of("inter.monthly.correlation", trajectoryName), exception.getErrorMessageArguments());
    }

    @Test
    @DisplayName("Should throw exception when last numeric column (pumping.efficiency) is not numeric")
    void testNumericColumnNonNumericLastColumn() throws IOException {
        createParamHydroMeFileWithCellOverride(8, "abc");
        createHydroAllocationMeFile();
        mockNewTrajectorySave();

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().contains("must be numeric"));
        assertEquals(List.of("pumping.efficiency", trajectoryName), exception.getErrorMessageArguments());
    }

    @Test
    @DisplayName("Should accept numeric columns with negative and integer string values")
    void testNumericColumnAcceptsValidNumericStrings() throws IOException {
        createParamHydroMeFileWithCellOverride(6, "-1");
        createHydroAllocationMeFile();
        mockNewTrajectorySave();
        mockValidAreasAndNodes();

        TrajectoryEntity result = service.processHydroParametersMeDirectory(trajectoryName, horizon, 1);

        assertNotNull(result);
        verify(hydroParametersMeRepository, times(1)).saveAll(anyList());
    }

    // ==================== Boolean Column Validation Tests ====================

    @Test
    @DisplayName("Should throw exception when boolean column cell is missing (null)")
    void testBooleanColumnNullCell() throws IOException {
        createParamHydroMeFileWithCellOverride(15, null);
        createHydroAllocationMeFile();
        mockNewTrajectorySave();

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().contains("must not be null or empty"));
        assertEquals(List.of("power.to.level", trajectoryName), exception.getErrorMessageArguments());
    }

    @Test
    @DisplayName("Should throw exception when boolean column cell is an empty string")
    void testBooleanColumnEmptyCell() throws IOException {
        createParamHydroMeFileWithCellOverride(10, "");
        createHydroAllocationMeFile();
        mockNewTrajectorySave();

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().contains("must not be null or empty"));
        assertEquals(List.of("follow.load", trajectoryName), exception.getErrorMessageArguments());
    }

    @Test
    @DisplayName("Should throw exception when boolean column contains a non-boolean numeric value")
    void testBooleanColumnInvalidNumericValue() throws IOException {
        createParamHydroMeFileWithCellOverride(12, "2");
        createHydroAllocationMeFile();
        mockNewTrajectorySave();

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().contains("must be boolean"));
        assertEquals(List.of("use.water", trajectoryName), exception.getErrorMessageArguments());
    }

    @Test
    @DisplayName("Should accept all boolean variants (TRUE, no, 1, 0, Yes, False, oui, vrai, non, faux) with surrounding spaces")
    void testBooleanColumnAcceptsAllVariants() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        sheet.createRow(0).createCell(0).setCellValue("Node");

        // Première ligne : variantes anglaises et numériques
        var dataRow1 = sheet.createRow(1);
        fillValidParamRow(dataRow1, "node_1");
        dataRow1.getCell(9).setCellValue(" TRUE ");
        dataRow1.getCell(10).setCellValue("no");
        dataRow1.getCell(11).setCellValue("1");
        dataRow1.getCell(12).setCellValue("0");
        dataRow1.getCell(13).setCellValue("Yes");
        dataRow1.getCell(14).setCellValue("False");

        // Deuxième ligne : variantes françaises (oui, vrai, non, faux)
        var dataRow2 = sheet.createRow(2);
        fillValidParamRow(dataRow2, "node_2");
        dataRow2.getCell(9).setCellValue(" oui ");
        dataRow2.getCell(10).setCellValue("VRAI");
        dataRow2.getCell(11).setCellValue(" Non ");
        dataRow2.getCell(12).setCellValue("faux");

        try (var fos = new FileOutputStream(tempDir.resolve("param_hydro_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
        createHydroAllocationMeFile();
        mockNewTrajectorySave();
        mockValidAreasAndNodes();

        TrajectoryEntity result = service.processHydroParametersMeDirectory(trajectoryName, horizon, 1);

        assertNotNull(result);
        verify(hydroParametersMeRepository, times(1)).saveAll(anyList());
    }

    @Test
    @DisplayName("Should throw exception when boolean column contains invalid value")
    void testInvalidBooleanColumn() throws IOException {
        createParamHydroMeFileWithInvalidBoolean();
        createHydroAllocationMeFile();

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().contains("boolean"));
    }

    // ==================== Load Column Validation Tests ====================

    @Test
    @DisplayName("Should throw exception when load column is empty in hydroAllocation_ME.xlsx")
    void testEmptyLoadColumn() throws IOException {
        createParamHydroMeFile();
        createHydroAllocationMeFileWithEmptyLoad();

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().toLowerCase().contains("load"));
    }

    // ==================== Allocation Coefficient Validation Tests ====================

    @Test
    @DisplayName("Should throw exception when allocation coefficient is not numeric")
    void testNodeAllocationNotNumeric() throws IOException {
        createParamHydroMeFile();
        createHydroAllocationMeFileWithNonNumericCoefficient();

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertTrue(exception.getMessage().contains("numeric"));
    }

    // ==================== Successful Processing Tests ====================

    @Test
    @DisplayName("Should successfully process valid files")
    void testSuccessfulProcessing() throws IOException {
        createBothFiles();

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });

        // Mock valid area and nodes
        com.rte_france.antares.datamanager_back.repository.model.AreaEntity area =
            com.rte_france.antares.datamanager_back.repository.model.AreaEntity.builder()
                .id(1)
                .name("area_1")
                .build();
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(area));

        HydroParametersMeEntity hydroParam1 = HydroParametersMeEntity.builder()
                .trajectoryId(trajectoryId)
                .node("node_1")
                .build();
        HydroParametersMeEntity hydroParam2 = HydroParametersMeEntity.builder()
                .trajectoryId(trajectoryId)
                .node("node_2")
                .build();
        when(hydroParametersMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(hydroParam1, hydroParam2));

        when(hydroParametersMeRepository.saveAll(any())).thenReturn(List.of());
        when(hydroAllocationMeRepository.saveAll(any())).thenReturn(List.of());

        TrajectoryEntity result = service.processHydroParametersMeDirectory(trajectoryName, horizon, 1);

        assertNotNull(result);
        assertEquals(trajectoryId, result.getId());
        assertEquals(trajectoryName, result.getFileName());
        assertEquals(horizon, result.getHorizon());
        assertEquals(1, result.getVersion());
    }

    // ==================== Business Rule Validation Tests ====================

    @Test
    @DisplayName("Should throw when no param_hydro_ME node is present in AREAS_ME")
    void testParamHydroNodeMissingFromAreaMe() throws IOException {
        createBothFiles();
        stubNewTrajectorySave();
        stubAreaMe("area_1");
        stubArea("node_1", "node_2");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertEquals(
                "No area from the HYDRO_ME Param Hydro trajectory is present in the AREA_ME trajectory.",
                exception.getMessage());
    }

    @Test
    @DisplayName("Should import only parameter rows whose nodes exist in AREAS_ME")
    void testParamHydroFiltersNodesToAreaMe() throws IOException {
        createBothFiles();
        stubNewTrajectorySave();
        stubAreaMe("node_1", "area_1");

        assertDoesNotThrow(() ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        verify(hydroParametersMeRepository).saveAll(argThat(parameters -> {
            List<HydroParametersMeEntity> savedParameters = new java.util.ArrayList<>();
            parameters.forEach(savedParameters::add);
            return savedParameters.size() == 1
                    && savedParameters.get(0).getNode().equals("node_1");
        }));
    }

    @Test
    @DisplayName("Should not throw when a load area is present neither in AREAS_ME nor in AREA")
    void testLoadAreaMissingFromAreaMeAndArea() throws IOException {
        createBothFiles();
        stubNewTrajectorySave();
        stubAreaMe("node_1", "node_2");
        stubArea();

        assertDoesNotThrow(() ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );
    }

    @Test
    @DisplayName("Should accept a load area that exists in AREA but not in AREAS_ME")
    void testLoadAreaFoundInAreaOnly() throws IOException {
        createBothFiles();
        stubNewTrajectorySave();
        stubAreaMe("node_1", "node_2");
        stubArea("area_1");

        TrajectoryEntity result = service.processHydroParametersMeDirectory(trajectoryName, horizon, 1);

        assertEquals(trajectoryId, result.getId());
    }

    @Test
    @DisplayName("Should ignore allocation nodes that do not exist in AREA or AREAS_ME")
    void testAllocationNodesAreFilteredToStudyAreas() throws IOException {
        createParamHydroMeFile();
        createHydroAllocationMeFileWithThreeNodes();
        stubNewTrajectorySave();
        stubAreaMe("node_1", "node_2", "area_1");

        assertDoesNotThrow(() ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        verify(hydroAllocationMeRepository).saveAll(argThat(allocations -> {
            List<HydroAllocationMeEntity> savedAllocations = new java.util.ArrayList<>();
            allocations.forEach(savedAllocations::add);
            return savedAllocations.size() == 2
                    && savedAllocations.stream().allMatch(allocation ->
                    List.of("node_1", "node_2").contains(allocation.getNode()));
        }));
    }

    @Test
    @DisplayName("Should not throw when no allocation load area exists in AREA or AREAS_ME")
    void testAllocationHasNoMatchingLoadArea() throws IOException {
        createParamHydroMeFile();
        createHydroAllocationMeFileWithUnknownLoad();
        stubNewTrajectorySave();
        stubAreaMe("node_1", "node_2");
        stubArea();

        assertDoesNotThrow(() ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );
    }

    @Test
    @DisplayName("Should fail when no allocation column matches an ME node")
    void testAllocationHasNoMatchingNode() throws IOException {
        createParamHydroMeFile();
        createHydroAllocationMeFileWithUnknownNodes();
        stubNewTrajectorySave();
        stubAreaMe("node_1", "node_2");
        stubArea("area_1");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertEquals(
                "No column relating to ME nodes present in the hydroAllocation file in {0} trajectory",
                exception.getMessage());
        assertEquals(List.of(trajectoryName), exception.getErrorMessageArguments());
    }

    @Test
    @DisplayName("Should fail with the trajectory name when hydroAllocation has no node column")
    void testAllocationHasNoNodeColumnAtAll() throws IOException {
        createParamHydroMeFile();
        createHydroAllocationMeFileWithoutNodeColumns();
        stubNewTrajectorySave();
        stubAreaMe("node_1", "node_2");
        stubArea("area_1");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        assertEquals(
                "No column relating to ME nodes present in the hydroAllocation file in {0} trajectory",
                exception.getMessage());
        assertEquals(List.of(trajectoryName), exception.getErrorMessageArguments());
        verify(hydroAllocationMeRepository, never()).saveAll(any());
    }

    @Test
    @DisplayName("Should import only allocation rows and nodes present in AREA or AREAS_ME")
    void testAllocationFiltersRowsAndNodesToStudyAreas() throws IOException {
        createParamHydroMeFile();
        createHydroAllocationMeFileWithMixedAreasAndNodes();
        stubNewTrajectorySave();
        stubAreaMe("node_1", "node_2");
        stubArea("area_1", "node_3");

        assertDoesNotThrow(() ->
                service.processHydroParametersMeDirectory(trajectoryName, horizon, 1)
        );

        verify(hydroAllocationMeRepository).saveAll(argThat(allocations -> {
            List<HydroAllocationMeEntity> savedAllocations = new java.util.ArrayList<>();
            allocations.forEach(savedAllocations::add);
            return savedAllocations.size() == 2
                    && savedAllocations.stream().allMatch(allocation ->
                    allocation.getArea().equals("area_1")
                            && List.of("node_1", "node_3").contains(allocation.getNode()));
        }));
    }

    @Test
    @DisplayName("Should succeed when all param, load and allocation names exist in AREAS_ME or AREA")
    void testValidationSuccess() throws IOException {
        createBothFiles();
        stubNewTrajectorySave();
        stubAreaMe("node_1", "node_2", "area_1");
        stubArea("area_1");

        TrajectoryEntity result = service.processHydroParametersMeDirectory(trajectoryName, horizon, 1);

        assertEquals(trajectoryId, result.getId());
        assertEquals(1, result.getVersion());
    }

    @Test
    @DisplayName("Should accept names differing only by case or surrounding spaces")
    void testValidationIsCaseInsensitive() throws IOException {
        createBothFiles();
        stubNewTrajectorySave();
        stubAreaMe(" NODE_1 ", "Node_2", "AREA_1");

        TrajectoryEntity result = service.processHydroParametersMeDirectory(trajectoryName, horizon, 1);

        assertEquals(trajectoryId, result.getId());
    }

    @Test
    @DisplayName("Should require at least one persisted parameter node in AREAS_ME")
    void testValidateCoherenceRequiresMatchingParamNode() {
        TrajectoryEntity trajectory = TrajectoryEntity.builder().id(trajectoryId).build();
        when(hydroParametersMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(
                HydroParametersMeEntity.builder().trajectoryId(trajectoryId).node("node_a").build(),
                HydroParametersMeEntity.builder().trajectoryId(trajectoryId).node("node_b").build()));
        when(hydroAllocationMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of());
        stubAreaMe("node_c");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.validateHydroParametersMeCoherence(1, trajectory)
        );

        assertEquals(
                "No area from the HYDRO_ME Param Hydro trajectory is present in the AREA_ME trajectory.",
                exception.getMessage());
    }

    @Test
    @DisplayName("Selection: should pass when persisted data references existing areas and nodes")
    void testSelectionValidationSuccess() {
        TrajectoryEntity trajectory = TrajectoryEntity.builder().id(trajectoryId).build();
        when(hydroParametersMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(
                HydroParametersMeEntity.builder().trajectoryId(trajectoryId).node("node_1").build()));
        when(hydroAllocationMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(
                HydroAllocationMeEntity.builder().trajectoryId(trajectoryId).area("area_1").node("node_1").build()));
        stubAreaMe("node_1", "area_1");
        stubArea();

        assertDoesNotThrow(() -> service.validateHydroParametersMeCoherence(1, trajectory));
    }

    @Test
    @DisplayName("Selection: should throw when persisted load area is missing from AREAS_ME and AREA")
    void testSelectionValidationLoadAreaMissing() {
        TrajectoryEntity trajectory = TrajectoryEntity.builder().id(trajectoryId).build();
        when(hydroParametersMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(
                HydroParametersMeEntity.builder().trajectoryId(trajectoryId).node("node_1").build()));
        when(hydroAllocationMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(
                HydroAllocationMeEntity.builder().trajectoryId(trajectoryId).area("area_1").node("node_1").build()));
        stubAreaMe("node_1");
        stubArea();

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.validateHydroParametersMeCoherence(1, trajectory)
        );

        assertEquals(
                "No area from the HYDRO_ME Hydro Allocation trajectory is present in the AREA_ME trajectory",
                exception.getMessage());
    }

    @Test
    @DisplayName("Selection: should throw when persisted allocation node is missing from AREAS_ME")
    void testSelectionValidationNodeMissing() {
        TrajectoryEntity trajectory = TrajectoryEntity.builder().id(trajectoryId).build();
        when(hydroParametersMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(
                HydroParametersMeEntity.builder().trajectoryId(trajectoryId).node("node_1").build()));
        when(hydroAllocationMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(
                HydroAllocationMeEntity.builder().trajectoryId(trajectoryId).area("area_1").node("node_9").build()));
        stubAreaMe("node_1", "area_1");
        stubArea();

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.validateHydroParametersMeCoherence(1, trajectory)
        );

        assertEquals(
                "No area from the HYDRO_ME Hydro Allocation trajectory is present in the AREA_ME trajectory",
                exception.getMessage());
    }

    private void stubNewTrajectorySave() {
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });
    }

    private void stubAreaMe(String... names) {
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA_ME.name())).thenReturn(toAreas(names));
    }

    private void stubArea(String... names) {
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.name())).thenReturn(toAreas(names));
    }

    private List<AreaEntity> toAreas(String... names) {
        return java.util.Arrays.stream(names)
                .map(name -> AreaEntity.builder().id(1).name(name).build())
                .toList();
    }

    // ==================== Existing Trajectory Tests ====================

    @Test
    @DisplayName("Should create new trajectory when no existing trajectory found")
    void testNewTrajectoryCreation() throws IOException {
        createBothFiles();

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });

        // Mock area repository
        com.rte_france.antares.datamanager_back.repository.model.AreaEntity area =
            com.rte_france.antares.datamanager_back.repository.model.AreaEntity.builder()
                .id(1)
                .name("area_1")
                .build();
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(area));

        HydroParametersMeEntity hydroParam1 = HydroParametersMeEntity.builder()
                .trajectoryId(trajectoryId)
                .node("node_1")
                .build();
        HydroParametersMeEntity hydroParam2 = HydroParametersMeEntity.builder()
                .trajectoryId(trajectoryId)
                .node("node_2")
                .build();
        when(hydroParametersMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(hydroParam1, hydroParam2));

        TrajectoryEntity result = service.processHydroParametersMeDirectory(trajectoryName, horizon, 1);

        assertNotNull(result);
        assertEquals(1, result.getVersion()); // First version should be 1
    }

    @Test
    @DisplayName("Should use version 1 when creating new trajectory with existing trajectory found")
    void testFirstVersionWhenExistingTrajectoryNotPresent() throws IOException {
        createBothFiles();

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(trajectoryName, horizon,
                TrajectoryType.HYDRO_PARAMETERS_ME.name()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });

        // Mock area repository
        com.rte_france.antares.datamanager_back.repository.model.AreaEntity area =
            com.rte_france.antares.datamanager_back.repository.model.AreaEntity.builder()
                .id(1)
                .name("area_1")
                .build();
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(area));

        HydroParametersMeEntity hydroParam1 = HydroParametersMeEntity.builder()
                .trajectoryId(trajectoryId)
                .node("node_1")
                .build();
        HydroParametersMeEntity hydroParam2 = HydroParametersMeEntity.builder()
                .trajectoryId(trajectoryId)
                .node("node_2")
                .build();
        when(hydroParametersMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(hydroParam1, hydroParam2));

        TrajectoryEntity result = service.processHydroParametersMeDirectory(trajectoryName, horizon, 1);

        assertNotNull(result);
        assertEquals(1, result.getVersion());
    }

    @Test
    @DisplayName("Should check if existing trajectory is present and has content")
    void testExistingTrajectoryPresentBranchCoverage() throws IOException {
        createBothFiles();

        // Create an existing trajectory with version 3
        TrajectoryEntity existingTrajectory = TrajectoryEntity.builder()
                .id(1)
                .fileName(trajectoryName)
                .version(3)
                .horizon(horizon)
                .type(TrajectoryType.HYDRO_PARAMETERS_ME.name())
                .createdBy("USER123")
                .build();

        // Mock to return existing trajectory first time
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(eq(trajectoryName), eq(horizon),
                eq(TrajectoryType.HYDRO_PARAMETERS_ME.name())))
                .thenReturn(Optional.of(existingTrajectory));

        // Mock save for new version (the if block will create a new version)
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(2);
            // Verify version is incremented
            assertEquals(4, entity.getVersion(), "New trajectory should have version 4 (existing 3 + 1)");
            return entity;
        });

        // Mock area repository
        com.rte_france.antares.datamanager_back.repository.model.AreaEntity area =
            com.rte_france.antares.datamanager_back.repository.model.AreaEntity.builder()
                .id(1)
                .name("area_1")
                .build();
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(area));

        // Mock hydro parameters
        HydroParametersMeEntity hydroParam1 = HydroParametersMeEntity.builder()
                .trajectoryId(2)
                .node("node_1")
                .build();
        HydroParametersMeEntity hydroParam2 = HydroParametersMeEntity.builder()
                .trajectoryId(2)
                .node("node_2")
                .build();
        when(hydroParametersMeRepository.findByTrajectoryId(2)).thenReturn(List.of(hydroParam1, hydroParam2));

        // This will execute the if (existingTrajectoryOpt.isPresent()) block
        TrajectoryEntity result = service.processHydroParametersMeDirectory(trajectoryName, horizon, 1);

        assertNotNull(result);
        // Verify the if block was executed (findFirstBy was called)
        verify(trajectoryRepository, times(1)).findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                trajectoryName, horizon, TrajectoryType.HYDRO_PARAMETERS_ME.name());
    }

    @ParameterizedTest
    @MethodSource("provideBooleanKeywordsWithExpectedResult")
    @SuppressWarnings("unchecked")
    void shouldParseAndSetCorrectBooleanForHydroParameters(String keyword, boolean expectedBoolean) throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);

        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("Node");
        headerRow.createCell(9).setCellValue("reservoir management");
        headerRow.createCell(10).setCellValue("follow.load");
        headerRow.createCell(11).setCellValue("use.heuristic");
        headerRow.createCell(12).setCellValue("use.water");
        headerRow.createCell(13).setCellValue("hard.bounds");
        headerRow.createCell(14).setCellValue("use.leeway");
        headerRow.createCell(15).setCellValue("power.to.level");

        var dataRow = sheet.createRow(1);
        fillValidParamRow(dataRow, "node_1");
        // keyword under test for the 7 boolean columns (9 to 15)
        for (int i = 9; i <= 15; i++) {
            dataRow.getCell(i).setCellValue(keyword);
        }

        try (var fos = new FileOutputStream(tempDir.resolve("param_hydro_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();

        createHydroAllocationMeFile();
        mockNewTrajectorySave();
        mockValidAreasAndNodes();

        service.processHydroParametersMeDirectory(trajectoryName, horizon, 1);

        ArgumentCaptor<Iterable<HydroParametersMeEntity>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(hydroParametersMeRepository).saveAll(captor.capture());

        List<HydroParametersMeEntity> saved = new ArrayList<>();
        captor.getValue().forEach(saved::add);
        assertEquals(1, saved.size());

        HydroParametersMeEntity entity = saved.get(0);
        assertEquals(expectedBoolean, entity.getReservoirManagement(),
                "reservoir management should be " + expectedBoolean + " for keyword '" + keyword + "'");
        assertEquals(expectedBoolean, entity.getFollowLoad(),
                "follow.load should be " + expectedBoolean + " for keyword '" + keyword + "'");
        assertEquals(expectedBoolean, entity.getUseHeuristic(),
                "use.heuristic should be " + expectedBoolean + " for keyword '" + keyword + "'");
        assertEquals(expectedBoolean, entity.getUseWater(),
                "use.water should be " + expectedBoolean + " for keyword '" + keyword + "'");
        assertEquals(expectedBoolean, entity.getHardBounds(),
                "hard.bounds should be " + expectedBoolean + " for keyword '" + keyword + "'");
        assertEquals(expectedBoolean, entity.getUseLeeway(),
                "use.leeway should be " + expectedBoolean + " for keyword '" + keyword + "'");
        assertEquals(expectedBoolean, entity.getPowerToLevel(),
                "power.to.level should be " + expectedBoolean + " for keyword '" + keyword + "'");
    }

    static Stream<Arguments> provideBooleanKeywordsWithExpectedResult() {
        return TestConstants.booleanKeywords();
    }

    // ==================== Test Helper Methods ====================

    private void createBothFiles() throws IOException {
        createParamHydroMeFile();
        createHydroAllocationMeFile();
    }

    private void createParamHydroMeFile() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);

        var headerRow = sheet.createRow(0);
        String[] headers = {"Node", "inter.monthly.correlation", "intra.daily.modulation", "inter.daily.breakdown",
                "inter.monthly.breakdown", "initialize.reservoir.date", "leeway.low", "leeway.up", "pumping.efficiency",
                "reservoir management", "follow.load", "use.heuristic", "use.water", "hard.bounds", "use.leeway", "power.to.level"};
        for (int i = 0; i < headers.length; i++) {
            headerRow.createCell(i).setCellValue(headers[i]);
        }

        fillValidParamRow(sheet.createRow(1), "node_1");
        fillValidParamRow(sheet.createRow(2), "node_2");

        try (var fos = new FileOutputStream(tempDir.resolve("param_hydro_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createParamHydroMeFileWithThreeNodes() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);

        var headerRow = sheet.createRow(0);
        String[] headers = {"Node", "inter.monthly.correlation", "intra.daily.modulation", "inter.daily.breakdown",
                "inter.monthly.breakdown", "initialize.reservoir.date", "leeway.low", "leeway.up", "pumping.efficiency",
                "reservoir management", "follow.load", "use.heuristic", "use.water", "hard.bounds", "use.leeway", "power.to.level"};
        for (int i = 0; i < headers.length; i++) {
            headerRow.createCell(i).setCellValue(headers[i]);
        }

        // Create 3 data rows for node_1, node_2, node_3
        for (int row = 1; row <= 3; row++) {
            fillValidParamRow(sheet.createRow(row), "node_" + row);
        }

        try (var fos = new FileOutputStream(tempDir.resolve("param_hydro_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void fillValidParamRow(org.apache.poi.ss.usermodel.Row dataRow, String nodeName) {
        dataRow.createCell(0).setCellValue(nodeName);
        dataRow.createCell(1).setCellValue("0.5");
        dataRow.createCell(2).setCellValue("0.6");
        dataRow.createCell(3).setCellValue("0.7");
        dataRow.createCell(4).setCellValue("0.8");
        dataRow.createCell(5).setCellValue("10");
        dataRow.createCell(6).setCellValue("0.2");
        dataRow.createCell(7).setCellValue("0.3");
        dataRow.createCell(8).setCellValue("0.9");
        dataRow.createCell(9).setCellValue("true");
        dataRow.createCell(10).setCellValue("false");
        dataRow.createCell(11).setCellValue("true");
        dataRow.createCell(12).setCellValue("false");
        dataRow.createCell(13).setCellValue("true");
        dataRow.createCell(14).setCellValue("false");
        dataRow.createCell(15).setCellValue("true");
    }

    private void createParamHydroMeFileWithHorizon(String sheetName) throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(sheetName);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("Node");

        try (var fos = new FileOutputStream(tempDir.resolve("param_hydro_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createParamHydroMeFileWithEmptyNode() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("Node");
        var dataRow = sheet.createRow(1);
        dataRow.createCell(0).setCellValue("");
        dataRow.createCell(1).setCellValue(0.5);

        try (var fos = new FileOutputStream(tempDir.resolve("param_hydro_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createParamHydroMeFileWithLongNodeName() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("Node");
        var dataRow = sheet.createRow(1);
        dataRow.createCell(0).setCellValue("a".repeat(61));
        dataRow.createCell(1).setCellValue(0.5);

        try (var fos = new FileOutputStream(tempDir.resolve("param_hydro_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createParamHydroMeFileWithInvalidNumeric() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("Node");
        headerRow.createCell(3).setCellValue("inter.daily.breakdown");
        var dataRow = sheet.createRow(1);
        fillValidParamRow(dataRow, "node_1");
        dataRow.getCell(3).setCellValue("not_a_number");

        try (var fos = new FileOutputStream(tempDir.resolve("param_hydro_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    /**
     * Creates a param_hydro_ME.xlsx with a single valid row where the cell at {@code cellIndex}
     * is overridden with {@code value}. A {@code null} value removes the cell entirely.
     */
    private void createParamHydroMeFileWithCellOverride(int cellIndex, String value) throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        sheet.createRow(0).createCell(0).setCellValue("Node");
        var dataRow = sheet.createRow(1);
        fillValidParamRow(dataRow, "node_1");
        if (value == null) {
            dataRow.removeCell(dataRow.getCell(cellIndex));
        } else {
            dataRow.getCell(cellIndex).setCellValue(value);
        }

        try (var fos = new FileOutputStream(tempDir.resolve("param_hydro_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void mockNewTrajectorySave() {
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any())).thenAnswer(invocation -> {
            TrajectoryEntity entity = invocation.getArgument(0);
            entity.setId(trajectoryId);
            return entity;
        });
    }

    private void mockValidAreasAndNodes() {
        AreaEntity area = AreaEntity.builder().id(1).name("area_1").build();
        when(areaRepository.findAllByStudyId(1, TrajectoryType.AREA.toString())).thenReturn(List.of(area));
        HydroParametersMeEntity hydroParam1 = HydroParametersMeEntity.builder().trajectoryId(trajectoryId).node("node_1").build();
        HydroParametersMeEntity hydroParam2 = HydroParametersMeEntity.builder().trajectoryId(trajectoryId).node("node_2").build();
        when(hydroParametersMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(hydroParam1, hydroParam2));
    }

    private void createParamHydroMeFileWithInvalidBoolean() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("Node");
        headerRow.createCell(9).setCellValue("reservoir management");
        var dataRow = sheet.createRow(1);
        fillValidParamRow(dataRow, "node_1");
        dataRow.getCell(9).setCellValue("maybe");

        try (var fos = new FileOutputStream(tempDir.resolve("param_hydro_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createHydroAllocationMeFile() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("load");
        headerRow.createCell(1).setCellValue("node_1");
        headerRow.createCell(2).setCellValue("node_2");

        var dataRow = sheet.createRow(1);
        dataRow.createCell(0).setCellValue("area_1");
        dataRow.createCell(1).setCellValue(0.5);
        dataRow.createCell(2).setCellValue(0.3);

        try (var fos = new FileOutputStream(tempDir.resolve("hydroAllocation_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createHydroAllocationMeFileWithThreeNodes() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("load");
        headerRow.createCell(1).setCellValue("node_1");
        headerRow.createCell(2).setCellValue("node_2");
        headerRow.createCell(3).setCellValue("node_3");

        var dataRow = sheet.createRow(1);
        dataRow.createCell(0).setCellValue("area_1");
        dataRow.createCell(1).setCellValue(0.5);
        dataRow.createCell(2).setCellValue(0.3);
        dataRow.createCell(3).setCellValue(0.2);

        try (var fos = new FileOutputStream(tempDir.resolve("hydroAllocation_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createHydroAllocationMeFileWithUnknownLoad() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("load");
        headerRow.createCell(1).setCellValue("node_1");
        headerRow.createCell(2).setCellValue("node_2");

        var dataRow = sheet.createRow(1);
        dataRow.createCell(0).setCellValue("unknown_area");
        dataRow.createCell(1).setCellValue(0.5);
        dataRow.createCell(2).setCellValue(0.3);

        try (var fos = new FileOutputStream(tempDir.resolve("hydroAllocation_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createHydroAllocationMeFileWithUnknownNodes() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("load");
        headerRow.createCell(1).setCellValue("unknown_node");

        var dataRow = sheet.createRow(1);
        dataRow.createCell(0).setCellValue("area_1");
        dataRow.createCell(1).setCellValue(0.5);

        try (var fos = new FileOutputStream(tempDir.resolve("hydroAllocation_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createHydroAllocationMeFileWithoutNodeColumns() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("load");

        var dataRow = sheet.createRow(1);
        dataRow.createCell(0).setCellValue("area_1");

        try (var fos = new FileOutputStream(tempDir.resolve("hydroAllocation_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createHydroAllocationMeFileWithMixedAreasAndNodes() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("load");
        headerRow.createCell(1).setCellValue("node_1");
        headerRow.createCell(2).setCellValue("node_3");
        headerRow.createCell(3).setCellValue("unknown_node");

        var validAreaRow = sheet.createRow(1);
        validAreaRow.createCell(0).setCellValue("area_1");
        validAreaRow.createCell(1).setCellValue(0.5);
        validAreaRow.createCell(2).setCellValue(0.3);
        validAreaRow.createCell(3).setCellValue("ignored");

        var unknownAreaRow = sheet.createRow(2);
        unknownAreaRow.createCell(0).setCellValue("unknown_area");
        unknownAreaRow.createCell(1).setCellValue("ignored");
        unknownAreaRow.createCell(2).setCellValue("ignored");
        unknownAreaRow.createCell(3).setCellValue("ignored");

        try (var fos = new FileOutputStream(tempDir.resolve("hydroAllocation_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createHydroAllocationMeFileWithEmptyLoad() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("load");
        headerRow.createCell(1).setCellValue("node_1");
        var dataRow = sheet.createRow(1);
        dataRow.createCell(0).setCellValue("");
        dataRow.createCell(1).setCellValue(0.5);

        try (var fos = new FileOutputStream(tempDir.resolve("hydroAllocation_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void createHydroAllocationMeFileWithNonNumericCoefficient() throws IOException {
        var workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(horizonYear);
        var headerRow = sheet.createRow(0);
        headerRow.createCell(0).setCellValue("load");
        headerRow.createCell(1).setCellValue("node_1");
        var dataRow = sheet.createRow(1);
        dataRow.createCell(0).setCellValue("area_1");
        dataRow.createCell(1).setCellValue("not_a_number");

        try (var fos = new FileOutputStream(tempDir.resolve("hydroAllocation_ME.xlsx").toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private void setupValidAreaAndNodeMocks() {
        // Mock AreaRepository to return valid area
        com.rte_france.antares.datamanager_back.repository.model.AreaEntity area =
            com.rte_france.antares.datamanager_back.repository.model.AreaEntity.builder()
                .id(1)
                .name("area_1")
                .build();
        when(areaRepository.findAll()).thenReturn(List.of(area));

        // Mock HydroParametersMeRepository to return valid nodes
        HydroParametersMeEntity hydroParam1 = HydroParametersMeEntity.builder()
                .trajectoryId(trajectoryId)
                .node("node_1")
                .build();
        HydroParametersMeEntity hydroParam2 = HydroParametersMeEntity.builder()
                .trajectoryId(trajectoryId)
                .node("node_2")
                .build();
        when(hydroParametersMeRepository.findByTrajectoryId(trajectoryId)).thenReturn(List.of(hydroParam1, hydroParam2));
    }
}
