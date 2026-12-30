package com.rte_france.antares.datamanager_back.controller;

import com.rte_france.antares.datamanager_back.annotation.CheckStudyGenerationInProgress;

import com.rte_france.antares.datamanager_back.dto.TrajectoryDTO;
import com.rte_france.antares.datamanager_back.service.settings.GeographicTrimmingImportService;
import com.rte_france.antares.datamanager_back.service.settings.SettingsImportService;
import com.rte_france.antares.datamanager_back.service.settings.ThematicTrimmingImportService;
import com.rte_france.antares.datamanager_back.validation.ValidTrajectoryName;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

import static com.rte_france.antares.datamanager_back.mapper.TrajectoryMapper.toTrajectoryDTO;

@Slf4j
@RestController
@Validated
@RequestMapping("/v1/trajectory")
@RequiredArgsConstructor
@Tag(name = "Settings", description = "APIs for importing trajectory settings from Excel files")
public class SettingsController {

    private final SettingsImportService trajectorySettingsImportService;
    private final ThematicTrimmingImportService thematicTrimmingImportService;
    private final GeographicTrimmingImportService geographicTrimmingImportService;

    @Operation(summary = "Import trajectory settings from Excel file (general_data_*.xlsx)")
    @PostMapping("/settings")
    @CheckStudyGenerationInProgress
    public ResponseEntity<TrajectoryDTO> importTrajectorySettings(
            @RequestParam("trajectoryToUse") 
            @ValidTrajectoryName
            @Parameter(description = "Name of the trajectory folder (e.g., BP23_A_ref_200MC)") 
            String trajectoryToUse,

            @RequestParam("horizon") 
            @Pattern(regexp = "^\\d{4}-\\d{4}$") 
            @Parameter(description = "Horizon in format YYYY-YYYY (e.g., 2028-2029)") 
            String horizon,

            @RequestParam(value="studyId", required = false)
            @Parameter(description = "Study ID") 
            Integer studyId,

            @RequestParam(value = "area", required = false)
            @Size(max = 40, message = "Area name cannot exceed 40 characters") 
            @Pattern(regexp = "^[a-zA-Z0-9_-]+$") 
            @Parameter(description = "Area code (e.g., FR, DE, IT)")
            String area)

            throws IOException {

        log.info("Importing trajectory settings for: trajectory={}, horizon={}, studyId={}, area={}", trajectoryToUse, horizon, studyId, area);

        return new ResponseEntity<>
                (toTrajectoryDTO(trajectorySettingsImportService.importSettings(trajectoryToUse, horizon, studyId, area)), HttpStatus.CREATED);
    }

    @Operation(summary = "Import thematic trimming from Excel file (thematic_*.xlsx)")
    @PostMapping("/settings/thematic-trimming")
    @CheckStudyGenerationInProgress
    public ResponseEntity<TrajectoryDTO> importThematicTrimming(
            @RequestParam("trajectoryToUse")
            @ValidTrajectoryName
            @Parameter(description = "Name of the trajectory (e.g., BP23_A_ref_200MC)")
            String trajectoryToUse) throws IOException {

        log.info("Importing thematic trimming for: trajectory={}", trajectoryToUse);

        return new ResponseEntity<>
                (toTrajectoryDTO(thematicTrimmingImportService.importThematicTrimming(trajectoryToUse)), HttpStatus.CREATED);
    }

    @Operation(summary = "Import geographic trimming from Excel file (geographic_*.xlsx)")
    @PostMapping("/settings/geographic-trimming")
    public ResponseEntity<TrajectoryDTO> importGeographicTrimming(
            @RequestParam("trajectoryToUse")
            @ValidTrajectoryName
            @Parameter(description = "Name of the trajectory file (e.g., geographic_BP23_A_ref)")
            String trajectoryToUse) throws IOException {

        log.info("Importing geographic trimming for: trajectory={}", trajectoryToUse);

        return new ResponseEntity<>
                (toTrajectoryDTO(geographicTrimmingImportService.importGeographicTrimming(trajectoryToUse)), HttpStatus.CREATED);
    }
}
