package com.rte_france.antares.datamanager_back.service;

import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.dto.UserInfoDto;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.AreaConfigRepository;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.AreaConfigEntity;
import com.rte_france.antares.datamanager_back.repository.model.AreaEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.area_link.impl.AreaFileProcessorServiceImpl;
import com.rte_france.antares.datamanager_back.service.user.UserService;
import com.rte_france.antares.datamanager_back.util.CreateExcelTestUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AreaFileProcessorServiceImplTest {

    @Mock
    private AreaRepository areaRepository;

    @Mock
    private AreaConfigRepository areaConfigRepository;

    @Mock
    private TrajectoryRepository trajectoryRepository;

    @Mock
    private UserService userService;

    @InjectMocks
    private AreaFileProcessorServiceImpl areaFileProcessorService;

    @TempDir
    Path tempDir;

    private Path tempFile;


    @BeforeEach
    public void setup() throws IOException {
        MockitoAnnotations.openMocks(this);

        tempFile = CreateExcelTestUtil.createExcelFile(tempDir, "TestFile.xlsx", "2030-2031",
                List.of("areas", "district", "spilled energy cost", "unsupplied energy cost", "x", "y", "r", "g", "b"),
                List.of(
                        List.of("Area1", "district1", 1.2, 30.2, 3, 4, 1, 2, 3)
                )
        );
    }

    @Test
    void processAreaFile_whenTrajectoryExistsAndVersionIsValid() throws IOException {
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());
        var trajectoryEntity = mock(TrajectoryEntity.class);
        trajectoryEntity.setType(TrajectoryType.AREA.name());
        trajectoryEntity.setFileName(tempFile.toString());
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.of(trajectoryEntity));

        areaFileProcessorService.processAreaFile(tempFile, "2030-2031", TrajectoryType.AREA);

        verify(trajectoryRepository, times(1)).save(any());
        verify(areaConfigRepository, times(1)).saveAll(any());
    }

    @Test
    void processAreaFile_shouldStoreNullDistrictWhenDistrictIsEmpty() throws IOException {
        Path fileWithEmptyDistrict = CreateExcelTestUtil.createExcelFile(tempDir, "EmptyDistrict.xlsx", "2032",
                List.of("areas", "district", "spilled energy cost", "unsupplied energy cost", "x", "y", "r", "g", "b"),
                List.of(
                        List.of("Area1", "", 1.2, 30.2, 3, 4, 1, 2, 3)
                )
        );
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());
        var trajectoryEntity = mock(TrajectoryEntity.class);
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.of(trajectoryEntity));

        areaFileProcessorService.processAreaFile(fileWithEmptyDistrict, "2032", TrajectoryType.AREA);

        ArgumentCaptor<List<AreaConfigEntity>> captor = ArgumentCaptor.forClass(List.class);
        verify(areaConfigRepository, times(1)).saveAll(captor.capture());
        assertEquals(1, captor.getValue().size());
        assertNull(captor.getValue().getFirst().getDistrict());
    }

    @Test
    void processAreaFile_whenAreaExistsInBDD() throws IOException {
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());
        var trajectoryEntity = mock(TrajectoryEntity.class);
        trajectoryEntity.setType(TrajectoryType.AREA.name());
        trajectoryEntity.setFileName(tempFile.toString());
        var areaEntity = mock(AreaEntity.class);
        areaEntity.setName("Area1");
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any()))
                .thenReturn(Optional.of(trajectoryEntity));
        when(areaRepository.findAreaByNameIgnoreCase(any(String.class)))
                .thenReturn(Optional.of(areaEntity));

        areaFileProcessorService.processAreaFile(tempFile, "2030-2031", TrajectoryType.AREA);

        verify(trajectoryRepository, times(1)).save(any());
        verify(areaConfigRepository, times(1)).saveAll(any());
        verify(areaConfigRepository, times(1)).saveAll(any());
    }

    @Test
    void processAreaFile_whenTrajectoryDoesNotExist() throws IOException {
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any())).thenReturn(Optional.empty());

        areaFileProcessorService.processAreaFile(tempFile, "2030-2031", TrajectoryType.AREA);

        verify(trajectoryRepository, times(1)).save(any());
        verify(areaConfigRepository, times(1)).saveAll(any());
    }

    @Test
    void processAreaFile_whenTrajectoryTypeIsAREA_ME() throws IOException {
        Path tempFileAreaMe = CreateExcelTestUtil.createExcelFile(tempDir, "TestFileAreaMe.xlsx", "2031",
                List.of("areas", "district", "spilled energy cost", "unsupplied energy cost", "x", "y", "r", "g", "b"),
                List.of(
                        List.of("Area1", "district1", 1.2, 30.2, 3, 4, 1, 2, 3)
                )
        );
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any())).thenReturn(Optional.empty());

        areaFileProcessorService.processAreaFile(tempFileAreaMe, "2030-2031", TrajectoryType.AREA_ME);

        verify(trajectoryRepository, times(1)).save(any());
        verify(areaConfigRepository, times(1)).saveAll(any());
    }

    @Test
    void processAreaFile_shouldKeepAreaNameAsWritten() throws IOException {
        Path file = CreateExcelTestUtil.createExcelFile(tempDir, "MixedCase.xlsx", "2030-2031",
                List.of("areas", "district", "spilled energy cost", "unsupplied energy cost", "x", "y", "r", "g", "b"),
                List.of(List.of(" DEkf ", "district1", 1.2, 30.2, 3, 4, 1, 2, 3)));
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any())).thenReturn(Optional.empty());
        when(areaRepository.findAreaByNameIgnoreCase("DEkf")).thenReturn(Optional.empty());

        areaFileProcessorService.processAreaFile(file, "2030-2031", TrajectoryType.AREA);

        ArgumentCaptor<AreaEntity> captor = ArgumentCaptor.forClass(AreaEntity.class);
        verify(areaRepository).save(captor.capture());
        assertEquals("DEkf", captor.getValue().getName());
    }

    @Test
    void processAreaFile_shouldRejectAreaExistingWithAnotherCaseWithoutWritingAnything() throws IOException {
        Path file = CreateExcelTestUtil.createExcelFile(tempDir, "Conflict.xlsx", "2030-2031",
                List.of("areas", "district", "spilled energy cost", "unsupplied energy cost", "x", "y", "r", "g", "b"),
                List.of(
                        List.of("FR", "district1", 1.2, 30.2, 3, 4, 1, 2, 3),
                        List.of("DEkf", "district1", 1.2, 30.2, 3, 4, 1, 2, 3)));
        when(userService.getCurrentUserDetails()).thenReturn(UserInfoDto.builder().nni("CF001").build());
        when(trajectoryRepository.findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(any(), any(), any())).thenReturn(Optional.empty());
        when(areaRepository.findAreaByNameIgnoreCase("FR")).thenReturn(Optional.of(AreaEntity.builder().name("FR").build()));
        when(areaRepository.findAreaByNameIgnoreCase("DEkf")).thenReturn(Optional.of(AreaEntity.builder().name("DEKF").build()));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> areaFileProcessorService.processAreaFile(file, "2030-2031", TrajectoryType.AREA));

        assertEquals(List.of("DEkf (DEKF)", "AREA"), exception.getErrorMessageArguments());
        verify(areaRepository, never()).save(any());
        verify(areaConfigRepository, never()).saveAll(any());
        verify(trajectoryRepository, never()).save(any());
    }
}
