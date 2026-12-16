package com.rte_france.antares.datamanager_back.service.study.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rte_france.antares.datamanager_back.dto.NuclearSMRMixageDTO;
import com.rte_france.antares.datamanager_back.dto.ThermalClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.ThermalMEClusterGenerationDto;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaClusterKey;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
public class ThermalToJsonService {

    private static final String PROPERTIES = "properties";
    private static final String DATA = "data";
    private static final String MODULATION = "modulation";
    private static final String SERIES = "series";
    private static final String MATRIX_HASH = "matrix hash";

    public Map<String, Object> thermalsMapGenerator(Map<String, ThermalClusterGenerationDto> clusterProps) {
        return thermalsMapGenerator(clusterProps, Collections.emptyMap(), Collections.emptyMap());
    }

    /**
     * @param seriesOverrides     final "series" value per cluster key, overriding the placeholder when present
     * @param smrMixageOverrides  SMR only metadata (active unit count + seed) when present
     */
    public Map<String, Object> thermalsMapGenerator(Map<String, ThermalClusterGenerationDto> clusterProps,
            Map<String, String> seriesOverrides,
            Map<String, NuclearSMRMixageDTO> smrMixageOverrides) {
        if (clusterProps == null || clusterProps.isEmpty()) {
            log.info("thermalsMapGenerator: missing clusterProps");
            return Collections.emptyMap();
        }

        Map<String, Object> clusterMap = new LinkedHashMap<>();

        clusterProps.forEach((clusterName, dto) -> {

            Map<String, Object> propertiesMap = PROPERTIES_MAPPER.convertValue(dto, new TypeReference<>() {
            });
            if (dto.getEfficiency() != null) {
                propertiesMap.put("efficiency", BigDecimal.valueOf(dto.getEfficiency())
                        .setScale(2, RoundingMode.HALF_UP).doubleValue());
            }

            Map<String, Object> dataMap = DATA_MAPPER.convertValue(dto, new TypeReference<>() {
            });


            Map<String, Object> clusterData = new LinkedHashMap<>();
            clusterData.put(PROPERTIES, propertiesMap);
            clusterData.put(SERIES, seriesOverrides.getOrDefault(clusterName, MATRIX_HASH));
            clusterData.put(DATA, dataMap);
            clusterData.put(MODULATION, dto.getParamModulationTsList());

            NuclearSMRMixageDTO mixage = smrMixageOverrides.get(clusterName);
            if (mixage != null) {
                clusterData.put("smr_mixage", Map.of("unit_count", mixage.unitCount(), "seed", mixage.seed()));
            }

            clusterMap.put(clusterName, clusterData);
            log.info("Ajout thermal cluster {} avec {} propriétés", clusterName, propertiesMap.size());
        });

        log.info("thermalsMapGenerator: {} clusters générés", clusterMap.size());
        return clusterMap;
    }

    private static final ObjectMapper PROPERTIES_MAPPER = new ObjectMapper()
            .setConfig(new ObjectMapper().getSerializationConfig().withView(ThermalClusterGenerationDto.ThermalClusterViews.Properties.class));

    private static final ObjectMapper DATA_MAPPER = new ObjectMapper()
            .setConfig(new ObjectMapper().getSerializationConfig().withView(ThermalClusterGenerationDto.ThermalClusterViews.Data.class));

    private static final ObjectMapper PROPERTIES_MAPPER_ME = new ObjectMapper()
            .setConfig(new ObjectMapper().getSerializationConfig().withView(ThermalMEClusterGenerationDto.ThermalClusterViews.Properties.class));

    private static final ObjectMapper DATA_MAPPER_ME = new ObjectMapper()
            .setConfig(new ObjectMapper().getSerializationConfig().withView(ThermalMEClusterGenerationDto.ThermalClusterViews.Modulation.class));

    // ex: v_me_h2_long_euest : [v_me_h2_long_euest_import_canalisation]
    public Map<String, Object> thermalsMeMapGenerator(String areaName, Map<AreaClusterKey, ThermalMEClusterGenerationDto> clusterProps) {
        if (clusterProps == null || clusterProps.isEmpty() || AreaNaming.trimName(areaName) == null) {
            log.info("thermalsMeMapGenerator: missing clusterProps for area ={}", areaName);
            return Collections.emptyMap();
        }

        Map<String, Object> thermalMeClusterName = new LinkedHashMap<>();

        AreaKey area = AreaKey.of(areaName);
        clusterProps.entrySet().stream()
                .filter(e -> e.getKey().area().equals(area))
                .forEach(e -> {
                    ThermalMEClusterGenerationDto dto = e.getValue();
                    String clusterName = AreaNaming.clusterName(areaName, dto.getName());

                    Map<String, Object> propertiesMap = PROPERTIES_MAPPER_ME.convertValue(dto, new TypeReference<>() {});
                    Map<String, Object> dataMap = DATA_MAPPER_ME.convertValue(dto, new TypeReference<>() {
                    });

                    Map<String, Object> clusterData = new LinkedHashMap<>();
                    clusterData.put(PROPERTIES, propertiesMap);
                    clusterData.put(MODULATION, dataMap);
                    clusterData.put(SERIES, dto.getTsList());

                    thermalMeClusterName.put(clusterName, clusterData);
                    log.info("Thermal ME cluster added {} for area {} (enabled={})", clusterName, areaName, dto.getEnabled());
                });

        log.info("thermalsMeMapGenerator: {} clusters Thermal ME added for area {}", thermalMeClusterName.size(), areaName);
        return thermalMeClusterName;
    }
}
