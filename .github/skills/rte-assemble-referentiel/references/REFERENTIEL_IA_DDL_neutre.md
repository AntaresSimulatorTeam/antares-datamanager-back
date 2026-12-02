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

- **Nom du projet** : [NOM_PROJET]
- **Domaine métier** : [ex. gestion réseau électrique, calcul de flux, ...]
- **Langages** : [LANGAGE_1] [VERSION], [LANGAGE_2] [VERSION]
- **Frameworks majeurs** : [FRAMEWORK + VERSION], ...
- **Gestionnaire de dépendances** : [ex. Maven / Gradle / Poetry / npm]
- **Cibles d'exécution** : [ex. JVM 21, conteneur, ...]
- **Architecture dominante** : [ex. hexagonale, microservices, monolithe modulaire]

### 2.2 Conventions de structure

- Organisation des packages/modules : [DÉCRIRE LA CONVENTION]
- Emplacement des tests : [ex. `src/test/...`, miroir de l'arbo source]
- Nommage des fichiers/classes : [CONVENTION]
- Ce que l'assistant ne doit JAMAIS toucher sans demande explicite : `[CHEMIN_1]`, `[CHEMIN_2]`
  (ex. code généré, migrations figées, modules legacy gelés)

### 2.3 Glossaire métier indispensable

> L'assistant produit du code aberrant s'il ignore le vocabulaire métier. Lister ici les
> 10-30 termes que tout nouvel arrivant doit connaître.

| Terme | Définition courte | Ne pas confondre avec |
| :--- | :--- | :--- |
| [TERME_1] | [DÉFINITION] | [PIÈGE] |
| [TERME_2] | [DÉFINITION] | [PIÈGE] |
| ... | ... | ... |

---

## 3. Conventions de code [SHOULD/MUST selon item]

### 3.1 Style et formatage

- Formateur de référence : [ex. Spotless / Black / Prettier] - configuration dans `[FICHIER]`
- L'assistant doit produire du code **déjà conforme** au formateur. `[SHOULD]`
- Largeur de ligne, indentation, imports : [RÈGLES ou renvoi au fichier de config]

### 3.2 Patterns imposés et patterns proscrits

| Pattern | Statut | Raison | Niveau |
| :--- | :--- | :--- | :--- |
| [ex. injection par constructeur] | Imposé | [RAISON] | `[MUST]` |
| [ex. champ statique mutable] | Proscrit | [RAISON] | `[MUST]` |
| [ex. Lombok @Data sur entités] | Proscrit | [RAISON] | `[SHOULD]` |
| [PATTERN] | [STATUT] | [RAISON] | `[NIVEAU]` |

### 3.3 Gestion des erreurs et logs

- Stratégie d'exceptions : [DÉCRIRE - ex. exceptions métier typées, pas de catch silencieux]
- Format de log imposé : [ex. structuré JSON, niveaux, pas de PII en log] `[MUST]`
- L'assistant ne doit jamais : [ex. logger un secret, avaler une exception]

### 3.4 Idiomes spécifiques à la stack

> Les pièges que seul un expert de VOTRE base connaît. Très haute valeur pour la config IA.

- [ex. « Toujours utiliser [API_MAISON] et jamais [API_STANDARD] pour X, car Y »]
- [ex. « Les dates manipulées via [LIB], jamais via [LIB_ALT] »]
- [IDIOME_N]

---

## 4. Tests [MUST sur le principe, SHOULD sur les modalités]

- Framework de test : [ex. JUnit 5 / pytest]
- Couverture minimale attendue : [X %] sur [périmètre]
- L'assistant doit, à chaque génération de code de production, **proposer les tests associés**. `[SHOULD]`
- Style de test imposé : [ex. AAA, Given-When-Then, nommage `should_...`]
- Données de test : [ex. builders maison, jamais de données réelles, jamais de PII] `[MUST]`
- Mocking : [ex. lib autorisée, ce qu'on ne mocke pas]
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

| Chemin / glob | Règles spécifiques applicables |
| :--- | :--- |
| `[ex. src/api/**]` | [ex. conventions REST, versionnage, contrats] |
| `[ex. **/migration/**]` | [ex. jamais de modification rétroactive, append-only] |
| `[ex. **/legacy/**]` | [ex. hors périmètre IA, ne pas refactorer] |
| `[GLOB_N]` | [RÈGLES] |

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

| Rubrique de ce référentiel | Déclinaison [OUTIL_A] | Déclinaison [OUTIL_B] | Remarque de transposition |
| :--- | :--- | :--- | :--- |
| §2 Contexte projet | [FICHIER/SECTION] | [FICHIER/SECTION] | [ex. même contenu, format adapté] |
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
