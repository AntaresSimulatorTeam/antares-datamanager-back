package com.rte_france.antares.datamanager_back.repository.model;

import jakarta.persistence.*;
import lombok.*;

@Entity(name = "GeographicTrimming")
@Table(name = "geographic_trimming")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GeographicTrimmingEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "geographic_trimming_seq_gen")
    @SequenceGenerator(name = "geographic_trimming_seq_gen", sequenceName = "geographic_trimming_sequence", allocationSize = 1)
    @Column(name = "id", nullable = false)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trajectory_id", nullable = false)
    private TrajectoryEntity trajectory;

    @Column(name = "area", nullable = false, length = 60)
    private String area;

    @Column(name = "filter_by_year")
    private Boolean filterByYear;
}
