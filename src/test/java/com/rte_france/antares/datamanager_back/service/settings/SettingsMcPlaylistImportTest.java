package com.rte_france.antares.datamanager_back.service.settings;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.*;
import com.rte_france.antares.datamanager_back.repository.model.SettingsGeneralParametersEntity;
import com.rte_france.antares.datamanager_back.repository.model.SettingsMcPlaylistEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SettingsMcPlaylistImportTest {
    private static final String TRAJECTORY = "general_data_test";
    private final SettingsGeneralParametersRepository general = mock(SettingsGeneralParametersRepository.class);
    private final SettingsOptimizationParametersRepository optimization = mock(SettingsOptimizationParametersRepository.class);
    private final SettingsAdvancedParametersRepository advanced = mock(SettingsAdvancedParametersRepository.class);
    private final SettingsSeedsParametersRepository seeds = mock(SettingsSeedsParametersRepository.class);
    private final SettingsMcPlaylistRepository playlist = mock(SettingsMcPlaylistRepository.class);
    private final TrajectoryRepository trajectories = mock(TrajectoryRepository.class);
    private final AntaresDataManagerProperties properties = mock(AntaresDataManagerProperties.class);
    private SettingsImportService service;

    @TempDir
    Path directory;

    @BeforeEach
    void setUp() {
        when(properties.getNasDirectory()).thenReturn(directory.toString());
        when(properties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(properties.getTrajectorySettingsDirectory()).thenReturn("settings");
        service = new SettingsImportService(general, optimization, advanced, seeds, playlist, trajectories,
                properties, new PathSecurityUtil(properties));
    }

    private XSSFWorkbook workbook(String mode, Object number) {
        XSSFWorkbook workbook = new XSSFWorkbook();
        Sheet generalSheet = workbook.createSheet("General");
        row(generalSheet, 0, "Selection mode", mode);
        row(generalSheet, 1, "Number", number);
        return workbook;
    }

    private Sheet playlist(XSSFWorkbook workbook) {
        Sheet sheet = workbook.createSheet("MC scenario playlist");
        row(sheet, 0, "Playlist year", "Weight");
        return sheet;
    }

    private void row(Sheet sheet, int index, Object... values) {
        Row row = sheet.createRow(index);
        for (int i = 0; i < values.length; i++) {
            if (values[i] instanceof Number number) {
                row.createCell(i).setCellValue(number.doubleValue());
            } else if (values[i] != null) {
                row.createCell(i).setCellValue(values[i].toString());
            }
        }
    }

    private void write(XSSFWorkbook workbook) throws IOException {
        Path target = directory.resolve("trajectories/settings");
        Files.createDirectories(target);
        try (OutputStream output = Files.newOutputStream(target.resolve(TRAJECTORY + ".xlsx"))) {
            workbook.write(output);
        }
    }

    private TrajectoryEntity runImport() throws IOException {
        return service.importSettings(TRAJECTORY, "2028-2029", null, "FR");
    }

    private void assertError(String expected) {
        BusinessException exception = assertThrows(BusinessException.class, this::runImport);
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        assertEquals(expected, MessageFormat.format(exception.getMessage(), exception.getErrorMessageArguments().toArray()));
        verify(trajectories, never()).save(any());
        verify(general, never()).save(any());
        verify(playlist, never()).saveAll(any());
    }

    @Test
    void customRequiresPlaylistSheet() throws IOException {
        try (XSSFWorkbook wb = workbook("cUsToM", 3)) {
            write(wb);
        }
        assertError("Missing MC scenario playlist tab in " + TRAJECTORY + " trajectory");
    }

    @Test
    void customRequiresDataBeyondHeader() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 3)) {
            Sheet sheet = playlist(wb);
            row(sheet, 1, " ", null);
            row(sheet, 4, null, null);
            write(wb);
        }
        assertError("Missing data in MC scenario playlist tab in " + TRAJECTORY + " trajectory");
    }

    @Test
    void yearCannotExceedNumber() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 3)) {
            row(playlist(wb), 1, 4, 0.5);
            write(wb);
        }
        assertError("Playlist year Data in MC scenario playlist tab must be less than 3 (Number in General Tab) in "
                + TRAJECTORY + " trajectory");
    }

    @Test
    void yearsMustBeUniqueIncludingRowsWithoutWeight() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 3)) {
            Sheet sheet = playlist(wb);
            row(sheet, 1, 2, null);
            row(sheet, 2, 2, 1);
            write(wb);
        }
        assertError("Playlist year Data in MC scenario playlist tab must be unique (no duplicates allowed) in "
                + TRAJECTORY + " trajectory");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.5", "invalid", "2147483648"})
    void invalidYearIsRejected(String value) throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 3)) {
            row(playlist(wb), 1, value, null);
            write(wb);
        }
        assertError("Invalid Playlist year at row 2 in MC scenario playlist tab in " + TRAJECTORY + " trajectory");
    }

    @Test
    void missingYearAndInvalidWeightAreRejected() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 3)) {
            row(playlist(wb), 1, null, 2);
            write(wb);
        }
        assertError("Invalid Playlist year at row 2 in MC scenario playlist tab in " + TRAJECTORY + " trajectory");
    }

    @Test
    void invalidWeightIsRejected() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 3)) {
            row(playlist(wb), 1, 1, "bad");
            write(wb);
        }
        assertError("Invalid Weight at row 2 in MC scenario playlist tab in " + TRAJECTORY + " trajectory");
    }

    @Test
    void formulaErrorIsNotTreatedAsMissingWeight() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 3)) {
            Sheet sheet = playlist(wb);
            row(sheet, 1, 1);
            sheet.getRow(1).createCell(1).setCellFormula("1/0");
            write(wb);
        }
        assertError("Invalid Weight at row 2 in MC scenario playlist tab in " + TRAJECTORY + " trajectory");
    }

    @Test
    void missingColumnIsRejected() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 3)) {
            Sheet sheet = wb.createSheet("MC scenario playlist");
            row(sheet, 0, "Playlist year");
            row(sheet, 1, 1);
            write(wb);
        }
        assertError("Missing Weight column in MC scenario playlist tab in " + TRAJECTORY + " trajectory");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "x", "2.5"})
    void invalidNumberIsRejected(String number) throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", number)) {
            row(playlist(wb), 1, 1, null);
            write(wb);
        }
        assertError("Invalid or missing Number in General tab in " + TRAJECTORY + " trajectory");
    }

    @Test
    void persistsPositiveYearsAtBoundaryAndNullableDecimalWeights() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", "3.0")) {
            Sheet sheet = wb.createSheet("MC scenario playlist");
            row(sheet, 0, "Weight", "Playlist year");
            row(sheet, 1, "0.123456", 1);
            row(sheet, 2, null, 3);
            row(sheet, 3, " ", 2);
            write(wb);
        }
        when(trajectories.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        TrajectoryEntity trajectory = runImport();
        ArgumentCaptor<Iterable<SettingsMcPlaylistEntity>> rows = ArgumentCaptor.forClass(Iterable.class);
        verify(playlist).saveAll(rows.capture());
        List<SettingsMcPlaylistEntity> saved = StreamSupport.stream(rows.getValue().spliterator(), false).toList();
        assertEquals(List.of(1, 3, 2), saved.stream().map(SettingsMcPlaylistEntity::getPlaylistYear).toList());
        assertEquals(new BigDecimal("0.123456"), saved.getFirst().getWeight());
        assertNull(saved.get(1).getWeight());
        assertNull(saved.get(2).getWeight());
        assertTrue(saved.stream().allMatch(entry -> entry.getTrajectory() == trajectory));
        ArgumentCaptor<SettingsGeneralParametersEntity> generalCaptor = ArgumentCaptor.forClass(SettingsGeneralParametersEntity.class);
        verify(general).save(generalCaptor.capture());
        assertEquals(3, generalCaptor.getValue().getNbYears());
        assertTrue(generalCaptor.getValue().getUserPlaylist());
    }

    @Test
    void persistsEveryYearWhenAllWeightsAreEmpty() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 2)) {
            Sheet sheet = playlist(wb);
            row(sheet, 1, 1, null);
            row(sheet, 2, 2, " ");
            write(wb);
        }
        when(trajectories.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        runImport();
        ArgumentCaptor<Iterable<SettingsMcPlaylistEntity>> rows = ArgumentCaptor.forClass(Iterable.class);
        verify(playlist).saveAll(rows.capture());
        List<SettingsMcPlaylistEntity> saved = StreamSupport.stream(rows.getValue().spliterator(), false).toList();
        assertEquals(2, saved.size());
        assertTrue(saved.stream().allMatch(entry -> entry.getWeight() == null));
    }

    @Test
    void nonCustomModeIgnoresMissingOrInvalidPlaylist() throws IOException {
        try (XSSFWorkbook wb = workbook("Random", 2)) {
            row(playlist(wb), 1, "invalid", "invalid");
            write(wb);
        }
        when(trajectories.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        runImport();
        verify(playlist, never()).saveAll(any());
    }

    @Test
    void checksumTracksPlaylistOnlyInCustomMode() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 3)) {
            Sheet sheet = playlist(wb);
            row(sheet, 1, 1, 0.5);
            String original = service.calculateCombinedChecksum(service.calculateSheetChecksums(wb));
            sheet.getRow(1).getCell(1).setCellValue(0.75);
            String changed = service.calculateCombinedChecksum(service.calculateSheetChecksums(wb));
            assertNotEquals(original, changed);

            write(wb);
            when(trajectories.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(anyString(), anyString(), anyString(), anyString()))
                    .thenReturn(Optional.of(TrajectoryEntity.builder().version(1).checksum(original).build()));
            when(trajectories.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
            assertEquals(2, runImport().getVersion());
        }
        try (XSSFWorkbook wb = workbook("Random", 3)) {
            Sheet sheet = playlist(wb);
            row(sheet, 1, 1, 0.5);
            String original = service.calculateCombinedChecksum(service.calculateSheetChecksums(wb));
            sheet.getRow(1).getCell(1).setCellValue(0.75);
            assertEquals(original, service.calculateCombinedChecksum(service.calculateSheetChecksums(wb)));
        }
    }

    @Test
    void legacyCustomChecksumCreatesNewVersionToPersistPlaylist() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 3)) {
            row(playlist(wb), 1, 1, null);
            var oldChecksums = service.calculateSheetChecksums(wb);
            oldChecksums.remove(SettingsImportService.MC_SCENARIO_PLAYLIST);
            String legacyChecksum = service.calculateCombinedChecksum(oldChecksums);
            write(wb);
            when(trajectories.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(anyString(), anyString(), anyString(), anyString()))
                    .thenReturn(Optional.of(TrajectoryEntity.builder().version(5).checksum(legacyChecksum).build()));
            when(trajectories.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
            assertEquals(6, runImport().getVersion());
            verify(playlist).saveAll(any());
        }
    }

    @Test
    void unchangedCustomChecksumIsRejectedAsDuplicate() throws IOException {
        try (XSSFWorkbook wb = workbook("Custom", 3)) {
            row(playlist(wb), 1, 1, null);
            String checksum = service.calculateCombinedChecksum(service.calculateSheetChecksums(wb));
            write(wb);
            when(trajectories.findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(anyString(), anyString(), anyString(), anyString()))
                    .thenReturn(Optional.of(TrajectoryEntity.builder().version(1).checksum(checksum).build()));
            BusinessException exception = assertThrows(BusinessException.class, this::runImport);
            assertEquals(HttpStatus.CONFLICT, exception.getHttpStatus());
            verify(trajectories, never()).save(any());
            verify(playlist, never()).saveAll(any());
        }
    }
}
