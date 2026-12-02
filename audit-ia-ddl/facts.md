# facts.md — Collecte Phase 1 (audit IA DDL)
> Faits observés uniquement. Aucune inférence de qualité ni de norme. À confronter au référentiel
> (extraction) puis à valider humainement.
- dépôt : antares-datamanager-back · généré : 2026-12-01T16:14:51+01:00

## stack
| élément | valeur | source |
| :-- | :-- | :-- |
| stacks détectées | java-maven | `pom.xml` |
| langage primaire | java (421 fichiers dans `src/main/java`) | glob `src/main/java/**/*.java` |
| sources Java totales | 592 (421 principales + 171 dans les tests, auxiliaires inclus) | globs `src/main/java/**/*.java`, `src/test/java/**/*.java` |
| build tool | Maven | `pom.xml`; wrapper `mvnw` présent |
| version Java | 21 | `pom.xml:30-32` |
| Spring | Spring Boot 3.2.7 | `pom.xml:5-9` |
| artefact Maven | `1.5.0-rc` | `pom.xml:11-12` |

## source_counts · structure · formatting_lint · tests · existing_ai_config
| rubrique | élément | valeur | source |
| :-- | :-- | :-- | :-- |
| structure | dossiers de premier niveau | `.github`, `.idea`, `.mvn`, `.sonarlint`, `audit-ia-ddl`, `docs`, `home`, `in_progress`, `pegase-env-local`, `src`, `output`, `tmp` | repérage racine |
| structure | `src/` présent | oui | racine |
| structure | `README*` présent | oui : `README.md` | racine |
| structure | `CONTRIBUTING*` présent | non détecté | racine |
| formatting_lint | `.editorconfig` | non détecté | racine/arborescence excluant les exclusions |
| formatting_lint | Spotless | non détecté | `pom.xml` |
| formatting_lint | Checkstyle | non détecté | `pom.xml`; aucun `checkstyle*.xml` détecté |
| formatting_lint | formatage/lint Node/Python/Rust | non détecté | aucun manifeste correspondant détecté |
| tests | framework JUnit | JUnit Jupiter détecté | `pom.xml:193-194` |
| tests | dépendances de test Spring | Spring Boot, Spring LDAP et Spring Integration test | `pom.xml:92-94`, `pom.xml:157-164` |
| tests | fichiers de test Java | 167 | globs `src/test/**/*Test.java` (166), `src/test/**/*Tests.java` (1) |
| tests | autre type de test détecté | non détecté | glob des patterns JavaScript/TypeScript/Python/Go définis |
| couverture | JaCoCo Maven | configuré, version 0.8.10 | `pom.xml:263-265` |
| couverture | rapport JaCoCo référencé | `target/site/jacoco/jacoco.xml` | `pom.xml:39-41` |
| couverture | fichier jacoco XML présent | non détecté | aucun `jacoco*.xml` détecté hors exclusions |
| existing_ai_config | `.junie/guidelines.md` ou dossier `.junie/` | non détecté | `.junie/` absent |
| existing_ai_config | `.github/copilot-instructions.md` | non détecté | `.github/` |
| existing_ai_config | `*.instructions.md` | non détecté | arborescence |
| existing_ai_config | `.mcp.json` / `.vscode/mcp.json` | non détecté | arborescence |
| existing_ai_config | skills Copilot | `functional_documentation` et 13 skills `rte-*` dans `.github/skills/` ; pack `rte-*` installé au cours de cette session avant l'audit | `.github/skills/functional_documentation/SKILL.md:1-4`, `.github/skills/rte-audit-referentiel/SKILL.md:1-4` |

## security_signals_TO_VERIFY
| signal | valeur | note |
| :-- | :-- | :-- |
| `.gitignore` présent | oui | `.gitignore` |
| fichiers `.env` | 0 | aucun fichier nommé `.env*` détecté |
| fichiers avec motif de secret possible | 8 fichiers | chemins listés ci-dessous ; valeurs JAMAIS recopiées |

Chemins bruts correspondant au motif `(api[_-]?key|secret|password|token)` suivi de `=`/`:` puis d'une chaîne d'au moins 12 caractères :
- `mvnw`
- `create-db.sh`
- `pegase-env-local/1-docker/keycloak/oidc-docker-compose.yml`
- `src/main/resources/application.properties`
- `pegase-env-local/1-docker/postgre/postgre-docker-compose.yml`
- `pegase-env-local/1-docker/postgre/create-db.sh`
- `src/main/java/com/rte_france/antares/datamanager_back/service/res/impl/ResDomainRules.java`
- `src/main/java/com/rte_france/antares/datamanager_back/configuration/gaia/PropertyManagement.java`

Ces correspondances sont à vérifier ; elles peuvent être des faux positifs, exemples, fixtures ou placeholders.
