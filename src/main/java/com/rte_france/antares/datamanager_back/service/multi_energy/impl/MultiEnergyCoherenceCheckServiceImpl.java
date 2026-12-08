package com.rte_france.antares.datamanager_back.service.multi_energy.impl;

import com.rte_france.antares.datamanager_back.dto.ConstraintRowData;
import com.rte_france.antares.datamanager_back.dto.TrajectoryType;
import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.AreaRepository;
import com.rte_france.antares.datamanager_back.repository.TrajectoryRepository;
import com.rte_france.antares.datamanager_back.repository.model.*;
import com.rte_france.antares.datamanager_back.service.multi_energy.MultiEnergyCoherenceCheckService;
import com.rte_france.antares.datamanager_back.util.AreaNaming;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaKey;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;

import static com.rte_france.antares.datamanager_back.util.Utils.extractAreaKeysFromAreaConfigs;

@Slf4j
@Service
@RequiredArgsConstructor
public class MultiEnergyCoherenceCheckServiceImpl implements MultiEnergyCoherenceCheckService {
    private static final String ERROR_HYDRO_ME_CAPACITY_AREAS_NOT_IN_AREAS_ME = "Areas {0} from HYDRO_ME Capacity trajectory is (are) not present in AREAS_ME trajectory";
    private static final String ERROR_CONSTRAINT_ME_AREAS_NOT_IN_AREA = "Areas {0} from CONSTRAINT_ME trajectory is (are) not present in AREA trajectory";
    private static final String MSG_NODE_MUST_BELONG_AREA_ME = "Node {0} in {1} tab must belong to AREA_ME trajectory";
    private static final String MSG_NODE_MUST_BELONG_AREA_DESC = "Node {0} in {1} tab must belong to listArea_desc tab";
    private static final String MSG_CLUSTER_MUST_BELONG_DESC = "Cluster {0} in {1} tab must belong to listCluster_desc tab";
    private static final String MSG_NO_AREA_ME = "No area {0} from the {1} trajectory is present in the AREA_ME trajectory";
    private static final String PREFIX_EFFICIENCY_AREA = "z_p2g";
    private final TrajectoryRepository trajectoryRepository;
    private final AreaRepository areaRepository;

    @Override
    public void checkAreaMETrajectoryConsistency(Integer studyId, String trajectoryType, TrajectoryEntity trajectory) {
        if (studyId == null || trajectoryType == null || trajectory == null) {
            return;
        }

        Set<AreaKey> areasList = getAreasMe(studyId);
        
        Set<AreaKey> nodeList = getNodeListFromTrajectory(trajectoryType, trajectory);
        boolean hasMatchingArea = nodeList.stream()
                .anyMatch(areasList::contains);        

        if (!hasMatchingArea) {
            String typeToUse = trajectoryType.equalsIgnoreCase(TrajectoryType.THERMAL_CAPACITY_ME.name()) ? "THERMAL_ME" : trajectoryType;
            if (trajectoryType.equalsIgnoreCase(TrajectoryType.HYDRO_CAPACITY_ME.name())) {
                typeToUse = "HYDRO_ME";
            }
            throw createValidationError(typeToUse);
        }
    }
    
    public Set<AreaKey> getAreasMe(Integer studyId) {
        List<TrajectoryEntity> areaMeTrajectories = trajectoryRepository.findByTypeAndStudyId(TrajectoryType.AREA_ME.name(), studyId);
        return extractAreaKeysFromAreaConfigs(areaMeTrajectories);
    }

    private BusinessException createValidationError(String typeToUse) {
        return BusinessException.builder()
                .message(MSG_NO_AREA_ME)
                .errorMessageArguments(List.of(typeToUse.equalsIgnoreCase(TrajectoryType.EFFICIENCY_ME.name()) ? PREFIX_EFFICIENCY_AREA : "", typeToUse))
                .httpStatus(HttpStatus.BAD_REQUEST)
                .build();
    }

    private <T> Set<AreaKey> extractAreas(Collection<T> entities, Function<T, String> areaExtractor) {
        if (entities == null || entities.isEmpty()) {
            return Collections.emptySet();
        }

        return AreaNaming.toAreaKeys(entities.stream()
                .map(areaExtractor)
                .toList());
    }

    private Set<AreaKey> getNodeListFromTrajectory(String trajectoryType, TrajectoryEntity trajectory) {
        if (trajectory == null || trajectoryType == null) {
            return Collections.emptySet();
        }

        return switch (TrajectoryType.valueOf(trajectoryType)) {
            case LOAD_ME -> extractAreas(trajectory.getLoadEntities(), LoadEntity::getArea);
            case STS_ME  -> extractAreas(trajectory.getStStorageEntities(), StStorageEntity::getArea);
            case THERMAL_CAPACITY_ME  -> extractAreas(trajectory.getThermalMeEntities(), ThermalMeEntity::getNode);
            case HYDRO_CAPACITY_ME  -> extractAreas(trajectory.getHydroCapacityMeEntities(), HydroCapacityMeEntity::getNode);
            case EFFICIENCY_ME  -> extractAreas(trajectory.getEfficiencyMeEntities(), entity -> entity.getNodeCluster().startsWith(PREFIX_EFFICIENCY_AREA)
                    ? entity.getNodeCluster()
                    : null);
            default -> Collections.emptySet();
        };
    }

