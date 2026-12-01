package com.rte_france.antares.datamanager_back.service.nuclear.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.dto.NuclearBindingConstraintGenerationDTO;
import com.rte_france.antares.datamanager_back.dto.NuclearConstraintItemDTO;
import com.rte_france.antares.datamanager_back.dto.NuclearTalonBindingConstraintGenerationDTO;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.repository.NuclearModulationParameterRepository;
import com.rte_france.antares.datamanager_back.repository.model.NuclearModulationParameterEntity;
import com.rte_france.antares.datamanager_back.repository.model.StudyEntity;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.service.common.impl.NasFileService;
import com.rte_france.antares.datamanager_back.service.nuclear.NuclearBindingConstraintAssemblerService;
import com.rte_france.antares.datamanager_back.service.nuclear.NuclearClusterNames;
import com.rte_france.antares.datamanager_back.service.nuclear.NuclearFilePrefixes;
import com.rte_france.antares.datamanager_back.util.PathSecurityUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class NuclearBindingConstraintAssemblerServiceImpl implements NuclearBindingConstraintAssemblerService {

    private static final String COEFFICIENT_HOURLY = "nucFR_modul_hourly";
    private static final String COEFFICIENT_DAILY = "nucFR_modul_daily";
    private static final String COEFFICIENT_MIN_WEEKLY = "nucFR_modul_min_weekly";
    private static final String COEFFICIENT_MAX_WEEKLY = "nucFR_modul_max_weekly";
    private static final String TS_MODULATION_SUBDIR = "TS_modulation";
    private static final String TS_HOURLY = "hourly";
    private static final String TS_DAILY = "daily";
    private static final String TS_MIN_WEEKLY = "min_weekly";
    private static final String TS_MAX_WEEKLY = "max_weekly";
    private static final String CONSTRAINT_HOURLY = "nuc_modulation_hourly";
    private static final String CONSTRAINT_DAILY = "nuc_modulation_daily";
    private static final String CONSTRAINT_MIN_WEEKLY = "nuc_modulation_min_weekly";
    private static final String CONSTRAINT_MAX_WEEKLY = "nuc_modulation_max_weekly";
    private static final String CONSTRAINT_GROUP_NAME = "scenarised";

    private static final String ERROR_ASSEMBLE_NUCLEAR_BINDING_CONSTRAINTS_FAILED = "Failed to assemble nuclear binding constraints for trajectory: {0}";
    private static final String ERROR_INVALID_NUCLEAR_TALON_PATH = "Invalid nuclear talon path: {0}";
    private static final String ERROR_ASSEMBLE_NUCLEAR_TALON_BINDING_CONSTRAINT_FAILED = "Failed to assemble nuclear talon binding constraint for trajectory: {0}";
    private static final String ERROR_DUPLICATE_NUCLEAR_MODULATION_COEFFICIENT = "Duplicate nuclear modulation coefficient found for trajectory ";
    private static final String ERROR_INVALID_NUCLEAR_TS_MODULATION_PATH = "Invalid nuclear TS modulation path: {0}";

    private static final String XLSX_SUFFIX = ".xlsx";
    private static final List<String> TALON_PREFIX_CANDIDATES = List.of(
            NuclearFilePrefixes.TALON_FILE_PREFIX,
            NuclearFilePrefixes.TALON_FILE_PREFIX.toLowerCase(Locale.ROOT)
    );

    private final NuclearModulationParameterRepository nuclearModulationParameterRepository;
    private final NasFileService nasFileService;
    private final AntaresDataManagerProperties properties;
    private final PathSecurityUtil pathSecurityUtil;

    private record ClusterNameGroups(List<String> standard, List<String> peak, List<String> yNucModulation) {}

    private record TsArrowFiles(String hourly, String daily, String minWeekly, String maxWeekly) {}

    @Override
    public NuclearBindingConstraintGenerationDTO assembleModulationBindingConstraints(StudyEntity studyEntity, TrajectoryEntity modulationTrajectory, List<String> frNuclearClusterNames) {
        Map<String, BigDecimal> coeffs = loadCoefficients(modulationTrajectory.getId());
        ClusterNameGroups clusterNames = buildClusterNames(frNuclearClusterNames);
        String horizonYear = extractHorizonYear(studyEntity.getHorizon());

        try {
            TsArrowFiles arrowFiles = convertTsFiles(modulationTrajectory.getFileName(), horizonYear);
            int nbColumns = countModulationTsColumns(modulationTrajectory.getFileName(), horizonYear);
            String group = CONSTRAINT_GROUP_NAME + nbColumns;

            List<NuclearConstraintItemDTO> constraints = buildConstraints(coeffs, arrowFiles);
            return new NuclearBindingConstraintGenerationDTO(
                    group,
                    nbColumns,
                    clusterNames.standard(),
                    clusterNames.peak(),
                    clusterNames.yNucModulation(),
                    constraints
            );
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .errorMessageArguments(List.of(modulationTrajectory.getFileName()))
                    .message(ERROR_ASSEMBLE_NUCLEAR_BINDING_CONSTRAINTS_FAILED)
                    .cause(e)
                    .build();
        }
    }

    @Override
    public NuclearTalonBindingConstraintGenerationDTO assembleTalonBindingConstraint(StudyEntity studyEntity, TrajectoryEntity talonTrajectory, List<String> frNuclearClusterNames) {
        List<String> standardClusters = buildStandardClusterNames(frNuclearClusterNames);
        String horizonYear = extractHorizonYear(studyEntity.getHorizon());

        try {
            Path relativePath = buildTalonRelativePath(talonTrajectory.getFileName());
            Path talonPath = resolveValidatedNasPath(relativePath, ERROR_INVALID_NUCLEAR_TALON_PATH);

            int nbColumns = nasFileService.countXlsxColumns(talonPath, horizonYear);
            String arrowFile = nasFileService.readAndSaveMatrixToNas(talonPath, properties.getNuclearTalonTsOutputDirectory(), horizonYear, false);
            String group = CONSTRAINT_GROUP_NAME + nbColumns;

            return new NuclearTalonBindingConstraintGenerationDTO(group, nbColumns, standardClusters, arrowFile);
        } catch (IOException e) {
            throw TechnicalException.builder()
                    .errorMessageArguments(List.of(talonTrajectory.getFileName()))
                    .message(ERROR_ASSEMBLE_NUCLEAR_TALON_BINDING_CONSTRAINT_FAILED)
                    .cause(e)
                    .build();
        }
    }

    private Map<String, BigDecimal> loadCoefficients(Integer trajectoryId) {
        return nuclearModulationParameterRepository.findByTrajectoryId(trajectoryId)
                .stream()
                .collect(Collectors.toMap(
                        NuclearModulationParameterEntity::getType,
                        NuclearModulationParameterEntity::getValue,
                        (a, b) -> {
                            throw TechnicalException.builder()
                                    .message(ERROR_DUPLICATE_NUCLEAR_MODULATION_COEFFICIENT + trajectoryId)
                                    .build();
                        }));
    }

    private ClusterNameGroups buildClusterNames(List<String> frNuclearClusterNames) {
        List<String> standard = new ArrayList<>();
        List<String> peak = new ArrayList<>();
        List<String> yNuc = new ArrayList<>();

        for (String name : frNuclearClusterNames) {
            String lower = NuclearClusterNames.normalize(name);
            if (NuclearClusterNames.isPeak(name)) {
                peak.add("fr_" + lower);
            } else {
                standard.add("fr_" + lower);
                yNuc.add("y_nuc_modulation_" + lower);
            }
        }

        return new ClusterNameGroups(standard, peak, yNuc);
    }

    private List<String> buildStandardClusterNames(List<String> frNuclearClusterNames) {
        return frNuclearClusterNames.stream()
                .filter(name -> !NuclearClusterNames.isPeak(name))
                .map(name -> "fr_" + NuclearClusterNames.normalize(name))
                .distinct()
                .toList();
    }

    private TsArrowFiles convertTsFiles(String trajectoryName, String horizonYear) throws IOException {
        String hourlyArrow = convertSingleTsFile(trajectoryName, TS_HOURLY, horizonYear);
        String dailyArrow = convertSingleTsFile(trajectoryName, TS_DAILY, horizonYear);
        String minWeeklyArrow = convertSingleTsFile(trajectoryName, TS_MIN_WEEKLY, horizonYear);
        String maxWeeklyArrow = convertSingleTsFile(trajectoryName, TS_MAX_WEEKLY, horizonYear);
        return new TsArrowFiles(hourlyArrow, dailyArrow, minWeeklyArrow, maxWeeklyArrow);
    }

    private String convertSingleTsFile(String trajectoryName, String tsType, String horizonYear) throws IOException {
        Path relativePath = buildTsRelativePath(trajectoryName, tsType);
        Path tsPath = resolveValidatedNasPath(relativePath, ERROR_INVALID_NUCLEAR_TS_MODULATION_PATH);
        return nasFileService.readAndSaveMatrixToNas(tsPath, properties.getNuclearModulationTsOutputDirectory(), horizonYear, false);
    }

    private Path buildTsRelativePath(String trajectoryName, String tsType) {
        return Path.of(properties.getNuclearModulationDirectory())
                .resolve(trajectoryName)
                .resolve(TS_MODULATION_SUBDIR)
                .resolve(trajectoryName + "_" + tsType + XLSX_SUFFIX);
    }

    private int countModulationTsColumns(String trajectoryName, String horizonYear) throws IOException {
        Path minWeeklyRelativePath = buildTsRelativePath(trajectoryName, TS_MIN_WEEKLY);
        Path minWeeklyPath = resolveValidatedNasPath(minWeeklyRelativePath, ERROR_INVALID_NUCLEAR_TS_MODULATION_PATH);
        return nasFileService.countXlsxColumns(minWeeklyPath, horizonYear);
    }

    private String extractHorizonYear(String horizon) {
        return horizon != null && horizon.contains("-") ? horizon.split("-")[1] : horizon;
    }

    private List<NuclearConstraintItemDTO> buildConstraints(Map<String, BigDecimal> coeffs, TsArrowFiles arrowFiles) {
        return List.of(
                new NuclearConstraintItemDTO(CONSTRAINT_HOURLY, TS_HOURLY, coeffs.getOrDefault(COEFFICIENT_HOURLY, BigDecimal.ONE), true,  arrowFiles.hourly()),
                new NuclearConstraintItemDTO(CONSTRAINT_DAILY, TS_DAILY,  coeffs.getOrDefault(COEFFICIENT_DAILY,  BigDecimal.ONE), false, arrowFiles.daily()),
                new NuclearConstraintItemDTO(CONSTRAINT_MIN_WEEKLY, TS_MIN_WEEKLY, coeffs.getOrDefault(COEFFICIENT_MIN_WEEKLY, BigDecimal.ONE), false, arrowFiles.minWeekly()),
                new NuclearConstraintItemDTO(CONSTRAINT_MAX_WEEKLY, TS_MAX_WEEKLY, coeffs.getOrDefault(COEFFICIENT_MAX_WEEKLY, BigDecimal.ONE), false, arrowFiles.maxWeekly())
        );
    }

    private Path buildTalonRelativePath(String storedFileName) throws IOException {
        Path talonDirectory = Path.of(properties.getNuclearTalonDirectory());
        for (String prefix : TALON_PREFIX_CANDIDATES) {
            Path candidate = talonDirectory.resolve(buildTalonFileName(prefix, storedFileName));
            if (Files.exists(resolveValidatedNasPath(candidate, ERROR_INVALID_NUCLEAR_TALON_PATH))) {
                return candidate;
            }
        }
        throw new IOException("Nuclear talon file not found for: " + storedFileName);
    }

    private String buildTalonFileName(String prefix, String storedFileName) {
        String prefixed = prefix + storedFileName;
        return prefixed.toLowerCase(Locale.ROOT).endsWith(XLSX_SUFFIX) ? prefixed : prefixed + XLSX_SUFFIX;
    }

    private Path resolveNasPath(Path relativePath) {
        return pathSecurityUtil.resolveSafePath(
                p -> Path.of(p.getNasDirectory(), p.getTrajectoryFilePath()),
                relativePath.toString()
        );
    }

    private Path resolveValidatedNasPath(Path relativePath, String invalidPathMessage) {
        try {
            return resolveNasPath(relativePath);
        } catch (BusinessException e) {
            throw TechnicalException.builder()
                    .errorMessageArguments(List.of(relativePath.toString()))
                    .message(invalidPathMessage)
                    .cause(e)
                    .build();
        }
    }
}