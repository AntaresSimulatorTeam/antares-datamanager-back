package com.rte_france.antares.datamanager_back.service.thermal_me.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.dto.UserInfoDto;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.ThermalMeEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.TestConstants;
import com.rte_france.antares.datamanager_back.service.multi_energy.MultiEnergyCoherenceCheckService;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static com.rte_france.antares.datamanager_back.util.Utils.computeChecksumByType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ThermalMeFileProcessorServiceImpl Tests")
class ThermalMeFileProcessorServiceImplTest {

    @Mock
    private TrajectoryRepository trajectoryRepository;

    @Mock
    private UserService userService;

    @Mock
    private AntaresDataManagerProperties antaresDataManagerProperties;

    @Mock
    private MultiEnergyCoherenceCheckService multiEnergyCoherenceCheckService;

    @InjectMocks
    private ThermalMeFileProcessorServiceImpl service;

    @TempDir
    Path tempDir;

    private Path nasDir;
    private Path trajectoryFilePath;

    private static final String[] HEADERS = {
            "node", "group_name", "cluster_name", "enabled",
            "nominal_capacity", "nb_unit", "marginal_cost", "marginal_cost_timestep",
            "marginal_cost_modulation", "market_bid_cost", "market_bid_cost_timestep", "market_bid_cost_modulation",
            "must_run", "mr_timestep", "mr_modulation", "cm_timestep", "cm_modulation"
    };

