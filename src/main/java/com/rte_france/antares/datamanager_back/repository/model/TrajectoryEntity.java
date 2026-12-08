package com.rte_france.antares.datamanager_back.repository.model;

import com.rte_france.antares.datamanager_back.repository.model.flowbased.FlowbasedLinkCapacityEntity;
import com.rte_france.antares.datamanager_back.repository.model.flowbased.FlowbasedAreaEntity;
import com.rte_france.antares.datamanager_back.repository.model.flowbased.FlowbasedConstraintsRestrictionEntity;
import com.rte_france.antares.datamanager_back.repository.model.flowbased.FlowbasedLinkListEntity;
import com.rte_france.antares.datamanager_back.repository.model.flowbased.FlowbasedTypeDayEntity;
import com.rte_france.antares.datamanager_back.repository.model.flowbased.FlowbasedVirtualNodesEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GCapacityEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GCostEntity;
import com.rte_france.antares.datamanager_back.repository.model.p2g.P2GParametersEntity;
import com.rte_france.antares.datamanager_back.repository.model.settings.AdequacyModeEntity;
import com.rte_france.antares.datamanager_back.repository.model.settings.AdequacySettingsEntity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.BatchSize;

import java.time.LocalDateTime;
import java.util.*;

@BatchSize(size = 1000)
@Getter
@Setter
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor
@Entity(name = "Trajectory")
@Table(name = "trajectory")
public class TrajectoryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "trajectory_seq_gen")
    @SequenceGenerator(name = "trajectory_seq_gen", sequenceName = "trajectory_sequence", allocationSize = 1)
    private Integer id;

    @Column(name = "file_name")
    private String fileName;

    private Long fileSize;

    private String checksum;

    private String type;

    private int version;

    private String createdBy;

    private LocalDateTime creationDate;

    private LocalDateTime lastModificationContentDate;

    private String horizon;

    @Column(name = "area")
    private String area;

    private String technology;

    private Boolean hasTimeSeries;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<AreaConfigEntity> areaConfigEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<LinkEntity> linkEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<LinkMeEntity> linkMeEntities;


    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<EfficiencyMeEntity> efficiencyMeEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<MeConstraintEntity> meConstraintEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<GroupAreaDescEntity> groupAreaDescEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<GroupClusterDescEntity> groupClusterDescEntities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ThermalClusterCapacityEntity> thermalClusterCapacities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ThermalCommonParameterEntity> thermalCommonParameters;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ThermalSpecificParametersEntity>  thermalSpecificParameters;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ThermalModulationParameterEntity> thermalModulationParameters;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ThermalCostEntity> thermalCosts;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ThermalCostsRateEntity> thermalCostsRates;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ThermalEconomicCo2Entity> thermalEconomicCo2s;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ThermalEconomicEnerContentEntity> thermalEconomicEnerContents;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<StStorageEntity> stStorageEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<TrajectoryFileEntity> trajectoryFileEntities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<DsrClusterEntity> dsrClusterEntities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<DsrCapacityModulationEntity> dsrCapacityModulationEntities;

    // Ajout des relations pour MISC
    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<MiscClusterCapacityEntity> miscClusterCapacityEntities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<MiscLoadFactoryEntity> miscLoadFactoryEntities;

    // Ajout des relations pour RES
    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ResClusterCapacityEntity> resClusterCapacityEntities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ResTechnologyDistributionEntity> resTechnologyDistributionCapacityEntities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ResZonalDistributionEntity> resZonalDistributionCapacityEntities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<HydroSeriesEntity> hydroSeriesEntities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<HydroAllocationEntity> hydroAllocationEntities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<HydroParametersEntity> hydroParametersEntities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<NuclearModulationParameterEntity> nuclearModulationParameterEntities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<FlowbasedVirtualNodesEntity> flowbasedVirtualNodes;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<FlowbasedLinkCapacityEntity> flowbasedLinkCapacities;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<FlowbasedTypeDayEntity> flowbasedTypeDays;

    @BatchSize(size = 10000)
    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<FlowbasedAreaEntity> flowbasedAreas;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<FlowbasedConstraintsRestrictionEntity> flowbasedConstraintsRestrictions;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<FlowbasedLinkListEntity> flowbasedLinkLists;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<AdequacyModeEntity> adequacyModeEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<AdequacySettingsEntity> adequacySettingsEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<P2GCapacityEntity> p2gCapacityEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<P2GParametersEntity> p2gParametersEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<P2GCostEntity> p2gCostEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<ThermalMeEntity> thermalMeEntities;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "trajectory", cascade = {CascadeType.ALL})
    List<HydroCapacityMeEntity> hydroCapacityMeEntities;

    @ManyToMany
    @JoinTable(name = "scenario_trajectory",
            joinColumns = @JoinColumn(name = "trajectory_id"),
            inverseJoinColumns = @JoinColumn(name = "scenario_id"))
    @Builder.Default
    private Set<StudyEntity> scenarioEntities = new LinkedHashSet<>();

    @ManyToMany(cascade = CascadeType.PERSIST) // prevents transient by also persistign the new loads
    @JoinTable(name = "trajectory_load",
            joinColumns = @JoinColumn(name = "id_trajectory"),
            inverseJoinColumns = @JoinColumn(name = "id_load"))
    @Builder.Default
    private Set<LoadEntity> loadEntities = new LinkedHashSet<>();

    public void addLoadEntity(LoadEntity load) {
        Objects.requireNonNull(load);
        if (loadEntities.add(load)) {
            load.getTrajectoryEntities().add(this);
        }
    }

    @OneToMany(mappedBy = "trajectory", cascade = {CascadeType.MERGE, CascadeType.PERSIST}, orphanRemoval = true)
    private Set<WarningMessageEntity> warningMessages;

}
