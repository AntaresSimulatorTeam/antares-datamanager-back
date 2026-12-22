package com.rte_france.antares.datamanager_back.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;


@JsonInclude(JsonInclude.Include.NON_NULL)
public record P2gGenerationDTO(
        @JsonProperty("market_modulation") String marketModulation,
        P2gClusterGenerationDTO<P2gClusterGenerationDTO.BaseLink> base,
        P2gClusterGenerationDTO<P2gClusterGenerationDTO.Link> marg,
        P2gClusterGenerationDTO<P2gClusterGenerationDTO.Link> methanation,
        P2gClusterGenerationDTO<P2gClusterGenerationDTO.AsserviLink> asservi
) {}
