package com.rte_france.antares.datamanager_back.service.settings;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.ThematicTrimmingRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.TrimmingCategoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.ThematicTrimmingEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrimmingCategoryEntity;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ThematicTrimmingImportServiceTest {
    private static final String TRAJECTORY = "general_data_test";

    private final TrajectoryRepository trajectories = mock(TrajectoryRepository.class);
    private final TrimmingCategoryRepository categories = mock(TrimmingCategoryRepository.class);
    private final ThematicTrimmingRepository thematicTrimmings = mock(ThematicTrimmingRepository.class);
    private final AntaresDataManagerProperties properties = mock(AntaresDataManagerProperties.class);
    private final UserService userService = mock(UserService.class);
    private ThematicTrimmingImportService service;

    @TempDir
    Path directory;

    @BeforeEach
    void setUp() {
        when(properties.getNasDirectory()).thenReturn(directory.toString());
        when(properties.getTrajectoryFilePath()).thenReturn("trajectories");
        when(properties.getThematicTrimmingDirectory()).thenReturn("thematic_trimming");
        when(categories.findAll()).thenReturn(List.of(
                TrimmingCategoryEntity.builder().id(1).category("General").build(),
                TrimmingCategoryEntity.builder().id(3).category("Génération Renouvelables").build()));
        when(categories.save(any(TrimmingCategoryEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(trajectories.save(any(TrajectoryEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        service = new ThematicTrimmingImportService(trajectories, categories, thematicTrimmings, properties,
                new PathSecurityUtil(properties), userService);
    }

    private Path writeWorkbook(String... rows) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Output");
            for (int i = 0; i < rows.length; i++) {
                Row row = sheet.createRow(i);
                String[] cells = rows[i].split("\\|", -1);
                for (int c = 0; c < cells.length; c++) {
                    if ("TRUE".equals(cells[c]) || "FALSE".equals(cells[c])) {
                        row.createCell(c).setCellValue(Boolean.parseBoolean(cells[c]));
                    } else {
                        row.createCell(c).setCellValue(cells[c]);
                    }
                }
            }
            Path target = directory.resolve("trajectories/thematic_trimming");
            Files.createDirectories(target);
            Path file = target.resolve(TRAJECTORY + ".xlsx");
            try (OutputStream output = Files.newOutputStream(file)) {
                workbook.write(output);
            }
            return file;
        }
    }

    @Test
    void importsSectionsReusingExistingCategoriesAndInsertingNewOnes() throws IOException {
        writeWorkbook(
                "[General]|Output",
                "BALANCE|TRUE",
                "",
                "[Génération Renouvelables]|",
                "SOLAR|FALSE",
                "[Links]|",
                "FLOW LIN.|TRUE");

        TrajectoryEntity trajectory = service.importThematicTrimming(TRAJECTORY);

        assertEquals(TrajectoryType.THEMATIC_TRIMMING.name(), trajectory.getType());
        assertEquals("general_data_test", trajectory.getFileName());
        assertEquals(1, trajectory.getVersion());

        // "Links" is new: inserted once; "Génération Renouvelables" matches the existing category.
        ArgumentCaptor<TrimmingCategoryEntity> insertedCategories = ArgumentCaptor.forClass(TrimmingCategoryEntity.class);
        verify(categories, times(1)).save(insertedCategories.capture());
        assertEquals("Links", insertedCategories.getValue().getCategory());

        ArgumentCaptor<List<ThematicTrimmingEntity>> captor = ArgumentCaptor.forClass(List.class);
        verify(thematicTrimmings).saveAll(captor.capture());
        List<ThematicTrimmingEntity> rows = captor.getValue();
        assertEquals(3, rows.size());
        assertEquals("BALANCE", rows.get(0).getVariable());
        assertEquals(1, rows.get(0).getCategory().getId());
        assertEquals(Boolean.TRUE, rows.get(0).getOutput());
        assertEquals(3, rows.get(1).getCategory().getId());
        assertEquals(Boolean.FALSE, rows.get(1).getOutput());
        assertEquals("Links", rows.get(2).getCategory().getCategory());
    }

    @Test
    void rejectsAlreadyProcessedFileWithSameChecksum() throws IOException {
        Path file = writeWorkbook("[General]|Output", "BALANCE|TRUE");
        String checksum = DigestUtils.sha256Hex(Files.readAllBytes(file));
        when(trajectories.findFirstByFileNameAndTypeOrderByVersionDesc(TRAJECTORY, TrajectoryType.THEMATIC_TRIMMING.name()))
                .thenReturn(Optional.of(TrajectoryEntity.builder().version(1).checksum(checksum).build()));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.importThematicTrimming(TRAJECTORY));

        assertEquals(HttpStatus.CONFLICT, exception.getHttpStatus());
        verify(trajectories, never()).save(any());
    }

    @Test
    void createsNewVersionWhenContentChanged() throws IOException {
        writeWorkbook("[General]|Output", "BALANCE|TRUE");
        when(trajectories.findFirstByFileNameAndTypeOrderByVersionDesc(TRAJECTORY, TrajectoryType.THEMATIC_TRIMMING.name()))
                .thenReturn(Optional.of(TrajectoryEntity.builder().version(2).checksum("other").build()));

        assertEquals(3, service.importThematicTrimming(TRAJECTORY).getVersion());
    }

    @Test
    void rejectsVariableBeforeAnyCategory() throws IOException {
        writeWorkbook("BALANCE|TRUE", "[General]|Output");

        BusinessException exception = assertThrows(BusinessException.class, () -> service.importThematicTrimming(TRAJECTORY));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        verify(trajectories, never()).save(any());
    }

    @Test
    void rejectsOutputValueThatIsNotBoolean() throws IOException {
        writeWorkbook("[General]|Output", "BALANCE|YES");

        BusinessException exception = assertThrows(BusinessException.class, () -> service.importThematicTrimming(TRAJECTORY));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        verify(thematicTrimmings, never()).saveAll(any());
    }

    @Test
    void acceptsTextualTrueFalseOutput() throws IOException {
        writeWorkbook("[General]|Output", "BALANCE|true");

        service.importThematicTrimming(TRAJECTORY);

        ArgumentCaptor<List<ThematicTrimmingEntity>> captor = ArgumentCaptor.forClass(List.class);
        verify(thematicTrimmings).saveAll(captor.capture());
        assertEquals(Boolean.TRUE, captor.getValue().get(0).getOutput());
    }

    @Test
    void rejectsTrajectoryNameLongerThanSixtyCharacters() {
        String name = "a".repeat(61);

        BusinessException exception = assertThrows(BusinessException.class, () -> service.importThematicTrimming(name));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        verify(trajectories, never()).save(any());
    }

    @Test
    void rejectsRowWithEmptyVariableNameButFilledOutput() throws IOException {
        writeWorkbook("[General]|Output", "|TRUE");

        BusinessException exception = assertThrows(BusinessException.class, () -> service.importThematicTrimming(TRAJECTORY));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        verify(thematicTrimmings, never()).saveAll(any());
    }

    @Test
    void rejectsMissingFile() throws IOException {
        Files.createDirectories(directory.resolve("trajectories/thematic_trimming"));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.importThematicTrimming(TRAJECTORY));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        verify(trajectories, never()).save(any());
    }

    @Test
    void rejectsTrajectoryNameEscapingTheThematicTrimmingFolder() {
        assertThrows(BusinessException.class, () -> service.importThematicTrimming("../../secret"));
        verify(trajectories, never()).save(any());
    }
}
