package com.rte_france.antares.datamanager_back.repository;

import com.rte_france.antares.datamanager_back.repository.model.SettingsMcPlaylistEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SettingsMcPlaylistRepository extends JpaRepository<SettingsMcPlaylistEntity, Integer> {
    List<SettingsMcPlaylistEntity> findByTrajectoryIdOrderByPlaylistYearAsc(Integer trajectoryId);
}
