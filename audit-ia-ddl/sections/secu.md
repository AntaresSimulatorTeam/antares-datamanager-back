# Section 5 — Sécurité (détection)
agent: rte-detect-security
généré: 2026-12-01T16:20:40+01:00

## SECU-01 · motif_secret_dans_script_wrapper_maven
- **value** : indice à vérifier : présence de références à des identifiants/mots de passe dans le wrapper Maven
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `mvnw:28`, `mvnw:186-188`, `mvnw:204-206`
- **needs_human** : true
- **open_questions** : motif potentiellement lié à la gestion d'identifiants fournis par l'environnement ou au mécanisme standard du wrapper ; faux positif possible.

## SECU-02 · motif_mot_de_passe_dans_script_creation_base
- **value** : indice à vérifier : référence à un mot de passe dans le script de création de base
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `create-db.sh:3`
- **needs_human** : true
- **open_questions** : la valeur est référencée via une variable d'environnement ; faux positif ou usage local possible.

## SECU-03 · secret_dans_configuration_keycloak_locale
- **value** : indice à vérifier : motif de secret détecté dans la configuration Docker OIDC locale
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `pegase-env-local/1-docker/keycloak/oidc-docker-compose.yml:8`
- **needs_human** : true
- **open_questions** : configuration locale, exemple ou fixture possible ; la nature de la valeur doit être vérifiée humainement.

## SECU-04 · mot_de_passe_par_defaut_configuration_postgre
- **value** : indice à vérifier : valeur par défaut associée à un mot de passe dans la configuration Docker PostgreSQL
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `pegase-env-local/1-docker/postgre/postgre-docker-compose.yml:11`
- **needs_human** : true
- **open_questions** : configuration de développement ou exemple possible ; faux positif possible.

## SECU-05 · motif_mot_de_passe_script_postgre
- **value** : indice à vérifier : référence à un mot de passe dans le script de création de base PostgreSQL
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `pegase-env-local/1-docker/postgre/create-db.sh:3`
- **needs_human** : true
- **open_questions** : la valeur est référencée via une variable d'environnement ; faux positif ou usage local possible.

## SECU-06 · motifs_secret_configuration_application
- **value** : indice à vérifier : motifs liés à des secrets ou mots de passe dans la configuration applicative
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `src/main/resources/application.properties:28`, `src/main/resources/application.properties:51`, `src/main/resources/application.properties:139`, `src/main/resources/application.properties:151`
- **needs_human** : true
- **open_questions** : certaines entrées sont masquées ou référencées par variable ; exemple, placeholder ou configuration locale possible.

## SECU-07 · motif_token_dans_regle_metier
- **value** : indice à vérifier : motif lexical associé à un token détecté dans une règle métier
- **nature** : descriptif
- **confidence** : faible
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/service/res/impl/ResDomainRules.java:46`
- **needs_human** : true
- **open_questions** : le contexte observé concerne le découpage de noms de fichiers et peut être un faux positif sans rapport avec un secret.

## SECU-08 · reference_mot_de_passe_dans_gestion_proprietes
- **value** : indice à vérifier : référence à une propriété de mot de passe dans la gestion des propriétés Gaia
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `src/main/java/com/rte_france/antares/datamanager_back/configuration/gaia/PropertyManagement.java:15`
- **needs_human** : true
- **open_questions** : référence de configuration sans valeur recopiée ; placeholder ou paramétrage externe possible.

## open_questions
- Aucun fichier nommé `.env*` n'a été détecté dans `facts.md:security_signals_TO_VERIFY`.
- `.gitignore` est présent (`.gitignore:1-35`) ; aucun signal d'absence de `.gitignore` n'est émis.
- Tous les motifs ci-dessus sont des indices à vérifier humainement ; aucun verdict de conformité ou de vulnérabilité n'est formulé.
