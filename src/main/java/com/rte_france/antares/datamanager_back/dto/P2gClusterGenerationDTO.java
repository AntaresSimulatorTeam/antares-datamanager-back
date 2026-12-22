package com.rte_france.antares.datamanager_back.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * One P2G type (base, marg, methanation or asservi) of the generation JSON.
 *
 * @param <L> type of the links of this P2G type
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record P2gClusterGenerationDTO<L>(
        P2gPropertiesGenerationDTO properties,
        String modulation,
        Map<String, L> links,
        P2gClusterGenerationDTO.AsserviParameters parameters
) {

    public record Link(Double capacity) {}

    /**
     * @param fatalBand base fatal band; null when the P2G file has none for the area
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record BaseLink(Double capacity, @JsonProperty("fatal_band") Double fatalBand) {}

    /**
     * @param partPvMix share of the asservi supply first on solar PV, the remaining on wind onshore
     *                  ex: partPvMix = 0.3 -> solar_pv 30%, wind_onshore 70%
     */
    public record AsserviLink(Double capacity, @JsonProperty("part_pv_mix") double partPvMix) {}

    public record AsserviParameters(
            @JsonProperty("FC_electrolyseur") Double fcElectrolyseur,
            @JsonProperty("Facteur_surdimension_ENR") Double facteurSurdimensionEnr
    ) {}
}
