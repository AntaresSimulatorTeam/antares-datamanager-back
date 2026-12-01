package com.rte_france.antares.datamanager_back.service.study.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rte_france.antares.datamanager_back.dto.StsGenerationDTO;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaClusterKey;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class StsToJsonService {

    private static final String PROPERTIES = "properties";
    private static final String SERIES_TS = "series";
    private static final String CONSTRAINT_PARAMETERS = "constraintParameters";
    private static final String CONSTRAINTS_SERIES_LIST = "stsConstraintsSeriesList";


    public Map<String, Object> stsMapGenerator(String areaName, Map<AreaClusterKey, StsGenerationDTO> stsClusterProps) {
        return generateStsMap(areaName, stsClusterProps, false);
    }

    // New method specifically for STS_ME
    public Map<String, Object> stsMeMapGenerator(String areaName, Map<AreaClusterKey, StsGenerationDTO> stsClusterProps) {
        return generateStsMap(areaName, stsClusterProps, true);
    }
    public Map<String, Object> generateStsMap(String areaName, Map<AreaClusterKey, StsGenerationDTO> stsClusterProps, boolean isMe) {
        if (stsClusterProps == null || stsClusterProps.isEmpty() || AreaNaming.trimName(areaName) == null) {
            log.info("stsMapGenerator: missing stsClusterProps for area ={}", areaName);
            return Collections.emptyMap();
        }

        Map<String, Object> stsClusterName = new LinkedHashMap<>();

        AreaKey area = AreaKey.of(areaName);
        stsClusterProps.entrySet().stream()
                .filter(e -> e.getKey().area().equals(area))
                .forEach(e -> {
                    StsGenerationDTO dto = e.getValue();
                    String clusterName = AreaNaming.clusterName(areaName, dto.getName());

                    Map<String, Object> propertiesMap = PROPERTIES_MAPPER.convertValue(dto, new TypeReference<>() {});
                    Map<String, Object> constraintsMap = buildConstraintsMap(dto);

                    Map<String, Object> clusterData = new LinkedHashMap<>();
                    clusterData.put(PROPERTIES, propertiesMap);

                    if (isMe) {
                        clusterData.put(SERIES_TS, dto.getStsTsList() != null ? dto.getStsTsList() : Collections.emptyList());
                    } else {
                        Map<String, Object> seriesMap = SERIES_MAPPER.convertValue(dto, new TypeReference<>() {});
                        clusterData.put(SERIES_TS, seriesMap);
                    }

                    clusterData.putAll(constraintsMap);

                    stsClusterName.put(clusterName, clusterData);
                    log.info("STS cluster added {} for area {} (enabled={})", clusterName, areaName, dto.getEnabled());
                });

        log.info("stsMapGenerator: {} clusters STS added for area {}", stsClusterName.size(), areaName);
        return stsClusterName;
    }

    private Map<String, Object> buildConstraintsMap(StsGenerationDTO dto)

    {
        Map<String, Object> constraintsMap = new LinkedHashMap<>();

        Map<String, Object> rawConstraints = CONSTRAINTS_MAPPER.convertValue(dto, new TypeReference<>() {});

        Object parameters = rawConstraints.get(CONSTRAINT_PARAMETERS);
        if (parameters instanceof Map<?, ?> map && !map.isEmpty()) {
            constraintsMap.put(CONSTRAINT_PARAMETERS, parameters);
        }

        Object seriesList = rawConstraints.get(CONSTRAINTS_SERIES_LIST);
        if (seriesList instanceof List<?> list && !list.isEmpty()) {
            constraintsMap.put(CONSTRAINTS_SERIES_LIST, seriesList);
        }

        return constraintsMap;
    }

    private static final ObjectMapper PROPERTIES_MAPPER = new ObjectMapper()
            .setConfig(new ObjectMapper().getSerializationConfig()
                    .without(MapperFeature.DEFAULT_VIEW_INCLUSION)
                    .withView(StsGenerationDTO.StsClustersViews.Properties.class));

    private static final ObjectMapper SERIES_MAPPER = new ObjectMapper()
            .setConfig(new ObjectMapper().getSerializationConfig()
                    .without(MapperFeature.DEFAULT_VIEW_INCLUSION)
                    .withView(StsGenerationDTO.StsClustersViews.Series.class));

    private static final ObjectMapper CONSTRAINTS_MAPPER = new ObjectMapper()
            .setConfig(new ObjectMapper().getSerializationConfig().withView(StsGenerationDTO.StsClustersViews.Constraints.class));
}
