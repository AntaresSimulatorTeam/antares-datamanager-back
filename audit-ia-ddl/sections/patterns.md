# Section 3.2 — Patterns
agent: rte-extract-patterns
généré: 2026-12-01T16:20:40+01:00

## PATTERN-01 · lombok_constructor_injection
- **value** : Observé dans un exemple : annotation Lombok `@RequiredArgsConstructor` associée à des champs `final`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/service/adequacy/impl/AdequacyFileProcessorServiceImpl.java:32-39`
- **needs_human** : false

## PATTERN-02 · spring_data_repository_interfaces
- **value** : Observé dans un exemple : interface de dépôt annotée `@Repository` et étendant `JpaRepository`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/repository/AreaRepository.java:12-13`, `facts.md:structure`
- **needs_human** : false

## PATTERN-03 · jpa_entity_model
- **value** : Observé dans un exemple : annotation JPA `@Entity`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/repository/model/AreaEntity.java:13`, `facts.md:structure`
- **needs_human** : false

## PATTERN-04 · service_interface_implementation
- **value** : Observé dans un exemple : classe de service dont le nom se termine par `Impl` et qui implémente une interface
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/service/project/impl/ProjectServiceImpl.java:35`, `facts.md:structure`
- **needs_human** : false

## PATTERN-05 · transaction_annotation
- **value** : Observé dans des exemples : annotation Spring `@Transactional`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/service/project/impl/ProjectServiceImpl.java:121`, `src/main/java/com/rte_france/antares/datamanager_back/service/adequacy/impl/AdequacyFileProcessorServiceImpl.java:70`, `facts.md:stack.langage primaire`
- **needs_human** : false

## PATTERN-06 · constructor_injection_status
- **value** : injection par constructeur via `@RequiredArgsConstructor` observée dans un exemple — statut imposé/proscrit [à trancher]
- **nature** : prescriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/service/adequacy/impl/AdequacyFileProcessorServiceImpl.java:32`, `facts.md:stack.langage primaire`
- **needs_human** : true
- **open_questions** : un pattern fréquent peut être une dette ou un héritage, pas une convention voulue ; confirmer le statut et la représentativité de l'échantillon.

## PATTERN-07 · repository_abstraction_status
- **value** : interface Spring Data étendant `JpaRepository` observée dans un exemple — statut imposé/proscrit [à trancher]
- **nature** : prescriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/repository/AreaRepository.java:13`, `facts.md:structure`
- **needs_human** : true
- **open_questions** : confirmer humainement si cette abstraction doit être imposée, tolérée ou proscrite pour les nouveaux dépôts.

## open_questions
- Les chiffres initialement rapportés n'étaient pas suffisamment étayés et ont été retirés. Les exemples cités ne suffisent pas à établir une fréquence ni une convention normative.
