> ⚠️ **BROUILLON D'AUDIT — NON VALIDÉ.** Pré-rempli automatiquement le 2026-12-01 à partir des extractions. Rien n'est validé : les décisions relèvent de la phase 5 humaine. Les prescriptions et exemples du template ne constituent pas des règles validées. Les valeurs sont sourcées ; `[À VALIDER]` appelle une revue humaine et les placeholders conservés restent à renseigner. La §5 est inchangée. Voir `audit_report.md` et `gaps.md`.

# Référentiel d'usage IA - DDL [ORGANISATION]

> **Statut** : [BROUILLON / EN REVUE / VALIDÉ]
> **Version** : [X.Y]
> **Dernière mise à jour** : [AAAA-MM-JJ]
> **Propriétaire** : [NOM - RÔLE, ex. CoreTeam / Référent IA DDL]
> **Validé par** : [NOM SPONSOR / DIRECTION]

---

## 0. À lire avant tout - Nature et statut de ce document

Ce document est la **source de vérité unique** des règles d'usage de l'IA assistante de
développement au sein du [DÉPARTEMENT/DDL]. Il est **outil-agnostique** : il décrit *ce qui
doit être vrai* quel que soit l'assistant utilisé ([OUTIL_A], [OUTIL_B], ou tout outil futur).

**Principe directeur (règle d'or)** : on n'écrit jamais une règle métier nouvelle directement
dans la configuration d'un outil. Toute règle est d'abord ajoutée ici, puis **déclinée** dans
chaque configuration outil. Les fichiers `[CONFIG_OUTIL_A]` et `[CONFIG_OUTIL_B]` sont des
*implémentations* de ce référentiel, pas des sources concurrentes.

```
                 CE RÉFÉRENTIEL (source de vérité, neutre)
                              │
            ┌─────────────────┴─────────────────┐
            ▼                                   ▼
   [CONFIG_OUTIL_A]                      [CONFIG_OUTIL_B]
   (déclinaison idiomatique A)          (déclinaison idiomatique B)
```

Les deux configurations **ne sont jamais synchronisées entre elles**. Elles dérivent toutes
deux de ce document. Pas de génération automatique, pas de copie mécanique : chaque déclinaison
est écrite par quelqu'un qui maîtrise l'outil cible.

**Ce que ce document N'EST PAS** : un tutoriel d'initiation à l'IA, une documentation produit
des outils, ni un guide de prompt engineering générique. Il présuppose la maîtrise technique.

---

## 1. Périmètre et autorité

| Élément | Valeur |
| :--- | :--- |
| Population couverte | [ex. développeurs-concepteurs internes du DDL] |
| Population exclue | [ex. prestataires externes, autres départements] |
| Outils dans le périmètre | [OUTIL_A], [OUTIL_B] |
| Outils hors périmètre | [ex. tout outil non déployé sur le poste standard] |
| Stacks concernées | [ex. Java/Spring, Python/NumPy, ...] |
| Niveau d'application | [Obligatoire / Recommandé / Indicatif] par rubrique (voir marquage `[NIVEAU]`) |
| Sanction du non-respect | [ex. revue bloquante / alerte CoreTeam / aucune] |

**Marquage de niveau** utilisé dans tout le document :
- `[MUST]` - règle bloquante, non négociable (typiquement sécurité, IP, conformité)
- `[SHOULD]` - forte recommandation, dérogation documentée possible
- `[MAY]` - bonne pratique, à l'appréciation de l'équipe/du dev

---

## 2. Contexte projet à injecter dans l'assistant

> Ces éléments répondent à : *« Que doit savoir l'assistant sur NOTRE contexte pour être
> pertinent ? »* C'est le cœur de la valeur d'une config IA bien tenue.

### 2.1 Identité technique du projet/dépôt

- **Nom du projet** : `antares-datamanager-back` _(source : `pom.xml:12-14`)_
- **Domaine métier** : [ex. gestion réseau électrique, calcul de flux, ...]
- **Langages** : Java 21 ; 421 fichiers Java principaux et 171 fichiers Java de test, auxiliaires inclus _(source : `pom.xml:30-32`, `facts.md:stack.langage primaire`, `facts.md:stack.sources Java totales` ; STACK-02, STACK-03)_
- **Frameworks majeurs** : Spring Boot 3.2.7 _(source : `pom.xml:5-9` ; STACK-05)_
- **Gestionnaire de dépendances** : Maven avec wrapper `mvnw` _(source : `facts.md:stack.build tool` ; STACK-01, STACK-04)_
- **Cibles d'exécution** : compilation Java source et cible 21 _(source : `pom.xml:30-32` ; STACK-06)_ ; [À VALIDER : cible d'exécution effective non établie · source : `audit-ia-ddl/sections/stack.md` · revue requise]
- **Architecture dominante** : [ex. hexagonale, microservices, monolithe modulaire]

