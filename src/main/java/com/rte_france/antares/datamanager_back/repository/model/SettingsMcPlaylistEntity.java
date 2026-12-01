package com.rte_france.antares.datamanager_back.repository.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity(name = "SettingsMcPlaylist")
@Table(name = "settings_mc_playlist")
public class SettingsMcPlaylistEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "settings_mc_playlist_seq_gen")
    @SequenceGenerator(name = "settings_mc_playlist_seq_gen", sequenceName = "settings_mc_playlist_sequence", allocationSize = 1)
    private Integer id;

    @Column(name = "playlist_year", nullable = false)
    private Integer playlistYear;

    @Column(name = "weight", columnDefinition = "numeric")
    private BigDecimal weight;

    @ManyToOne(optional = false)
    @JoinColumn(name = "trajectory_id", nullable = false)
    private TrajectoryEntity trajectory;
}
