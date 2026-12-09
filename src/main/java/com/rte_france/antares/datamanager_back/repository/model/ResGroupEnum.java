package com.rte_france.antares.datamanager_back.repository.model;

import java.util.Locale;
import java.util.Optional;

public enum ResGroupEnum {

    WIND_ONSHORE("wind_onshore"),
    WIND_OFFSHORE("wind_offshore"),
    SOLAR_PV("solar_pv"),
    SOLAR_THERMO("solar_thermo");

    private final String value;

    ResGroupEnum(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static String normalizeForGenerator(String group) {
        if (group == null || group.isBlank()) {
            throw new IllegalArgumentException("RES group is missing");
        }
        return findNormalized(group)
                .orElseThrow(() -> new IllegalArgumentException("Unsupported RES group: " + group));
    }

    /**
     * Finds the RES group from a name: ("Wind Onshore", "wind-onshore", "windonshore").
     *
     * @param group the group name; null or blank gives an empty result
     * @return the normalized group value, or empty if the name is not a known RES group
     */
    public static Optional<String> findNormalized(String group) {
        if (group == null || group.isBlank()) {
            return Optional.empty();
        }
        String normalized = group.trim().toLowerCase(Locale.ROOT)
                .replace('-', '_')
                .replaceAll("\\s+", "_");
        String compact = normalized.replace("_", "");

        for (ResGroupEnum resGroup : values()) {
            if (resGroup.value.equals(normalized)
                    || resGroup.value.replace("_", "").equals(compact)) {
                return Optional.of(resGroup.value);
            }
        }
        return Optional.empty();
    }
}

