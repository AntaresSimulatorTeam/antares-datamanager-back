# Section 2.3 — Glossaire métier
agent: rte-extract-glossary
généré: 2026-12-01T16:23:37+01:00

> Termes métier candidats extraits des noms de packages, classes et entités. Les définitions ne sont pas déduites : elles restent des questions ouvertes pour les experts.

## GLOSS-01 · area
- **value** : `Area`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/dto/AreaDTO.java:15`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/AreaEntity.java:15`
- **needs_human** : true
- **open_questions** : définir le sens métier de « Area ».

## GLOSS-02 · study
- **value** : `Study`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/dto/StudyDTO.java:16`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/StudyEntity.java:17`
- **needs_human** : true
- **open_questions** : définir le sens métier de « Study ».

## GLOSS-03 · trajectory
- **value** : `Trajectory`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/dto/TrajectoryDTO.java:16`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/TrajectoryEntity.java:29`
- **needs_human** : true
- **open_questions** : définir le sens métier de « Trajectory ».

## GLOSS-04 · hydro
- **value** : `Hydro`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/service/hydro/HydroFileProcessorService.java:8`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/HydroParametersEntity.java:15`
- **needs_human** : true
- **open_questions** : définir le périmètre métier de « Hydro ».

## GLOSS-05 · thermal
- **value** : `Thermal`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/service/thermal/ThermalFileProcessorService.java:11`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/ThermalTechnology.java:13`
- **needs_human** : true
- **open_questions** : définir le périmètre métier de « Thermal ».

## GLOSS-06 · nuclear
- **value** : `Nuclear`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/controller/NuclearController.java:27`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/NuclearModulationParameterEntity.java:17`
- **needs_human** : true
- **open_questions** : définir le sens métier de « Nuclear ».

## GLOSS-07 · flowbased
- **value** : `Flowbased`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/controller/FlowbasedController.java:30`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/flowbased/FlowbasedAreaEntity.java:14`
- **needs_human** : true
- **open_questions** : terme anglais et sens métier à confirmer.

## GLOSS-08 · dsr
- **value** : `Dsr`
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/controller/DsrController.java:32`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/DsrClusterEntity.java:15`
- **needs_human** : true
- **open_questions** : acronyme opaque ; développer et définir le terme métier.

## GLOSS-09 · p2g
- **value** : `P2G`
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/controller/P2GController.java:31`, `src/main/java/com/rte_france/antares/datamanager_back/service/p2g/P2gGenerationAssemblerService.java:7`
- **needs_human** : true
- **open_questions** : acronyme opaque ; développer et définir le terme métier.

## GLOSS-10 · st_storage
- **value** : `StStorage`
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/controller/StStorageController.java:32`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/StStorageEntity.java:17`
- **needs_human** : true
- **open_questions** : abréviation « St » ambiguë ; confirmer l'intitulé métier.

## GLOSS-11 · adequacy
- **value** : `Adequacy`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/controller/AdequacyController.java:30`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/settings/AdequacySettingsEntity.java:14`
- **needs_human** : true
- **open_questions** : définir le sens métier de « Adequacy » dans ce dépôt.

## GLOSS-12 · scenario_builder
- **value** : `ScenarioBuilder`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/controller/ScenarioBuilderController.java:35`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/ScenarioBuilderEntity.java:13`
- **needs_human** : true
- **open_questions** : définir le sens métier de « ScenarioBuilder ».

## GLOSS-13 · cluster
- **value** : `Cluster`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/repository/model/ClusterEntity.java:13`, `src/main/java/com/rte_france/antares/datamanager_back/repository/ClusterRepository.java:6`
- **needs_human** : true
- **open_questions** : définir le sens métier de « Cluster ».

## GLOSS-14 · load
- **value** : `Load`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/repository/model/LoadEntity.java:19`, `src/main/java/com/rte_france/antares/datamanager_back/service/load/LoadFileProcessorService.java:11`
- **needs_human** : true
- **open_questions** : définir le sens métier de « Load ».

## GLOSS-15 · link
- **value** : `Link`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/repository/model/LinkEntity.java:15`, `src/main/java/com/rte_france/antares/datamanager_back/controller/FlowbasedController.java:30`
- **needs_human** : true
- **open_questions** : définir le sens métier de « Link » et ses éventuels sous-types.

## open_questions
- Toutes les définitions métier sont à établir par les experts ; aucune définition n'est inventée.
- Les acronymes `Dsr`, `P2G` et `StStorage` nécessitent une validation humaine avant normalisation ou traduction.
- Les chemins et numéros de ligne cités correspondent aux déclarations observées dans le dépôt.
