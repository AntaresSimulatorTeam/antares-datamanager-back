package com.rte_france.antares.datamanager_back.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rte_france.antares.datamanager_back.dto.StsConstraintParameterDTO;
import com.rte_france.antares.datamanager_back.dto.StsGenerationDTO;
import com.rte_france.antares.datamanager_back.service.study.impl.StsToJsonService;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaClusterKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class StsToJsonServiceTest {

    private StsToJsonService stsToJsonService;

    @BeforeEach
    void setUp() {
        stsToJsonService = new StsToJsonService();
    }

    @Test
    void stsMapGenerator_ShouldReturnEmptyMapWhenInputIsNull() {
        Map<String, Object> result = stsToJsonService.stsMapGenerator("FR", null);
        assertTrue(result.isEmpty());
    }

    @Test
    void stsMapGenerator_ShouldReturnEmptyMapWhenInputIsEmpty() {
        Map<String, Object> result = stsToJsonService.stsMapGenerator("FR", Collections.emptyMap());
        assertTrue(result.isEmpty());
    }

    @Test
    void stsMapGenerator_ShouldFilterClustersByAreaPrefix() {
        StsGenerationDTO dto = StsGenerationDTO.builder().enabled(true).injection(100).build();
        Map<AreaClusterKey, StsGenerationDTO> input = Map.of(
                AreaClusterKey.of("FR", "ev_FR"), dto.toBuilder().name("ev_FR").build(),
                AreaClusterKey.of("BE", "bat"), StsGenerationDTO.builder().name("bat").enabled(false).build()
        );

        Map<String, Object> result = stsToJsonService.stsMapGenerator("FR", input);

        assertEquals(1, result.size());
        assertTrue(result.containsKey("FR_ev_FR"));
        assertFalse(result.containsKey("BE_bat"));
    }

    @Test
    void stsMapGenerator_ShouldIncludePropertiesAndSeries() {
        StsGenerationDTO dto = StsGenerationDTO.builder()
                .enabled(true)
                .groupe("EV")
                .injection(2127)
                .withdrawal(425.0)
                .storage(18052.0)
                .efficiencyInjection(0.95)
                .efficiencyWithdrawal(0.95)
                .initialLevel(0.5)
                .initialLevelOptim(false)
                .stsTsList(List.of("inflows.xlsx.abc.arrow", "lower_curve.xlsx.def.arrow"))
                .stsConstraintsSeriesList(List.of("daily_min.csv.abc.arrow"))
                .constraintParameters(Map.of("daily_min", StsConstraintParameterDTO.builder().variable("injection").build()))
                .build();

        Map<String, Object> result = stsToJsonService.stsMapGenerator("FR", Map.of(AreaClusterKey.of("FR", "ev_FR"), dto.toBuilder().name("ev_FR").build()));

        Map<String, Object> cluster = asMap(result.get("FR_ev_FR"));
        assertNotNull(cluster.get("properties"));
        assertNotNull(cluster.get("series"));

        Map<String, Object> properties = asMap(cluster.get("properties"));
        assertEquals(true, properties.get("enabled"));
        assertEquals("EV", properties.get("group"));
        assertEquals(2127, properties.get("injection_nominal_capacity"));
        assertEquals(425.0, properties.get("withdrawal_nominal_capacity"));
        assertEquals(18052.0, properties.get("reservoir_capacity"));
        assertEquals(0.95, properties.get("efficiency"));
        assertEquals(0.95, properties.get("efficiency_withdrawal"));
        assertEquals(0.5, properties.get("initial_level"));
        assertEquals(false, properties.get("initial_level_optim"));
        assertNull(properties.get("stsConstraintsSeriesList"));
        assertNull(properties.get("constraintParameters"));

        Map<String, Object> constraintParameters = asMap(cluster.get("constraintParameters"));
        assertNotNull(constraintParameters);
        Map<String, Object> dailyMin = asMap(constraintParameters.get("daily_min"));
        assertEquals("injection", dailyMin.get("variable"));

        assertEquals(List.of("daily_min.csv.abc.arrow"), cluster.get("stsConstraintsSeriesList"));
        assertNull(cluster.get("constraints"));

        Map<String, Object> series = asMap(cluster.get("series"));
        assertEquals(List.of("inflows.xlsx.abc.arrow", "lower_curve.xlsx.def.arrow"), series.get("series"));
    }

    @Test
    void stsMapGenerator_ShouldOmitConstraintsKey() {
        StsGenerationDTO dto = StsGenerationDTO.builder()
                .enabled(true)
                .injection(100)
                .build();

        Map<String, Object> result = stsToJsonService.stsMapGenerator("FR", Map.of(AreaClusterKey.of("FR", "S1"), dto.toBuilder().name("S1").build()));

        Map<String, Object> cluster = asMap(result.get("FR_S1"));
        assertFalse(cluster.containsKey("constraints"));
    }

    @Test
    void stsMapGenerator_ConstraintsAreDirectSiblingsOfProperties_WithNoDataWrapping() {
        StsConstraintParameterDTO param = StsConstraintParameterDTO.builder()
                .variable("injection")
                .operator("greater")
                .enabled("true")
                .hours(List.of(IntStream.rangeClosed(1, 24).boxed().toList()))
                .build();

        StsGenerationDTO dto = StsGenerationDTO.builder()
                .enabled(true)
                .groupe("EV")
                .injection(2156)
                .withdrawal(320.0)
                .storage(1569.0)
                .efficiencyInjection(0.89)
                .efficiencyWithdrawal(0.7)
                .initialLevel(0.5)
                .initialLevelOptim(false)
                .stsConstraintsSeriesList(List.of("series1", "series2", "series3"))
                .constraintParameters(Map.of("param1", param))
                .build();

        Map<String, Object> result = stsToJsonService.stsMapGenerator("FR", Map.of(AreaClusterKey.of("FR", "EV_FR"), dto.toBuilder().name("EV_FR").build()));

        Map<String, Object> cluster = asMap(result.get("FR_EV_FR"));

        // constraintParameters and stsConstraintsSeriesList must be direct siblings of properties — no "constraints" wrapper
        assertFalse(cluster.containsKey("constraints"), "must not have a 'constraints' wrapper key");
        assertTrue(cluster.containsKey("constraintParameters"), "constraintParameters must be at cluster level");
        assertTrue(cluster.containsKey("stsConstraintsSeriesList"), "stsConstraintsSeriesList must be at cluster level");

        // constraintParameters param object must not be wrapped in {"data": ...}
        Map<String, Object> constraintParameters = asMap(cluster.get("constraintParameters"));
        Map<String, Object> param1 = asMap(constraintParameters.get("param1"));
        assertNotNull(param1, "param1 must exist");
        assertFalse(param1.containsKey("data"), "param must not be wrapped in a 'data' key");
        assertEquals("injection", param1.get("variable"));
        assertEquals("greater", param1.get("operator"));

        // stsConstraintsSeriesList: plain list, not under "constraints_series"
        assertEquals(List.of("series1", "series2", "series3"), cluster.get("stsConstraintsSeriesList"));
        assertNull(cluster.get("constraints_series"), "old key 'constraints_series' must not appear");
    }

    @Test
    void stsMapGenerator_MatchesTargetJsonStructure() throws JsonProcessingException {
        // Given
        StsConstraintParameterDTO dailyMinV2G = StsConstraintParameterDTO.builder()
                .variable("injection")
                .operator("greater")
                .enabled("true")
                .hours(List.of(
                        IntStream.rangeClosed(1, 24).boxed().toList(),
                        IntStream.rangeClosed(25, 48).boxed().toList()
                ))
                .build();

        StsConstraintParameterDTO v2gLimit = StsConstraintParameterDTO.builder()
                .variable("withdrawal")
                .operator("less")
                .enabled("true")
                .hours(List.of(IntStream.rangeClosed(1, 8).boxed().toList()))
                .build();

        StsGenerationDTO dto = StsGenerationDTO.builder()
                .enabled(true)
                .groupe("EV")
                .injection(2127)
                .withdrawal(425.0)
                .storage(18052.0)
                .efficiencyInjection(0.95)
                .efficiencyWithdrawal(0.95)
                .initialLevel(0.5)
                .initialLevelOptim(false)
                .allowOverflow(true)
                .stsTsList(List.of(
                        "inflows.xlsx.ee6bc9e2-5e4e-4ddb-9bd9-e139f1494465.arrow",
                        "lower_curve.xlsx.97d9f8f0-a5d9-48ff-a5a4-663cd5fb1be6.arrow",
                        "Pmax_injection.xlsx.196da505-c346-4f51-a185-2b4db5b3e205.arrow",
                        "Pmax_soutirage.xlsx.68331b9a-3ed1-4a0a-b309-05395385867f.arrow",
                        "upper_curve.xlsx.d93e504a-078d-41ea-af50-a78c3996f9c0.arrow"
                ))
                .stsConstraintsSeriesList(List.of(
                        "daily_min_v2g_fr.csv.f4570c6b-a06c-4938-a82a-e3135549f7de.arrow",
                        "v2g_limit_fr.csv.720c8bbc-eb20-40a4-9dd8-08ea54db519c.arrow"
                ))
                .constraintParameters(new LinkedHashMap<>(Map.of(
                        "daily_min_v2g_fr", dailyMinV2G,
                        "v2g_limit_fr", v2gLimit
                )))
                .build();

        // When
        Map<String, Object> result = stsToJsonService.stsMapGenerator("FR", Map.of(AreaClusterKey.of("FR", "ev_FR"), dto.toBuilder().name("ev_FR").build()));

        // Then
        ObjectMapper mapper = new ObjectMapper();
        String jsonResult = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(result);

        // Target JSON structure based on requirements
        String expectedJson = """
                {
                  "FR_ev_FR" : {
                    "properties" : {
                      "enabled" : true,
                      "group" : "EV",
                      "injection_nominal_capacity" : 2127,
                      "withdrawal_nominal_capacity" : 425.0,
                      "reservoir_capacity" : 18052.0,
                      "efficiency" : 0.95,
                      "efficiency_withdrawal" : 0.95,
                      "initial_level" : 0.5,
                      "initial_level_optim" : false,
                      "allow_overflow" : true
                    },
                    "series" : {
                      "series" : [ "inflows.xlsx.ee6bc9e2-5e4e-4ddb-9bd9-e139f1494465.arrow", "lower_curve.xlsx.97d9f8f0-a5d9-48ff-a5a4-663cd5fb1be6.arrow", "Pmax_injection.xlsx.196da505-c346-4f51-a185-2b4db5b3e205.arrow", "Pmax_soutirage.xlsx.68331b9a-3ed1-4a0a-b309-05395385867f.arrow", "upper_curve.xlsx.d93e504a-078d-41ea-af50-a78c3996f9c0.arrow" ]
                    },
                    "constraintParameters" : {
                      "daily_min_v2g_fr" : {
                        "variable" : "injection",
                        "operator" : "greater",
                        "enabled" : "true",
                        "hours" : [ [ 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24 ], [ 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41, 42, 43, 44, 45, 46, 47, 48 ] ]
                      },
                      "v2g_limit_fr" : {
                        "variable" : "withdrawal",
                        "operator" : "less",
                        "enabled" : "true",
                        "hours" : [ [ 1, 2, 3, 4, 5, 6, 7, 8 ] ]
                      }
                    },
                    "stsConstraintsSeriesList" : [ "daily_min_v2g_fr.csv.f4570c6b-a06c-4938-a82a-e3135549f7de.arrow", "v2g_limit_fr.csv.720c8bbc-eb20-40a4-9dd8-08ea54db519c.arrow" ]
                  }
                }""";

        Map<String, Object> resultMap = mapper.readValue(jsonResult, new TypeReference<>() {});
        Map<String, Object> expectedMap = mapper.readValue(expectedJson, new TypeReference<>() {});

        assertEquals(expectedMap, resultMap);
    }

    @Test
    void stsMapGenerator_ShouldOmitEmptyConstraintCollections() {
        StsGenerationDTO dto = StsGenerationDTO.builder()
                .enabled(true)
                .constraintParameters(Collections.emptyMap())
                .stsConstraintsSeriesList(Collections.emptyList())
                .build();

        Map<String, Object> result = stsToJsonService.stsMapGenerator("FR", Map.of(AreaClusterKey.of("FR", "S1"), dto.toBuilder().name("S1").build()));
        Map<String, Object> cluster = asMap(result.get("FR_S1"));

        assertNotNull(cluster);
        assertFalse(cluster.containsKey("constraintParameters"));
        assertFalse(cluster.containsKey("stsConstraintsSeriesList"));
    }

    @Test
    void stsMapGenerator_ShouldKeepNonEmptySeriesWhenParametersAreEmpty() {
        StsGenerationDTO dto = StsGenerationDTO.builder()
                .enabled(true)
                .constraintParameters(Collections.emptyMap())
                .stsConstraintsSeriesList(List.of("daily_min_fr.csv.arrow"))
                .build();

        Map<String, Object> result = stsToJsonService.stsMapGenerator("FR", Map.of(AreaClusterKey.of("FR", "S2"), dto.toBuilder().name("S2").build()));
        Map<String, Object> cluster = asMap(result.get("FR_S2"));

        assertNotNull(cluster);
        assertFalse(cluster.containsKey("constraintParameters"));
        assertEquals(List.of("daily_min_fr.csv.arrow"), cluster.get("stsConstraintsSeriesList"));
    }

    @Test
    void stsMeMapGenerator_ShouldReturnEmptyMapWhenInputIsNull() {
        Map<String, Object> result = stsToJsonService.stsMeMapGenerator("FR", null);
        assertTrue(result.isEmpty());
    }

    @Test
    void stsMeMapGenerator_ShouldReturnEmptyMapWhenInputIsEmpty() {
        Map<String, Object> result = stsToJsonService.stsMeMapGenerator("FR", Collections.emptyMap());
        assertTrue(result.isEmpty());
    }

    @Test
    void stsMeMapGenerator_ShouldDirectlyMapSeriesAsList() {
        StsGenerationDTO dto = StsGenerationDTO.builder()
                .enabled(true)
                .groupe("other1")
                .injection(245)
                .withdrawal(571.0)
                .storage(5710.0)
                .efficiencyInjection(0.999)
                .efficiencyWithdrawal(0.999)
                .initialLevel(0.5)
                .initialLevelOptim(false)
                .stsTsList(List.of(
                        "lower_curve.xlsx.d9b195f7-c039-4fe3-afe5-c45ddd5d87ee.arrow",
                        "Pmax_injection.xlsx.dc4edafc-6353-4fc0-81bb-c5dd1d52d3f5.arrow"
                ))
                .build();

        Map<String, Object> result = stsToJsonService.stsMeMapGenerator("FR", Map.of(AreaClusterKey.of("FR", "V_ME_H2"), dto.toBuilder().name("V_ME_H2").build()));

        assertEquals(1, result.size());
        assertTrue(result.containsKey("FR_V_ME_H2"));

        Map<String, Object> cluster = asMap(result.get("FR_V_ME_H2"));
        assertNotNull(cluster.get("properties"));

        Object seriesObj = cluster.get("series");
        assertInstanceOf(List.class, seriesObj);
        assertEquals(List.of(
                "lower_curve.xlsx.d9b195f7-c039-4fe3-afe5-c45ddd5d87ee.arrow",
                "Pmax_injection.xlsx.dc4edafc-6353-4fc0-81bb-c5dd1d52d3f5.arrow"
        ), seriesObj);
    }

    @Test
    void stsMeMapGenerator_ShouldProvideEmptyListWhenStsTsListIsNull() {
        StsGenerationDTO dto = StsGenerationDTO.builder()
                .enabled(true)
                .groupe("other1")
                .injection(100)
                .stsTsList(null)
                .build();

        Map<String, Object> result = stsToJsonService.stsMeMapGenerator("FR", Map.of(AreaClusterKey.of("FR", "cluster"), dto.toBuilder().name("cluster").build()));

        Map<String, Object> cluster = asMap(result.get("FR_cluster"));
        assertEquals(Collections.emptyList(), cluster.get("series"));
    }

    @Test
    void generateStsMap_ShouldHandleCaseInsensitiveAreaFiltering() {
        StsGenerationDTO dto = StsGenerationDTO.builder()
                .enabled(true)
                .injection(50)
                .build();

        Map<String, Object> result = stsToJsonService.generateStsMap("fr", Map.of(AreaClusterKey.of("FR", "cluster1"), dto.toBuilder().name("cluster1").build(), AreaClusterKey.of("BE", "cluster2"), dto.toBuilder().name("cluster2").build()), false);

        // The cluster name uses the area name as given
        assertEquals(1, result.size());
        assertTrue(result.containsKey("fr_cluster1"));
        assertFalse(result.containsKey("BE_cluster2"));
    }

    @Test
    void stsMapGenerator_ShouldKeepNonEmptyParametersWhenSeriesAreEmpty() {
        StsConstraintParameterDTO param = StsConstraintParameterDTO.builder()
                .variable("injection")
                .operator("greater")
                .enabled("true")
                .hours(List.of(List.of(1, 2, 3)))
                .build();

        StsGenerationDTO dto = StsGenerationDTO.builder()
                .enabled(true)
                .constraintParameters(Map.of("param1", param))
                .stsConstraintsSeriesList(Collections.emptyList())
                .build();

        Map<String, Object> result = stsToJsonService.stsMapGenerator("FR", Map.of(AreaClusterKey.of("FR", "S3"), dto.toBuilder().name("S3").build()));
        Map<String, Object> cluster = asMap(result.get("FR_S3"));

        assertNotNull(cluster);
        assertTrue(cluster.containsKey("constraintParameters"));
        assertFalse(cluster.containsKey("stsConstraintsSeriesList"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        assertInstanceOf(Map.class, value);
        return (Map<String, Object>) value;
    }

    @Test
    void stsMapGenerator_ShouldTakeOnlyItsAreaClustersNamedWithTheAreaAsWritten() {
        StsGenerationDTO dto = StsGenerationDTO.builder().enabled(true).build();
        Map<AreaClusterKey, StsGenerationDTO> input = Map.of(
                AreaClusterKey.of("DEKF", "s1"), dto.toBuilder().name("s1").build(),
                AreaClusterKey.of("DEKF_X", "s2"), dto.toBuilder().name("s2").build());

        Map<String, Object> result = stsToJsonService.stsMapGenerator("DEkf", input);

        assertEquals(Set.of("DEkf_s1"), result.keySet());
    }
}
