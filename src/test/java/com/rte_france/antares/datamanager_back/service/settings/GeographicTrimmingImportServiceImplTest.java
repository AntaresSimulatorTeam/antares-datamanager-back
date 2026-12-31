package com.rte_france.antares.datamanager_back.service.settings;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.UserInfoDto;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.GeographicTrimmingRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.GeographicTrimmingEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.settings.impl.GeographicTrimmingImportServiceImpl;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static com.rte_france.antares.datamanager_back.util.Utils.getFileChecksum;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GeographicTrimmingImportServiceImplTest {

    private static final String TRAJECTORY_TO_USE = "geographic_BP23_A_ref";
    private static final String FILE_NAME = TRAJECTORY_TO_USE + ".xlsx";
    private static final String TRAJECTORY_NAME = "BP23_A_ref";
    private static final String TYPE = "GEOGRAPHIC_TRIMMING";

    @Mock
    private TrajectoryRepository trajectoryRepository;
    @Mock
    private GeographicTrimmingRepository geographicTrimmingRepository;
    @Mock
    private AntaresDataManagerProperties properties;
    @Mock
    private UserService userService;

    @TempDir
    Path tempDir;

    private Path filePath;
    private GeographicTrimmingImportServiceImpl service;

    @BeforeEach
    void setUp() throws IOException {
        Path trimmingDir = tempDir.resolve("INPUT/settings/geographic_trimming");
        Files.createDirectories(trimmingDir);
        lenient().when(properties.getNasDirectory()).thenReturn(tempDir.toString());
        lenient().when(properties.getTrajectoryFilePath()).thenReturn("INPUT");
        lenient().when(properties.getGeographicTrimmingDirectory()).thenReturn("settings/geographic_trimming");
        lenient().when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("test_user").build());
        lenient().when(trajectoryRepository.save(any(TrajectoryEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        filePath = trimmingDir.resolve(FILE_NAME);
        writeSampleFile(filePath);
        service = new GeographicTrimmingImportServiceImpl(trajectoryRepository, geographicTrimmingRepository,
                new PathSecurityUtil(properties), userService);
    }

    // Mirrors the real file: "TRUE" stored as text, plus a boolean cell, a formula, a FALSE row and a blank row.
    private static void writeSampleFile(Path path) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(path)) {
            Sheet sheet = workbook.createSheet("Feuil1");
            addRow(sheet, 0, "Area", "Filter by year");
            addRow(sheet, 1, "FR", "TRUE");
            addRow(sheet, 2, "DE", "FALSE");
            addRow(sheet, 3, "v_me_*", "true");
            Row booleanRow = sheet.createRow(4);
            booleanRow.createCell(0).setCellValue("BE");
            booleanRow.createCell(1).setCellValue(true);
            addRow(sheet, 5, " ", "");
            Row formulaRow = sheet.createRow(6);
            formulaRow.createCell(0).setCellValue("IT");
            formulaRow.createCell(1).setCellFormula("TRUE()");
            workbook.write(out);
        }
    }

    private void overwriteFileWith(String area, String filterByYear) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(filePath)) {
            Sheet sheet = workbook.createSheet("Feuil1");
            addRow(sheet, 0, "Area", "Filter by year");
            addRow(sheet, 1, "FR", "TRUE");
            addRow(sheet, 2, area, filterByYear);
            workbook.write(out);
        }
    }

    private void assertRejected(String message, String... arguments) {
        BusinessException exception = assertThrows(BusinessException.class, () -> service.importGeographicTrimming(TRAJECTORY_TO_USE));

        assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(exception.getMessage()).isEqualTo(message);
        assertThat(exception.getErrorMessageArguments()).containsExactly(arguments);
        verify(trajectoryRepository, never()).save(any());
    }

    private static void addRow(Sheet sheet, int index, String area, String filterByYear) {
        Row row = sheet.createRow(index);
        row.createCell(0).setCellValue(area);
        row.createCell(1).setCellValue(filterByYear);
    }

    private static TrajectoryEntity existingTrajectory(int version, String checksum) {
        return TrajectoryEntity.builder().fileName(TRAJECTORY_NAME).type(TYPE).version(version).checksum(checksum).build();
    }

    @SuppressWarnings("unchecked")
    private List<GeographicTrimmingEntity> savedRows() {
        ArgumentCaptor<List<GeographicTrimmingEntity>> captor = ArgumentCaptor.forClass(List.class);
        verify(geographicTrimmingRepository).saveAll(captor.capture());
        return captor.getValue();
    }

    @Test
    void scenario2_newTrajectory_isSavedWithVersion1() throws IOException {
        when(trajectoryRepository.findFirstByFileNameAndTypeOrderByVersionDesc(TRAJECTORY_NAME, TYPE)).thenReturn(Optional.empty());

        TrajectoryEntity result = service.importGeographicTrimming(TRAJECTORY_TO_USE);

        assertThat(result.getFileName()).isEqualTo(TRAJECTORY_NAME);
        assertThat(result.getType()).isEqualTo(TYPE);
        assertThat(result.getVersion()).isEqualTo(1);
        assertThat(result.getHorizon()).isNull();
        assertThat(result.getArea()).isNull();
        assertThat(result.getHasTimeSeries()).isFalse();
        assertThat(result.getCreatedBy()).isEqualTo("test_user");
        assertThat(result.getChecksum()).isEqualTo(getFileChecksum(filePath.toString()));
    }

    @Test
    void import_savesOnlyRowsWhereFilterByYearIsTrue() throws IOException {
        when(trajectoryRepository.findFirstByFileNameAndTypeOrderByVersionDesc(TRAJECTORY_NAME, TYPE)).thenReturn(Optional.empty());

        TrajectoryEntity result = service.importGeographicTrimming(TRAJECTORY_TO_USE);

        List<GeographicTrimmingEntity> rows = savedRows();
        assertThat(rows).extracting(GeographicTrimmingEntity::getArea).containsExactly("FR", "v_me_*", "BE", "IT");
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.getFilterByYear()).isTrue();
            assertThat(row.getTrajectory()).isSameAs(result);
        });
    }

    @Test
    void scenario1_sameChecksum_throwsAndSavesNothing() throws IOException {
        TrajectoryEntity existing = existingTrajectory(2, getFileChecksum(filePath.toString()));
        when(trajectoryRepository.findFirstByFileNameAndTypeOrderByVersionDesc(TRAJECTORY_NAME, TYPE)).thenReturn(Optional.of(existing));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.importGeographicTrimming(TRAJECTORY_TO_USE));

        assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(exception.getMessage()).isEqualTo("File already processed with same content : {0}");
        assertThat(exception.getErrorMessageArguments()).containsExactly(FILE_NAME);
        verify(trajectoryRepository, never()).save(any());
        verify(geographicTrimmingRepository, never()).saveAll(anyList());
    }

    @Test
    void scenario3_differentChecksum_isSavedWithNextVersion() throws IOException {
        TrajectoryEntity existing = existingTrajectory(2, "another-checksum");
        when(trajectoryRepository.findFirstByFileNameAndTypeOrderByVersionDesc(TRAJECTORY_NAME, TYPE)).thenReturn(Optional.of(existing));

        TrajectoryEntity result = service.importGeographicTrimming(TRAJECTORY_TO_USE);

        assertThat(result.getVersion()).isEqualTo(3);
        assertThat(savedRows()).hasSize(4);
    }

    @Test
    void import_missingFile_throwsAndSavesNothing() {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.importGeographicTrimming("geographic_missing"));

        assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(exception.getErrorMessageArguments()).containsExactly("geographic_missing.xlsx");
        verify(trajectoryRepository, never()).save(any());
    }

    @Test
    void import_pathOutsideTheTrimmingDirectory_isRejected() {
        assertThrows(BusinessException.class, () -> service.importGeographicTrimming("../general_data/general_data_x"));

        verify(trajectoryRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"TRUE", "FALSE"})
    void import_areaMissingOnAFilledRow_isRejected(String filterByYear) throws IOException {
        overwriteFileWith(" ", filterByYear);

        assertRejected("Areas column must be filled in Geographic Trimming trajectory {0}", TRAJECTORY_TO_USE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"TRUE", "FALSE"})
    void import_areaLongerThan60Characters_isRejected(String filterByYear) throws IOException {
        overwriteFileWith("a".repeat(61), filterByYear);

        assertRejected("Areas cannot exceed 60 characters in Geographic Trimming trajectory {0}", TRAJECTORY_TO_USE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"TRU", ""})
    void import_filterByYearNotBoolean_isRejected(String filterByYear) throws IOException {
        overwriteFileWith("DE", filterByYear);

        assertRejected("Column {0} must be boolean in Geographic Trimming trajectory {1}", "Filter by year", TRAJECTORY_TO_USE);
    }
}