    @BeforeEach
    void setUp() throws IOException {
        nasDir = tempDir.resolve("nas");
        trajectoryFilePath = nasDir.resolve("trajectories").resolve("thermal_me");
        Files.createDirectories(trajectoryFilePath);

        lenient().when(antaresDataManagerProperties.getNasDirectory()).thenReturn(nasDir.toString());
        lenient().when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");
        lenient().when(antaresDataManagerProperties.getThermalMeDirectory()).thenReturn("thermal_me");
        lenient().when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("USER123").build());
        lenient().when(multiEnergyCoherenceCheckService.getAreasMe(any())).thenReturn(AreaNaming.toAreaKeys(Set.of("FR", "DE", "ES", "CH", "IT", "BE", "NODE1", "NODE2")));
    }

    @Test
    @DisplayName("processThermalMeFile - should delegate to saveThermalMeTrajectoryInDb and return trajectory")
    void processThermalMeFile_success() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createValidThermalMeExcelFile(trajectoryName, horizon, "annual");

        TrajectoryEntity savedEntity = createTrajectoryEntity(trajectoryName, horizon, 1);
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                eq(trajectoryName), eq(horizon), eq(TrajectoryType.THERMAL_CAPACITY_ME.name())))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenReturn(savedEntity);

        TrajectoryEntity result = service.processThermalMeFile(trajectoryName, horizon, 1);

        assertNotNull(result);
        assertEquals(trajectoryName, result.getFileName());
        assertEquals(horizon, result.getHorizon());
        assertEquals(1, result.getVersion());
        verify(trajectoryRepository, times(1)).save(any(TrajectoryEntity.class));
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when horizon is null")
    void saveThermalMeTrajectoryInDb_withNullHorizon_throwsException() {
        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb("test_trajectory", null, 3)
        );

        assertEquals("Horizon must not be null", exception.getMessage());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when trajectory name exceeds 40 characters")
    void saveThermalMeTrajectoryInDb_withTrajectoryNameExceeding40Chars_throwsException() {
        String longTrajectoryName = "a".repeat(41);

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(longTrajectoryName, "2024-2025", 5)
        );

        assertEquals("Trajectory name cannot exceed 40 characters", exception.getMessage());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when current user details is null")
    void saveThermalMeTrajectoryInDb_withNullUserDetails_throwsException() {
        when(userService.getCurrentUserDetails()).thenReturn(null);

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb("test_trajectory", "2024-2025", 3)
        );

        assertEquals("User NNI could not be determined", exception.getMessage());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when user NNI is null")
    void saveThermalMeTrajectoryInDb_withNullUserNni_throwsException() {
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni(null).build());

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb("test_trajectory", "2024-2025", 8)
        );

        assertEquals("User NNI could not be determined", exception.getMessage());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when Antares path config is incomplete")
    void saveThermalMeTrajectoryInDb_incompletePathConfiguration_throwsException() {
        when(antaresDataManagerProperties.getNasDirectory()).thenReturn(null);

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb("test_trajectory", "2024-2025", 9)
        );

        assertEquals("Antares path configuration is incomplete", exception.getMessage());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw IOException when path traversal is attempted")
    void saveThermalMeTrajectoryInDb_pathTraversal_throwsException() {
        String trajectoryName = "../../../etc/passwd";

        assertThrows(IOException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, "2024-2025", 10)
        );
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when horizon sheet is missing")
    void saveThermalMeTrajectoryInDb_missingHorizonSheet_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithWrongSheet(trajectoryName, "wrong_sheet");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 2)
        );

        assertEquals("Missing horizon {0} in {1} trajectory {2}", exception.getMessage());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        assertThat(exception.getErrorMessageArguments()).containsExactly("2025", "THERMAL_ME", trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when horizon sheet is empty")
    void saveThermalMeTrajectoryInDb_emptyHorizonSheet_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createEmptyExcelFile(trajectoryName, "2025");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 5)
        );

        assertEquals("Missing horizon {0} in {1} trajectory {2}", exception.getMessage());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        assertThat(exception.getErrorMessageArguments()).containsExactly("2025", "THERMAL_ME", trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when file already processed with same content")
    void saveThermalMeTrajectoryInDb_alreadyProcessedWithSameContent_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        Path filePath = createValidThermalMeExcelFile(trajectoryName, horizon, "annual");

        String actualChecksum = computeChecksumByType(filePath, TrajectoryType.THERMAL_CAPACITY_ME, horizon, null);
        TrajectoryEntity existingTrajectory = createTrajectoryEntity(trajectoryName, horizon, 1);
        existingTrajectory.setChecksum(actualChecksum);

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                eq(trajectoryName), eq(horizon), eq(TrajectoryType.THERMAL_CAPACITY_ME.name())))
                .thenReturn(Optional.of(existingTrajectory));

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 5)
        );

        assertEquals("File already processed with same content : {0}", exception.getMessage());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        assertThat(exception.getErrorMessageArguments()).containsExactly(trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should increment version and build entities when file already exists with different content")
    void saveThermalMeTrajectoryInDb_createNewVersionWhenContentDifferent_success() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createValidThermalMeExcelFile(trajectoryName, horizon, "annual");

        TrajectoryEntity existingTrajectory = createTrajectoryEntity(trajectoryName, horizon, 1);
        existingTrajectory.setChecksum("different_old_checksum");

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                eq(trajectoryName), eq(horizon), eq(TrajectoryType.THERMAL_CAPACITY_ME.name())))
                .thenReturn(Optional.of(existingTrajectory));
        when(trajectoryRepository.save(any(TrajectoryEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        TrajectoryEntity result = service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 8);

        assertNotNull(result);
        assertEquals(2, result.getVersion());
        assertNotNull(result.getThermalMeEntities());
        assertEquals(1, result.getThermalMeEntities().size());
        assertEquals("FR", result.getThermalMeEntities().get(0).getNode());
        assertEquals(result, result.getThermalMeEntities().get(0).getTrajectory());
        verify(trajectoryRepository, times(1)).save(argThat(t -> t.getVersion() == 2));
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - first upload with annual timesteps should parse all entity fields correctly")
    void saveThermalMeTrajectoryInDb_firstUploadWithAnnualTimesteps_success() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createValidThermalMeExcelFile(trajectoryName, horizon, "annual");

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                eq(trajectoryName), eq(horizon), eq(TrajectoryType.THERMAL_CAPACITY_ME.name())))
                .thenReturn(Optional.empty());

        ArgumentCaptor<TrajectoryEntity> captor = ArgumentCaptor.forClass(TrajectoryEntity.class);
        when(trajectoryRepository.save(captor.capture())).thenAnswer(inv -> inv.getArgument(0));

        TrajectoryEntity result = service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 9);

        assertNotNull(result);
        assertEquals(1, result.getVersion());
        assertEquals(trajectoryName, result.getFileName());
        assertEquals(horizon, result.getHorizon());
        assertEquals(TrajectoryType.THERMAL_CAPACITY_ME.name(), result.getType());

        List<ThermalMeEntity> entities = result.getThermalMeEntities();
        assertNotNull(entities);
        assertEquals(1, entities.size());

        ThermalMeEntity entity = entities.get(0);
        assertEquals("FR", entity.getNode());
        assertEquals("nuclear_group", entity.getGroupName());
        assertEquals("cluster_1", entity.getClusterName());
        assertTrue(entity.getEnabled());
        assertEquals(900.0, entity.getNominalCapacity());
        assertEquals(2, entity.getNbUnit());
        assertEquals(45.5, entity.getMarginalCost());
        assertEquals("annual", entity.getMarginalCostTimestep());
        assertEquals(1, entity.getMarginalCostModulation());
        assertEquals(40.0, entity.getMarketBidCost());
        assertEquals("annual", entity.getMarketBidCostTimestep());
        assertEquals(1, entity.getMarketBidCostModulation());
        assertFalse(entity.getMustRun());
        assertEquals("annual", entity.getMrTimestep());
        assertEquals(0, entity.getMrModulation());
        assertEquals("annual", entity.getCmTimestep());
        assertEquals(1, entity.getCmModulation());
        assertEquals(result, entity.getTrajectory());
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - first upload with hourly timesteps and modulation files present should succeed")
    void saveThermalMeTrajectoryInDb_firstUploadWithHourlyTimestepsAndModulationFilesPresent_success() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createValidThermalMeExcelFile(trajectoryName, horizon, "hourly");

        createModulationFile("marginal_cost_modulation", trajectoryName);
        createModulationFile("market_bid_modulation", trajectoryName);
        createModulationFile("must_run_modulation", trajectoryName);
        createModulationFile("capacity_modulation", trajectoryName);

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                eq(trajectoryName), eq(horizon), eq(TrajectoryType.THERMAL_CAPACITY_ME.name())))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        TrajectoryEntity result = service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 4);

        assertNotNull(result);
        assertEquals(1, result.getThermalMeEntities().size());
        assertEquals("hourly", result.getThermalMeEntities().get(0).getMarginalCostTimestep());
        assertEquals("hourly", result.getThermalMeEntities().get(0).getMarketBidCostTimestep());
        assertEquals("hourly", result.getThermalMeEntities().get(0).getMrTimestep());
        assertEquals("hourly", result.getThermalMeEntities().get(0).getCmTimestep());
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when node (col 0) is empty")
    void saveThermalMeTrajectoryInDb_missingFirstColumn_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithSpecificCell(trajectoryName, horizon, 0, null);
        when(multiEnergyCoherenceCheckService.getAreasMe(5)).thenReturn(AreaNaming.toAreaKeys(Set.of("")));

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 5)
        );

        // A blank node is never an AREA_ME area: the row is skipped, so no area of the file matches
        assertEquals("No area from the THERMAL_ME trajectory is present in the AREA_ME trajectory", exception.getMessage());
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when node exceeds 60 characters")
    void saveThermalMeTrajectoryInDb_nodeExceedsMaxLength_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        String longNode = "a".repeat(61);
        createExcelFileWithSpecificCell(trajectoryName, horizon, 0, longNode);
        when(multiEnergyCoherenceCheckService.getAreasMe(7)).thenReturn(AreaNaming.toAreaKeys(Set.of(longNode.toUpperCase())));

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 7)
        );

        assertEquals("{0} cannot exceed {1} characters in {2} trajectory {3}", exception.getMessage());
        assertThat(exception.getErrorMessageArguments()).containsExactly("node", "60", "THERMAL_ME", trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when group_name exceeds 20 characters")
    void saveThermalMeTrajectoryInDb_groupNameExceedsMaxLength_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithSpecificCell(trajectoryName, horizon, 1, "a".repeat(21));

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 8)
        );

        assertEquals("{0} cannot exceed {1} characters in {2} trajectory {3}", exception.getMessage());
        assertThat(exception.getErrorMessageArguments()).containsExactly("group_name", "20", "THERMAL_ME", trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when cluster_name exceeds 40 characters")
    void saveThermalMeTrajectoryInDb_clusterNameExceedsMaxLength_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithSpecificCell(trajectoryName, horizon, 2, "a".repeat(41));

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 3)
        );

        assertEquals("{0} cannot exceed {1} characters in {2} trajectory {3}", exception.getMessage());
        assertThat(exception.getErrorMessageArguments()).containsExactly("cluster_name", "40", "THERMAL_ME", trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when enabled is not a boolean")
    void saveThermalMeTrajectoryInDb_enabledNotBoolean_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithSpecificCell(trajectoryName, horizon, 3, "not_a_boolean");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 4)
        );

        assertEquals("{0} must be boolean in {1} trajectory {2}", exception.getMessage());
        assertThat(exception.getErrorMessageArguments()).containsExactly("enabled", "THERMAL_ME", trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when must_run is not a boolean")
    void saveThermalMeTrajectoryInDb_mustRunNotBoolean_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithSpecificCell(trajectoryName, horizon, 12, "not_a_boolean");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 1)
        );

        assertEquals("{0} must be boolean in {1} trajectory {2}", exception.getMessage());
        assertThat(exception.getErrorMessageArguments()).containsExactly("must_run", "THERMAL_ME", trajectoryName);
    }

    @ParameterizedTest
    @ValueSource(ints = {7, 10, 13, 15})
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when timestep is neither hourly nor annual")
    void saveThermalMeTrajectoryInDb_invalidTimestepValue_throwsException(int columnIndex) throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithSpecificCell(trajectoryName, horizon, columnIndex, "monthly");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 3)
        );

        assertEquals("Column {0} must be hourly or annual in {1} trajectory {2}", exception.getMessage());
        assertThat(exception.getErrorMessageArguments()).containsExactly(HEADERS[columnIndex], "THERMAL_ME", trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when marginal_cost_timestep is hourly but file missing")
    void saveThermalMeTrajectoryInDb_hourlyMarginalCostMissingModulationFile_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithSpecificCell(trajectoryName, horizon, 7, "hourly");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 6)
        );

        assertEquals("Missing {0} {1} TS in trajectory {2}", exception.getMessage());
        assertThat(exception.getErrorMessageArguments()).containsExactly("THERMAL_ME", "Marginal Cost Modulation", trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when market_bid_cost_timestep is hourly but file missing")
    void saveThermalMeTrajectoryInDb_hourlyMarketBidCostMissingModulationFile_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithSpecificCell(trajectoryName, horizon, 10, "hourly");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 2)
        );

        assertEquals("Missing {0} {1} TS in trajectory {2}", exception.getMessage());
        assertThat(exception.getErrorMessageArguments()).containsExactly("THERMAL_ME", "Market Bid Modulation", trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when mr_timestep is hourly but file missing")
    void saveThermalMeTrajectoryInDb_hourlyMustRunMissingModulationFile_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithSpecificCell(trajectoryName, horizon, 13, "hourly");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 3)
        );

        assertEquals("Missing {0} {1} TS in trajectory {2}", exception.getMessage());
        assertThat(exception.getErrorMessageArguments()).containsExactly("THERMAL_ME", "Must Run Modulation", trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when cm_timestep is hourly but file missing")
    void saveThermalMeTrajectoryInDb_hourlyCapacityModulationMissingModulationFile_throwsException() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithSpecificCell(trajectoryName, horizon, 15, "hourly");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 5)
        );

        assertEquals("Missing {0} {1} TS in trajectory {2}", exception.getMessage());
        assertThat(exception.getErrorMessageArguments()).containsExactly("THERMAL_ME", "Capacity Modulation", trajectoryName);
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 5, 6, 8, 9, 11, 14, 16})
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when numeric column contains non-numeric text")
    void saveThermalMeTrajectoryInDb_nonNumericValue_throwsException(int columnIndex) throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";
        createExcelFileWithSpecificCell(trajectoryName, horizon, columnIndex, "invalid_num");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 7)
        );

        assertEquals("Column {0} must be numeric in {1} trajectory {2}", exception.getMessage());
        assertThat(exception.getErrorMessageArguments()).containsExactly(HEADERS[columnIndex], "THERMAL_ME", trajectoryName);
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should skip empty rows and header prior rows properly")
    void saveThermalMeTrajectoryInDb_skipsEmptyAndPriorRowsCorrectly() throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";

        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("2025");

        // Row 0-2: extra rows (e.g. metadata or comments)
        sheet.createRow(0).createCell(0).setCellValue("Title / metadata");
        sheet.createRow(1);
        sheet.createRow(2).createCell(0).setCellValue("Comment line");

        // Row 3: Headers
        Row headerRow = sheet.createRow(3);
        for (int i = 0; i < HEADERS.length; i++) {
            headerRow.createCell(i).setCellValue(HEADERS[i]);
        }

        // Row 4: Empty row
        sheet.createRow(4);

        // Row 5: Valid data row 1
        Row dataRow1 = sheet.createRow(5);
        fillDataRow(dataRow1, "FR", "group1", "cluster1", "annual");

        // Row 6: Empty row
        sheet.createRow(6);

        // Row 7: Valid data row 2
        Row dataRow2 = sheet.createRow(7);
        fillDataRow(dataRow2, "BE", "group2", "cluster2", "annual");

        // Populate extra rows up to 17 so getLastRowNum() >= 17 for complete header column list reading
        for (int i = 8; i <= 17; i++) {
            sheet.createRow(i);
        }

        saveWorkbook(workbook, trajectoryFilePath.resolve(trajectoryName + ".xlsx"));

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                eq(trajectoryName), eq(horizon), eq(TrajectoryType.THERMAL_CAPACITY_ME.name())))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        TrajectoryEntity result = service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 3);

        assertNotNull(result);
        assertEquals(2, result.getThermalMeEntities().size());
        assertEquals("FR", result.getThermalMeEntities().get(0).getNode());
        assertEquals("BE", result.getThermalMeEntities().get(1).getNode());
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw TechnicalException when file cannot be read or is missing")
    void saveThermalMeTrajectoryInDb_ioExceptionReadingFile_throwsTechnicalException() {
        String trajectoryName = "non_existent_file";
        String horizon = "2024-2025";

        TechnicalException exception = assertThrows(TechnicalException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 3)
        );

        assertTrue(exception.getMessage().contains("Could not process THERMAL ME file"));
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when duplicate node and cluster_name exist")
    void saveThermalMeTrajectoryInDb_duplicateNodeAndCluster_throwsBusinessException() throws IOException {
        String trajectoryName = "test_duplicate_trajectory";
        String horizon = "2024-2025";

        Workbook workbook = new XSSFWorkbook();
        String horizonYear = horizon.split("-")[1];
        Sheet sheet = workbook.createSheet(horizonYear);

        sheet.createRow(0);
        sheet.createRow(1);
        sheet.createRow(2);

        Row headerRow = sheet.createRow(3);
        for (int i = 0; i < HEADERS.length; i++) {
            headerRow.createCell(i).setCellValue(HEADERS[i]);
        }

        Row dataRow1 = sheet.createRow(4);
        fillDataRow(dataRow1, "FR", "nuclear_group", "cluster_1", "annual");

        Row dataRow2 = sheet.createRow(5);
        fillDataRow(dataRow2, "FR", "other_group", "cluster_1", "annual");

        for (int i = 6; i <= 17; i++) {
            sheet.createRow(i);
        }

        saveWorkbook(workbook, trajectoryFilePath.resolve(trajectoryName + ".xlsx"));

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 8)
        );

        assertEquals("Duplicate entry detected in {0} trajectory {1}: node {2} and cluster {3} is defined more than once for this horizon.", exception.getMessage());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        assertThat(exception.getErrorMessageArguments()).containsExactly("THERMAL_ME", trajectoryName, "FR", "cluster_1");
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should allow same node with different clusters")
    void saveThermalMeTrajectoryInDb_sameNodeDifferentClusters_success() throws IOException {
        String trajectoryName = "test_same_node_diff_cluster";
        String horizon = "2024-2025";

        Workbook workbook = new XSSFWorkbook();
        String horizonYear = horizon.split("-")[1];
        Sheet sheet = workbook.createSheet(horizonYear);

        sheet.createRow(0);
        sheet.createRow(1);
        sheet.createRow(2);

        Row headerRow = sheet.createRow(3);
        for (int i = 0; i < HEADERS.length; i++) {
            headerRow.createCell(i).setCellValue(HEADERS[i]);
        }

        Row dataRow1 = sheet.createRow(4);
        fillDataRow(dataRow1, "FR", "nuclear_group", "cluster_1", "annual");

        Row dataRow2 = sheet.createRow(5);
        fillDataRow(dataRow2, "FR", "gas_group", "cluster_2", "annual");

        for (int i = 6; i <= 17; i++) {
            sheet.createRow(i);
        }

        saveWorkbook(workbook, trajectoryFilePath.resolve(trajectoryName + ".xlsx"));

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                eq(trajectoryName), eq(horizon), eq(TrajectoryType.THERMAL_CAPACITY_ME.name())))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        TrajectoryEntity result = service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 3);

        assertNotNull(result);
        assertEquals(2, result.getThermalMeEntities().size());
        assertEquals("FR", result.getThermalMeEntities().get(0).getNode());
        assertEquals("cluster_1", result.getThermalMeEntities().get(0).getClusterName());
        assertEquals("FR", result.getThermalMeEntities().get(1).getNode());
        assertEquals("cluster_2", result.getThermalMeEntities().get(1).getClusterName());
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should throw BusinessException when no area from THERMAL_ME matches AREA_ME")
    void saveThermalMeTrajectoryInDb_whenNoAreaMatchesAreaMe_throwsException() throws IOException {
        String trajectoryName = "test_coherence_fail";
        String horizon = "2024-2025";
        createValidThermalMeExcelFile(trajectoryName, horizon, "annual");

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                trajectoryName, horizon, TrajectoryType.THERMAL_CAPACITY_ME.name()))
                .thenReturn(Optional.empty());
        when(multiEnergyCoherenceCheckService.getAreasMe(1)).thenReturn(AreaNaming.toAreaKeys(Set.of("OTHER_AREA")));

        BusinessException exception = assertThrows(BusinessException.class, () ->
                service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 1)
        );

        assertEquals("No area from the THERMAL_ME trajectory is present in the AREA_ME trajectory", exception.getMessage());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
    }

    @Test
    @DisplayName("saveThermalMeTrajectoryInDb - should filter out rows whose node is not present in AREA_ME")
    void saveThermalMeTrajectoryInDb_filtersOutNonMatchingRows() throws IOException {
        String trajectoryName = "test_filtering";
        String horizon = "2024-2025";
        Workbook workbook = new XSSFWorkbook();
        String horizonYear = horizon.split("-")[1];
        Sheet sheet = workbook.createSheet(horizonYear);

        sheet.createRow(0);
        sheet.createRow(1);
        sheet.createRow(2);

        Row headerRow = sheet.createRow(3);
        for (int i = 0; i < HEADERS.length; i++) {
            headerRow.createCell(i).setCellValue(HEADERS[i]);
        }

        Row dataRow1 = sheet.createRow(4);
        fillDataRow(dataRow1, "FR", "group1", "cluster_1", "annual");

        Row dataRow2 = sheet.createRow(5);
        fillDataRow(dataRow2, "UNKNOWN", "group2", "cluster_2", "annual");

        for (int r = 6; r <= 17; r++) {
            sheet.createRow(r);
        }

        Path filePath = trajectoryFilePath.resolve(trajectoryName + ".xlsx");
        saveWorkbook(workbook, filePath);

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                trajectoryName, horizon, TrajectoryType.THERMAL_CAPACITY_ME.name()))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(multiEnergyCoherenceCheckService.getAreasMe(1)).thenReturn(AreaNaming.toAreaKeys(Set.of("FR")));

        TrajectoryEntity result = service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 1);

        assertNotNull(result);
        assertEquals(1, result.getThermalMeEntities().size());
        assertEquals("FR", result.getThermalMeEntities().get(0).getNode());
    }

    @ParameterizedTest
    @MethodSource("provideBooleanKeywordsWithExpectedResult")
    void shouldParseAndSetCorrectBooleanForEnabled(String keyword, boolean expectedBoolean) throws IOException {
        String trajectoryName = "test_trajectory";
        String horizon = "2024-2025";

        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("2025");

        sheet.createRow(0);
        sheet.createRow(1);
        sheet.createRow(2);

        Row headerRow = sheet.createRow(3);
        for (int i = 0; i < HEADERS.length; i++) {
            headerRow.createCell(i).setCellValue(HEADERS[i]);
        }

        Row dataRow = sheet.createRow(4);
        fillDataRow(dataRow, "FR", "group1", "cluster1", "annual");
        dataRow.getCell(3).setCellValue(keyword); // keyword under test for "enabled"

        for (int r = 5; r <= 17; r++) {
            sheet.createRow(r);
        }

        saveWorkbook(workbook, trajectoryFilePath.resolve(trajectoryName + ".xlsx"));

        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(
                eq(trajectoryName), eq(horizon), eq(TrajectoryType.THERMAL_CAPACITY_ME.name())))
                .thenReturn(Optional.empty());
        when(trajectoryRepository.save(any(TrajectoryEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        TrajectoryEntity result = service.saveThermalMeTrajectoryInDb(trajectoryName, horizon, 1);

        assertEquals(expectedBoolean, result.getThermalMeEntities().get(0).getEnabled(),
                "enabled should be " + expectedBoolean + " for keyword '" + keyword + "'");
    }

    static Stream<Arguments> provideBooleanKeywordsWithExpectedResult() {
        return TestConstants.booleanKeywords();
    }

    // ============ Helper Methods ============

    private Path createValidThermalMeExcelFile(String fileName, String horizon, String timestep) throws IOException {
        Workbook workbook = new XSSFWorkbook();
        String horizonYear = horizon.split("-")[1];
        Sheet sheet = workbook.createSheet(horizonYear);

        // Row 0-2 (ignored)
        sheet.createRow(0);
        sheet.createRow(1);
        sheet.createRow(2);

        // Row 3: Headers
        Row headerRow = sheet.createRow(3);
        for (int i = 0; i < HEADERS.length; i++) {
            headerRow.createCell(i).setCellValue(HEADERS[i]);
        }

        // Row 4: Data
        Row dataRow = sheet.createRow(4);
        dataRow.createCell(0).setCellValue("FR");
        dataRow.createCell(1).setCellValue("nuclear_group");
        dataRow.createCell(2).setCellValue("cluster_1");
        dataRow.createCell(3).setCellValue(true);
        dataRow.createCell(4).setCellValue(900.0);
        dataRow.createCell(5).setCellValue(2);
        dataRow.createCell(6).setCellValue(45.5);
        dataRow.createCell(7).setCellValue(timestep);
        dataRow.createCell(8).setCellValue(1);
        dataRow.createCell(9).setCellValue(40.0);
        dataRow.createCell(10).setCellValue(timestep);
        dataRow.createCell(11).setCellValue(1);
        dataRow.createCell(12).setCellValue(false);
        dataRow.createCell(13).setCellValue(timestep);
        dataRow.createCell(14).setCellValue(0);
        dataRow.createCell(15).setCellValue(timestep);
        dataRow.createCell(16).setCellValue(1);

        // Populate empty rows up to row 17 to ensure sheet.getLastRowNum() >= 17 for full header extraction in row 3
        for (int r = 5; r <= 17; r++) {
            sheet.createRow(r);
        }

        Path filePath = trajectoryFilePath.resolve(fileName + ".xlsx");
        saveWorkbook(workbook, filePath);
        return filePath;
    }

    private void fillDataRow(Row dataRow, String node, String group, String cluster, String timestep) {
        dataRow.createCell(0).setCellValue(node);
        dataRow.createCell(1).setCellValue(group);
        dataRow.createCell(2).setCellValue(cluster);
        dataRow.createCell(3).setCellValue(true);
        dataRow.createCell(4).setCellValue(500.0);
        dataRow.createCell(5).setCellValue(1);
        dataRow.createCell(6).setCellValue(30.0);
        dataRow.createCell(7).setCellValue(timestep);
        dataRow.createCell(8).setCellValue(1);
        dataRow.createCell(9).setCellValue(25.0);
        dataRow.createCell(10).setCellValue(timestep);
        dataRow.createCell(11).setCellValue(1);
        dataRow.createCell(12).setCellValue(false);
        dataRow.createCell(13).setCellValue(timestep);
        dataRow.createCell(14).setCellValue(0);
        dataRow.createCell(15).setCellValue(timestep);
        dataRow.createCell(16).setCellValue(1);
    }

    private void createExcelFileWithSpecificCell(String fileName, String horizon, int targetCol, Object targetValue) throws IOException {
        Workbook workbook = new XSSFWorkbook();
        String horizonYear = horizon.split("-")[1];
        Sheet sheet = workbook.createSheet(horizonYear);

        // Row 0-2 (ignored)
        sheet.createRow(0);
        sheet.createRow(1);
        sheet.createRow(2);

        // Row 3: Headers
        Row headerRow = sheet.createRow(3);
        for (int i = 0; i < HEADERS.length; i++) {
            headerRow.createCell(i).setCellValue(HEADERS[i]);
        }

        // Row 4: Data
        Row dataRow = sheet.createRow(4);
        dataRow.createCell(0).setCellValue("FR");
        dataRow.createCell(1).setCellValue("nuclear_group");
        dataRow.createCell(2).setCellValue("cluster_1");
        dataRow.createCell(3).setCellValue(true);
        dataRow.createCell(4).setCellValue(900.0);
        dataRow.createCell(5).setCellValue(2);
        dataRow.createCell(6).setCellValue(45.5);
        dataRow.createCell(7).setCellValue("annual");
        dataRow.createCell(8).setCellValue(1);
        dataRow.createCell(9).setCellValue(40.0);
        dataRow.createCell(10).setCellValue("annual");
        dataRow.createCell(11).setCellValue(1);
        dataRow.createCell(12).setCellValue(false);
        dataRow.createCell(13).setCellValue("annual");
        dataRow.createCell(14).setCellValue(0);
        dataRow.createCell(15).setCellValue("annual");
        dataRow.createCell(16).setCellValue(1);

        // Override target column
        Cell cell = dataRow.getCell(targetCol);
        if (targetValue == null) {
            dataRow.removeCell(cell);
        } else if (targetValue instanceof String str) {
            cell.setCellValue(str);
        } else if (targetValue instanceof Double d) {
            cell.setCellValue(d);
        } else if (targetValue instanceof Integer in) {
            cell.setCellValue(in);
        } else if (targetValue instanceof Boolean b) {
            cell.setCellValue(b);
        }

        for (int r = 5; r <= 17; r++) {
            sheet.createRow(r);
        }

        Path filePath = trajectoryFilePath.resolve(fileName + ".xlsx");
        saveWorkbook(workbook, filePath);
    }

    private void createExcelFileWithWrongSheet(String fileName, String sheetName) throws IOException {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet(sheetName);
        sheet.createRow(0).createCell(0).setCellValue("Test");
        saveWorkbook(workbook, trajectoryFilePath.resolve(fileName + ".xlsx"));
    }

    private void createEmptyExcelFile(String fileName, String sheetName) throws IOException {
        Workbook workbook = new XSSFWorkbook();
        workbook.createSheet(sheetName);
        saveWorkbook(workbook, trajectoryFilePath.resolve(fileName + ".xlsx"));
    }

    private void createModulationFile(String folderName, String trajectoryName) throws IOException {
        Path folder = trajectoryFilePath.resolve(folderName);
        Files.createDirectories(folder);
        Path modFile = folder.resolve(folderName + "_" + trajectoryName + ".xlsx");
        Files.createFile(modFile);
    }

    private void saveWorkbook(Workbook workbook, Path filePath) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(filePath.toFile())) {
            workbook.write(fos);
        }
        workbook.close();
    }

    private TrajectoryEntity createTrajectoryEntity(String fileName, String horizon, int version) {
        return TrajectoryEntity.builder()
                .id(1)
                .fileName(fileName)
                .horizon(horizon)
                .version(version)
                .type(TrajectoryType.THERMAL_CAPACITY_ME.name())
                .createdBy("USER123")
                .fileSize(1024L)
                .creationDate(LocalDateTime.now())
                .lastModificationContentDate(LocalDateTime.now())
                .checksum("test_checksum")
                .build();
    }
}
