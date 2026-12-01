package com.rte_france.antares.datamanager_back.service.study.impl;

import com.rte_france.antares.datamanager_back.dto.ThermalMEClusterGenerationDto;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaClusterKey;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ThermalToJsonServiceTest {

    private final ThermalToJsonService thermalToJsonService = new ThermalToJsonService();

    @Test
    void thermalsMeMapGenerator_ShouldTakeOnlyItsAreaClustersNamedAsWritten() {
        ThermalMEClusterGenerationDto dto = ThermalMEClusterGenerationDto.builder().enabled(true).build();

        Map<String, Object> result = thermalToJsonService.thermalsMeMapGenerator("v_me_h2_long_fr", Map.of(
                AreaClusterKey.of("V_ME_H2_LONG_FR", "Lignite Oil"), dto.toBuilder().name("Lignite Oil").build(),
                AreaClusterKey.of("V_ME_H2_LONG_FR_X", "gas"), dto.toBuilder().name("gas").build()));

        assertThat(result).containsOnlyKeys("v_me_h2_long_fr_Lignite Oil");
    }
}
