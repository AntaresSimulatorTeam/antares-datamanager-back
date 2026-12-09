package com.rte_france.antares.datamanager_back.service.res.impl;

import com.rte_france.antares.datamanager_back.repository.model.ResClusterCapacityEntity;
import com.rte_france.antares.datamanager_back.repository.model.ResGroupEnum;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Utils and business constants for RES.
 */
final class ResDomainRules {

    static final String FR_AREA = "FR";

    // Areas that need zonal naming (FR01, FR02, ..). Only FR for now.
    static final Set<String> ZONAL_AREAS = Set.of(FR_AREA);

    // filesystem rules
    static final String IGNORED_DIR_OLD = "old";
    static final String LOCK_FILE_PREFIX = ".~lock.";
    static final Set<String> SUPPORTED_TRAJECTORY_EXTENSIONS = Set.of(".csv", ".txt", ".xlsx");

    private ResDomainRules() {}

    // True if the area is split into numbered zones (FR gives FR01, FR02, ...)
    static boolean isZonalArea(String area) {
        return AreaNaming.containsArea(ZONAL_AREAS, area);
    }

    // A cluster with IP capacity = 0 or techno distribution = 0% is not required to have TS
    static boolean isSeriesExpected(Number capacityOrShare) {
        return capacityOrShare == null || capacityOrShare.doubleValue() > 0d;
    }

    // An IP trajectory imported for one technology ("FR > solar_pv")
    static boolean isTechnologyTrajectory(TrajectoryEntity trajectory) {
        return trajectory.getTechnology() != null && !trajectory.getTechnology().isBlank();
    }

    /**
     * Merges IP capacities with priorities
     * 1. a techno trajectory replaces
     * 2. the area trajectory
     *
     * @param areaOnly       capacities of IP trajectories without technology, by area
     * @param technoSpecific capacities of IP trajectories with a technology, by area
     * @return the capacities kept, by area
     */
    static Map<AreaKey, List<ResClusterCapacityEntity>> mergeCapacities(
            Map<AreaKey, List<ResClusterCapacityEntity>> areaOnly,
            Map<AreaKey, List<ResClusterCapacityEntity>> technoSpecific
    ) {
        if (technoSpecific.isEmpty()) return areaOnly;
        if (areaOnly.isEmpty()) return technoSpecific;

        var merged = new LinkedHashMap<>(technoSpecific);

        areaOnly.forEach((area, areaEntities) -> {
            if (!merged.containsKey(area)) {
                merged.put(area, areaEntities);
            } else {
                var technoGroups = merged.get(area).stream()
                        .map(e -> groupKey(e.getGroupe()))
                        .collect(Collectors.toSet());

                var combined = new ArrayList<>(merged.get(area));
                areaEntities.stream()
                        .filter(e -> !technoGroups.contains(groupKey(e.getGroupe())))
                        .forEach(combined::add);
                merged.put(area, combined);
            }
        });

        return merged;
    }

    /**
     * Key to compare two RES groups ("Wind Onshore" and "wind_onshore" are the same group).
     *
     * @param group the group name; null gives an empty key
     * @return the normalized group, or the lower-case name if the group is unknown
     */
    static String groupKey(String group) {
        return ResGroupEnum.findNormalized(group)
                .orElseGet(() -> group == null ? "" : group.trim().toLowerCase(Locale.ROOT));
    }

    static String extractBaseArea(String token) {
        int i = token.length() - 1;

        while (i >= 0 && Character.isDigit(token.charAt(i))) {
            i--;
        }

        return token.substring(0, i + 1).toUpperCase(Locale.ROOT);
    }

    static boolean containsMalformedZonalToken(String fileName) {
        int extIndex = fileName.lastIndexOf('.');
        String nameWithoutExt = extIndex > 0 ? fileName.substring(0, extIndex) : fileName;
        String[] tokens = nameWithoutExt.split("_");

        for (String token : tokens) {
            if (token.isBlank()) continue;
            String normalizedToken = token.toUpperCase(Locale.ROOT);
            String baseArea = extractBaseArea(normalizedToken);

            if (isZonalArea(baseArea) && normalizedToken.equals(baseArea)) {
                return true;
            }
        }
        return false;
    }

    static boolean isBaselineTrajectoryFile(Path path, BasicFileAttributes attrs) {
        if (!attrs.isRegularFile()) {
            return false;
        }

        // exclude ignored directories
        for (int i = 0; i < path.getNameCount(); i++) {
            if (IGNORED_DIR_OLD.equalsIgnoreCase(path.getName(i).toString())) {
                return false;
            }
        }

        String lowerName = path.getFileName().toString().toLowerCase(Locale.ROOT);

        if (lowerName.startsWith(LOCK_FILE_PREFIX)) {
            return false;
        }

        return SUPPORTED_TRAJECTORY_EXTENSIONS.stream().anyMatch(lowerName::endsWith);
    }
}