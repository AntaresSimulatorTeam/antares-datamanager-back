# Inventaire des incertitudes — Phase 3

> Synthèse descriptive pour validation humaine ; aucune règle n'est décidée ici.
> Sources : `facts.md` et les dix fichiers de `sections/`.

## 1. Couverture et self-check

| Indicateur | Valeur |
| :--- | ---: |
| Sections attendues / produites | 10 / 10 |
| Points extraits | 68 |
| Points descriptifs, sourcés, haute confiance et sans validation demandée | 36 |
| Points nécessitant une validation humaine | 32 |
| Points écartés sans source | 0 |

Les dix sections contiennent les champs du format pivot. Les points prescriptifs sont marqués
`[à trancher]` et `needs_human: true` ; les huit signaux `SECU` nécessitent une revue humaine.
Les 15 termes du glossaire sont sourcés mais leurs définitions restent à fournir par un expert.

**Corrections du self-check :** le comptage initial confondait les sources principales et les
sources de test : `facts.md`, `STACK-02` et `TEST-02` ont été corrigés. Les fréquences initiales
des patterns n'étaient pas suffisamment étayées et ont été retirées ; les exemples restent sourcés.
Les chemins inexistants du glossaire et du scoping ont été retirés ou remplacés. L'inventaire IA
initial omettait les skills présents : `facts.md` et `AICONF-01/02` ont été corrigés. Les
anciennes formulations ne sont pas propagées dans le brouillon. Aucune section manquante ni
point actuellement identifié comme non conforme n'est signalé.

Les comptages de fichiers sont des comptages par noms et non des mesures de couverture des tests.
La collecte exclut les répertoires de build ; les fichiers non suivis présents localement peuvent
être inclus. Le pack `rte-*` a été installé dans cette session avant l'audit : il n'est pas une
preuve de l'état des configurations IA antérieur à cette installation.

## 2. Points à valider par priorité

| Priorité | ID | Section | Sujet et raison |
| :--- | :--- | :--- | :--- |
| Sécurité/IP | SECU-01 à SECU-08 | 5 | Huit indices à vérifier, dont des références à des variables ou motifs potentiellement sans secret. Voir §5. |
| Sécurité/IP | ERRLOG-06 | 3.3 | Vérifier le contenu potentiellement sensible de messages et causes d'exception journalisés. |
| Prescriptif | PATTERN-06, PATTERN-07 | 3.2 | Statut des exemples d'injection et de dépôt Spring Data à trancher. |
| Prescriptif | SCOPE-07 à SCOPE-12 | 8 | Règles éventuelles par chemin et priorité entre globs à trancher. |
| Glossaire | GLOSS-01 à GLOSS-15 | 2.3 | Définitions et distinctions métier à établir ; acronymes à expliciter. |

## 3. Points à confiance non haute

| ID | Section | Confiance | Sujet |
| :--- | :--- | :--- | :--- |
| SECU-01 à SECU-06, SECU-08 | 5 | moyenne | Motifs ou références à vérifier |
| SECU-07 | 5 | faible | Motif lexical « token », faux positif possible |
| ERRLOG-06 | 3.3 | moyenne | Contenu des messages et causes journalisés |
| GLOSS-08 à GLOSS-10 | 2.3 | moyenne | Acronymes et abréviation |

## 4. Sections et champs restant à renseigner par l'humain

Définitions du glossaire §2.3 ; statut normatif des patterns §3.2 ; idiomes §3.4 ;
politique sécurité et IP §5 ; cas d'usage §6 ; comportement §7. Les règles de scoping §8,
les seuils de tests et les éléments de gouvernance non établis restent également à décider.

## 5. Signaux sécurité — À VÉRIFIER

- SECU-01 : références à des identifiants dans le wrapper — `mvnw:28`, `mvnw:186-188`, `mvnw:204-206`.
- SECU-02 : référence à une variable de mot de passe — `create-db.sh:3`.
- SECU-03 : motif dans une configuration locale OIDC — `pegase-env-local/1-docker/keycloak/oidc-docker-compose.yml:8`.
- SECU-04 : valeur par défaut associée à un mot de passe dans la configuration locale PostgreSQL — `pegase-env-local/1-docker/postgre/postgre-docker-compose.yml:11`.
- SECU-05 : référence à une variable de mot de passe — `pegase-env-local/1-docker/postgre/create-db.sh:3`.
- SECU-06 : motifs liés aux mots de passe et secrets — `src/main/resources/application.properties:28`, `:51`, `:139`, `:151`.
- SECU-07 : motif lexical potentiellement sans lien avec un secret — `src/main/java/com/rte_france/antares/datamanager_back/service/res/impl/ResDomainRules.java:46`.
- SECU-08 : référence à une propriété — `src/main/java/com/rte_france/antares/datamanager_back/configuration/gaia/PropertyManagement.java:15`.
- ERRLOG-06 : contenu des exceptions et causes à vérifier — `src/main/java/com/rte_france/antares/datamanager_back/exception/AntaresExceptionHandler.java:108-115`.

Ces indices ne constituent ni un verdict ni une politique. Les valeurs sensibles ne sont pas reproduites.

## 6. Questions ouvertes consolidées

- Quelle est la cible d'exécution effective du projet (`STACK-06`) ?
- L'organisation exhaustive des packages, les conventions de nommage et les restrictions éventuelles sur les répertoires sont-elles documentées (`STRUCT-01` à `STRUCT-05`) ?
- Quelles définitions, traductions et distinctions métier les experts attribuent-ils aux 15 termes candidats (`GLOSS-01` à `GLOSS-15`) ?
- Existe-t-il un formateur ou des règles de largeur, indentation et imports non détectés (`FMT-01`, `FMT-02`) ?
- Les patterns observés sont-ils imposés, tolérés ou proscrits et dans quel périmètre (`PATTERN-06`, `PATTERN-07`) ?
- Les captures silencieuses observées sont-elles intentionnelles ; les messages et causes journalisés peuvent-ils contenir des données sensibles (`ERRLOG-05`, `ERRLOG-06`) ?
- Quel seuil de couverture et quel périmètre sont attendus (`TEST-04`) ?
- Quelles règles et priorités appliquer aux six globs candidats (`SCOPE-07` à `SCOPE-12`) ?
- Quelle était la configuration IA avant l'installation du pack, et faut-il des déclinaisons pour d'autres outils (`AICONF-01` à `AICONF-03`) ?
- Examiner individuellement les huit signaux `SECU` et leurs questions détaillées dans `sections/secu.md`.

## 7. Conflits et arbitrages

- Aucun conflit persistant entre sources d'extraction identifié après correction des chiffres et
  de l'inventaire IA. L'absence de règle ou de preuve n'est pas une décision normative.
- L'état antérieur à l'installation des skills d'audit n'est pas établi par le seul état courant.
  La distinction entre configuration préexistante et pack ajouté reste à conserver lors de la validation.
