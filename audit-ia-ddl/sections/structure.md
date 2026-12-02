# Section 2.2 — Structure
agent: rte-extract-structure
généré: 2026-12-01T16:23:36+01:00

## STRUCT-01 · java_package_examples
- **value** : des packages Java distincts sont observés pour `controller`, `service.study.impl` et `repository.model`; les fichiers exemples sont `StudyController`, `StudyServiceImpl` et `StudyEntity`.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/controller/StudyController.java:1`, `src/main/java/com/rte_france/antares/datamanager_back/service/study/impl/StudyServiceImpl.java:1`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/StudyEntity.java:1`
- **needs_human** : false

## STRUCT-02 · resource_organization
- **value** : le changelog racine est sous `src/main/resources/db/changelog/`; il inclut les sous-arbres de versions `1.0.0` et `1.1.0`.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/resources/db/changelog/db.changelog-master.yaml:1-7`
- **needs_human** : false

## STRUCT-03 · test_location
- **value** : un test Java est observé sous le package `controller`, dans `src/test/java/com/rte_france/antares/datamanager_back/controller/StudyControllerTest.java`.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/test/java/com/rte_france/antares/datamanager_back/controller/StudyControllerTest.java:1-2`
- **needs_human** : false

## STRUCT-04 · test_resource_location
- **value** : une ressource SQL de test est observée sous `src/test/resources/db/clean_db.sql`.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/test/resources/db/clean_db.sql:1`
- **needs_human** : false

## STRUCT-05 · observed_naming_examples
- **value** : les exemples observés utilisent les suffixes `Controller`, `ServiceImpl`, `Entity` et `Test` dans les noms de classes; les packages composés `service.study.impl` et `repository.model` sont en minuscules et séparés par des points.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/controller/StudyController.java:1`, `src/main/java/com/rte_france/antares/datamanager_back/service/study/impl/StudyServiceImpl.java:1`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/StudyEntity.java:1`, `src/test/java/com/rte_france/antares/datamanager_back/controller/StudyControllerTest.java:1`
- **needs_human** : false

## open_questions
- Le point précédemment formulé comme une description exhaustive de l’organisation des modules/packages n’est pas entièrement conforme au contrat : les sources fichier:ligne disponibles ici démontrent seulement les exemples cités, pas l’ensemble de l’arborescence.
- Le comptage global des fichiers de test et la couverture de tous les sous-packages ne sont pas émis comme points : la source `facts.md` les donne par comptage/glob, sans fichier:ligne vérifiable.
- Aucun répertoire `generated`, `legacy` ou en-tête `DO NOT EDIT` n’est établi par une source fichier:ligne consultée; aucune règle « à ne pas toucher » n’est donc émise.
