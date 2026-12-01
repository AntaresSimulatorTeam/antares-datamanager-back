package com.rte_france.antares.datamanager_back.util;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * How areas are named and compared.
 * <p>
 * An area name stays as written in the AREA file and is only used for display.
 * To compare or look up areas, use the keys below: they ignore case and outer spaces.
 * Only {@link StudyAreas} turns a key back into a name.
 * <p>
 * Backend only: an exception thrown here is a bug. Keep this class free of services, entities and DTOs.
 */
public final class AreaNaming {

    public static final String OTHERS = "OTHERS";

    private AreaNaming() {
    }

    /**
     * Checks if an area name is OTHERS, ignoring case and outer spaces.
     *
     * @param areaName the area name, can be null
     * @return true if the name is OTHERS, false otherwise (also false for null)
     */
    public static boolean isOthers(String areaName) {
        return areaName != null && OTHERS.equalsIgnoreCase(areaName.trim());
    }

    /**
     * Trims an area name for imports
     *
     * @param raw the raw name, can be null
     * @return the name without outer spaces, or null if it is null or blank
     */
    public static String trimName(String raw) {
        return raw == null || raw.isBlank() ? null : raw.trim();
    }

    /**
     * Checks if two names are the same area, ignoring case and outer spaces.
     *
     * @param first  an area name, can be null
     * @param second another area name, can be null
     * @return true if both name the same area; false if one of them is null or blank
     */
    public static boolean sameArea(String first, String second) {
        return trimName(first) != null && trimName(second) != null && AreaKey.of(first).equals(AreaKey.of(second));
    }

    /**
     * Checks if a list of names contains an area, ignoring case and outer spaces.
     *
     * @param names the area names; null or blank names never match
     * @param name  the area name to find, can be null
     * @return true if one of the names is the same area; false if the name is null or blank
     */
    public static boolean containsArea(Collection<String> names, String name) {
        return names.stream().anyMatch(candidate -> sameArea(candidate, name));
    }

    /**
     * Builds the keys of area names, skipping null and blank names.
     *
     * @param names the area names, in any case
     * @return a new modifiable set with the keys of the names that are not null or blank
     */
    public static Set<AreaKey> toAreaKeys(Collection<String> names) {
        return names.stream()
                .filter(name -> trimName(name) != null)
                .map(AreaKey::of)
                .collect(Collectors.toCollection(HashSet::new));
    }

    /**
     * Checks if a set of area keys has an area.
     *
     * @param keys the area keys
     * @param name the area name, can be null
     * @return true if the set has the key of this name; false if the name is null or blank
     */
    public static boolean hasArea(Set<AreaKey> keys, String name) {
        return trimName(name) != null && keys.contains(AreaKey.of(name));
    }

    /**
     * Lists the names that are not in a set of area keys, to report them in an error.
     *
     * @param names the area names to check, as written; a null or blank name is reported as missing
     * @param keys  the keys of the known areas
     * @return the missing names as written, without duplicates, in their first order
     */
    public static List<String> missingAreas(Collection<String> names, Set<AreaKey> keys) {
        return names.stream()
                .filter(name -> !hasArea(keys, name))
                .distinct()
                .toList();
    }

    /**
     * Gives the cluster name as should be shown in AW: area name + "_" + suffix.
     *
     * @param areaName the area name, as written in the AREA file
     * @param suffix   the cluster name given by the input data, kept as is
     * @return the cluster name, for example {@code DEkf_gas}
     */
    public static String clusterName(String areaName, String suffix) {
        return areaName + "_" + suffix;
    }

    /**
     * Gives the area part of a key built as a string, for example {@code "AREA/group/cluster"}.
     *
     * @param areaName the area name, in any case, can be null
     * @return the value of the area key, or an empty string if the name is null or blank
     */
    public static String keyPart(String areaName) {
        return trimName(areaName) == null ? "" : AreaKey.of(areaName).value();
    }

