# Section 3.3 — Gestion des erreurs et logs
agent: rte-extract-errors-logs
généré: 2026-12-01T16:20:40+01:00

## ERRLOG-01 · exception_strategy
- **value** : gestion centralisée par `@RestControllerAdvice` avec exceptions métier typées (`BusinessException`, `TechnicalException`), traitement séparé de `ConstraintViolationException` et repli pour `RuntimeException`; les réponses exposent un DTO d'erreur.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/exception/AntaresExceptionHandler.java:25-89`, `src/main/java/com/rte_france/antares/datamanager_back/exception/BusinessException.java:9-34`, `src/main/java/com/rte_france/antares/datamanager_back/exception/TechnicalException.java:8-17`
- **needs_human** : false

## ERRLOG-02 · structured_application_logs
- **value** : les logs applicatifs sont envoyés sur la console avec `EcsEncoder`; la configuration active inclut l'origine, les traces de pile sous forme de tableau et les marqueurs.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/resources/logback-spring.xml:3-15`
- **needs_human** : false

## ERRLOG-03 · structured_http_access_logs
- **value** : les logs d'accès HTTP utilisent `LogstashAccessEncoder` et le motif `%fullResponse`; les URLs `/actuator/health` et `/actuator/prometheus` sont filtrées de cet appender.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/resources/logback-access.xml:3-17`
- **needs_human** : false

## ERRLOG-04 · observed_log_levels
- **value** : les niveaux `error`, `warn`, `info` et `debug` sont observés dans les sources Java; le gestionnaire d'exceptions journalise notamment les erreurs métier, techniques et d'exécution au niveau `error`.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/exception/AntaresExceptionHandler.java:108-115`, `src/main/java/com/rte_france/antares/datamanager_back/service/multi_energy/impl/MultiEnergyServiceImpl.java:156`, `src/main/java/com/rte_france/antares/datamanager_back/service/scenario_builder/impl/ScenarioBuilderFileProcessorServiceImpl.java:57`, `src/main/java/com/rte_france/antares/datamanager_back/validation/TrajectoryValidationAspect.java:62`
- **needs_human** : false

## ERRLOG-05 · silent_exception_catch
- **value** : dans `FileController.getFile`, toute `Exception` est interceptée et convertie en réponse HTTP 404 sans journalisation locale.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/controller/FileController.java:30-38`
- **needs_human** : false

## ERRLOG-06 · potentially_sensitive_exception_logging
- **value** : le gestionnaire central journalise le message des exceptions et, lorsqu'il existe, la représentation de la cause racine; la présence éventuelle de données sensibles dans ces contenus doit être vérifiée.
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/exception/AntaresExceptionHandler.java:108-115`
- **needs_human** : true
- **open_questions** : Les messages d'exception ou causes racines transmis par ces lignes peuvent-ils contenir des données personnelles ou des secrets ? Vérification humaine requise; aucune valeur n'est recopiée ici.

## open_questions
- Vérifier humainement le contenu réel des messages et causes racines journalisés par `AntaresExceptionHandler` afin d'évaluer le signal de risque potentiel.
- Le périmètre observé montre aussi des captures d'exceptions locales; confirmer si les captures silencieuses, notamment dans `FileController`, sont intentionnelles.
