# Section 8 — Scoping par chemin
agent: rte-extract-scoping
généré: 2026-12-01T16:23:37+01:00

## SCOPE-01 · main_java_sources_glob
- **value** : `src/main/java/**` — le dépôt contient des sources Java principales sous `src/main/java/`.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/PegaseBackApplication.java:1`
- **needs_human** : false

## SCOPE-02 · test_sources_glob
- **value** : `src/test/**` — le dépôt contient des sources et ressources de test sous `src/test/`.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/test/resources/db/init_db.sql:1`
- **needs_human** : false

## SCOPE-03 · database_changelog_glob
- **value** : `src/main/resources/db/changelog/**` — l'arborescence contient des changelogs sous `1.0.0`, `1.1.0` et à la racine du répertoire.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `src/main/resources/db/changelog/1.0.0/db.changelog-1.0.0.yaml:1`, `src/main/resources/db/changelog/1.1.0/db.changelog-1.1.0.yaml:1`, `src/main/resources/db/changelog/db.changelog-master.yaml:1`
- **needs_human** : false

## SCOPE-04 · local_environment_glob
- **value** : `pegase-env-local/**` — l'arborescence contient des répertoires d'environnement local Docker et SQL.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `pegase-env-local/1-docker/keycloak/oidc-docker-compose.yml:1`, `pegase-env-local/1-docker/postgre/postgre-docker-compose.yml:1`, `pegase-env-local/sql_utils/init_project.sql:1`
- **needs_human** : false

## SCOPE-05 · documentation_glob
- **value** : `docs/**` — le dépôt contient `docs/functional-documentation/` et des documents Markdown.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `docs/functional-documentation/flowbased.md:1`, `docs/functional-documentation/thermal.md:1`
- **needs_human** : false

## SCOPE-06 · github_metadata_glob
- **value** : `.github/**` — l'arborescence contient un workflow et les skills d'audit sous `.github/`.
- **nature** : descriptif
- **confidence** : haute
- **sources** : `.github/workflows/sonar.yml:1`, `.github/skills/rte-extract-scoping/SKILL.md:1`
- **needs_human** : false

## SCOPE-07 · main_java_rule
- **value** : règle applicable à `src/main/java/**` [à trancher]
- **nature** : prescriptif
- **confidence** : haute
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/PegaseBackApplication.java:1`
- **needs_human** : true
- **open_questions** : déterminer humainement la règle éventuelle applicable à ce glob ; aucune règle n'est déduite de l'arborescence.

## SCOPE-08 · test_rule
- **value** : règle applicable à `src/test/**` [à trancher]
- **nature** : prescriptif
- **confidence** : haute
- **sources** : `src/test/resources/db/init_db.sql:1`
- **needs_human** : true
- **open_questions** : déterminer humainement la règle éventuelle applicable à ce glob ; aucune règle n'est déduite de l'arborescence.

## SCOPE-09 · database_changelog_rule
- **value** : règle applicable à `src/main/resources/db/changelog/**` [à trancher]
- **nature** : prescriptif
- **confidence** : haute
- **sources** : `src/main/resources/db/changelog/1.0.0/db.changelog-1.0.0.yaml:1`, `src/main/resources/db/changelog/1.1.0/db.changelog-1.1.0.yaml:1`, `src/main/resources/db/changelog/db.changelog-master.yaml:1`
- **needs_human** : true
- **open_questions** : déterminer humainement la règle éventuelle applicable à ce glob ; aucune règle n'est déduite de l'arborescence.

## SCOPE-10 · local_environment_rule
- **value** : règle applicable à `pegase-env-local/**` [à trancher]
- **nature** : prescriptif
- **confidence** : haute
- **sources** : `pegase-env-local/1-docker/keycloak/oidc-docker-compose.yml:1`, `pegase-env-local/sql_utils/init_project.sql:1`
- **needs_human** : true
- **open_questions** : déterminer humainement la règle éventuelle applicable à ce glob ; aucune règle n'est déduite de l'arborescence.

## SCOPE-11 · documentation_rule
- **value** : règle applicable à `docs/**` [à trancher]
- **nature** : prescriptif
- **confidence** : haute
- **sources** : `docs/functional-documentation/flowbased.md:1`, `docs/functional-documentation/thermal.md:1`
- **needs_human** : true
- **open_questions** : déterminer humainement la règle éventuelle applicable à ce glob ; aucune règle n'est déduite de l'arborescence.

## SCOPE-12 · github_metadata_rule
- **value** : règle applicable à `.github/**` [à trancher]
- **nature** : prescriptif
- **confidence** : haute
- **sources** : `.github/workflows/sonar.yml:1`, `.github/skills/rte-extract-scoping/SKILL.md:1`
- **needs_human** : true
- **open_questions** : déterminer humainement la règle éventuelle applicable à ce glob ; aucune règle n'est déduite de l'arborescence.

## open_questions
- Les globs proposés peuvent se chevaucher ; leur priorité éventuelle reste à déterminer humainement.
- Les règles à appliquer à chaque chemin restent entièrement à trancher ; aucun scoping normatif n'est décrété.
