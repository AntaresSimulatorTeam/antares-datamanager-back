# Rapport d'audit — Phase 4 (assemblage)

> **Brouillon non validé.** Ce rapport et le référentiel pré-rempli préparent la phase 5 humaine ; ils ne constituent ni approbation des règles du template ni verdict de sécurité.

## Taux de remplissage des points pivot

| Statut des points extraits | Nombre |
| :--- | ---: |
| Descriptifs, sourcés, confiance haute, sans validation demandée | 36 |
| Nécessitant une validation humaine | 32 |
| Écartés sans source | 0 |
| **Total des points pivot** | **68** |

**36/68, soit environ 52,9 %, des points pivot sont descriptifs, sourcés, de confiance haute et sans validation demandée**, selon `gaps.md`, §1. Ce dénominateur est le nombre de points d'extraction au format pivot, **pas** le nombre de placeholders ou champs du template. Ce n'est donc ni le pourcentage de placeholders remplis ni une mesure de complétude du référentiel. Un point peut alimenter plusieurs emplacements, plusieurs points un même emplacement, ou ne figurer que dans ce rapport ; les huit signaux de sécurité sont compris dans les 32 points à valider et restent exclusivement dans le rapport. Les définitions et distinctions du glossaire restent à décider.

## Points à valider, par priorité

1. **Sécurité et propriété intellectuelle** : examiner individuellement SECU-01 à SECU-08 et ERRLOG-06 ci-dessous ; définir et valider humainement la politique sécurité/IP de la §5. Aucun signal ne suffit à établir un verdict. Les questions spécifiques et hypothèses de faux positifs figurent dans `sections/secu.md` et `sections/errors-logs.md`.
2. **Statuts normatifs** : trancher le statut et le périmètre des exemples d'injection et de dépôt Spring Data (PATTERN-06, PATTERN-07), sans inférer de règle à partir d'exemples isolés. Déterminer les règles éventuelles des six globs et leur priorité en cas de chevauchement (SCOPE-07 à SCOPE-12).
3. **Glossaire** : faire définir et distinguer les 15 termes candidats GLOSS-01 à GLOSS-15 ; développer ou confirmer notamment Dsr, P2G et StStorage (GLOSS-08 à GLOSS-10, confiance moyenne).
4. **Cible, structure, qualité et tests** : confirmer la cible d'exécution effective (STACK-06), l'organisation exhaustive, les conventions de nommage et les éventuelles restrictions de chemins (STRUCT-01 à STRUCT-05), le formateur et les règles de style éventuels (FMT-01, FMT-02), l'intention de la capture sans log local (ERRLOG-05), ainsi que le seuil et le périmètre de couverture attendus (TEST-04).
5. **Configurations IA et gouvernance** : distinguer l'état préexistant de l'état après installation du pack et décider des éventuelles transpositions outil (AICONF-01 à AICONF-03) ; compléter périmètre, autorité, intégrations, rôles, processus et gouvernance.

## Signaux sécurité — À VÉRIFIER

Localisations uniquement : aucune valeur sensible n'est reproduite. Confiance moyenne sauf SECU-07, faible. Les contextes locaux, exemples, variables ou faux positifs restent possibles.

- **SECU-01** : références à des identifiants dans le wrapper Maven — `mvnw:28`, `mvnw:186-188`, `mvnw:204-206`.
- **SECU-02** : référence à une variable de mot de passe — `create-db.sh:3`.
- **SECU-03** : motif dans une configuration locale OIDC — `pegase-env-local/1-docker/keycloak/oidc-docker-compose.yml:8`.
- **SECU-04** : valeur par défaut associée à un mot de passe dans la configuration locale PostgreSQL — `pegase-env-local/1-docker/postgre/postgre-docker-compose.yml:11`.
- **SECU-05** : référence à une variable de mot de passe — `pegase-env-local/1-docker/postgre/create-db.sh:3`.
- **SECU-06** : motifs liés aux mots de passe et secrets — `src/main/resources/application.properties:28`, `:51`, `:139`, `:151`.
- **SECU-07** : motif lexical « token », potentiellement sans lien avec un secret — `src/main/java/com/rte_france/antares/datamanager_back/service/res/impl/ResDomainRules.java:46`.
- **SECU-08** : référence à une propriété — `src/main/java/com/rte_france/antares/datamanager_back/configuration/gaia/PropertyManagement.java:15`.
- **ERRLOG-06** : contenu potentiellement sensible des messages et causes d'exception journalisés, confiance moyenne — `src/main/java/com/rte_france/antares/datamanager_back/exception/AntaresExceptionHandler.java:108-115`.

