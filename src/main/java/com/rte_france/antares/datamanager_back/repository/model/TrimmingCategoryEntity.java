package com.rte_france.antares.datamanager_back.repository.model;

import jakarta.persistence.*;
import lombok.*;

@Entity(name = "TrimmingCategory")
@Table(name = "trimming_category")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrimmingCategoryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "trimming_category_seq_gen")
    @SequenceGenerator(name = "trimming_category_seq_gen", sequenceName = "trimming_category_sequence", allocationSize = 1)
    @Column(name = "id", nullable = false)
    private Integer id;

    @Column(name = "category", nullable = false, length = 60)
    private String category;
}
