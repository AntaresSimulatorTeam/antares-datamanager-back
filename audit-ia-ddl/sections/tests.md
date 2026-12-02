# Section 4 — Tests
agent: rte-extract-tests
généré: 2026-12-01T16:20:40+01:00

## TEST-01 · test_framework
- **value** : JUnit Jupiter détecté ; des dépendances de test Spring Boot, Spring LDAP et Spring Integration sont également configurées
- **nature** : descriptif
- **confidence** : haute
- **sources** : `facts.md:tests.framework`, `facts.md:tests.spring_test_dependencies`, `pom.xml:92-94`, `pom.xml:157-164`
- **needs_human** : false

## TEST-02 · test_file_count_and_ratio
- **value** : 167 fichiers correspondant aux motifs `*Test.java` (166) et `*Tests.java` (1) ; 4 autres fichiers Java auxiliaires sont présents dans `src/test/java`, soit 171 fichiers Java présents sous `src/test/java` (dont 4 fichiers auxiliaires/configuration). Les sources principales `src/main/java` comptent 421 fichiers Java ; le ratio fichiers nommés `*Test.java`/`*Tests.java` par rapport aux sources principales est d’environ 39,7 % (167/421).
- **nature** : descriptif
- **confidence** : haute
- **sources** : `facts.md:tests.fichiers de test Java`, `facts.md:stack.langage primaire`, `facts.md:stack.sources Java totales`
- **needs_human** : false

## TEST-03 · test_style
- **value** : style hétérogène observé : méthodes de test nommées selon des scénarios (`..._when_...`, `..._should...`), organisation Given/When/Then explicitement commentée dans certains tests, et assertions JUnit Jupiter ou AssertJ ; Mockito est utilisé pour les doublures et vérifications
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/test/java/com/rte_france/antares/datamanager_back/validation/StudyGenerationCheckAspectTest.java:50-214`, `src/test/java/com/rte_france/antares/datamanager_back/validation/TrajectoryValidationAspectTest.java:45-150`, `src/test/java/com/rte_france/antares/datamanager_back/service/ThermalPropertiesAssemblerServiceTest.java:83-120`, `src/test/java/com/rte_france/antares/datamanager_back/repository/WarningRepositoryTest.java:10-40`
- **needs_human** : false

## TEST-04 · coverage_configuration
- **value** : JaCoCo Maven est configuré en version 0.8.10 ; un rapport XML est référencé sous `target/site/jacoco/jacoco.xml` et des exclusions de packages/classes sont configurées
- **nature** : descriptif
- **confidence** : haute
- **sources** : `facts.md:couverture.jacoco_maven`, `facts.md:couverture.rapport_jacoco`, `pom.xml:39-41`, `pom.xml:263-285`
- **needs_human** : false

## open_questions
- Aucun seuil de couverture explicite n’a été trouvé dans la configuration JaCoCo observée ; le seuil éventuellement attendu reste à définir et valider humainement.