Les éléments ci-dessus sont des indices à vérifier, pas une politique ni une conclusion de conformité ou de vulnérabilité. D'après `sections/secu.md`, aucun fichier nommé `.env*` n'a été détecté dans les faits et `.gitignore` est présent ; ces observations ne prouvent pas l'absence de risque.

## Sections et champs restant à renseigner

- §2.1 : domaine, architecture et cible d'exécution effective ; §2.2 : convention exhaustive et restrictions de modification ; §2.3 : définitions et distinctions.
- §3.1 : formateur et règles explicites non établis ; §3.2 : statuts, raisons et niveaux ; §3.3 : règles normatives ; §3.4 : idiomes.
- §4 : seuil de couverture et périmètre, règles de tests et données ; le ratio de noms de fichiers n'est pas une mesure de couverture.
- §5 : politique sécurité/IP intégralement inchangée par rapport au template ; §6 : cas d'usage ; §7 : comportement.
- §8 : règles applicables et priorité des globs ; §9 : intégrations autorisées et périmètre ; §10 : transposition effective et fonctionnalités sans équivalent.
- §0, §1, §11, §12 et annexe A : paramètres d'identité, périmètre, gouvernance, historique et validation humaine selon le template.

## Questions ouvertes et traçabilité

La liste consolidée des questions et des identifiants est conservée dans **`audit-ia-ddl/gaps.md`, §§2 à 7** ; les questions détaillées propres à chaque point et leurs sources complètes restent dans **`audit-ia-ddl/sections/*.md`**, notamment `secu.md`. Ce renvoi couvre aussi les questions individuelles, y compris celles non reproduites mot pour mot ci-dessus.

Inventaire des séries de points : STACK-01 à STACK-06 ; STRUCT-01 à STRUCT-05 ; GLOSS-01 à GLOSS-15 ; FMT-01 à FMT-02 ; PATTERN-01 à PATTERN-07 ; ERRLOG-01 à ERRLOG-06 ; TEST-01 à TEST-04 ; SCOPE-01 à SCOPE-12 ; AICONF-01 à AICONF-03 ; SECU-01 à SECU-08. Les observations et questions d'origine ne sont pas remplacées par une décision.

## Sections manquantes / avertissements

- Les dix fichiers d'extraction attendus sont présents ; aucune section d'extraction manquante n'est signalée dans `gaps.md`. Les champs du pivot sont déclarés dans les sorties ; leur source et leur qualification sont reprises des extractions, sans ré-audit des fichiers d'origine.
- Le pack `rte-*` a été installé **dans cette session avant l'audit**. Sa présence observée ne prouve pas qu'il préexistait à cette installation ; l'état IA antérieur reste à établir.
- Les fréquences de patterns initialement insuffisamment étayées ont été retirées lors de la consolidation : les exemples ne démontrent ni fréquence ni norme. Les comptages sont des comptages par noms de fichiers ; la collecte exclut les répertoires de build et peut inclure des fichiers locaux non suivis.
- Aucun conflit persistant n'est signalé par `gaps.md` après corrections, sans exclure des écarts non détectés. Les formulations `[ex. …]`, `[MUST]`, `[SHOULD]` et autres textes prescriptifs préexistants sont ceux du template, **non des règles validées de ce dépôt**.
- La phase 4 s'appuie sur le template, les sorties des extracteurs et `gaps.md` ; elle ne constitue ni une vérification indépendante des sources ni une validation humaine.
