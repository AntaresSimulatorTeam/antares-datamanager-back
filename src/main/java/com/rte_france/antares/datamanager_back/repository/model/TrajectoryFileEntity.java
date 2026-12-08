package com.rte_france.antares.datamanager_back.repository.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity(name = "TrajectoryFile")
@Table(name = "trajectory_file")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrajectoryFileEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "trajectory_file_seq_gen")
    @SequenceGenerator(name = "trajectory_file_seq_gen", sequenceName = "trajectory_file_sequence", allocationSize = 1)
    @Column(name = "id", nullable = false)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trajectory_id", nullable = false)
    private TrajectoryEntity trajectory;

    @Column(name = "file_name", nullable = false)
    private String fileName;

    @Column(name = "file_path", nullable = false, length = 1024)
    private String filePath;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(name = "last_modification_date")
    private LocalDateTime lastModificationDate;

    /** Content checksum, only set for the main trajectory workbook. */
    @Column(name = "checksum", length = 64)
    private String checksum;
}