### 2.2 Conventions de structure

- Organisation des packages/modules : exemples observés : `controller`, `service.study.impl`, `repository.model` ; changelog racine sous `src/main/resources/db/changelog/`, incluant `1.0.0` et `1.1.0` _(source : `src/main/java/com/rte_france/antares/datamanager_back/controller/StudyController.java:1`, `src/main/java/com/rte_france/antares/datamanager_back/service/study/impl/StudyServiceImpl.java:1`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/StudyEntity.java:1`, `src/main/resources/db/changelog/db.changelog-master.yaml:1-7` ; STRUCT-01, STRUCT-02)_. Organisation exhaustive [À VALIDER].
- Emplacement des tests : exemple Java sous `src/test/java/com/rte_france/antares/datamanager_back/controller/` et ressource SQL sous `src/test/resources/db/` _(source : `src/test/java/com/rte_france/antares/datamanager_back/controller/StudyControllerTest.java:1-2`, `src/test/resources/db/clean_db.sql:1` ; STRUCT-03, STRUCT-04)_
- Nommage des fichiers/classes : exemples de suffixes `Controller`, `ServiceImpl`, `Entity`, `Test` et de packages en minuscules séparés par des points ; convention générale [À VALIDER] _(source : `src/main/java/com/rte_france/antares/datamanager_back/controller/StudyController.java:1`, `src/main/java/com/rte_france/antares/datamanager_back/service/study/impl/StudyServiceImpl.java:1`, `src/main/java/com/rte_france/antares/datamanager_back/repository/model/StudyEntity.java:1`, `src/test/java/com/rte_france/antares/datamanager_back/controller/StudyControllerTest.java:1` ; STRUCT-05)_
- Ce que l'assistant ne doit JAMAIS toucher sans demande explicite : `[CHEMIN_1]`, `[CHEMIN_2]`
  (ex. code généré, migrations figées, modules legacy gelés)

### 2.3 Glossaire métier indispensable

> L'assistant produit du code aberrant s'il ignore le vocabulaire métier. Lister ici les
> 10-30 termes que tout nouvel arrivant doit connaître.

| Terme | Définition courte | Ne pas confondre avec |
| :--- | :--- | :--- |
| [À VALIDER : `Area` · source : `src/main/java/com/rte_france/antares/datamanager_back/dto/AreaDTO.java:15` · revue requise ; GLOSS-01] | [À VALIDER : définition métier] | [À VALIDER : distinction] |
| [À VALIDER : `Study` · source : `src/main/java/com/rte_france/antares/datamanager_back/dto/StudyDTO.java:16` · revue requise ; GLOSS-02] | [À VALIDER : définition métier] | [À VALIDER : distinction] |
| [À VALIDER : `Trajectory` · source : `src/main/java/com/rte_france/antares/datamanager_back/dto/TrajectoryDTO.java:16` · revue requise ; GLOSS-03] | [À VALIDER : définition métier] | [À VALIDER : distinction] |
| [À VALIDER : `Hydro` · source : `src/main/java/com/rte_france/antares/datamanager_back/service/hydro/HydroFileProcessorService.java:8` · revue requise ; GLOSS-04] | [À VALIDER : définition métier] | [À VALIDER : distinction] |
| [À VALIDER : `Thermal` · source : `src/main/java/com/rte_france/antares/datamanager_back/service/thermal/ThermalFileProcessorService.java:11` · revue requise ; GLOSS-05] | [À VALIDER : définition métier] | [À VALIDER : distinction] |
| [À VALIDER : `Nuclear` · source : `src/main/java/com/rte_france/antares/datamanager_back/controller/NuclearController.java:27` · revue requise ; GLOSS-06] | [À VALIDER : définition métier] | [À VALIDER : distinction] |
| [À VALIDER : `Flowbased` · source : `src/main/java/com/rte_france/antares/datamanager_back/controller/FlowbasedController.java:30` · revue requise ; GLOSS-07] | [À VALIDER : définition métier] | [À VALIDER : distinction] |
| [À VALIDER : `Dsr` · source : `src/main/java/com/rte_france/antares/datamanager_back/controller/DsrController.java:32` · confiance moyenne ; revue requise ; GLOSS-08] | [À VALIDER : développement et définition] | [À VALIDER : distinction] |
| [À VALIDER : `P2G` · source : `src/main/java/com/rte_france/antares/datamanager_back/controller/P2GController.java:31` · confiance moyenne ; revue requise ; GLOSS-09] | [À VALIDER : développement et définition] | [À VALIDER : distinction] |
| [À VALIDER : `StStorage` · source : `src/main/java/com/rte_france/antares/datamanager_back/controller/StStorageController.java:32` · confiance moyenne ; revue requise ; GLOSS-10] | [À VALIDER : intitulé et définition] | [À VALIDER : distinction] |
| [À VALIDER : `Adequacy` · source : `src/main/java/com/rte_france/antares/datamanager_back/controller/AdequacyController.java:30` · revue requise ; GLOSS-11] | [À VALIDER : définition métier] | [À VALIDER : distinction] |
| [À VALIDER : `ScenarioBuilder` · source : `src/main/java/com/rte_france/antares/datamanager_back/controller/ScenarioBuilderController.java:35` · revue requise ; GLOSS-12] | [À VALIDER : définition métier] | [À VALIDER : distinction] |
| [À VALIDER : `Cluster` · source : `src/main/java/com/rte_france/antares/datamanager_back/repository/model/ClusterEntity.java:13` · revue requise ; GLOSS-13] | [À VALIDER : définition métier] | [À VALIDER : distinction] |
| [À VALIDER : `Load` · source : `src/main/java/com/rte_france/antares/datamanager_back/repository/model/LoadEntity.java:19` · revue requise ; GLOSS-14] | [À VALIDER : définition métier] | [À VALIDER : distinction] |
| [À VALIDER : `Link` · source : `src/main/java/com/rte_france/antares/datamanager_back/repository/model/LinkEntity.java:15` · revue requise ; GLOSS-15] | [À VALIDER : définition métier] | [À VALIDER : distinction et sous-types] |
| ... | ... | ... |

---

## 3. Conventions de code [SHOULD/MUST selon item]

### 3.1 Style et formatage

- Formateur de référence : Spotless et Checkstyle non détectés dans `pom.xml`, aucun `.editorconfig` ou `checkstyle*.xml` détecté lors du repérage _(source : `facts.md:formatting_lint` ; FMT-01, FMT-02)_ ; [À VALIDER : formateur et fichier de configuration éventuels · source : `audit-ia-ddl/sections/formatting.md` · revue requise]
- L'assistant doit produire du code **déjà conforme** au formateur. `[SHOULD]`
- Largeur de ligne, indentation, imports : [RÈGLES ou renvoi au fichier de config]

### 3.2 Patterns imposés et patterns proscrits

> Les trois premières lignes sont des exemples inchangés du template, pas des constats ou décisions. Les observations ci-dessous ne déterminent aucun statut normatif.

| Pattern | Statut | Raison | Niveau |
| :--- | :--- | :--- | :--- |
| [ex. injection par constructeur] | Imposé | [RAISON] | `[MUST]` |
| [ex. champ statique mutable] | Proscrit | [RAISON] | `[MUST]` |
| [ex. Lombok @Data sur entités] | Proscrit | [RAISON] | `[SHOULD]` |
| Exemple `@RequiredArgsConstructor` et champs `final` _(source : `src/main/java/com/rte_france/antares/datamanager_back/service/adequacy/impl/AdequacyFileProcessorServiceImpl.java:32-39` ; PATTERN-01)_ | [À VALIDER : statut imposé, toléré ou proscrit · source : `src/main/java/com/rte_france/antares/datamanager_back/service/adequacy/impl/AdequacyFileProcessorServiceImpl.java:32` · norme proposée ; revue requise ; PATTERN-06] | [RAISON] | `[NIVEAU]` |
| Exemple de dépôt `@Repository` étendant `JpaRepository` _(source : `src/main/java/com/rte_france/antares/datamanager_back/repository/AreaRepository.java:12-13` ; PATTERN-02)_ | [À VALIDER : statut imposé, toléré ou proscrit · source : `src/main/java/com/rte_france/antares/datamanager_back/repository/AreaRepository.java:13` · norme proposée ; revue requise ; PATTERN-07] | [RAISON] | `[NIVEAU]` |
| Exemple d'annotation JPA `@Entity` _(source : `src/main/java/com/rte_france/antares/datamanager_back/repository/model/AreaEntity.java:13` ; PATTERN-03)_ | [STATUT] | [RAISON] | `[NIVEAU]` |
| Exemple de service `Impl` implémentant une interface _(source : `src/main/java/com/rte_france/antares/datamanager_back/service/project/impl/ProjectServiceImpl.java:35` ; PATTERN-04)_ | [STATUT] | [RAISON] | `[NIVEAU]` |
| Exemples d'annotation Spring `@Transactional` _(source : `src/main/java/com/rte_france/antares/datamanager_back/service/project/impl/ProjectServiceImpl.java:121`, `src/main/java/com/rte_france/antares/datamanager_back/service/adequacy/impl/AdequacyFileProcessorServiceImpl.java:70` ; PATTERN-05)_ | [STATUT] | [RAISON] | `[NIVEAU]` |

### 3.3 Gestion des erreurs et logs

- Stratégie d'exceptions : gestion centralisée par `@RestControllerAdvice`, exceptions `BusinessException` et `TechnicalException`, traitement de `ConstraintViolationException`, repli `RuntimeException` et DTO d'erreur _(source : `src/main/java/com/rte_france/antares/datamanager_back/exception/AntaresExceptionHandler.java:25-89`, `src/main/java/com/rte_france/antares/datamanager_back/exception/BusinessException.java:9-34`, `src/main/java/com/rte_france/antares/datamanager_back/exception/TechnicalException.java:8-17` ; ERRLOG-01)_. Exemple local : `FileController.getFile` intercepte `Exception` et renvoie HTTP 404 sans journalisation locale _(source : `src/main/java/com/rte_france/antares/datamanager_back/controller/FileController.java:30-38` ; ERRLOG-05)_ ; intention [À VALIDER].
- Format de log imposé : observation, non norme : console avec `EcsEncoder`, origine, traces en tableau et marqueurs ; accès HTTP avec `LogstashAccessEncoder`, motif `%fullResponse` et filtrage de `/actuator/health` et `/actuator/prometheus` ; niveaux `error`, `warn`, `info`, `debug` observés _(source : `src/main/resources/logback-spring.xml:3-15`, `src/main/resources/logback-access.xml:3-17`, `src/main/java/com/rte_france/antares/datamanager_back/exception/AntaresExceptionHandler.java:108-115`, `src/main/java/com/rte_france/antares/datamanager_back/service/multi_energy/impl/MultiEnergyServiceImpl.java:156`, `src/main/java/com/rte_france/antares/datamanager_back/service/scenario_builder/impl/ScenarioBuilderFileProcessorServiceImpl.java:57`, `src/main/java/com/rte_france/antares/datamanager_back/validation/TrajectoryValidationAspect.java:62` ; ERRLOG-02 à ERRLOG-04)_ ; format imposé [À VALIDER] `[MUST]`
- L'assistant ne doit jamais : [ex. logger un secret, avaler une exception]

### 3.4 Idiomes spécifiques à la stack

> Les pièges que seul un expert de VOTRE base connaît. Très haute valeur pour la config IA.

- [ex. « Toujours utiliser [API_MAISON] et jamais [API_STANDARD] pour X, car Y »]
- [ex. « Les dates manipulées via [LIB], jamais via [LIB_ALT] »]
- [IDIOME_N]

---

## 4. Tests [MUST sur le principe, SHOULD sur les modalités]

- Framework de test : JUnit Jupiter ; dépendances de test Spring Boot, Spring LDAP et Spring Integration configurées _(source : `facts.md:tests.framework`, `facts.md:tests.spring_test_dependencies`, `pom.xml:92-94`, `pom.xml:157-164` ; TEST-01)_
- Couverture minimale attendue : [X %] sur [périmètre]. JaCoCo Maven 0.8.10 configuré, rapport XML référencé et exclusions configurées _(source : `pom.xml:39-41`, `pom.xml:263-285`, `facts.md:couverture.rapport_jacoco` ; TEST-04)_ ; seuil explicite non détecté. 167 fichiers nommés `*Test.java` ou `*Tests.java` pour 421 fichiers Java principaux, soit environ 39,7 % ; ce ratio de noms de fichiers **n'est pas une couverture de code** _(source : `facts.md:tests.fichiers de test Java`, `facts.md:stack.langage primaire` ; TEST-02)_.
- L'assistant doit, à chaque génération de code de production, **proposer les tests associés**. `[SHOULD]`
- Style de test imposé : exemples hétérogènes de noms de scénarios, commentaires Given/When/Then, assertions JUnit Jupiter ou AssertJ _(source : `src/test/java/com/rte_france/antares/datamanager_back/validation/StudyGenerationCheckAspectTest.java:50-214`, `src/test/java/com/rte_france/antares/datamanager_back/validation/TrajectoryValidationAspectTest.java:45-150`, `src/test/java/com/rte_france/antares/datamanager_back/service/ThermalPropertiesAssemblerServiceTest.java:83-120`, `src/test/java/com/rte_france/antares/datamanager_back/repository/WarningRepositoryTest.java:10-40` ; TEST-03)_ ; style imposé [À VALIDER].
- Données de test : [ex. builders maison, jamais de données réelles, jamais de PII] `[MUST]`
- Mocking : Mockito observé pour les doublures et vérifications _(source : `src/test/java/com/rte_france/antares/datamanager_back/validation/StudyGenerationCheckAspectTest.java:50-214`, `src/test/java/com/rte_france/antares/datamanager_back/validation/TrajectoryValidationAspectTest.java:45-150` ; TEST-03)_ ; règles [À VALIDER].
- Tests interdits / inutiles : [ex. tests de getters/setters]

---

## 5. Sécurité, propriété intellectuelle et conformité [MUST - non négociable]

> **Rubrique critique.** C'est ici que se joue l'essentiel du risque lié à l'IA. Toute règle
> de cette section est `[MUST]` par défaut. Elle doit être **identique en substance** dans
> les deux déclinaisons outil, sans exception ni oubli.

### 5.1 Données qui ne doivent JAMAIS être envoyées à un assistant IA

- [ex. secrets, clés, tokens, mots de passe, certificats]
- [ex. données à caractère personnel (PII)]
- [ex. données métier sensibles / classifiées [NIVEAU_CLASSIFICATION]]
- [ex. code soumis à clause contractuelle de confidentialité spécifique]
- [CATÉGORIE_N]

### 5.2 Outils et modes autorisés / interdits

| Usage | Statut | Condition |
| :--- | :--- | :--- |
| [ex. assistant sur code interne non sensible] | Autorisé | [CONDITION] |
| [ex. assistant sur dépôt classifié [NIVEAU]] | Interdit | - |
| [ex. envoi de logs de production à l'IA] | Interdit | - |
| [ex. outil IA hors poste standard] | Interdit | - |
| [USAGE_N] | [STATUT] | [CONDITION] |

### 5.3 Traçabilité et responsabilité

- Le développeur reste **responsable** du code produit avec assistance IA. `[MUST]`
- Tout code généré par IA est **relu et compris** avant commit - jamais de commit « à l'aveugle ». `[MUST]`
- Marquage des contributions IA : [ex. mention dans le message de commit / aucune / convention X]
- Référence à la charte IA [ORGANISATION] : [LIEN / RÉFÉRENCE DOCUMENTAIRE]

### 5.4 Licences et provenance du code suggéré

- Vigilance sur les suggestions reproduisant du code sous licence incompatible. `[MUST]`
- Conduite en cas de doute sur l'origine d'une suggestion : [PROCÉDURE]

---

## 6. Cas d'usage prioritaires de l'assistant [contexte, pas obligation]

> Ce que l'on attend de l'IA en priorité dans ce contexte. Aligne les attentes et oriente la
> config. À mapper sur vos cas d'usage co-identifiés.

| # | Cas d'usage | Attendu | Limite / vigilance |
| :--- | :--- | :--- | :--- |
| 1 | [ex. revue de code augmentée] | [ATTENDU] | [LIMITE] |
| 2 | [ex. génération de tests] | [ATTENDU] | [LIMITE] |
| 3 | [ex. assistant documentaire] | [ATTENDU] | [LIMITE] |
| 4 | [ex. analyse de logs] | [ATTENDU] | [LIMITE] |

---

## 7. Comportement attendu de l'assistant [SHOULD]

> Instructions de posture à décliner dans chaque config. Formulées de façon neutre.

- Langue des réponses et commentaires de code : [ex. français pour commentaires, anglais pour code]
- Niveau de verbosité attendu : [ex. concis, pas de réexplication du code évident]
- Quand proposer une alternative vs appliquer directement : [RÈGLE]
- Toujours signaler quand une suggestion touche à : [sécurité / perf / migration / API publique]
- Ne jamais inventer : [ex. API inexistantes, dépendances non présentes dans le projet] `[MUST]`
- En cas d'incertitude : [ex. poser la question plutôt que deviner]

---

## 8. Scoping par chemin (instructions ciblées) [contexte technique]

> Certaines règles ne s'appliquent qu'à certains répertoires. Le référentiel les décrit de
> façon neutre ; chaque outil les implémente avec son propre mécanisme (voir §10).

> Les trois premières lignes sont des exemples du template. Les globs suivants sont des candidats descriptifs, non des règles établies.

| Chemin / glob | Règles spécifiques applicables |
| :--- | :--- |
| `[ex. src/api/**]` | [ex. conventions REST, versionnage, contrats] |
| `[ex. **/migration/**]` | [ex. jamais de modification rétroactive, append-only] |
| `[ex. **/legacy/**]` | [ex. hors périmètre IA, ne pas refactorer] |
| `src/main/java/**` _(source : `src/main/java/com/rte_france/antares/datamanager_back/PegaseBackApplication.java:1` ; SCOPE-01)_ | [À VALIDER : règle éventuelle · source : `src/main/java/com/rte_france/antares/datamanager_back/PegaseBackApplication.java:1` · norme proposée ; revue requise ; SCOPE-07] |
| `src/test/**` _(source : `src/test/resources/db/init_db.sql:1` ; SCOPE-02)_ | [À VALIDER : règle éventuelle · source : `src/test/resources/db/init_db.sql:1` · norme proposée ; revue requise ; SCOPE-08] |
| `src/main/resources/db/changelog/**` _(source : `src/main/resources/db/changelog/db.changelog-master.yaml:1` ; SCOPE-03)_ | [À VALIDER : règle éventuelle · source : `src/main/resources/db/changelog/db.changelog-master.yaml:1` · norme proposée ; revue requise ; SCOPE-09] |
| `pegase-env-local/**` _(source : `pegase-env-local/1-docker/keycloak/oidc-docker-compose.yml:1`, `pegase-env-local/sql_utils/init_project.sql:1` ; SCOPE-04)_ | [À VALIDER : règle éventuelle · source : `pegase-env-local/1-docker/keycloak/oidc-docker-compose.yml:1`, `pegase-env-local/sql_utils/init_project.sql:1` · norme proposée ; revue requise ; SCOPE-10] |
| `docs/**` _(source : `docs/functional-documentation/flowbased.md:1`, `docs/functional-documentation/thermal.md:1` ; SCOPE-05)_ | [À VALIDER : règle éventuelle · source : `docs/functional-documentation/flowbased.md:1`, `docs/functional-documentation/thermal.md:1` · norme proposée ; revue requise ; SCOPE-11] |
| `.github/**` _(source : `.github/workflows/sonar.yml:1`, `.github/skills/rte-extract-scoping/SKILL.md:1` ; SCOPE-06)_ | [À VALIDER : règle éventuelle · source : `.github/workflows/sonar.yml:1`, `.github/skills/rte-extract-scoping/SKILL.md:1` · norme proposée ; revue requise ; SCOPE-12] |

---

## 9. Serveurs MCP et intégrations [le cas échéant]

> Si des serveurs MCP (ou intégrations équivalentes) sont autorisés, les lister ici une fois,
> de façon neutre. Chaque outil les configure ensuite à sa manière.

| Intégration | Usage | Statut | Données accessibles | Niveau |
| :--- | :--- | :--- | :--- | :--- |
| [ex. MCP interne X] | [USAGE] | [Autorisé/Interdit] | [PÉRIMÈTRE] | `[MUST/SHOULD]` |
| [INTÉGRATION_N] | ... | ... | ... | ... |

**Règle** : aucune intégration n'accède à [DONNÉES SENSIBLES §5.1] sans validation [AUTORITÉ]. `[MUST]`

---

## 10. Tableau de transposition vers les outils

> Le pont entre ce référentiel et les configs réelles. Précise, pour chaque rubrique, OÙ et
> COMMENT elle se décline dans chaque outil. C'est l'outil de travail de la CoreTeam.

État observé, sans établir de transposition :
- Pack de skills d'audit `rte-*` sous `.github/skills/`, installé dans cette session avant l'audit ; il ne prouve pas l'état antérieur _(source : `.github/skills/rte-audit-referentiel/SKILL.md:1-4`, `.github/skills/rte-collect-facts/SKILL.md:1-4`, `.github/skills/rte-assemble-referentiel/SKILL.md:1-4` ; AICONF-01)_.
- Skill de documentation fonctionnelle Pegase sous `.github/skills/functional_documentation/` _(source : `.github/skills/functional_documentation/SKILL.md:1-12` ; AICONF-02)_.
- Aucun `.junie/`, `.github/copilot-instructions.md`, `*.instructions.md`, `.mcp.json` ou `.vscode/mcp.json` trouvé lors du repérage _(source : `facts.md:existing_ai_config`, `.junie/`, `.github/`, `.github/skills/` ; AICONF-03)_. Cette recherche ne démontre ni absence de toute configuration ni état antérieur à l'installation.

| Rubrique de ce référentiel | Déclinaison [OUTIL_A] | Déclinaison [OUTIL_B] | Remarque de transposition |
| :--- | :--- | :--- | :--- |
| §2 Contexte projet | [FICHIER/SECTION] ; skills observés sous `.github/skills/` _(source : `.github/skills/functional_documentation/SKILL.md:1-4`, `.github/skills/rte-audit-referentiel/SKILL.md:1-4` ; AICONF-01, AICONF-02)_ | [FICHIER/SECTION] ; `.junie/` non détecté _(source : `facts.md:existing_ai_config` ; AICONF-03)_ | [ex. même contenu, format adapté] ; transposition effective [À VALIDER] |
| §3 Conventions code | [FICHIER/SECTION] | [FICHIER/SECTION] | [REMARQUE] |
| §4 Tests | [FICHIER/SECTION] | [FICHIER/SECTION] | [REMARQUE] |
| §5 Sécurité/IP `[MUST]` | [FICHIER/SECTION] | [FICHIER/SECTION] | **Identique en substance, vérifié à chaque revue** |
| §7 Comportement | [FICHIER/SECTION] | [FICHIER/SECTION] | [REMARQUE] |
| §8 Scoping par chemin | [MÉCANISME OUTIL_A] | [MÉCANISME OUTIL_B] | [ex. un outil supporte le glob natif, l'autre non] |
| §9 MCP / intégrations | [FICHIER/SECTION] | [FICHIER/SECTION] | [REMARQUE] |

**Fonctionnalités sans équivalent** (à documenter pour éviter les fausses attentes) :
- [FONCTIONNALITÉ_OUTIL_A] : pas d'équivalent dans [OUTIL_B] → [contournement ou « non couvert »]
- [FONCTIONNALITÉ_OUTIL_B] : pas d'équivalent dans [OUTIL_A] → [contournement ou « non couvert »]

---

## 11. Gouvernance du référentiel

### 11.1 Cycle de vie

- **Qui peut proposer une modification** : [ex. tout dev via PR sur ce dépôt]
- **Qui valide** : [ex. CoreTeam en revue mensuelle]
- **Cadence de revue** : [ex. mensuelle, alignée sur les REX]
- **Versionnage** : [ex. SemVer, changelog en §12]

### 11.2 Processus de mise à jour (règle d'or appliquée)

1. Proposer la règle **ici** (PR sur ce document).
2. Revue et validation par [AUTORITÉ].
3. Décliner dans [CONFIG_OUTIL_A] et [CONFIG_OUTIL_B] (PR liée).
4. La CoreTeam vérifie la **fidélité** des deux déclinaisons au référentiel.
5. Communication aux équipes : [CANAL].

### 11.3 Rôles

| Rôle | Responsabilité vis-à-vis du référentiel |
| :--- | :--- |
| [ex. CoreTeam / Ambassadeurs] | Gardiens de la fidélité des déclinaisons, animation des REX |
| [ex. Tech Leads] | Co-auteurs des règles, garants sur leur périmètre |
| [ex. Référent sécurité] | Validation de la §5 (Sécurité/IP) |
| [ex. Sponsor] | Validation des évolutions majeures |

---

## 12. Journal des modifications

| Version | Date | Auteur | Nature du changement |
| :--- | :--- | :--- | :--- |
| [X.Y] | [AAAA-MM-JJ] | [NOM] | [DESCRIPTION] |
| ... | ... | ... | ... |

---

## Annexe A - Checklist de revue d'une déclinaison outil

> À utiliser par la CoreTeam pour vérifier qu'une config outil est fidèle au référentiel.

- [ ] Toute règle `[MUST]` de la §5 (Sécurité/IP) est présente et de substance identique
- [ ] Le contexte projet (§2) est à jour par rapport au dépôt réel
- [ ] Aucune règle métier ne figure dans la config sans exister dans ce référentiel
- [ ] Le scoping par chemin (§8) est implémenté selon le mécanisme de l'outil, ou son absence est documentée
- [ ] Les fonctionnalités sans équivalent (§10) n'ont pas créé de fausse attente
- [ ] La version du référentiel sur laquelle s'appuie la config est tracée
