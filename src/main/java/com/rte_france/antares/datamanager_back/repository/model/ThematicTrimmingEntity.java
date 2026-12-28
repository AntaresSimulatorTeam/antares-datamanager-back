package com.rte_france.antares.datamanager_back.repository.model;

import jakarta.persistence.*;
import lombok.*;

@Entity(name = "ThematicTrimming")
@Table(name = "thematic_trimming")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ThematicTrimmingEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "thematic_trimming_seq_gen")
    @SequenceGenerator(name = "thematic_trimming_seq_gen", sequenceName = "thematic_trimming_sequence", allocationSize = 1)
    @Column(name = "id", nullable = false)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trajectory_id", nullable = false)
    private TrajectoryEntity trajectory;

    @Column(name = "variable", nullable = false, length = 60)
    private String variable;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private TrimmingCategoryEntity category;

    @Column(name = "output")
    private Boolean output;
}