    /**
     * Gives the key of a cluster name as shown in AW ({@code area_suffix}), to match it with a file column.
     *
     * @param clusterName the cluster name, in any case
     * @return the name trimmed and in lowercase
     * @throws NullPointerException if the name is null
     */
    public static String clusterNameKey(String clusterName) {
        return clusterName.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Gives the area as written in input file names, for example {@code load_<area>_2030-2031.txt}.
     *
     * @param areaName the area name, in any case
     * @return the name trimmed and in lowercase
     * @throws NullPointerException if the name is null
     */
    public static String fileToken(String areaName) {
        return areaName.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Trims and uppercases a name.
     *
     * @param raw the name to normalize
     * @return the trimmed, uppercase name
     * @throws IllegalArgumentException if the name is null or blank
     */
    private static String normalize(String raw) {
        String name = trimName(raw);
        if (name == null) {
            throw new IllegalArgumentException("Name must not be null or blank");
        }
        return name.toUpperCase(Locale.ROOT);
    }

    /**
     * Key of an area. Ignores case and outer spaces.
     *
     * @param value the normalized area name (trimmed, uppercase)
     */
    public record AreaKey(String value) {

        public AreaKey {
            value = normalize(value);
        }

        /**
         * Builds the key of an area.
         *
         * @param name the area name, in any case
         * @return the key of the area
         * @throws IllegalArgumentException if the name is null or blank
         */
        public static AreaKey of(String name) {
            return new AreaKey(name);
        }

        // Used for debugging
        @Override
        public String toString() {
            return "AreaKey[" + value + "]";
        }
    }

    /**
     * Key of a cluster in an area. Ignores case (follows AW standard)
     * Use it instead of "AREA_cluster" strings, so area X never picks up the clusters of area X_Y.
     *
     * @param area    the key of the area
     * @param cluster the normalized cluster name (trimmed, uppercase)
     */
    public record AreaClusterKey(AreaKey area, String cluster) {

        public AreaClusterKey {
            Objects.requireNonNull(area, "area");
            cluster = normalize(cluster);
        }

        /**
         * Builds the key of a cluster in an area.
         *
         * @param areaName    the area name, in any case
         * @param clusterName the cluster name, in any case
         * @return the key of the cluster
         * @throws IllegalArgumentException if a name is null or blank
         */
        public static AreaClusterKey of(String areaName, String clusterName) {
            return new AreaClusterKey(AreaKey.of(areaName), clusterName);
        }

        @Override
        public String toString() {
            return "AreaClusterKey[" + area.value() + ", " + cluster + "]";
        }
    }

    /**
     * The areas of one study. Gives the name of an area from its key.
     * Rejects two names that differ only by case, because AW can't create both.
     */
    public static final class StudyAreas {

        private final Map<AreaKey, String> displayNameByKey;

        private StudyAreas(Map<AreaKey, String> displayNameByKey) {
            this.displayNameByKey = displayNameByKey;
        }

        /**
         * Builds the areas of a study from their names.
         *
         * @param displayNames the area names, as written in the AREA file
         * @return the areas of the study
         * @throws IllegalArgumentException if a name is null or blank, or if two names differ only by case
         */
        public static StudyAreas of(Collection<String> displayNames) {
            Map<AreaKey, String> byKey = new LinkedHashMap<>();
            for (String raw : displayNames) {
                String name = trimName(raw);
                String existing = byKey.putIfAbsent(AreaKey.of(name), name);
                if (existing != null && !existing.equals(name)) {
                    throw new IllegalArgumentException("Areas " + existing + " and " + name + " are the same area in different cases. An area name must be written the same way everywhere.");
                }
            }
            return new StudyAreas(Collections.unmodifiableMap(byKey));
        }

        /**
         * Checks if the study has an area.
         *
         * @param key the key of the area
         * @return true if the study has this area
         */
        public boolean contains(AreaKey key) {
            return displayNameByKey.containsKey(key);
        }

        /**
         * Gives the name of an area, as written in the AREA file.
         *
         * @param key the key of the area
         * @return the area name
         * @throws IllegalArgumentException if the study does not have this area
         */
        public String displayName(AreaKey key) {
            String name = displayNameByKey.get(key);
            if (name == null) {
                throw new IllegalArgumentException("Unknown area " + key);
            }
            return name;
        }

        /**
         * Gives the cluster name shown in AW: area name + "_" + suffix.
         *
         * @param key    the key of the area
         * @param suffix the cluster name given by the input data, kept as is
         * @return the cluster name, for example {@code DEkf_gas}
         * @throws IllegalArgumentException if the suffix is null or blank, or if the study does not have this area
         */
        public String clusterDisplayName(AreaKey key, String suffix) {
            if (suffix == null || suffix.isBlank()) {
                throw new IllegalArgumentException("Cluster suffix must not be null or blank");
            }
            return clusterName(displayName(key), suffix);
        }
    }
}
