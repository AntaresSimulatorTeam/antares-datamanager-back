package com.rte_france.antares.datamanager_back.validation;

import com.rte_france.antares.datamanager_back.exception.AntaresErrorCode;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.rte_france.antares.datamanager_back.util.TrajectoryPrefixes.*;

@Component
public class TrajectoryValidator {
    private static final String ERROR_TRAJECTORY_NAME_MAX_LENGTH_EXCLUDING_PREFIX = "Trajectory name cannot exceed {0} characters excluding its prefix{1}";
    private static final String ERROR_TRAJECTORY_NAME_CANNOT_BE_ONLY_SPACES = "The name of the trajectory cannot contain only spaces";

    public static final int DEFAULT_MAX_LENGTH = 60;

    private static final Pattern TRAJECTORY_PREFIX = Pattern.compile(
            "^(?:" + Stream.of(AREAS_PREFIX, DSR_PREFIX, DSR_CAPACITY_PREFIX, LINKS_PREFIX,
                            MISC_CAPACITY_PREFIX, RES_CAPACITY_PREFIX, RES_TECHNOLOGY_DISTRIBUTION_PREFIX,
                            RES_ZONAL_DISTRIBUTION_PREFIX, SETTINGS_PREFIX, SCENARIO_BUILDER_PREFIX,
                            GEOGRAPHIC_TRIMMING_PREFIX, THEMATIC_TRIMMING_PREFIX,
                            NUCLEAR_TALON_PREFIX, NUCLEAR_EPR_PREFIX, NUCLEAR_SMR_PREFIX,
                            NUCLEAR_TALON_EPR_PREFIX, NUCLEAR_TALON_SMR_PREFIX,
                            THERMAL_CAPACITY_PREFIX, THERMAL_COMMON_PREFIX, THERMAL_SPECIFIC_PREFIX,
                            THERMAL_ECONOMIC_COST_PREFIX, THERMAL_ECONOMIC_PREFIX)
                    .map(Pattern::quote)
                    .collect(Collectors.joining("|"))
                    + "|" + Pattern.quote(STS_PREFIX) + "[^_]+_)",
            Pattern.CASE_INSENSITIVE);

    public void validate(String trajectoryName, int maxLength) {
        validateTrajectoryName(trajectoryName, maxLength);
    }

    public static void validateTrajectoryName(String trajectoryName, int maxLength) {
        if (trajectoryName == null) {
            return;
        }

        Matcher prefixMatcher = TRAJECTORY_PREFIX.matcher(trajectoryName);
        String matchedPrefix = prefixMatcher.find() ? trajectoryName.substring(0, prefixMatcher.end()) : null;
        String nameWithoutPrefix = matchedPrefix == null
                ? trajectoryName
                : trajectoryName.substring(matchedPrefix.length());

        if (nameWithoutPrefix.length() > maxLength) {
            throw BusinessException.builder()
                    .antaresErrorCode(AntaresErrorCode.INVALID_TRAJECTORY_NAME)
                    .errorMessageArguments(List.of(Integer.toString(maxLength), (matchedPrefix == null ? "" : " '" + matchedPrefix + "'")))
                    .message(ERROR_TRAJECTORY_NAME_MAX_LENGTH_EXCLUDING_PREFIX)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }

        if (nameWithoutPrefix.trim().isEmpty()) {
            throw BusinessException.builder()
                    .antaresErrorCode(AntaresErrorCode.INVALID_TRAJECTORY_NAME)
                    .message(ERROR_TRAJECTORY_NAME_CANNOT_BE_ONLY_SPACES)
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }
}
