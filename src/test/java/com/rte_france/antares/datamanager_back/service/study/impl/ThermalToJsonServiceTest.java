package com.rte_france.antares.datamanager_back.service.study.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rte_france.antares.datamanager_back.dto.ThermalClusterGenerationDto;
import com.rte_france.antares.datamanager_back.dto.ThermalMEClusterGenerationDto;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaClusterKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ThermalToJsonServiceTest {

    private final ThermalToJsonService thermalToJsonService = new ThermalToJsonService();

    @ParameterizedTest
    @CsvSource({
            "46.4615384615385, 46.46",
            "46.465, 46.47",
            "46.464, 46.46",
            "46.5, 46.5",
            "100, 100"
    })
    void roundsThermalEfficiencyOnlyInJson(double efficiency, double expected) throws Exception {
        var dto = ThermalClusterGenerationDto.builder()
                .efficiency(efficiency).marginalCost(new BigDecimal("118.96073241454668")).build();

        var result = thermalToJsonService.thermalsMapGenerator(Map.of("DE_Hard coal new", dto));
        var mapper = new ObjectMapper();
        var json = mapper.readTree(mapper.writeValueAsString(result));
        var properties = json.path("DE_Hard coal new").path("properties");

        assertThat(properties.path("efficiency").isNumber()).isTrue();
        assertThat(properties.path("efficiency").doubleValue()).isEqualTo(expected);
        assertThat(properties.path("marginal_cost").decimalValue())
                .isEqualByComparingTo("118.96073241454668");
        assertThat(dto.getEfficiency()).isEqualTo(efficiency);
        assertThat(dto.getMarginalCost()).isEqualByComparingTo("118.96073241454668");
    }

    @Test
    void omitsNullThermalEfficiency() {
        var dto = ThermalClusterGenerationDto.builder().enabled(true).build();
        var json = new ObjectMapper().valueToTree(
                thermalToJsonService.thermalsMapGenerator(Map.of("cluster", dto)));

        assertThat(json.path("cluster").path("properties").has("efficiency")).isFalse();
        assertThat(dto.getEfficiency()).isNull();
    }

    @Test
    void roundsEfficiencyForNuclearClustersWithSeriesOverrides() {
        var dto = ThermalClusterGenerationDto.builder().efficiency(46.465).build();
        var result = thermalToJsonService.thermalsMapGenerator(
                Map.of("nuclear", dto), Map.of("nuclear", "series-hash"), Map.of());
        var json = new ObjectMapper().valueToTree(result);

        assertThat(json.path("nuclear").path("properties").path("efficiency").doubleValue()).isEqualTo(46.47);
        assertThat(json.path("nuclear").path("series").asText()).isEqualTo("series-hash");
        assertThat(dto.getEfficiency()).isEqualTo(46.465);
    }

    @Test
    void thermalsMeMapGenerator_ShouldTakeOnlyItsAreaClustersNamedAsWritten() {
        ThermalMEClusterGenerationDto dto = ThermalMEClusterGenerationDto.builder().enabled(true).build();

        Map<String, Object> result = thermalToJsonService.thermalsMeMapGenerator("v_me_h2_long_fr", Map.of(
                AreaClusterKey.of("V_ME_H2_LONG_FR", "Lignite Oil"), dto.toBuilder().name("Lignite Oil").build(),
                AreaClusterKey.of("V_ME_H2_LONG_FR_X", "gas"), dto.toBuilder().name("gas").build()));

        assertThat(result).containsOnlyKeys("v_me_h2_long_fr_Lignite Oil");
    }
}