    @Override
    public void validateHydroCapacityMeCoherence(Integer studyId, TrajectoryEntity trajectoryEntity) {

        Set<AreaKey> areasMeList = extractNodesFromAreaMeTrajectory(studyId);

        List<String> missingHydroMeAreas = AreaNaming.missingAreas(trajectoryEntity.getHydroCapacityMeEntities().stream()
                .map(HydroCapacityMeEntity::getNode)
                .toList(), areasMeList);

        if (!missingHydroMeAreas.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", missingHydroMeAreas)))
                    .message(ERROR_HYDRO_ME_CAPACITY_AREAS_NOT_IN_AREAS_ME)
                    .build();
        }

    }

    @Override
    public void validateConstraintMeCoherence(Integer studyId, TrajectoryEntity trajectory) {

        //RG sheet :listArea_desc

        //get list area from group area  from Constraint trajectory
        //get area from area trajectory by study id and trajectory type AREA
        Set<AreaKey> listAreaFromAreaTrajectory = AreaNaming.toAreaKeys(areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA.name())
                .stream()
                .map(AreaEntity::getName)
                .toList());

        //all area constraint must be present in area trajectory
        List<String> missingAreas = AreaNaming.missingAreas(trajectory.getGroupAreaDescEntities()
                .stream()
                .flatMap(groupAreaDescEntity -> groupAreaDescEntity.getAreas().stream().map(ListAreaDescEntity::getArea))
                .toList(), listAreaFromAreaTrajectory);
        if (!missingAreas.isEmpty()) {
            throw BusinessException.builder()
                    .errorMessageArguments(List.of(String.join(", ", missingAreas)))
                    .message(ERROR_CONSTRAINT_ME_AREAS_NOT_IN_AREA)
                    .build();
        }

    }

    public Set<AreaKey> extractNodesFromAreaMeTrajectory(Integer studyId) {
        return AreaNaming.toAreaKeys(areaRepository.findAllByStudyId(studyId, TrajectoryType.AREA_ME.name()).stream()
                .map(AreaEntity::getName)
                .toList());
    }

    public void validateConstraintData(ConstraintRowData data, Set<AreaKey> areaMeNodes,
                                       Set<String> groupAreaNames, Set<String> groupClusterNames, String horizonYear) {
        validateAreaMeNode(data.getNoeud1Gauche(), areaMeNodes, horizonYear);
        validateAreaMeNode(data.getNoeud2Gauche(), areaMeNodes, horizonYear);
        validateCluster(data.getClusterGauche(), groupClusterNames, horizonYear);
        validateNode(data.getNoeud1Droite(), groupAreaNames, horizonYear, MSG_NODE_MUST_BELONG_AREA_DESC);
        validateNode(data.getNoeud2Droite(), groupAreaNames, horizonYear, MSG_NODE_MUST_BELONG_AREA_DESC);
        validateCluster(data.getClusterDroite(), groupClusterNames, horizonYear);
    }

    // Checks the AREA_ME areas
    private void validateAreaMeNode(String node, Set<AreaKey> areaMeNodes, String horizonYear) {
        if (isEmptyString(node) && !AreaNaming.hasArea(areaMeNodes, node)) {
            throw BusinessException.builder()
                    .message(MSG_NODE_MUST_BELONG_AREA_ME)
                    .errorMessageArguments(List.of(node.trim(), horizonYear))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    // Checks the group name of the listArea_desc tab (which is not an area in the study)
    private void validateNode(String node, Set<String> validNodes, String horizonYear, String errorMsg) {
        if (isEmptyString(node) && !validNodes.contains(node.trim().toLowerCase(Locale.ROOT))) {
            throw BusinessException.builder()
                    .message(errorMsg)
                    .errorMessageArguments(List.of(node.trim(), horizonYear))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }

    private void validateCluster(String cluster, Set<String> validClusters, String horizonYear) {
        if (isEmptyString(cluster) && !validClusters.contains(cluster.trim().toLowerCase(Locale.ROOT))) {
            throw BusinessException.builder()
                    .message(MultiEnergyCoherenceCheckServiceImpl.MSG_CLUSTER_MUST_BELONG_DESC)
                    .errorMessageArguments(List.of(cluster.trim(), horizonYear))
                    .httpStatus(HttpStatus.BAD_REQUEST)
                    .build();
        }
    }
    private boolean isEmptyString(String str) {
        return str != null && !str.trim().isEmpty();
    }

}
