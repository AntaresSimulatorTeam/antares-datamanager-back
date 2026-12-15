package com.rte_france.antares.datamanager_back.repository.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.lang.Double;
import java.math.BigDecimal;

@Data
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "thermal_specific_parameters")
public class ThermalSpecificParametersEntity extends ThermalBaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "thermal_specific_parameters_seq_gen")
    @SequenceGenerator(name = "thermal_specific_parameters_seq_gen", sequenceName = "thermal_specific_parameters_sequence", allocationSize = 1)
    @Column(name = "id", nullable = false)
    private Integer id;

    @Column(name = "node", length = 20)
    private String node;

    @Column(name = "cluster")
    private String cluster;

    @Column(name = "min_stable_generation")
    private BigDecimal minStableGeneration;

    @Column(name = "spinning")
    private Double spinning;

    @Column(name = "efficiency")
    private BigDecimal efficiency;

    @Column(name = "fo_rate")
    private BigDecimal foRate;

    @Column(name = "fo_duration")
    private Double foDuration;

    @Column(name = "po_duration")
    private Double poDuration;

    @Column(name = "po_winter")
    private BigDecimal poWinter;

    @Column(name = "marginal_cost", precision = 24, scale = 14)
    private BigDecimal marginalCost;

    @Column(name = "market_bid", precision = 24, scale = 14)
    private BigDecimal marketBid;

    @Column(name = "mr_specific")
    private Integer mrSpecific;

    @Column(name = "cm_specific")
    private Integer cmSpecific;

    @Column(name = "npo_max_winter")
    private Integer npoMaxWinter;

    @Column(name = "npo_max_summer")
    private Integer npoMaxSummer;

    @Column(name = "nb_unit")
    private Integer nbUnit;


    @Column(name = "f1") private BigDecimal f1;
    @Column(name = "f2") private BigDecimal f2;
    @Column(name = "f3") private BigDecimal f3;
    @Column(name = "f4") private BigDecimal f4;
    @Column(name = "f5") private BigDecimal f5;
    @Column(name = "f6") private BigDecimal f6;
    @Column(name = "f7") private BigDecimal f7;
    @Column(name = "f8") private BigDecimal f8;
    @Column(name = "f9") private BigDecimal f9;
    @Column(name = "f10") private BigDecimal f10;
    @Column(name = "f11") private BigDecimal f11;
    @Column(name = "f12") private BigDecimal f12;

    @Column(name = "p1") private BigDecimal p1;
    @Column(name = "p2") private BigDecimal p2;
    @Column(name = "p3") private BigDecimal p3;
    @Column(name = "p4") private BigDecimal p4;
    @Column(name = "p5") private BigDecimal p5;
    @Column(name = "p6") private BigDecimal p6;
    @Column(name = "p7") private BigDecimal p7;
    @Column(name = "p8") private BigDecimal p8;
    @Column(name = "p9") private BigDecimal p9;
    @Column(name = "p10") private BigDecimal p10;
    @Column(name = "p11") private BigDecimal p11;
    @Column(name = "p12") private BigDecimal p12;

    @Size(max = 50)
    @Column(name = "area")
    private String area;

}
