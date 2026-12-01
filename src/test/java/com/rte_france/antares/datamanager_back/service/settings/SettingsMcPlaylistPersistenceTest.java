package com.rte_france.antares.datamanager_back.service.settings;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.SettingsGeneralParametersRepository;
import com.rte_france.antares.datamanager_back.repository.SettingsMcPlaylistRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.SettingsMcPlaylistEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.study.impl.SettingsToJsonService;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=none")
@Import({SettingsImportService.class, SettingsToJsonService.class, PathSecurityUtil.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SettingsMcPlaylistPersistenceTest {
    @MockBean
    private AntaresDataManagerProperties properties;
    @Autowired
    private SettingsImportService service;
    @Autowired
    private TrajectoryRepository trajectories;
    @Autowired
    private SettingsGeneralParametersRepository general;
    @Autowired
    private SettingsMcPlaylistRepository playlists;
    @Autowired
    private SettingsToJsonService settingsToJsonService;
    @Autowired
    private JdbcTemplate jdbc;

    @TempDir
    Path directory;

    @BeforeEach
    void setUp() {
        when(properties.getNasDirectory()).thenReturn(directory.toString());
        when(properties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(properties.getTrajectorySettingsDirectory()).thenReturn("settings");
    }

    private void writeWorkbook(String name, boolean invalidOptimization) throws IOException {
        Path target = directory.resolve("trajectories/settings");
        Files.createDirectories(target);
        try (XSSFWorkbook wb = new XSSFWorkbook();
             OutputStream output = Files.newOutputStream(target.resolve(name + ".xlsx"))) {
            Sheet generalSheet = wb.createSheet("General");
            generalSheet.createRow(0).createCell(0).setCellValue("Selection mode");
            generalSheet.getRow(0).createCell(1).setCellValue("Custom");
            generalSheet.createRow(1).createCell(0).setCellValue("Number");
            generalSheet.getRow(1).createCell(1).setCellValue(2);
            Sheet sheet = wb.createSheet("MC scenario playlist");
            sheet.createRow(0).createCell(0).setCellValue("Playlist year");
            sheet.getRow(0).createCell(1).setCellValue("Weight");
            sheet.createRow(1).createCell(0).setCellValue(1);
            sheet.getRow(1).createCell(1).setCellValue("0.123456");
            sheet.createRow(2).createCell(0).setCellValue(2);
            if (invalidOptimization) {
                Sheet optimization = wb.createSheet("Optimization");
                optimization.createRow(0).createCell(0).setCellValue("simplex optimization range");
                optimization.getRow(0).createCell(1).setCellValue("invalid");
            }
            wb.write(output);
        }
    }

    @Test
    void persistsRowsThroughLiquibaseSchema() throws IOException {
        writeWorkbook("mc_playlist_persistence", false);
        TrajectoryEntity trajectory = service.importSettings("mc_playlist_persistence", "2028-2029", null, "FR");
        List<SettingsMcPlaylistEntity> rows = playlists.findAll().stream()
                .filter(row -> row.getTrajectory().getId().equals(trajectory.getId()))
                .toList();
        assertEquals(2, rows.size());
        SettingsMcPlaylistEntity first = rows.stream().filter(row -> row.getPlaylistYear() == 1).findFirst().orElseThrow();
        SettingsMcPlaylistEntity second = rows.stream().filter(row -> row.getPlaylistYear() == 2).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("0.123456").compareTo(first.getWeight()));
        assertNull(second.getWeight());
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO settings_mc_playlist (id, trajectory_id, playlist_year) VALUES (?, ?, ?)",
                999999, trajectory.getId(), 1));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO settings_mc_playlist (id, trajectory_id, playlist_year) VALUES (?, ?, ?)",
                999999, trajectory.getId(), 0));
    }

    @Test
    void exportsOnlyPlaylistRowsForSelectedTrajectory() throws IOException {
        writeWorkbook("mc_playlist_selected", false);
        writeWorkbook("mc_playlist_other", false);
        TrajectoryEntity selected = service.importSettings("mc_playlist_selected", "2028-2029", null, "FR");
        TrajectoryEntity other = service.importSettings("mc_playlist_other", "2028-2029", null, "FR");
        playlists.save(SettingsMcPlaylistEntity.builder()
                .trajectory(other).playlistYear(3).weight(new BigDecimal("0.75")).build());

        Map<String, Object> settings = settingsToJsonService.buildSettingsMap(selected.getId());

        @SuppressWarnings("unchecked")
        Map<String, Object> playlist = (Map<String, Object>) settings.get("playlist_parameters");
        assertEquals(1, playlist.size());
        assertEquals(0, new BigDecimal("0.123456").compareTo((BigDecimal) playlist.get("1")));
    }

    @Test
    void rollsBackTrajectoryAndGeneralWhenLaterImportFails() throws IOException {
        writeWorkbook("mc_playlist_rollback", true);
        long trajectoryCount = trajectories.count();
        long generalCount = general.count();
        long playlistCount = playlists.count();
        assertThrows(BusinessException.class,
                () -> service.importSettings("mc_playlist_rollback", "2028-2029", null, "FR"));
        assertEquals(trajectoryCount, trajectories.count());
        assertEquals(generalCount, general.count());
        assertEquals(playlistCount, playlists.count());
    }
}
