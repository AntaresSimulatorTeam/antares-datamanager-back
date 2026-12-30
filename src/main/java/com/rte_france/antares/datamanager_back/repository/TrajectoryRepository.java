package com.rte_france.antares.datamanager_back.repository;

import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public interface TrajectoryRepository extends JpaRepository<TrajectoryEntity, Integer> {

    @Query("SELECT DISTINCT t FROM Trajectory t " +
            "LEFT JOIN FETCH t.warningMessages " +
            "LEFT JOIN FETCH t.scenarioEntities " +
            "WHERE t.id IN :ids")
    Set<TrajectoryEntity> findAllByIdWithWarnings(@Param("ids") List<Integer> ids);

    Optional<TrajectoryEntity> findFirstByFileNameAndHorizonAndTypeOrderByVersionDesc(String fileName, String horizon, String type);

    Optional<TrajectoryEntity> findFirstByFileNameAndHorizonAndAreaOrderByVersionDesc(String fileName, String horizon, String area);

    Optional<TrajectoryEntity> findFirstByFileNameAndTypeOrderByVersionDesc(String fileName, String type);

    Optional<TrajectoryEntity> findFirstByFileNameAndTypeAndHorizonAndAreaAndTechnologyIgnoreCaseOrderByVersionDesc(String fileName, String type, String horizon, String area, String technology);

    @Query("""
                SELECT t FROM Trajectory t
                JOIN t.scenarioEntities s
                WHERE s.id = :studyId
                  AND t.horizon = :horizon
                  AND t.type = :type
                ORDER BY t.version DESC
            """)
    List<TrajectoryEntity> findAllByStudyIdAndHorizonAndTypeOrderByVersionDesc(@Param("studyId") Integer studyId, @Param("horizon") String horizon, @Param("type") String type);

    @Query("""
                SELECT t
                FROM Trajectory t
                WHERE t.type = :type
                  AND t.horizon = :horizon
                  AND (:fileNameContains IS NULL OR :fileNameContains = '' OR LOWER(t.fileName) LIKE LOWER(CONCAT('%', :fileNameContains, '%')))
                  AND (:area IS NULL OR (:area) = '' OR t.area = :area)
                  AND (
                      (
                          (:technology IS NULL OR (:technology) = '')
                          AND (t.technology IS NULL OR (t.technology) = '')
                      )
                      OR (
                          (:technology) <> ''
                          AND LOWER(t.technology) = LOWER(:technology)
                      )
                  )
                  AND t.version = (
                      SELECT MAX(t1.version)
                      FROM Trajectory t1
                      WHERE t1.fileName = t.fileName
                        AND t1.type = :type
                        AND t1.horizon = :horizon
                        AND (:area IS NULL OR (:area) = '' OR t1.area = :area)
                        AND (
                              (
                                  (:technology IS NULL OR (:technology) = '')
                                  AND (t1.technology IS NULL OR (t1.technology) = '')
                              )
                              OR (
                                  (:technology) <> ''
                                  AND LOWER(t1.technology) = LOWER(:technology)
                              )
                          )
                  )
                ORDER BY t.creationDate DESC
            """)
    List<TrajectoryEntity> findTrajectoriesFileNameByTypeAndHorizonAndFileNameContains(@Param("type") String type,
                                                                                       @Param("horizon") String horizon,
                                                                                       @Param("fileNameContains") String fileNameContains,
                                                                                       @Param("area") String area,
                                                                                       @Param("technology") String technology);

    @Query("""
                SELECT t
                FROM Trajectory t
                WHERE t.type = :type
                  AND (:fileNameContains IS NULL OR :fileNameContains = '' OR LOWER(t.fileName) LIKE LOWER(CONCAT('%', :fileNameContains, '%')))
                  AND t.version = (
                      SELECT MAX(t1.version)
                      FROM Trajectory t1
                      WHERE t1.fileName = t.fileName
                        AND t1.type = :type
                  )
                ORDER BY t.creationDate DESC
            """)
    List<TrajectoryEntity> findTrajectoriesFileNameByTypeAndFileNameContains(@Param("type") String type,
                                                                             @Param("fileNameContains") String fileNameContains);

    @Query("SELECT t FROM Trajectory t JOIN t.scenarioEntities s WHERE (:type IS NULL OR :type = '' OR t.type = :type) AND s.id = :studyId")
    List<TrajectoryEntity> findByTypeAndStudyId(@Param("type") String type, @Param("studyId") Integer studyId);

    @Query("""
                SELECT t
                FROM Trajectory t
                WHERE t.horizon = :horizon
                  AND t.fileName = :fileName
                  AND t.type = :type
                  AND (
                       (:area IS NULL AND t.area IS NULL)
                       OR (:area IS NOT NULL AND t.area = :area)
                  )
                ORDER BY t.id DESC
                """)
    List<TrajectoryEntity> findLatestTrajectoriesByNamesAndHorizon(@Param("horizon") String horizon,
                                            @Param("fileName") String fileName,
                                            @Param("type") String type,
                                            @Param("area") String area,
                                            org.springframework.data.domain.Pageable pageable);
    @Query("""
        select distinct t.area
        from Trajectory t
        join t.scenarioEntities s
        where s.id = :studyId
          and t.type = :type
    """)
    List<String> findAreasByStudyIdAndType(Integer studyId, String type);

    @Query("""
                SELECT t FROM Trajectory t
                JOIN t.scenarioEntities s
                WHERE s.id = :studyId
                  AND t.area = :area
                  AND t.type = :type
                  AND t.version = (
                      SELECT MAX(t2.version)
                      FROM Trajectory t2
                      JOIN t2.scenarioEntities s2
                      WHERE s2.id = :studyId
                        AND t2.area = :area
                        AND t2.type = :type
                  )
            """)
    TrajectoryEntity findLatestByStudyIdAndAreaAndType(@Param("studyId") Integer studyId,
                                                             @Param("area") String area,
                                                             @Param("type") String type);

    Optional<TrajectoryEntity> findFirstByFileNameAndTypeAndHorizonAndAreaIgnoreCaseOrderByVersionDesc(String fileName, String type, String horizon, String area);

    @Query("""
                SELECT t FROM Trajectory t
                WHERE t.fileName = :name
                  AND t.type = :type
                ORDER BY t.version DESC
            """)
    List<TrajectoryEntity> findByNameAndType(@Param("name") String name, @Param("type") String type);
}
