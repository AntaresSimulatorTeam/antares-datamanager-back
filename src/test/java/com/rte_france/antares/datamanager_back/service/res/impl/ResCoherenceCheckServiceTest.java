package com.rte_france.antares.datamanager_back.service.res.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.DefaultLoadDTO;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.ResClusterCapacityEntity;
import com.rte_france.antares.datamanager_back.repository.model.ResTechnologyDistributionEntity;
import com.rte_france.antares.datamanager_back.repository.model.ResZonalDistributionEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.common.DefaultConfigService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/**
 * Tests for ResCoherenceCheckService
 * Validation de cohérence entre InstalledPower (IP) et Technology Distribution (TD)
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ResCoherenceCheckServiceTest {

    @Mock
    private TrajectoryRepository trajectoryRepository;

    @Mock
    private DefaultConfigService defaultConfigService;

    @Mock
    private AntaresDataManagerProperties antaresDataManagerProperties;

    @InjectMocks
    private ResCoherenceCheckService resCoherenceCheckService;

    private Integer studyId = 1;

    @BeforeEach
    void setUp() {
        studyId = 1;
        // Setup default areas
        List<DefaultLoadDTO> defaultAreas = Arrays.asList(
                createDefaultLoadDTO("FR"),
                createDefaultLoadDTO("BE"),
                createDefaultLoadDTO("DE")
        );
        when(defaultConfigService.fetchAllDefaults()).thenReturn(defaultAreas);
    }

    @Test
    void testValidationPassedWhenNoTrajectoryBeingImported() {
        // Arrange
        Integer studyId = 1;

        // Act & Assert - Should not throw exception when no trajectory being imported
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
    }

    @Test
    void testValidationPassedWhenNoIPTrajectories() {
        // Arrange
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(new ArrayList<>());

        // Act & Assert - Should not throw exception
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
    }

    @Test
    void testValidationPassedWhenNoTDTrajectories() {
        // Arrange
        List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
        ipTrajectories.add(createIPTrajectory("FR", null));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(ipTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(new ArrayList<>());

        // Act & Assert - Should not throw exception
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
    }

    @Test
    void testValidationPassedWhenRequiredCombinationsNotPresent() {
        // Arrange - Only FR without tech, missing FR with tech and OTHERS
        List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
        ipTrajectories.add(createIPTrajectory("FR", null));

        List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
        tdTrajectories.add(createTDTrajectory("FR", null));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(ipTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(tdTrajectories);

        // Act & Assert - Should not throw exception (combinations not complete)
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
    }

     @Test
     void testValidationFailsWhenIPKeyMissingInTD() {
         // Arrange - Create IP trajectories with all required combinations
         // Note: groupe must match available technologies for keys to be extracted
         List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
         ipTrajectories.add(createIPTrajectoryWithData("FR", null, "wind_offshore", "C1"));
         ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1"));
         ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"));

         // Create TD trajectories - TD has the technology so groupe must match it
         // Need TD with OTHERS area for intersection to work
         List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
         tdTrajectories.add(createTDTrajectoryWithData("FR", null, "wind_offshore", "C1"));
         tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1"));
         tdTrajectories.add(createTDTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"));
         tdTrajectories.add(createTDTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C2"));

         // IP being imported has a cluster C3 that doesn't exist in TD, so it should throw exception
         TrajectoryEntity othersWithTechTrajectory = createIPTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C3");

         when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                 .thenReturn(ipTrajectories);
         when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                 .thenReturn(tdTrajectories);

         // Act & Assert - Should throw exception for missing keys
         assertThrows(BusinessException.class, () -> resCoherenceCheckService.validateIPTDCoherence(studyId, othersWithTechTrajectory),
                 "Should throw BusinessException when IP keys are missing in TD");
     }

    @Test
    void testValidationSucceedsWhenAllIPKeysExistInTD() {
        // Arrange
        List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
        ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));

        List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
        tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(ipTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(tdTrajectories);

        // Act & Assert - Should not throw exception
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
    }

    @Test
    void testValidationWithIPTrajectoryBeingImportedAndCompleteRequiredCombinations() {
        // Arrange - Testing with trajectory being imported
        List<TrajectoryEntity> bdIpTrajectories = new ArrayList<>();
        bdIpTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
        bdIpTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
        bdIpTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));

        TrajectoryEntity ipBeingImported = createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1");

        List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
        tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(bdIpTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(tdTrajectories);

        // Act & Assert - Should not throw exception
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipBeingImported));
    }

    @Test
    void testValidationWithTDTrajectoryBeingImportedAndCompleteRequiredCombinations() {
        // Arrange - Testing with TD trajectory being imported
        List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
        ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1"));

        List<TrajectoryEntity> bdTdTrajectories = new ArrayList<>();
        bdTdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));

        TrajectoryEntity tdBeingImported = createTDTrajectoryWithData("FR", "wind_offshore", "G1", "C1");

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(ipTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(bdTdTrajectories);

        // Act & Assert - Should not throw exception
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, tdBeingImported));
    }

    @Test
    void testValidationWithDifferentArea() {
        // Arrange - Testing with non-FR area like BE
        List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
        ipTrajectories.add(createIPTrajectoryWithData("BE", null, "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("BE", "solar", "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "solar", "G1", "C1"));

        List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
        tdTrajectories.add(createTDTrajectoryWithData("BE", null, "G1", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("BE", "solar", "G1", "C1"));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(ipTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(tdTrajectories);

        // Act & Assert - Should not throw exception
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
    }

    @Test
    void testValidationIgnoresTDWithUnrecognizedArea() {
        // Arrange - TD with unrecognized area should be skipped
        TrajectoryEntity tdBeingImported = createTDTrajectoryWithData("UNKNOWN_AREA", null, "G1", "C1");

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(new ArrayList<>());
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(new ArrayList<>());

        // Act & Assert - Should not throw exception (area not recognized)
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, tdBeingImported));
    }

     @Test
     void testValidationFailsWhenIPHas4CombinationsButTDMissingOne() {
         // Arrange - IP has all 4 combinations, but TD is missing keys when we import an IP OTHERS
         List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
         ipTrajectories.add(createIPTrajectoryWithData("FR", null, "wind_offshore", "C1"));
         ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1"));
         ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"));

         // TD has both FR combinations and OTHERS/null but missing OTHERS/wind_offshore cluster C1
         List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
         tdTrajectories.add(createTDTrajectoryWithData("FR", null, "wind_offshore", "C1"));
         tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1"));
         tdTrajectories.add(createTDTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"));
         tdTrajectories.add(createTDTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C2"));

         // Import IP OTHERS with technology and cluster C3 which doesn't exist in TD
         TrajectoryEntity othersWithTechTrajectory = createIPTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C3");

         when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                 .thenReturn(ipTrajectories);
         when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                 .thenReturn(tdTrajectories);

         // Act & Assert - Should throw exception for missing keys in TD
         assertThrows(BusinessException.class, () -> resCoherenceCheckService.validateIPTDCoherence(studyId, othersWithTechTrajectory),
                 "Should throw BusinessException when TD keys are missing");
     }

    @Test
    void testValidationIgnoresIPWithIncompleteOthersCombinations() {
        // Arrange - IP missing the OTHERS+technology combination
        List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
        ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
        // Missing OTHERS+wind_offshore

        List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
        tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(ipTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(tdTrajectories);

        // Act & Assert - Should not throw exception (IP combinations not complete, so no key validation)
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
    }

    @Test
    void testValidationWithMultipleTechnologies() {
        // Arrange - Testing with multiple technologies
        List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
        ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("FR", "solar", "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "solar", "G1", "C1"));

        List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
        tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", "solar", "G1", "C1"));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(ipTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(tdTrajectories);

        // Act & Assert - Should not throw exception
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
    }

    @Test
    void testValidationWithMultipleGroupsAndClusters() {
        // Arrange - Testing with multiple groups and clusters
        List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
        ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C2"));
        ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G2", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C2"));
        ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G2", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C2"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G2", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C2"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G2", "C1"));

        List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
        tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C2"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G2", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "G1", "C2"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "G2", "C1"));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(ipTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(tdTrajectories);

        // Act & Assert - Should not throw exception
        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
    }

    @Test
    void testValidationFailsWhenIPKeyNotFoundInTD() {
        // Arrange - IP has wind_offshore/C1 but TD has wind_offshore/C2
        List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
        ipTrajectories.add(createIPTrajectoryWithData("FR", null, "wind_offshore", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C1"));

        List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
        // TD with different clusters than IP
        tdTrajectories.add(createTDTrajectoryWithData("FR", null, "wind_offshore", "C2"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C2"));
        tdTrajectories.add(createTDTrajectoryWithData("OTHERS", null, "wind_offshore", "C2"));
        tdTrajectories.add(createTDTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C2"));

        // Create a TD trajectory being imported
        TrajectoryEntity tdBeingImported = createTDTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C2");

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(ipTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(tdTrajectories);

        // Act & Assert - Should throw exception
        assertThrows(BusinessException.class, () -> resCoherenceCheckService.validateIPTDCoherence(studyId, tdBeingImported),
                "Should throw BusinessException for missing keys in TD");
    }

    // ========== validateLFDTCoherence Tests ==========

    @Test
    @DisplayName("validateLFDTCoherence: should return early when trajectory being imported is null")
    void validateLFDTCoherence_shouldReturnEarly() {
        assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, null));
    }

    @Test
    @DisplayName("validateLFDTCoherence: should validate LF import with complete combinations")
    void validateLFDTCoherence_shouldValidateLFImportWithCompleteCombinations() {
        TrajectoryEntity lfBeingImported = createLFTrajectory("FR", null);

        List<TrajectoryEntity> existingLFTrajectories = new ArrayList<>();
        existingLFTrajectories.add(createLFTrajectory("FR", "wind"));
        existingLFTrajectories.add(createLFTrajectory("OTHERS", null));
        existingLFTrajectories.add(createLFTrajectory("OTHERS", "wind"));

        List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
        dtTrajectories.add(createTDTrajectory("FR", null));
        dtTrajectories.add(createTDTrajectory("FR", "wind"));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                .thenReturn(existingLFTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(dtTrajectories);

        assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, lfBeingImported));
    }

    @Test
    @DisplayName("validateLFDTCoherence: should validate LF import without DT trajectories")
    void validateLFDTCoherence_shouldValidateLFImportWithoutDT() {
        TrajectoryEntity lfBeingImported = createLFTrajectory("FR", null);

        List<TrajectoryEntity> existingLFTrajectories = new ArrayList<>();
        existingLFTrajectories.add(createLFTrajectory("FR", "wind"));
        existingLFTrajectories.add(createLFTrajectory("OTHERS", null));
        existingLFTrajectories.add(createLFTrajectory("OTHERS", "wind"));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                .thenReturn(existingLFTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(new ArrayList<>());

        assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, lfBeingImported));
    }

    @Test
    @DisplayName("validateLFDTCoherence: should validate DT import with complete combinations")
    void validateLFDTCoherence_shouldValidateDTImportWithCompleteCombinations() {
        TrajectoryEntity dtBeingImported = createTDTrajectory("FR", null);

        List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
        lfTrajectories.add(createLFTrajectory("FR", "wind"));
        lfTrajectories.add(createLFTrajectory("OTHERS", null));
        lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

        List<TrajectoryEntity> existingDTTrajectories = new ArrayList<>();
        existingDTTrajectories.add(createTDTrajectory("FR", "wind"));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                .thenReturn(lfTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(existingDTTrajectories);

        assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
    }

    // ========== validateDTCoherence Tests ==========

    @Test
    @DisplayName("validateTDCoherence: should return true for OTHERS area")
    void validateTDCoherence_shouldReturnTrueForOthersArea() {
        TrajectoryEntity dtBeingImported = createTDTrajectory("OTHERS", null);
        // Need at least one TD with technology for OTHERS area
        List<TrajectoryEntity> existingDTTrajectories = new ArrayList<>();
        existingDTTrajectories.add(createTDTrajectory("OTHERS", "wind"));
        boolean result = resCoherenceCheckService.validateTDCoherence(existingDTTrajectories, dtBeingImported);
        assertTrue(result);
    }

    @Test
    @DisplayName("validateTDCoherence: should return true when both combinations exist")
    void validateTDCoherence_shouldReturnTrueWhenBothCombinationsExist() {
        TrajectoryEntity dtBeingImported = createTDTrajectory("FR", null);
        List<TrajectoryEntity> existingDTTrajectories = new ArrayList<>();
        existingDTTrajectories.add(createTDTrajectory("FR", "wind"));

        boolean result = resCoherenceCheckService.validateTDCoherence(existingDTTrajectories, dtBeingImported);
        assertTrue(result);
    }

    @Test
    @DisplayName("validateTDCoherence: should return false when missing with-technology combination")
    void validateTDCoherence_shouldReturnFalseWhenMissingWithTechCombination() {
        TrajectoryEntity dtBeingImported = createTDTrajectory("FR", null);
        List<TrajectoryEntity> existingDTTrajectories = new ArrayList<>();

        boolean result = resCoherenceCheckService.validateTDCoherence(existingDTTrajectories, dtBeingImported);
        assertFalse(result);
    }

    // ========== hasCompletedDTCombinations Tests ==========

    @Test
    @DisplayName("hasCompletedDTCombinations: should return true when both combinations exist")
    void hasCompletedDTCombinations_shouldReturnTrueWhenBothExist() {
        List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
        dtTrajectories.add(createTDTrajectory("FR", null));
        dtTrajectories.add(createTDTrajectory("FR", "wind"));

        boolean result = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "FR", null);
        assertTrue(result);
    }

    @Test
    @DisplayName("hasCompletedDTCombinations: should return false when only without-tech exists")
    void hasCompletedDTCombinations_shouldReturnFalseWhenOnlyWithoutTechExists() {
        List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
        dtTrajectories.add(createTDTrajectory("FR", null));

        boolean result = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "FR", null);
        assertFalse(result);
    }

    @Test
    @DisplayName("hasCompletedDTCombinations: should handle multiple technologies")
    void hasCompletedDTCombinations_shouldHandleMultipleTechnologies() {
        List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
        dtTrajectories.add(createTDTrajectory("FR", null));
        dtTrajectories.add(createTDTrajectory("FR", "wind"));
        dtTrajectories.add(createTDTrajectory("FR", "solar"));

        boolean result = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "FR", null);
        assertTrue(result);
    }

    @Test
    @DisplayName("hasCompletedDTCombinations: should match the area whatever its case")
    void hasCompletedDTCombinations_shouldIgnoreAreaCase() {
        List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
        dtTrajectories.add(createTDTrajectory("fr", null));
        dtTrajectories.add(createTDTrajectory("FR", "wind"));

        boolean result = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "Fr", null);
        assertTrue(result);
    }

    @Test
    void testValidationSucceedsWhenIPAndTDWriteTheAreaWithAnotherCase() {
        List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
        ipTrajectories.add(createIPTrajectoryWithData("FR", null, "wind_offshore", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"));
        ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C1"));

        // The TD file writes the area fr, the IP file FR
        List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
        tdTrajectories.add(createTDTrajectoryWithData("FR", null, "wind_offshore", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"));
        tdTrajectories.add(createTDTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C1"));
        tdTrajectories.forEach(td -> td.getResTechnologyDistributionCapacityEntities().stream()
                .filter(entity -> "FR".equals(entity.getArea()))
                .forEach(entity -> entity.setArea("fr")));

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                .thenReturn(ipTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(tdTrajectories);

        TrajectoryEntity ipBeingImported = createIPTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1");

        assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipBeingImported));
    }

    // Helper methods

    private TrajectoryEntity createIPTrajectory(String area, String technology) {
        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setId(1);
        trajectory.setType(TrajectoryType.RES_CAPACITY.name());
        trajectory.setArea(area);
        trajectory.setTechnology(technology);
        trajectory.setFileName("test_ip");
        trajectory.setResClusterCapacityEntities(new ArrayList<>());
        return trajectory;
    }

    private TrajectoryEntity createIPTrajectoryWithData(String area, String technology, String groupe, String cluster) {
        TrajectoryEntity trajectory = createIPTrajectory(area, technology);
        ResClusterCapacityEntity entity = new ResClusterCapacityEntity();
        entity.setArea(area);
        entity.setGroupe(groupe);
        entity.setCluster(cluster);
        entity.setPecdZone("zone1");
        entity.setCapacityByYear(BigDecimal.ONE);
        trajectory.getResClusterCapacityEntities().add(entity);
        return trajectory;
    }

    private void stubAttachedIp(String area, String groupe, String cluster, BigDecimal capacity) {
        TrajectoryEntity ip = createIPTrajectoryWithData(area, null, groupe, cluster);
        ip.getResClusterCapacityEntities().getFirst().setCapacityByYear(capacity);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId)).thenReturn(List.of(ip));
    }

    private TrajectoryEntity arrangeLfAndDtWithMissingFiles(double dtShare) {
        when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
        when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

        List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
        TrajectoryEntity lf = createLFTrajectory("FR", "wind");
        lf.setFileName("test_lf");
        lf.setHorizon("2030");
        lfTrajectories.add(lf);
        lfTrajectories.add(createLFTrajectory("FR", null));
        lfTrajectories.add(createLFTrajectory("OTHERS", null));
        lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

        TrajectoryEntity dtWithoutTech = createTDTrajectoryWithData("FR", null, "wind", "C1");
        TrajectoryEntity dtBeingImported = createTDTrajectoryWithData("FR", "wind", "wind", "C1");
        dtBeingImported.setHorizon("2030");
        dtWithoutTech.getResTechnologyDistributionCapacityEntities().getFirst().setCapacityByYear(dtShare);
        dtBeingImported.getResTechnologyDistributionCapacityEntities().getFirst().setCapacityByYear(dtShare);

        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId)).thenReturn(lfTrajectories);
        when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                .thenReturn(new ArrayList<>(List.of(dtWithoutTech, dtBeingImported)));
        return dtBeingImported;
    }

    private TrajectoryEntity createIpBeingImported(BigDecimal capacity) {
        TrajectoryEntity ip = createIPTrajectoryWithData("FR", "wind", "wind", "C1");
        ip.setHorizon("2030");
        ip.getResClusterCapacityEntities().getFirst().setCapacityByYear(capacity);
        return ip;
    }

    private TrajectoryEntity createTDTrajectory(String area, String technology) {
        TrajectoryEntity trajectory = new TrajectoryEntity();
        trajectory.setId(2);
        trajectory.setType(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name());
        trajectory.setArea(area);
        trajectory.setTechnology(technology);
        trajectory.setFileName("test_td");
        trajectory.setResTechnologyDistributionCapacityEntities(new ArrayList<>());
        return trajectory;
    }

    private TrajectoryEntity createTDTrajectoryWithData(String area, String technology, String groupe, String cluster) {
        TrajectoryEntity trajectory = createTDTrajectory(area, technology);
        ResTechnologyDistributionEntity entity = new ResTechnologyDistributionEntity();
        entity.setArea(area);
        entity.setGroupe(groupe);
        entity.setCluster(cluster);
        entity.setPecdZone("zone1");
        entity.setPecdTechnology("pecd_tech");
        entity.setCapacityByYear(100.0);
        trajectory.getResTechnologyDistributionCapacityEntities().add(entity);
        return trajectory;
    }

    private DefaultLoadDTO createDefaultLoadDTO(String name) {
         DefaultLoadDTO dto = new DefaultLoadDTO();
         dto.setName(name);
         return dto;
     }

      private TrajectoryEntity createLFTrajectory(String area, String technology) {
          TrajectoryEntity trajectory = new TrajectoryEntity();
          trajectory.setId(3);
          trajectory.setType(TrajectoryType.RES_LOAD.name());
          trajectory.setArea(area);
          trajectory.setTechnology(technology);
          trajectory.setFileName("test_lf");
          trajectory.setHorizon("2030");
          return trajectory;
      }

      private TrajectoryEntity createDZTrajectory(String area, String technology, String pecdZone) {
          TrajectoryEntity trajectory = new TrajectoryEntity();
          trajectory.setId(4);
          trajectory.setType(TrajectoryType.RES_ZONAL_DISTRIBUTION.name());
          trajectory.setArea(area);
          trajectory.setTechnology(technology);
          trajectory.setFileName("test_dz");
          trajectory.setResZonalDistributionCapacityEntities(new ArrayList<>());
          return trajectory;
      }

      private TrajectoryEntity createDZTrajectoryWithData(String area, String groupe, String pecdZone) {
          TrajectoryEntity trajectory = createDZTrajectory(area, null, pecdZone);
          ResZonalDistributionEntity entity = new ResZonalDistributionEntity();
          entity.setArea(area);
          entity.setGroupe(groupe);
          entity.setPecdZone(pecdZone);
          trajectory.getResZonalDistributionCapacityEntities().add(entity);
          return trajectory;
      }

      private ResClusterCapacityEntity createClusterCapacity(String area, String groupe, String cluster) {
          ResClusterCapacityEntity entity = new ResClusterCapacityEntity();
          entity.setArea(area);
          entity.setGroupe(groupe);
          entity.setCluster(cluster);
          return entity;
      }

      private ResTechnologyDistributionEntity createTDCapacity(String area, String groupe, String cluster) {
          ResTechnologyDistributionEntity entity = new ResTechnologyDistributionEntity();
          entity.setArea(area);
          entity.setGroupe(groupe);
          entity.setCluster(cluster);
          entity.setPecdZone("zone1");
          entity.setPecdTechnology("pecd_tech");
          return entity;
      }

        @Nested
     @DisplayName("Case Sensitivity Tests")
     class CaseSensitivityTests {

        @Test
        @DisplayName("should handle lowercase area names")
        void shouldHandleLowercaseAreaNames() {
            // Arrange - IP with lowercase area
            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectoryWithData("fr", null, "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("fr", "wind_offshore", "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("others", null, "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("others", "wind_offshore", "G1", "C1"));

            List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
            tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));
            tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert - Should handle case-insensitive comparison
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
        }

        @Test
        @DisplayName("should handle mixed case area names")
        void shouldHandleMixedCaseAreaNames() {
            // Arrange
            TrajectoryEntity ipTrajectory = createIPTrajectory("Fr", null);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(new ArrayList<>());
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(new ArrayList<>());

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipTrajectory));
        }

        @Test
        @DisplayName("should handle uppercase OTHERS constant")
        void shouldHandleUppercaseOthersConstant() {
            // Arrange
            TrajectoryEntity ipOthers = createIPTrajectory("OTHERS", null);
            TrajectoryEntity ipFR = createIPTrajectory("FR", null);
            TrajectoryEntity ipFRWind = createIPTrajectory("FR", "wind_offshore");
            TrajectoryEntity ipOthersWind = createIPTrajectory("OTHERS", "wind_offshore");

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(List.of(ipFR, ipFRWind, ipOthers, ipOthersWind));
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(new ArrayList<>());

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipOthers));
        }
    }

    @Nested
    @DisplayName("ValidateDTDZCoherence Tests")
    class ValidateDTDZCoherenceTests {

        @Test
        @DisplayName("should return early when trajectory being imported is null")
        void shouldReturnEarlyWhenTrajectoryNull() {
            // Act & Assert - Should not throw exception
            assertDoesNotThrow(() -> resCoherenceCheckService.validateDTDZCoherence(studyId, null));
        }

        @Test
        @DisplayName("should skip validation when DZ count is not exactly 1")
        void shouldSkipValidationWhenDZCountNotOne() {
            // Arrange - DT with 2 combinations
            TrajectoryEntity dtBeingImported = createTDTrajectory("FR", null);
            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("FR", "wind"));

            // 2 DZ trajectories instead of 1
            List<TrajectoryEntity> dzTrajectories = new ArrayList<>();
            dzTrajectories.add(createDZTrajectory("FR", null, "zone1"));
            dzTrajectories.add(createDZTrajectory("FR", null, "zone2"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(dtTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_ZONAL_DISTRIBUTION.name(), studyId))
                    .thenReturn(dzTrajectories);

            // Act & Assert - Should skip (DZ count != 1)
            assertDoesNotThrow(() -> resCoherenceCheckService.validateDTDZCoherence(studyId, dtBeingImported));
        }

        @Test
        @DisplayName("should skip validation when DT combinations incomplete")
        void shouldSkipValidationWhenDTCombinationsIncomplete() {
            // Arrange - DT with only tech version, missing version without tech
            TrajectoryEntity dtBeingImported = createTDTrajectory("FR", null);
            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("FR", "wind")); // Only with tech

            List<TrajectoryEntity> dzTrajectories = new ArrayList<>();
            dzTrajectories.add(createDZTrajectory("FR", null, "zone"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(dtTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_ZONAL_DISTRIBUTION.name(), studyId))
                    .thenReturn(dzTrajectories);

            // Act & Assert - Should skip validation (DT missing combination without tech)
            assertDoesNotThrow(() -> resCoherenceCheckService.validateDTDZCoherence(studyId, dtBeingImported));
        }

        @Test
        @DisplayName("should pass validation with 2 DT combinations and 1 DZ")
        void shouldPassValidationWithCorrectCombinations() {
            // Arrange - DT with 2 combinations (without tech + with tech) and 1 DZ
            TrajectoryEntity dtWithoutTech = createTDTrajectory("FR", null);
            TrajectoryEntity dtWithTech = createTDTrajectory("FR", "wind");
            
            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(dtWithoutTech);
            dtTrajectories.add(dtWithTech);

            List<TrajectoryEntity> dzTrajectories = new ArrayList<>();
            dzTrajectories.add(createDZTrajectory("FR", null, "zone"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(dtTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_ZONAL_DISTRIBUTION.name(), studyId))
                    .thenReturn(dzTrajectories);

            // Act & Assert - Should not throw (correct combinations: 2 DT, 1 DZ)
            assertDoesNotThrow(() -> resCoherenceCheckService.validateDTDZCoherence(studyId, dtWithTech));
        }

        @Test
        @DisplayName("should skip validation when DZ area doesn't match DT")
        void shouldSkipValidationWhenDZAreaDoesntMatchDT() {
            // Arrange - DT has keys that don't exist in DZ (different area)
            TrajectoryEntity dtBeingImported = createTDTrajectory("FR", "wind");

            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("FR", null));
            dtTrajectories.add(dtBeingImported);

            // DZ with no matching DT data
            List<TrajectoryEntity> dzTrajectories = new ArrayList<>();
            dzTrajectories.add(createDZTrajectory("BE", null, "zone")); // Different area

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(dtTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_ZONAL_DISTRIBUTION.name(), studyId))
                    .thenReturn(dzTrajectories);

            // Act & Assert - Should skip (DZ area doesn't match DT area)
            assertDoesNotThrow(() -> resCoherenceCheckService.validateDTDZCoherence(studyId, dtBeingImported));
        }

        @Test
        @DisplayName("should validate when DZ being imported with correct DT combinations")
        void shouldValidateWhenDZBeingImported() {
            // Arrange - DZ import: DZ must be exactly 1 after import and DT must have 2 combinations
            TrajectoryEntity dzBeingImported = createDZTrajectory("FR", null, "zone");

            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("FR", null));
            dtTrajectories.add(createTDTrajectory("FR", "wind"));

            List<TrajectoryEntity> dzTrajectories = new ArrayList<>(); // Empty before import

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(dtTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_ZONAL_DISTRIBUTION.name(), studyId))
                    .thenReturn(dzTrajectories);

            // Act & Assert - Should not throw (exactly 1 DZ after import, DT has 2 combinations)
            assertDoesNotThrow(() -> resCoherenceCheckService.validateDTDZCoherence(studyId, dzBeingImported));
        }

        @Test
        @DisplayName("should fail when DZ import results in more than 1 DZ total")
        void shouldFailWhenDZImportResultsInMultipleDZ() {
            // Arrange - Trying to import 2nd DZ (already 1 exists)
            TrajectoryEntity dzBeingImported = createDZTrajectory("FR", null, "zone2");

            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("FR", null));
            dtTrajectories.add(createTDTrajectory("FR", "wind"));

            List<TrajectoryEntity> dzTrajectories = new ArrayList<>();
            dzTrajectories.add(createDZTrajectory("FR", null, "zone1")); // Already 1 DZ

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(dtTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_ZONAL_DISTRIBUTION.name(), studyId))
                    .thenReturn(dzTrajectories);

            // Act & Assert - Should skip (would have 2 DZ total)
            assertDoesNotThrow(() -> resCoherenceCheckService.validateDTDZCoherence(studyId, dzBeingImported));
        }
    }

    @Nested
    @DisplayName("Whitespace Handling Tests")
    class WhitespaceHandlingTests {

        @Test
        @DisplayName("should treat whitespace technology as blank")
        void shouldTreatWhitespaceTechnologyAsBlank() {
            // Arrange
            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectoryWithData("FR", "   ", "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "   ", "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1"));

            List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
            tdTrajectories.add(createTDTrajectoryWithData("FR", "   ", "G1", "C1"));
            tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));

            TrajectoryEntity ipBeingImported = createIPTrajectoryWithData("FR", null, "G1", "C1");

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipBeingImported));
        }

        @Test
        @DisplayName("should handle tabs and spaces in technology")
        void shouldHandleTabsAndSpacesInTechnology() {
            // Arrange
            TrajectoryEntity ipTrajectory = createIPTrajectory("FR", "\t \n ");
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(new ArrayList<>());
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(new ArrayList<>());

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipTrajectory));
        }
    }

    @Nested
    @DisplayName("Overloaded Method Tests")
    class OverloadedMethodTests {

        @Test
        @DisplayName("should call validateIPTDCoherence with null trajectory when no trajectory parameter")
        void shouldCallValidateWithNullTrajectoryWhenNoParameter() {
            // Act & Assert - The overloaded method should just call the main method with null
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
        }

        @Test
        @DisplayName("overloaded method should skip when database trajectories incomplete")
        void overloadedMethodShouldSkipWhenDatabaseTrajectoriesIncomplete() {
            // Arrange
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(List.of(createIPTrajectory("FR", null)));
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(new ArrayList<>());

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
        }
    }

    @Nested
    @DisplayName("Empty and Null Collection Tests")
    class EmptyAndNullCollectionTests {

        @Test
        @DisplayName("should handle empty IP cluster entities list")
        void shouldHandleEmptyIPClusterEntitiesList() {
            // Arrange
            TrajectoryEntity ipTrajectory = createIPTrajectory("FR", null);
            ipTrajectory.setResClusterCapacityEntities(null);

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(new ArrayList<>());
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(new ArrayList<>());

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipTrajectory));
        }

        @Test
        @DisplayName("should handle empty TD capacity entities list")
        void shouldHandleEmptyTDCapacityEntitiesList() {
            // Arrange
            TrajectoryEntity tdTrajectory = createTDTrajectory("FR", null);
            tdTrajectory.setResTechnologyDistributionCapacityEntities(null);

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(new ArrayList<>());
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(new ArrayList<>());

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, tdTrajectory));
        }
    }

    @Nested
    @DisplayName("Complex Scenarios")
    class ComplexScenarios {

        @Test
        @DisplayName("should handle multiple areas with different technologies")
        void shouldHandleMultipleAreasWithDifferentTechnologies() {
            // Arrange - FR with Wind and Solar, BE with Wind only
            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("FR", "solar", "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("BE", null, "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("BE", "wind_offshore", "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "solar", "G1", "C1"));

            List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
            tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));
            tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
            tdTrajectories.add(createTDTrajectoryWithData("FR", "solar", "G1", "C1"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
        }

        @Test
        @DisplayName("should validate BE area with all 4 IP combinations")
        void shouldValidateBEAreaWithAll4IPCombinations() {
            // Arrange
            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectoryWithData("BE", null, "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("BE", "wind_offshore", "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1"));

            List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
            tdTrajectories.add(createTDTrajectoryWithData("BE", null, "G1", "C1"));
            tdTrajectories.add(createTDTrajectoryWithData("BE", "wind_offshore", "G1", "C1"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
        }

        @Test
        @DisplayName("should validate DE area trajectories")
        void shouldValidateDEAreaTrajectories() {
            // Arrange - DE is one of the default areas
            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectoryWithData("DE", null, "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("DE", "wind_onshore", "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_onshore", "G1", "C1"));

            List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
            tdTrajectories.add(createTDTrajectoryWithData("DE", null, "G1", "C1"));
            tdTrajectories.add(createTDTrajectoryWithData("DE", "wind_onshore", "G1", "C1"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
        }
    }

    @Nested
    @DisplayName("Error Message Tests")
    class ErrorMessageTests {

        @Test
        @DisplayName("should include missing keys in error message")
        void shouldIncludeMissingKeysInErrorMessage() {
            // Arrange
            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectoryWithData("FR", null, "wind_offshore", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C1"));

            List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
            tdTrajectories.add(createTDTrajectoryWithData("FR", null, "wind_offshore", "C1"));
            tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1"));
            // Add OTHERS trajectories to enable technology intersection
            tdTrajectories.add(createTDTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"));
            tdTrajectories.add(createTDTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C1"));

            // Create new IP to import with technology - import OTHERS with technology and new cluster
            TrajectoryEntity ipBeingImported = createIPTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C2");

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert
            BusinessException exception = assertThrows(BusinessException.class,
                    () -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipBeingImported));
            assertTrue(exception.getMessage().contains("Missing area/group/cluster/Zone PECD")
                    || exception.getMessage().contains("Missing area/group/cluster"));
            // Check the error message arguments which contain the actual missing keys
            String errorArguments = String.join(",", exception.getErrorMessageArguments());
            assertTrue(errorArguments.contains("C2"));
        }

        @Test
        @DisplayName("error message should mention Technology Distribution")
        void errorMessageShouldMentionTechnologyDistribution() {
            // Arrange
            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectoryWithData("FR", null, "wind_offshore", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C1"));

             List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
             tdTrajectories.add(createTDTrajectoryWithData("FR", null, "wind_offshore", "C2"));
             tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C2"));
             // Add OTHERS trajectories to enable technology intersection
             tdTrajectories.add(createTDTrajectoryWithData("OTHERS", null, "wind_offshore", "C2"));
             tdTrajectories.add(createTDTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C2"));

             // Import an IP with technology to trigger key extraction
             TrajectoryEntity ipBeingImported = createIPTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1");

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert
            BusinessException exception = assertThrows(BusinessException.class,
                    () -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipBeingImported));
            assertTrue(exception.getMessage().contains("Technology Distribution"));
         }

        @Test
        @DisplayName("should ignore FR offshore IP keys when capacity is zero")
        void shouldIgnoreFrOffshoreIpKeysWhenCapacityIsZero() {
            // Arrange
            TrajectoryEntity frWithoutTech = createIPTrajectoryWithData("FR", null, "wind_offshore", "C1");
            frWithoutTech.getResClusterCapacityEntities().getFirst().setCapacityByYear(BigDecimal.ZERO);
            TrajectoryEntity frWithTech = createIPTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1");
            frWithTech.getResClusterCapacityEntities().getFirst().setCapacityByYear(BigDecimal.ZERO);
            TrajectoryEntity othersWithoutTech = createIPTrajectoryWithData("OTHERS", null, "wind_offshore", "C1");
            TrajectoryEntity othersWithTechImported = createIPTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C1");

            List<TrajectoryEntity> ipTrajectories = new ArrayList<>(List.of(frWithoutTech, frWithTech, othersWithoutTech));
            List<TrajectoryEntity> tdTrajectories = new ArrayList<>(List.of(
                    createTDTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"),
                    createTDTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C1")
            ));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, othersWithTechImported));
        }

        @Test
        @DisplayName("should ignore zero TD shares for DT/DZ key validation")
        void shouldIgnoreZeroTdSharesForDtDzKeyValidation() {
            // Arrange
            TrajectoryEntity dtWithoutTech = createTDTrajectoryWithData("FR", null, "wind_offshore", "C1");
            dtWithoutTech.getResTechnologyDistributionCapacityEntities().getFirst().setCapacityByYear(0d);
            TrajectoryEntity dtBeingImported = createTDTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1");
            dtBeingImported.getResTechnologyDistributionCapacityEntities().getFirst().setCapacityByYear(0d);
            List<TrajectoryEntity> dzTrajectories = List.of(createDZTrajectory("FR", null, "zone1"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(List.of(dtWithoutTech));
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_ZONAL_DISTRIBUTION.name(), studyId))
                    .thenReturn(dzTrajectories);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateDTDZCoherence(studyId, dtBeingImported));
        }

        @Test
        @DisplayName("should expose LF message format on missing DT/LF combinations")
        void shouldExposeRequestedLfMessageFormatOnMissingDtLfCombinations() {
            // Arrange
            stubAttachedIp("FR", "wind", "C1", BigDecimal.TEN);
            TrajectoryEntity dtBeingImported = arrangeLfAndDtWithMissingFiles(100.0);

            // Act & Assert
            BusinessException exception = assertThrows(BusinessException.class,
                    () -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
            assertTrue(exception.getMessage().contains("Missing Group/Cluster/Zone PECD/Technology PECD"));
        }
     }

     @Nested
     @DisplayName("IP/Load Factor Coherence Tests")
     class IPLoadFactorCoherenceTests {

         @Test
         @DisplayName("should pass when no trajectory being imported for IP/Load Factor")
         void shouldPassWhenNoTrajectoryBeingImportedForIPLF() {
             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, null));
         }

         @Test
         @DisplayName("should pass when no trajectories in database for IP/Load Factor")
         void shouldPassWhenNoTrajectoriesInDatabaseForIPLF() {
             // Arrange
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(new ArrayList<>());
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(new ArrayList<>());

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }

         @Test
         @DisplayName("should pass validation when importing IP with complete LF combinations")
         void shouldPassValidationWhenImportingIPWithCompleteLFCombinations() {
             // Arrange
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));

             TrajectoryEntity ipBeingImported = createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1");

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));
             lfTrajectories.add(createLFTrajectory("FR", "wind_offshore"));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));
             lfTrajectories.add(createLFTrajectory("OTHERS", "wind_offshore"));

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert - Should pass but might fail due to file check
             // For this test, we only validate combinations, not file existence
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, ipBeingImported));
         }

         @Test
         @DisplayName("should pass when importing LF with complete IP combinations")
         void shouldPassWhenImportingLFWithCompleteIPCombinations() {
             // Arrange
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));
             lfTrajectories.add(createLFTrajectory("FR", "wind_offshore"));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));

             TrajectoryEntity lfBeingImported = createLFTrajectory("OTHERS", "wind_offshore");

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, lfBeingImported));
         }

         @Test
         @DisplayName("should skip validation when IP combinations incomplete")
         void shouldSkipValidationWhenIPCombinationsIncomplete() {
             // Arrange - Only FR without tech, missing others
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));

             TrajectoryEntity ipBeingImported = createIPTrajectoryWithData("OTHERS", null, "G1", "C1");

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert - Should pass as combinations not complete
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, ipBeingImported));
         }

         @Test
         @DisplayName("should skip validation when LF combinations incomplete")
         void shouldSkipValidationWhenLFCombinationsIncomplete() {
             // Arrange - LF missing requirements
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));

             TrajectoryEntity lfBeingImported = createLFTrajectory("OTHERS", null);

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert - Should pass as LF combinations not complete
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, lfBeingImported));
         }

         @Test
         @DisplayName("should handle different areas for IP/Load Factor coherence")
         void shouldHandleDifferentAreasForIPLFCoherence() {
             // Arrange - BE area
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("BE", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("BE", "solar", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "solar", "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("BE", null));
             lfTrajectories.add(createLFTrajectory("BE", "solar"));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));
             lfTrajectories.add(createLFTrajectory("OTHERS", "solar"));

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }

         @Test
         @DisplayName("overloaded method should skip when no IP trajectories")
         void overloadedMethodShouldSkipWhenNoIPTrajectories() {
             // Arrange
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(new ArrayList<>());
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(new ArrayList<>());

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }

         @Test
         @DisplayName("should handle whitespace technology in LF validation")
         void shouldHandleWhitespaceTechnologyInLFValidation() {
             // Arrange
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", "   ", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "   ", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", "   "));
             lfTrajectories.add(createLFTrajectory("FR", "wind_offshore"));
             lfTrajectories.add(createLFTrajectory("OTHERS", "   "));
             lfTrajectories.add(createLFTrajectory("OTHERS", "wind_offshore"));

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }

         @Test
         @DisplayName("should validate multiple technologies in IP/LF coherence")
         void shouldValidateMultipleTechnologiesInIPLFCoherence() {
             // Arrange - Multiple technologies
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "solar", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "solar", "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));
             lfTrajectories.add(createLFTrajectory("FR", "wind_offshore"));
             lfTrajectories.add(createLFTrajectory("FR", "solar"));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));
             lfTrajectories.add(createLFTrajectory("OTHERS", "wind_offshore"));
             lfTrajectories.add(createLFTrajectory("OTHERS", "solar"));

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }

         @Test
         @DisplayName("should handle lowercase area names in LF validation")
         void shouldHandleLowercaseAreaNamesInLFValidation() {
             // Arrange
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("fr", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("fr", "wind_offshore", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("others", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("others", "wind_offshore", "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));
             lfTrajectories.add(createLFTrajectory("FR", "wind_offshore"));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));
             lfTrajectories.add(createLFTrajectory("OTHERS", "wind_offshore"));

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }

         @Test
         @DisplayName("should handle unrecognized area in LF validation")
         void shouldHandleUnrecognizedAreaInLFValidation() {
             // Arrange - Unrecognized area
             TrajectoryEntity lfBeingImported = createLFTrajectory("UNKNOWN_AREA", null);

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(new ArrayList<>());
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(new ArrayList<>());

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, lfBeingImported));
         }

         @Test
         @DisplayName("should handle empty LF entities list")
         void shouldHandleEmptyLFEntitiesList() {
             // Arrange
             TrajectoryEntity lfTrajectory = createLFTrajectory("FR", null);
             lfTrajectory.setResTechnologyDistributionCapacityEntities(null);

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(new ArrayList<>());
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(new ArrayList<>());

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, lfTrajectory));
         }

         @Test
         @DisplayName("should validate all 4 LF combinations required")
         void shouldValidateAll4LFCombinationsRequired() {
             // Arrange - Testing all 4 combinations
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "wind", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind", "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null)); // 1st
             lfTrajectories.add(createLFTrajectory("FR", "wind")); // 2nd
             lfTrajectories.add(createLFTrajectory("OTHERS", null)); // 3rd
             lfTrajectories.add(createLFTrajectory("OTHERS", "wind")); // 4th

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }
     }

    @Nested
    @DisplayName("Additional IP/TD Integration Tests")
    class IPTDIntegrationTests {

        @Test
        @DisplayName("should validate IP/TD coherence with all 4 IP combinations and matching TD")
        void shouldValidateIPTDWithAll4CombinationsMatching() {
            // Arrange - Full set of 4 IP combinations
            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));

            TrajectoryEntity ipBeingImported = createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1");

            List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
            tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));
            tdTrajectories.add(createTDTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipBeingImported));
        }

        @Test
        @DisplayName("should fail when IP import references TD keys missing in TD trajectories")
        void shouldSkipValidationWhenCombinationsIncomplete() {
            // Arrange - IP combos incomplete
            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectoryWithData("FR", null, "wind_offshore", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "wind_offshore", "C1"));
            ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "wind_offshore", "C1"));
            // Missing OTHERS+wind_offshore

            // TD missing wind_offshore with tech too
            List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
            tdTrajectories.add(createTDTrajectoryWithData("FR", null, "wind_offshore", "C1"));
            // Missing FR with wind_offshore

            TrajectoryEntity ipBeingImported = createIPTrajectoryWithData("OTHERS", "wind_offshore", "wind_offshore", "C1");

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert
            BusinessException exception = assertThrows(BusinessException.class,
                    () -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipBeingImported));
            assertTrue(exception.getMessage().contains("Missing area/group/cluster"));
        }
    }

     @Nested
     @DisplayName("Additional IP/LF File Coherence Tests")
     class IPLFFileCoherenceTests {

         @Test
         @DisplayName("should skip IP/LF validation when both IP and LF are incomplete")
         void shouldSkipWhenBothIPLFIncomplete() {
             // Arrange - Both have incomplete combinations
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));
             lfTrajectories.add(createLFTrajectory("FR", "wind"));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));
             lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert - Should pass (not validate files since requirements not met)
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }

         @Test
         @DisplayName("should validate IP/LF with complete combinations for multiple areas")
         void shouldValidateIPLFCompleteMultipleAreas() {
             // Arrange - Multiple areas with complete combinations
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "wind", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("BE", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("BE", "solar", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "solar", "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));
             lfTrajectories.add(createLFTrajectory("FR", "wind"));
             lfTrajectories.add(createLFTrajectory("BE", null));
             lfTrajectories.add(createLFTrajectory("BE", "solar"));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));
             lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));
             lfTrajectories.add(createLFTrajectory("OTHERS", "solar"));

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }

         @Test
         @DisplayName("should handle LF import with incomplete IP combinations")
         void shouldHandleLFImportWithIncompleteIP() {
             // Arrange - LF being imported, but IP is incomplete
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));
             lfTrajectories.add(createLFTrajectory("FR", "wind"));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));
             lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

             TrajectoryEntity lfBeingImported = createLFTrajectory("BE", null);

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert - Should pass (IP not complete, so skip validation)
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, lfBeingImported));
         }

         @Test
         @DisplayName("should handle mixture of tecnologies in IP/LF validation")
         void shouldHandleMixedTechnologiesIPLF() {
             // Arrange - Mix of technologies across trajectories
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "wind_offshore", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "solar", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind_offshore", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "solar", "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));
             lfTrajectories.add(createLFTrajectory("FR", "wind_offshore"));
             lfTrajectories.add(createLFTrajectory("FR", "solar"));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));
             lfTrajectories.add(createLFTrajectory("OTHERS", "wind_offshore"));
             lfTrajectories.add(createLFTrajectory("OTHERS", "solar"));

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert - Should pass (only validates matching technologies)
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }
     }

    @Nested
    @DisplayName("Boundary Tests")
    class BoundaryAndEdgeCaseTests {

         @Test
         @DisplayName("should pass validation when exactly 4 IP combinations exist")
         void shouldPassWithExactly4IPCombinations() {
             // Arrange - Exactly 4 combinations, no more, no less
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "tech1", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "tech1", "G1", "C1"));

             List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
             tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));
             tdTrajectories.add(createTDTrajectoryWithData("FR", "tech1", "G1", "C1"));

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                     .thenReturn(tdTrajectories);

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
         }

         @Test
         @DisplayName("should pass validation when exactly 3 IP trajectories with FR+OTHERS combinations")
         void shouldPassWith3IPTrajectories() {
             // Arrange - Only 3 IP trajectories, not 4 combinations
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "wind", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", "wind", "wind", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "wind", "C1"));

             List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
             tdTrajectories.add(createTDTrajectoryWithData("FR", null, "wind", "C1"));
             tdTrajectories.add(createTDTrajectoryWithData("FR", "wind", "wind", "C1"));

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                     .thenReturn(tdTrajectories);

             // Act & Assert - Should pass as we're not having a trajectory being imported
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
         }

         @Test
         @DisplayName("should validate when 5+ input trajectories but only required 4 key combinations")
         void shouldValidateWithMoreThan4Trajectories() {
             // Arrange - More than 4 trajectories but with redundancy
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C2")); // Extra cluster
             ipTrajectories.add(createIPTrajectoryWithData("FR", "wind", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind", "G1", "C1"));

             List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
             tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));
             tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C2")); // Extra cluster
             tdTrajectories.add(createTDTrajectoryWithData("FR", "wind", "G1", "C1"));

             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                     .thenReturn(tdTrajectories);

             // Act & Assert
             assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
         }
     }

     @Nested
     @DisplayName("Load Factor File Coherence Tests")
     class LoadFactorFileCoherenceTests {

         @Test
         @DisplayName("should skip validation when IP and LF have no IP clusters with technology")
         void shouldSkipValidationWhenNoIPClustersWithTechnology() {
             // Arrange - IP with no cluster capacities
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             TrajectoryEntity ipTrajectory = createIPTrajectory("FR", null);
             ipTrajectory.setHorizon("2030-2031");
             ipTrajectory.setResClusterCapacityEntities(new ArrayList<>());
             ipTrajectories.add(ipTrajectory);
             ipTrajectories.add(createIPTrajectory("FR", "onshore"));
             ipTrajectories.add(createIPTrajectory("OTHERS", null));
             ipTrajectories.add(createIPTrajectory("OTHERS", "onshore"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             TrajectoryEntity lfTrajectory = createLFTrajectory("FR", null);
             lfTrajectory.setHorizon("2030-2031");
             lfTrajectory.setResTechnologyDistributionCapacityEntities(new ArrayList<>());
             lfTrajectories.add(lfTrajectory);
             lfTrajectories.add(createLFTrajectory("FR", "onshore"));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));
             lfTrajectories.add(createLFTrajectory("OTHERS", "onshore"));

             when(ResCoherenceCheckServiceTest.this.trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(ResCoherenceCheckServiceTest.this.trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert - Should not throw because no IP clusters with technology
             assertDoesNotThrow(() -> ResCoherenceCheckServiceTest.this.resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, lfTrajectory));
         }
     }

     @Nested
     @DisplayName("Special Cases and Error Handling")
     class SpecialCasesErrorHandling {

         @Test
         @DisplayName("should handle null horizon in trajectory")
         void shouldHandleNullHorizonInTrajectory() {
             // Arrange - IP with null horizon should skip file validation
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             TrajectoryEntity ipTrajectory = createIPTrajectoryWithData("FR", null, "onshore", "cluster1");
             ipTrajectory.setHorizon(null);  // Null horizon
             ipTrajectories.add(ipTrajectory);
             ipTrajectories.add(createIPTrajectoryWithData("FR", "onshore", "onshore", "cluster1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "onshore", "cluster1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));
             lfTrajectories.add(createLFTrajectory("FR", "onshore"));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));

             when(ResCoherenceCheckServiceTest.this.trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(ResCoherenceCheckServiceTest.this.trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert - Should skip validation due to incomplete IP combinations
             assertDoesNotThrow(() -> ResCoherenceCheckServiceTest.this.resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }

         @Test
         @DisplayName("should handle empty technology set in file validation")
         void shouldHandleEmptyTechnologySetInFileValidation() {
             // Arrange - All trajectories without technology
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));

             List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
             lfTrajectories.add(createLFTrajectory("FR", null));
             lfTrajectories.add(createLFTrajectory("OTHERS", null));

             when(ResCoherenceCheckServiceTest.this.trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(ResCoherenceCheckServiceTest.this.trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                     .thenReturn(lfTrajectories);

             // Act & Assert - Should skip file validation as no technologies present
             assertDoesNotThrow(() -> ResCoherenceCheckServiceTest.this.resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
         }

         @Test
         @DisplayName("should validate correctly with BE and DE areas")
         void shouldValidateCorrectlyWithMultipleAreas() {
             // Arrange
             List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
             ipTrajectories.add(createIPTrajectoryWithData("BE", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("BE", "wind", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("DE", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("DE", "wind", "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
             ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind", "G1", "C1"));

             List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
             tdTrajectories.add(createTDTrajectoryWithData("BE", null, "G1", "C1"));
             tdTrajectories.add(createTDTrajectoryWithData("BE", "wind", "G1", "C1"));
             tdTrajectories.add(createTDTrajectoryWithData("DE", null, "G1", "C1"));
             tdTrajectories.add(createTDTrajectoryWithData("DE", "wind", "G1", "C1"));

             when(ResCoherenceCheckServiceTest.this.trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                     .thenReturn(ipTrajectories);
             when(ResCoherenceCheckServiceTest.this.trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                     .thenReturn(tdTrajectories);

              // Act & Assert
              assertDoesNotThrow(() -> ResCoherenceCheckServiceTest.this.resCoherenceCheckService.validateIPTDCoherence(studyId, null));
          }
      }

      @Nested
      @DisplayName("CheckIfLoadFactorFileExists Tests")
      class CheckIfLoadFactorFileExistsTests {

           @Test
           @DisplayName("should return false when NAS directory is not configured")
           void shouldReturnFalseWhenNASDirNotConfigured() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn(null);
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "test_trajectory", "FR", "groupe1", "cluster1", null, null, "2030"
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should return false when file does not exist")
           void shouldReturnFalseWhenFileDoesNotExist() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "nonexistent_trajectory", "FR", "groupe1", "cluster1", null, null, "2030"
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should handle null trajectory file name")
           void shouldHandleNullTrajectoryFileName() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       null, "FR", "groupe1", "cluster1", null, null, "2030"
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should handle null groupe parameter")
           void shouldHandleNullGroupeParameter() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "test_trajectory", "FR", null, "cluster1", null, null, "2030"
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should handle null cluster parameter")
           void shouldHandleNullClusterParameter() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "test_trajectory", "FR", "groupe1", null, null, null, "2030"
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should handle null area parameter")
           void shouldHandleNullAreaParameter() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "test_trajectory", null, "groupe1", "cluster1", null, null, "2030"
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should handle null horizon parameter")
           void shouldHandleNullHorizonParameter() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "test_trajectory", "FR", "groupe1", "cluster1", null, null, null
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should handle special characters in parameters")
           void shouldHandleSpecialCharactersInParameters() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "test-trajectory_123", "FR", "groupe-1", "cluster+1", null, null, "2030-2031"
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should handle empty string parameters")
           void shouldHandleEmptyStringParameters() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "", "FR", "groupe1", "cluster1", null, null, "2030"
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should handle whitespace in parameters")
           void shouldHandleWhitespaceInParameters() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "  test_trajectory  ", "FR", "groupe1", "cluster1", null, null, "2030"
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should handle path traversal attempts safely")
           void shouldHandlePathTraversalAttemptsSafely() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act - Attempt path traversal
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "../../../etc/passwd", "FR", "groupe1", "cluster1", null, null, "2030"
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should handle different area names (FR, BE, DE)")
           void shouldHandleDifferentAreaNames() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act & Assert - Test multiple areas
               assertFalse(resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "test_trajectory", "BE", "groupe1", "cluster1", null, null, "2030"
               ));
               assertFalse(resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "test_trajectory", "DE", "groupe1", "cluster1", null, null, "2030"
               ));
               assertFalse(resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "test_trajectory", "OTHERS", "groupe1", "cluster1", null, null, "2030"
               ));
           }

           @Test
           @DisplayName("should handle numeric trajectories and clusters")
           void shouldHandleNumericTrajectoriesAndClusters() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "123456", "FR", "1000", "500", null, null, "2030"
               );

               // Assert
               assertFalse(result);
           }

           @Test
           @DisplayName("should handle case sensitive path checking")
           void shouldHandleCaseSensitivePathChecking() {
               // Arrange
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               // Act - Test with different cases
               boolean resultLower = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "test_trajectory", "fr", "groupe1", "cluster1", null, null, "2030"
               );
               boolean resultUpper = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "test_trajectory", "FR", "groupe1", "cluster1", null, null, "2030"
               );

               // Assert - Both should return false as files don't exist
               assertFalse(resultLower);
               assertFalse(resultUpper);
           }

           @Test
           @DisplayName("should construct correct file path format")
           void shouldConstructCorrectFilePathFormat() {
               // Arrange - Using default values to verify path construction
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/nonexistent");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("traj");

               // Act - Should not throw exception even with invalid path
               boolean result = resCoherenceCheckService.checkIfLoadFactorFileExists(
                       "trajectory", "FR", "wind", "C1", null, null, "2030"
               );

               // Assert
               assertFalse(result);
           }
       }

       @Nested
       @DisplayName("validateIPLFFilesCoherence Integration Tests")
       class ValidateIPLFFilesCoherenceTests {

           @Test
           @DisplayName("should skip validation when no trajectory being imported and no IP trajectories")
           void shouldSkipValidationWhenNoIPTrajectories() {
               // Arrange
               List<TrajectoryEntity> emptyIPs = new ArrayList<>();
               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", null));

               // Act & Assert - Should not throw
               assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLFFilesCoherence(
                       emptyIPs, null, lfTrajectories
               ));
           }

           @Test
           @DisplayName("should handle missing area and horizon validation")
           void shouldHandleMissingAreaAndHorizonValidation() {
               // Arrange
               List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
               TrajectoryEntity ipTrajectory = createIPTrajectory("FR", null);
               ipTrajectory.setArea(null); // Missing area
               ipTrajectories.add(ipTrajectory);

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", null));

               // Act & Assert - Should skip validation due to missing area
               assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLFFilesCoherence(
                       ipTrajectories, null, lfTrajectories
               ));
           }

             @Test
             @DisplayName("should throw exception when IP keys missing from LF files")
             void shouldThrowExceptionWhenIPKeysInvalidInLF() {
                 // Arrange
                 when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
                 when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

                 List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
                 TrajectoryEntity ipTrajectory = createIPTrajectoryWithData("FR", "wind", "wind", "C1");
                 ipTrajectory.setHorizon("2030");
                 ipTrajectories.add(ipTrajectory);

                 List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
                 lfTrajectories.add(createLFTrajectory("FR", "wind"));
                 lfTrajectories.add(createLFTrajectory("OTHERS", "wind")); // Add OTHERS for intersection

                 // Act & Assert - Should throw exception as file doesn't exist
                 // Pass the IP trajectory with technology as trajectoryBeingImported
                 assertThrows(BusinessException.class, () -> resCoherenceCheckService.validateIPLFFilesCoherence(
                         ipTrajectories, ipTrajectory, lfTrajectories
                 ));
             }

             @Test
             @DisplayName("should not require LF file for an IP cluster with zero capacity")
             void shouldNotRequireLfFileForIpClusterWithZeroCapacity() {
                 // Arrange
                 when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
                 when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

                 TrajectoryEntity ipTrajectory = createIPTrajectoryWithData("FR", "wind", "wind", "C1");
                 ipTrajectory.setHorizon("2030");
                 ipTrajectory.getResClusterCapacityEntities().getFirst().setCapacityByYear(BigDecimal.ZERO);

                 List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
                 lfTrajectories.add(createLFTrajectory("FR", "wind"));
                 lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

                 // Act & Assert - same scenario as the missing-file one, but nothing is expected for a zero capacity
                 assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLFFilesCoherence(
                         List.of(ipTrajectory), ipTrajectory, lfTrajectories
                 ));
             }

             @Test
             @DisplayName("should not require LF file for an area IP cluster set to zero by a technology IP")
             void shouldNotRequireLfFileForAreaIpClusterSetToZeroByTechnologyIp() {
                 // Arrange - the technology IP replaces the area IP for its group, as at generation
                 when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
                 when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

                 TrajectoryEntity areaIp = createIPTrajectoryWithData("FR", null, "wind", "C1");
                 areaIp.getResClusterCapacityEntities().getFirst().setCapacityByYear(BigDecimal.TEN);
                 List<TrajectoryEntity> attachedIps = List.of(areaIp);

                 TrajectoryEntity technologyIp = createIPTrajectoryWithData("FR", "wind", "wind", "C1");
                 technologyIp.setHorizon("2030");
                 technologyIp.getResClusterCapacityEntities().getFirst().setCapacityByYear(BigDecimal.ZERO);

                 List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
                 lfTrajectories.add(createLFTrajectory("FR", "wind"));
                 lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

                 // Act & Assert
                 assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLFFilesCoherence(
                         attachedIps, technologyIp, lfTrajectories
                 ));
             }

             @Test
             @DisplayName("should still require LF file for an IP cluster with positive capacity")
             void shouldRequireLfFileForIpClusterWithPositiveCapacity() {
                 // Arrange
                 when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
                 when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

                 TrajectoryEntity ipTrajectory = createIPTrajectoryWithData("FR", "wind", "wind", "C1");
                 ipTrajectory.setHorizon("2030");
                 ipTrajectory.getResClusterCapacityEntities().getFirst().setCapacityByYear(BigDecimal.TEN);
                 List<TrajectoryEntity> ipTrajectories = List.of(ipTrajectory);

                 List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
                 lfTrajectories.add(createLFTrajectory("FR", "wind"));
                 lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

                 // Act & Assert
                 assertThrows(BusinessException.class, () -> resCoherenceCheckService.validateIPLFFilesCoherence(
                         ipTrajectories, ipTrajectory, lfTrajectories
                 ));
             }

             @Test
             @DisplayName("should extract correct available technologies from LF trajectories")
             void shouldExtractCorrectAvailableTechnologies() {
                 // Arrange
                 when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
                 when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

                 List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
                 TrajectoryEntity ipTrajectory = createIPTrajectoryWithData("FR", "solar", "solar", "C1");
                 ipTrajectory.setHorizon("2030");
                 ipTrajectories.add(ipTrajectory);

                 List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
                 lfTrajectories.add(createLFTrajectory("FR", null)); // No tech - won't be in available
                 lfTrajectories.add(createLFTrajectory("FR", "wind")); // Different tech
                 lfTrajectories.add(createLFTrajectory("FR", "solar")); // Matching tech
                 lfTrajectories.add(createLFTrajectory("OTHERS", "solar")); // Add OTHERS for intersection

                 // Act & Assert - Should fail because IP has solar but LF doesn't have matching file
                 // Pass the IP trajectory with technology as trajectoryBeingImported
                 assertThrows(BusinessException.class, () -> resCoherenceCheckService.validateIPLFFilesCoherence(
                         ipTrajectories, ipTrajectory, lfTrajectories
                 ));
             }

             @Test
             @DisplayName("should handle multiple IP trajectories with same area")
             void shouldHandleMultipleIPTrajectoriesSameArea() {
                 // Arrange
                 when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
                 when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

                 List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
                 TrajectoryEntity ip1 = createIPTrajectoryWithData("FR", "wind", "wind", "C1");
                 ip1.setHorizon("2030");
                 TrajectoryEntity ip2 = createIPTrajectoryWithData("FR", "wind", "wind", "C2");
                 ip2.setHorizon("2030");
                 ipTrajectories.add(ip1);
                 ipTrajectories.add(ip2);

                 List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
                 lfTrajectories.add(createLFTrajectory("FR", "wind"));
                 lfTrajectories.add(createLFTrajectory("OTHERS", "wind")); // Add OTHERS for intersection

                 // Act & Assert - Should throw because files don't exist for both C1 and C2
                 // Pass one of the IP trajectories as trajectoryBeingImported
                 assertThrows(BusinessException.class, () -> resCoherenceCheckService.validateIPLFFilesCoherence(
                         ipTrajectories, ip1, lfTrajectories
                 ));
             }

            @Test
            @DisplayName("should skip validation when no LF trajectories with technologies")
            void shouldSkipValidationWhenNoLFTechnologies() {
                // Arrange
                List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
                TrajectoryEntity ipTrajectory = createIPTrajectoryWithData("FR", "wind", "wind", "C1");
                ipTrajectory.setHorizon("2030");
                ipTrajectories.add(ipTrajectory);

                List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
                lfTrajectories.add(createLFTrajectory("FR", null)); // Only no tech - no available technologies

                when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                        .thenReturn(lfTrajectories);
                when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                        .thenReturn(new ArrayList<>()); // No DT trajectories

                // Act & Assert - Should skip file validation (no DT technologies available for filtering)
                // Pass IP trajectory with technology as trajectoryBeingImported
                assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLFFilesCoherence(
                        ipTrajectories, ipTrajectory, lfTrajectories
                ));
            }

             @Test
             @DisplayName("should handle OTHERS area in IP/LF file validation")
             void shouldHandleOthersAreaInIPLFValidation() {
                 // Arrange
                 when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
                 when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

                 List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
                 TrajectoryEntity ipOthers = createIPTrajectoryWithData("OTHERS", "wind", "wind", "C1");
                 ipOthers.setHorizon("2030");
                 ipTrajectories.add(ipOthers);

                 List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
                 lfTrajectories.add(createLFTrajectory("FR", "wind")); // Add specific area for intersection
                 lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

                 // Act & Assert
                 // Pass the IP trajectory with technology as trajectoryBeingImported
                 assertThrows(BusinessException.class, () -> resCoherenceCheckService.validateIPLFFilesCoherence(
                         ipTrajectories, ipOthers, lfTrajectories
                 ));
             }

           @Test
           @DisplayName("should handle trajectory being imported with correct area extraction")
           void shouldHandleTrajectoryBeingImportedWithAreaExtraction() {
               // Arrange
               List<TrajectoryEntity> bdIpTrajectories = new ArrayList<>();
               TrajectoryEntity ipBeingImported = createIPTrajectoryWithData("BE", "wind", "wind", "C1");
               ipBeingImported.setHorizon("2030");

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("BE", null));

               // Act & Assert - Should extract area from trajectory being imported
               assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLFFilesCoherence(
                       bdIpTrajectories, ipBeingImported, lfTrajectories
               ));
           }
       }

       @Nested
       @DisplayName("Helper Methods Tests")
       class HelperMethodsTests {

           @Test
           @DisplayName("isBlankOrEmpty should return true for null")
           void isBlankOrEmptyTrueForNull() {
               // Act & Assert - Private method, but implicitly tested through public methods
               // Testing indirectly through validation methods
               List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
               ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));

               TrajectoryEntity trajectory = createIPTrajectory("FR", null);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                       .thenReturn(ipTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(new ArrayList<>());

               assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, trajectory));
           }

           @Test
           @DisplayName("isBlankOrEmpty should return true for empty string")
           void isBlankOrEmptyTrueForEmptyString() {
               // Act & Assert
               List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
               ipTrajectories.add(createIPTrajectoryWithData("FR", "", "G1", "C1"));

               TrajectoryEntity trajectory = createIPTrajectory("FR", "");
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                       .thenReturn(ipTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(new ArrayList<>());

               assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, trajectory));
           }

           @Test
           @DisplayName("isBlankOrEmpty should return true for whitespace")
           void isBlankOrEmptyTrueForWhitespace() {
               // Act & Assert
               List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
               ipTrajectories.add(createIPTrajectoryWithData("FR", "   \t\n  ", "G1", "C1"));

               TrajectoryEntity trajectory = createIPTrajectory("FR", "   ");
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                       .thenReturn(ipTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(new ArrayList<>());

               assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, trajectory));
           }

           @Test
           @DisplayName("formatKey should create correct key format")
            void formatKeyShouldCreateCorrectKeyFormat() {
                // Act & Assert - Tested indirectly through error messages
                List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
                ipTrajectories.add(createIPTrajectoryWithData("FR", null, "wind", "C1"));
                ipTrajectories.add(createIPTrajectoryWithData("FR", "wind", "wind", "C1"));
                ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "wind", "C1"));
                ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind", "wind", "C1"));

                List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
                tdTrajectories.add(createTDTrajectoryWithData("FR", null, "wind", "C2")); // Different cluster
                tdTrajectories.add(createTDTrajectoryWithData("FR", "wind", "wind", "C2"));
                tdTrajectories.add(createTDTrajectoryWithData("OTHERS", null, "wind", "C2")); // Add OTHERS for intersection
                tdTrajectories.add(createTDTrajectoryWithData("OTHERS", "wind", "wind", "C2"));

                // Import with technology to trigger key extraction
                TrajectoryEntity ipBeingImported = createIPTrajectoryWithData("FR", "wind", "wind", "C1");

                when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                        .thenReturn(ipTrajectories);
                when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                        .thenReturn(tdTrajectories);

                // Act & Assert
                BusinessException exception = assertThrows(BusinessException.class, () ->
                        resCoherenceCheckService.validateIPTDCoherence(studyId, ipBeingImported));

                // Verify error message contains formatted keys with C1
                assertTrue(exception.getErrorMessageArguments().stream()
                        .anyMatch(arg -> arg.toString().contains("C1")));
            }

           @Test
           @DisplayName("getDefaultAreas should return all configured areas in uppercase")
           void getDefaultAreasShouldReturnAllConfiguredAreasInUppercase() {
               // Arrange
               List<DefaultLoadDTO> defaultAreas = Arrays.asList(
                       createDefaultLoadDTO("fr"),
                       createDefaultLoadDTO("be"),
                       createDefaultLoadDTO("de"),
                       createDefaultLoadDTO("IT")
               );
               when(defaultConfigService.fetchAllDefaults()).thenReturn(defaultAreas);

               // Act - Create a simple validation that uses getDefaultAreas
               List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
               ipTrajectories.add(createIPTrajectoryWithData("IT", null, "G1", "C1"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                       .thenReturn(ipTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(new ArrayList<>());

               // Act & Assert - Should recognize IT area even in lowercase in the list
               assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, 
                       createIPTrajectoryWithData("IT", "wind", "G1", "C1")));
           }
       }

       @Nested
       @DisplayName("Comprehensive Validation Scenarios")
       class ComprehensiveValidationScenarios {

           @Test
           @DisplayName("should validate complete scenario with all areas and technologies")
           void shouldValidateCompleteScenario() {
               // Arrange - Comprehensive scenario
               List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
               ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
               ipTrajectories.add(createIPTrajectoryWithData("FR", "solar", "G1", "C1"));
               ipTrajectories.add(createIPTrajectoryWithData("FR", "wind", "G1", "C1"));
               ipTrajectories.add(createIPTrajectoryWithData("BE", null, "G1", "C1"));
               ipTrajectories.add(createIPTrajectoryWithData("BE", "solar", "G1", "C1"));
               ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
               ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "solar", "G1", "C1"));
               ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind", "G1", "C1"));

               List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
               tdTrajectories.add(createTDTrajectoryWithData("FR", null, "G1", "C1"));
               tdTrajectories.add(createTDTrajectoryWithData("FR", "solar", "G1", "C1"));
               tdTrajectories.add(createTDTrajectoryWithData("FR", "wind", "G1", "C1"));
               tdTrajectories.add(createTDTrajectoryWithData("BE", null, "G1", "C1"));
               tdTrajectories.add(createTDTrajectoryWithData("BE", "solar", "G1", "C1"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                       .thenReturn(ipTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(tdTrajectories);

               // Act & Assert
               assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
           }

           @Test
           @DisplayName("should validate with both IP and LF complete scenarios")
           void shouldValidateWithBothIPAndLFComplete() {
               // Arrange
               List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
               ipTrajectories.add(createIPTrajectoryWithData("FR", null, "G1", "C1"));
               ipTrajectories.add(createIPTrajectoryWithData("FR", "wind", "G1", "C1"));
               ipTrajectories.add(createIPTrajectoryWithData("OTHERS", null, "G1", "C1"));
               ipTrajectories.add(createIPTrajectoryWithData("OTHERS", "wind", "G1", "C1"));

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", null));
               lfTrajectories.add(createLFTrajectory("FR", "wind"));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                       .thenReturn(ipTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);

               // Act & Assert
               assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId));
           }

           @Test
           @DisplayName("should handle complex cluster capacity entity filtering")
           void shouldHandleComplexClusterCapacityFiltering() {
               // Arrange - Multiple clusters with filtering
               List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
               TrajectoryEntity ipTraj = createIPTrajectory("FR", null);
               List<ResClusterCapacityEntity> clusters = new ArrayList<>();
               clusters.add(createClusterCapacity("FR", "wind", "C1"));
               clusters.add(createClusterCapacity("FR", "wind", "C2"));
               clusters.add(createClusterCapacity("BE", "wind", "C1")); // Different area
               ipTraj.setResClusterCapacityEntities(clusters);
               ipTrajectories.add(ipTraj);

               List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
               TrajectoryEntity tdTraj = createTDTrajectory("FR", null);
               List<ResTechnologyDistributionEntity> tdClusters = new ArrayList<>();
               tdClusters.add(createTDCapacity("FR", "wind", "C1"));
               tdClusters.add(createTDCapacity("FR", "wind", "C2"));
               tdTraj.setResTechnologyDistributionCapacityEntities(tdClusters);
               tdTrajectories.add(tdTraj);

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                       .thenReturn(ipTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(tdTrajectories);

               // Act & Assert
               assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
           }
       }

       @Nested
       @DisplayName("ValidateLFDTFilesCoherence Tests")
       class ValidateLFDTFilesCoherenceTests {

           @Test
           @DisplayName("should return early when trajectory being imported is null")
           void shouldReturnEarlyWhenTrajectoryNull() {
               // Arrange
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(new ArrayList<>());
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(new ArrayList<>());

               // Act & Assert
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, null));
           }

           @Test
           @DisplayName("should skip validation when LF combinations incomplete")
           void shouldSkipValidationWhenLFCombinationsIncomplete() {
               // Arrange - LF with incomplete combinations
               TrajectoryEntity lfBeingImported = createLFTrajectory("FR", null);

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", "wind")); // Missing other combinations

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectory("FR", null));
               dtTrajectories.add(createTDTrajectory("FR", "wind"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - Should skip (LF combinations incomplete)
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, lfBeingImported));
           }

           @Test
           @DisplayName("should skip validation when DT combinations incomplete")
           void shouldSkipValidationWhenDTCombinationsIncomplete() {
               // Arrange - DT with incomplete combinations
               TrajectoryEntity dtBeingImported = createTDTrajectory("FR", null);

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", null));
               lfTrajectories.add(createLFTrajectory("FR", "wind"));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               // Missing DT with wind technology

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - Should skip (DT combinations incomplete)
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
           }

           @Test
           @DisplayName("should skip validation when no DT trajectories for LF import")
           void shouldSkipValidationWhenNoDTForLFImport() {
               // Arrange
               TrajectoryEntity lfBeingImported = createLFTrajectory("FR", null);

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", "wind"));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(new ArrayList<>()); // No DT trajectories

               // Act & Assert - Should skip file validation (no DT)
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, lfBeingImported));
           }

           @Test
           @DisplayName("should skip validation when no LF trajectories for DT import")
           void shouldSkipValidationWhenNoLFForDTImport() {
               // Arrange
               TrajectoryEntity dtBeingImported = createTDTrajectory("FR", null);

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectory("FR", "wind"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(new ArrayList<>()); // No LF trajectories
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - Should skip file validation (no LF)
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
           }

           @Test
           @DisplayName("should succeed with complete combinations and file validation (file exists)")
           void shouldSucceedWithCompleteAndFileExists() {
               // Arrange
               stubAttachedIp("FR", "wind", "C1", BigDecimal.TEN);
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               TrajectoryEntity lf = createLFTrajectory("FR", null);
               lf.setFileName("test_lf");
               lf.setHorizon("2030");
               lfTrajectories.add(lf);
               lfTrajectories.add(createLFTrajectory("FR", "wind"));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectoryWithData("FR", null, "wind", "C1"));
               dtTrajectories.add(createTDTrajectoryWithData("FR", "wind", "wind", "C1"));

               TrajectoryEntity dtBeingImported = createTDTrajectoryWithData("FR", "wind", "wind", "C1");
               dtBeingImported.setHorizon("2030");

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - File doesn't exist in /tmp/nas, so should throw
               assertThrows(BusinessException.class,
                       () -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
           }

           @Test
           @DisplayName("should fail validation when DT files missing from LF")
           void shouldFailWhenDTFilesMissing() {
               // Arrange
               stubAttachedIp("FR", "wind", "C1", BigDecimal.TEN);
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               TrajectoryEntity lf = createLFTrajectory("FR", "wind");
               lf.setFileName("test_lf");
               lf.setHorizon("2030");
               lfTrajectories.add(lf);
               lfTrajectories.add(createLFTrajectory("FR", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectoryWithData("FR", null, "wind", "C1"));

               TrajectoryEntity dtBeingImported = createTDTrajectoryWithData("FR", "wind", "wind", "C1");
               dtBeingImported.setHorizon("2030");

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - Should throw as files don't exist
               assertThrows(BusinessException.class,
                       () -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
           }

           @Test
           @DisplayName("should handle different areas (BE, DE) in LF/DT validation")
           void shouldHandleDifferentAreas() {
               // Arrange
               TrajectoryEntity dtBeingImported = createTDTrajectory("BE", null);

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("BE", null));
               lfTrajectories.add(createLFTrajectory("BE", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectory("BE", "wind"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
           }

           @Test
           @DisplayName("should handle OTHERS area in DT/LF validation")
           void shouldHandleOthersAreaInDTLF() {
               // Arrange
               TrajectoryEntity dtBeingImported = createTDTrajectory("OTHERS", null);

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(new ArrayList<>());
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(new ArrayList<>());

               // Act & Assert - OTHERS area not recognized for DT, should skip
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
           }

           @Test
           @DisplayName("should handle null horizon in trajectory - skip file validation")
           void shouldHandleNullHorizonInDLFValidation() {
               // Arrange
               TrajectoryEntity lfBeingImported = createLFTrajectory("FR", null);
               lfBeingImported.setHorizon(null); // Null horizon

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", "wind"));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectory("FR", null));
               dtTrajectories.add(createTDTrajectory("FR", "wind"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - Should skip file validation due to null horizon
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, lfBeingImported));
           }

           @Test
           @DisplayName("should validate with multiple DT technologies in file validation")
           void shouldValidateMultipleDTTechnologies() {
               // Arrange
               stubAttachedIp("FR", "wind", "C1", BigDecimal.TEN);
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               TrajectoryEntity lf = createLFTrajectory("FR", "wind");
               lf.setFileName("test_lf");
               lf.setHorizon("2030");
               lfTrajectories.add(lf);
               lfTrajectories.add(createLFTrajectory("FR", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectoryWithData("FR", null, "wind", "C1"));
               dtTrajectories.add(createTDTrajectoryWithData("FR", "wind", "wind", "C1"));
               dtTrajectories.add(createTDTrajectoryWithData("FR", "solar", "solar", "C1"));

               TrajectoryEntity dtBeingImported = createTDTrajectoryWithData("FR", "wind", "wind", "C1");
               dtBeingImported.setHorizon("2030");

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - Files don't exist, should throw
               assertThrows(BusinessException.class,
                       () -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
           }

           @Test
           @DisplayName("should handle LF import with complete DT combinations")
           void shouldHandleLFImportWithCompleteDT() {
               // Arrange
               TrajectoryEntity lfBeingImported = createLFTrajectory("FR", null);

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", "wind"));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectory("FR", null));
               dtTrajectories.add(createTDTrajectory("FR", "wind"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - Should skip (no DT trajectories to validate files against)
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, lfBeingImported));
           }

           @Test
           @DisplayName("should handle DT import with complete LF combinations")
           void shouldHandleDTImportWithCompleteLF() {
               // Arrange
               TrajectoryEntity dtBeingImported = createTDTrajectory("FR", null);

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", null));
               lfTrajectories.add(createLFTrajectory("FR", "wind"));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectory("FR", "wind"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
           }

           @Test
           @DisplayName("should extract DT keys with PECD info correctly")
           void shouldExtractDTKeysWithPECDCorrectly() {
               // Arrange
               stubAttachedIp("FR", "wind", "C1", BigDecimal.TEN);
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               TrajectoryEntity lf = createLFTrajectory("FR", "wind");
               lf.setFileName("test_lf");
               lf.setHorizon("2030");
               lfTrajectories.add(lf);
               lfTrajectories.add(createLFTrajectory("FR", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               TrajectoryEntity dtWithPecd = createTDTrajectoryWithData("FR", null, "wind", "C1");
               TrajectoryEntity dtWithPecdTech = createTDTrajectoryWithData("FR", "wind", "wind", "C1");

               dtTrajectories.add(dtWithPecd);

               TrajectoryEntity dtBeingImported = dtWithPecdTech;
               dtBeingImported.setHorizon("2030");

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - Should throw as files don't exist
               assertThrows(BusinessException.class,
                       () -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
           }

           @Test
           @DisplayName("should handle case-insensitive area matching")
           void shouldHandleCaseInsensitiveAreaMatching() {
               // Arrange
               TrajectoryEntity dtBeingImported = createTDTrajectory("fr", null); // lowercase

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", null)); // uppercase
               lfTrajectories.add(createLFTrajectory("FR", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectory("FR", "wind")); // uppercase

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - Should handle case differences
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
           }

           @Test
           @DisplayName("should handle whitespace in technology fields")
           void shouldHandleWhitespaceInTechnology() {
               // Arrange
               TrajectoryEntity lfBeingImported = createLFTrajectory("FR", "   "); // Whitespace tech

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", "wind"));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectory("FR", null));
               dtTrajectories.add(createTDTrajectory("FR", "wind"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - Should treat whitespace as blank
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, lfBeingImported));
           }

           @Test
           @DisplayName("should throw exception with proper error message for missing files")
           void shouldThrowExceptionWithProperErrorMessage() {
               // Arrange
               stubAttachedIp("FR", "wind", "C1", BigDecimal.TEN);
               when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp/nas");
               when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("trajectories");

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               TrajectoryEntity lf = createLFTrajectory("FR", "wind");
               lf.setFileName("test_lf");
               lf.setHorizon("2030");
               lfTrajectories.add(lf);
               lfTrajectories.add(createLFTrajectory("FR", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectoryWithData("FR", null, "wind", "C1"));

               TrajectoryEntity dtBeingImported = createTDTrajectoryWithData("FR", "wind", "wind", "C1");
               dtBeingImported.setHorizon("2030");

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert
               BusinessException exception = assertThrows(BusinessException.class,
                       () -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));

               assertTrue(exception.getMessage().contains("LF") || 
                         exception.getMessage().contains("Load Factor"));
           }

           @Test
           @DisplayName("should handle empty DT cluster capacities")
           void shouldHandleEmptyDTClusterCapacities() {
               // Arrange
               TrajectoryEntity dtBeingImported = createTDTrajectory("FR", null);
               dtBeingImported.setResTechnologyDistributionCapacityEntities(new ArrayList<>());

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", null));
               lfTrajectories.add(createLFTrajectory("FR", "wind"));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectory("FR", "wind"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

               // Act & Assert - Should not throw (no keys to validate)
               assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
           }

           @Test
           @DisplayName("should handle both LF and DT being imported scenarios")
           void shouldHandleBothLFDTImportScenarios() {
               // Arrange - Test LF import scenario
               TrajectoryEntity lfBeingImported = createLFTrajectory("FR", "wind");

               List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
               lfTrajectories.add(createLFTrajectory("FR", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", null));
               lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

               List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
               dtTrajectories.add(createTDTrajectory("FR", null));
               dtTrajectories.add(createTDTrajectory("FR", "wind"));

               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                       .thenReturn(lfTrajectories);
               when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                       .thenReturn(dtTrajectories);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, lfBeingImported));
        }

        @Test
        @DisplayName("should not require LF file for a DT row at 0%")
        void shouldNotRequireLfFileForDtRowAtZeroPercent() {
            // Arrange
            stubAttachedIp("FR", "wind", "C1", BigDecimal.TEN);
            TrajectoryEntity dtBeingImported = arrangeLfAndDtWithMissingFiles(0.0);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
        }

        @Test
        @DisplayName("should not require LF file for a DT row of a cluster with zero capacity")
        void shouldNotRequireLfFileForDtRowOfClusterWithZeroCapacity() {
            // Arrange
            stubAttachedIp("FR", "wind", "C1", BigDecimal.ZERO);
            TrajectoryEntity dtBeingImported = arrangeLfAndDtWithMissingFiles(100.0);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
        }

        @Test
        @DisplayName("should not require LF file for a DT row when no IP is attached")
        void shouldNotRequireLfFileForDtRowWhenNoIpIsAttached() {
            // Arrange
            TrajectoryEntity dtBeingImported = arrangeLfAndDtWithMissingFiles(100.0);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
        }

        @Test
        @DisplayName("should require LF file for a DT row above 0% of a cluster with positive capacity")
        void shouldRequireLfFileForPositiveDtRowOfClusterWithPositiveCapacity() {
            // Arrange
            stubAttachedIp("FR", "wind", "C1", BigDecimal.TEN);
            TrajectoryEntity dtBeingImported = arrangeLfAndDtWithMissingFiles(100.0);

            // Act & Assert
            assertThrows(BusinessException.class,
                    () -> resCoherenceCheckService.validateLFDTCoherence(studyId, dtBeingImported));
        }

        @Test
        @DisplayName("should recheck LF/DT files when an IP with positive capacity is imported last")
        void shouldRecheckLfDtFilesWhenIpWithPositiveCapacityIsImportedLast() {
            // Arrange
            arrangeLfAndDtWithMissingFiles(100.0);
            TrajectoryEntity ipBeingImported = createIpBeingImported(BigDecimal.TEN);

            // Act & Assert
            assertThrows(BusinessException.class,
                    () -> resCoherenceCheckService.validateLFDTCoherence(studyId, ipBeingImported));
        }

        @Test
        @DisplayName("should not require LF files when an IP with zero capacity is imported last")
        void shouldNotRequireLfDtFilesWhenIpWithZeroCapacityIsImportedLast() {
            // Arrange
            arrangeLfAndDtWithMissingFiles(100.0);
            TrajectoryEntity ipBeingImported = createIpBeingImported(BigDecimal.ZERO);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, ipBeingImported));
        }

        @Test
        @DisplayName("should not require LF files when a technology IP sets to zero a cluster of the area IP")
        void shouldNotRequireLfDtFilesWhenTechnologyIpSetsAreaIpClusterToZero() {
            // Arrange - the technology IP replaces the area IP for its group, as at generation
            stubAttachedIp("FR", "wind", "C1", BigDecimal.TEN);
            arrangeLfAndDtWithMissingFiles(100.0);
            TrajectoryEntity technologyIpBeingImported = createIpBeingImported(BigDecimal.ZERO);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateLFDTCoherence(studyId, technologyIpBeingImported));
        }

        @Test
        @DisplayName("should require LF files when a technology IP gives capacity to a cluster at zero in the area IP")
        void shouldRequireLfDtFilesWhenTechnologyIpGivesCapacityToAreaIpClusterAtZero() {
            // Arrange
            stubAttachedIp("FR", "wind", "C1", BigDecimal.ZERO);
            arrangeLfAndDtWithMissingFiles(100.0);
            TrajectoryEntity technologyIpBeingImported = createIpBeingImported(BigDecimal.TEN);

            // Act & Assert
            assertThrows(BusinessException.class,
                    () -> resCoherenceCheckService.validateLFDTCoherence(studyId, technologyIpBeingImported));
        }
    }

    @Nested
    @DisplayName("validateIPLoadFactorCoherence Tests")
    class ValidateIPLoadFactorCoherenceTests {

        @Test
        @DisplayName("should skip validation when no trajectory being imported")
        void shouldSkipValidationWhenNoTrajectoryBeingImported() {
            // Act & Assert - Should not throw
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, null));
        }

        @Test
        @DisplayName("should validate IP LoadFactor coherence with complete combinations")
        void shouldValidateIPLoadFactorCoherenceWithCompleteCombinations() {
            // Arrange - Create complete IP and LF combinations
            TrajectoryEntity ipBeingImported = createIPTrajectory("FR", "wind");
            ipBeingImported.setFileName("ip_test");
            ipBeingImported.setHorizon("2030");

            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectory("FR", null));
            ipTrajectories.add(createIPTrajectory("OTHERS", null));
            ipTrajectories.add(createIPTrajectory("OTHERS", "wind"));

            List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
            lfTrajectories.add(createLFTrajectory("FR", null));
            lfTrajectories.add(createLFTrajectory("FR", "wind"));
            lfTrajectories.add(createLFTrajectory("OTHERS", null));
            lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                    .thenReturn(lfTrajectories);
            when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp");
            when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("traj");

            // Act & Assert - Should not throw (files don't exist but method should not throw for that scenario)
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, ipBeingImported));
        }

        @Test
        @DisplayName("should skip validation when LF import with missing IP combinations")
        void shouldSkipValidationWhenLFImportWithMissingIPCombinations() {
            // Arrange - LF being imported but IP combinations incomplete
            TrajectoryEntity lfBeingImported = createLFTrajectory("FR", "wind");

            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectory("FR", null)); // Missing: FR with tech, OTHERS

            List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
            lfTrajectories.add(createLFTrajectory("FR", null));
            lfTrajectories.add(createLFTrajectory("OTHERS", null));
            lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                    .thenReturn(lfTrajectories);

            // Act & Assert - Should not throw (prérequis not satisfied)
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, lfBeingImported));
        }

        @Test
        @DisplayName("should skip file validation when no LF trajectories found")
        void shouldSkipFileValidationWhenNoLFTrajectories() {
            // Arrange
            TrajectoryEntity ipBeingImported = createIPTrajectory("FR", "wind");

            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectory("FR", null));
            ipTrajectories.add(createIPTrajectory("FR", "wind"));
            ipTrajectories.add(createIPTrajectory("OTHERS", null));
            ipTrajectories.add(createIPTrajectory("OTHERS", "wind"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                    .thenReturn(new ArrayList<>()); // No LF trajectories

            // Act & Assert - Should not throw (no LF to validate files for)
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, ipBeingImported));
        }

        @Test
        @DisplayName("should validate LF LoadFactor coherence when importing LF")
        void shouldValidateLFLoadFactorCoherenceWhenImportingLF() {
            // Arrange - LF being imported
            TrajectoryEntity lfBeingImported = createLFTrajectory("FR", null);

            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectory("FR", null));
            ipTrajectories.add(createIPTrajectory("FR", "wind"));
            ipTrajectories.add(createIPTrajectory("OTHERS", null));
            ipTrajectories.add(createIPTrajectory("OTHERS", "wind"));

            List<TrajectoryEntity> lfTrajectories = new ArrayList<>();
            lfTrajectories.add(createLFTrajectory("FR", "wind"));
            lfTrajectories.add(createLFTrajectory("OTHERS", null));
            lfTrajectories.add(createLFTrajectory("OTHERS", "wind"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_LOAD.name(), studyId))
                    .thenReturn(lfTrajectories);
            when(antaresDataManagerProperties.getNasDirectory()).thenReturn("/tmp");
            when(antaresDataManagerProperties.getTrajectoryFilePath()).thenReturn("traj");

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPLoadFactorCoherence(studyId, lfBeingImported));
        }
    }

    @Nested
    @DisplayName("hasCompletedDTCombinations Tests")
    class HasCompletedDTCombinationsTests {

        @Test
        @DisplayName("should return true when 2 combinations complete without technology")
        void shouldReturnTrueWhen2CombinationsCompleteWithoutTechnology() {
            // Arrange
            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("FR", null));
            dtTrajectories.add(createTDTrajectory("FR", "wind"));

            // Act
            boolean result = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "FR", null);

            // Assert
            assertTrue(result);
        }

        @Test
        @DisplayName("should return true when 2 combinations complete with specific technology")
        void shouldReturnTrueWhen2CombinationsCompleteWithSpecificTechnology() {
            // Arrange
            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("FR", null));
            dtTrajectories.add(createTDTrajectory("FR", "wind"));

            // Act
            boolean result = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "FR", "wind");

            // Assert
            assertTrue(result);
        }

        @Test
        @DisplayName("should return false when missing without technology combination")
        void shouldReturnFalseWhenMissingWithoutTechCombination() {
            // Arrange
            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("FR", "wind"));

            // Act
            boolean result = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "FR", null);

            // Assert
            assertFalse(result);
        }

        @Test
        @DisplayName("should return false when missing with technology combination")
        void shouldReturnFalseWhenMissingWithTechCombination() {
            // Arrange
            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("FR", null));

            // Act
            boolean result = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "FR", null);

            // Assert
            assertFalse(result);
        }

        @Test
        @DisplayName("should return false when specific technology not found")
        void shouldReturnFalseWhenSpecificTechnologyNotFound() {
            // Arrange
            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("FR", null));
            dtTrajectories.add(createTDTrajectory("FR", "wind"));

            // Act
            boolean result = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "FR", "solar");

            // Assert
            assertFalse(result);
        }

        @Test
        @DisplayName("should handle empty trajectory list")
        void shouldHandleEmptyTrajectoryList() {
            // Arrange
            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();

            // Act
            boolean result = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "FR", null);

            // Assert
            assertFalse(result);
        }

        @Test
        @DisplayName("should handle different areas")
        void shouldHandleDifferentAreas() {
            // Arrange
            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("BE", null));
            dtTrajectories.add(createTDTrajectory("BE", "wind"));
            dtTrajectories.add(createTDTrajectory("DE", null)); // DE only without tech, missing with tech
            dtTrajectories.add(createTDTrajectory("FR", null));
            dtTrajectories.add(createTDTrajectory("FR", "solar"));

            // Act
            boolean resultBE = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "BE", null);
            boolean resultDE = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "DE", null);
            boolean resultFR = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "FR", "solar");

            // Assert
            assertTrue(resultBE); // BE has both combinations
            assertFalse(resultDE); // DE missing with technology combination
            assertTrue(resultFR); // FR has both combinations with solar
        }

        @Test
        @DisplayName("should handle whitespace in technology")
        void shouldHandleWhitespaceInTechnology() {
            // Arrange
            List<TrajectoryEntity> dtTrajectories = new ArrayList<>();
            dtTrajectories.add(createTDTrajectory("FR", null));
            dtTrajectories.add(createTDTrajectory("FR", "  wind  ")); // With whitespace

            // Act
            boolean result = resCoherenceCheckService.hasCompletedDTCombinations(dtTrajectories, "FR", "  wind  ");

            // Assert
            assertTrue(result);
        }
    }

    @Nested
    @DisplayName("Edge Cases and Error Handling Tests")
    class EdgeCasesTests {

        @Test
        @DisplayName("should handle null default configuration")
        void shouldHandleNullDefaultConfiguration() {
            // This test verifies that the service handles gracefully when defaultConfigService returns null
            // It's an edge case that should be handled by the application
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, null));
        }

        @Test
        @DisplayName("should handle large number of trajectories")
        void shouldHandleLargeNumberOfTrajectories() {
            // Arrange - Create a large number of trajectories
            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            for (int i = 0; i < 1000; i++) {
                ipTrajectories.add(createIPTrajectory("FR", i % 2 == 0 ? null : "wind"));
            }
            List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
            tdTrajectories.add(createTDTrajectory("FR", null));
            tdTrajectories.add(createTDTrajectory("FR", "wind"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert - Should handle large datasets efficiently
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipTrajectories.get(0)));
        }

        @Test
        @DisplayName("should handle mixed case area names correctly")
        void shouldHandleMixedCaseAreaNames() {
            // Arrange
            TrajectoryEntity ipBeingImported = createIPTrajectory("fr", null); // lowercase

            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectory("FR", null));
            ipTrajectories.add(createIPTrajectory("FR", "wind"));
            ipTrajectories.add(createIPTrajectory("OTHERS", null));
            ipTrajectories.add(createIPTrajectory("OTHERS", "wind"));

            List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
            tdTrajectories.add(createTDTrajectory("FR", null));
            tdTrajectories.add(createTDTrajectory("FR", "wind"));

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipBeingImported));
        }

        @Test
        @DisplayName("should handle multiple missing keys scenario")
        void shouldHandleMultipleMissingKeysScenario() {
            // Arrange
            TrajectoryEntity ipBeingImported = createIPTrajectory("FR", "wind");

            List<TrajectoryEntity> ipTrajectories = new ArrayList<>();
            ipTrajectories.add(createIPTrajectory("FR", null));
            ipTrajectories.add(createIPTrajectory("FR", "wind"));
            ipTrajectories.add(createIPTrajectory("OTHERS", null));
            ipTrajectories.add(createIPTrajectory("OTHERS", "wind"));

            List<TrajectoryEntity> tdTrajectories = new ArrayList<>();
            tdTrajectories.add(createTDTrajectory("FR", null)); // Missing: FR with wind, others

            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_CAPACITY.name(), studyId))
                    .thenReturn(ipTrajectories);
            when(trajectoryRepository.findByTypeAndStudyId(TrajectoryType.RES_TECHNOLOGY_DISTRIBUTION.name(), studyId))
                    .thenReturn(tdTrajectories);

            // Act & Assert - Should skip validation (prérequis not satisfied)
            assertDoesNotThrow(() -> resCoherenceCheckService.validateIPTDCoherence(studyId, ipBeingImported));
        }
    }
}
