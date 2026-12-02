---
owner: "RTE — DDL / CoreTeam IA"
version: "2026-06.3"
date: "2026-06-29"
---
# procedure-consolidation.md — règles de consolidation (Phase 3)

> **Rôle.** Comment le master `rte-audit-referentiel` transforme les fichiers `audit-ia-ddl/sections/*.md`
> (produits par les extracteurs au format `format-pivot.md`) en **`audit-ia-ddl/gaps.md`** —
> l'inventaire priorisé des incertitudes qui orientera la validation humaine (Phase 5) et l'assemblage
> (Phase 4). Adapté du `procedure-consolidation.md` du POC LCL.
> **Principe.** Le master **ne résout rien** : il collecte, valide, dédoublonne, priorise, rend visible.

## Entrées / Sortie

- **Entrées** : `audit-ia-ddl/sections/*.md` (un par extracteur consulté) + `audit-ia-ddl/facts.md`.
- **Sortie** : `audit-ia-ddl/gaps.md`.

## Étapes (impératif)

1. **Collecte** — lire tous les fichiers présents dans `audit-ia-ddl/sections/`. Noter les sections
   **manquantes** (extracteur non produit, sur les 10 attendus) : elles seront **signalées**, jamais
   silencieusement ignorées (garde-fou de complétude).
2. **Validation de schéma** — vérifier que chaque point respecte `format-pivot.md` (`id` préfixé, `key`,
   `value`, `nature`, `confidence`, `sources` ≥1, `needs_human`). Un point non conforme est listé en
   « à reformater », pas écarté. **Un point sans `sources` est marqué « écarté (sans source) »** —
   conformément à l'invariant de traçabilité.
3. **Déduplication / fusion** — repérer les points équivalents (même `key`/sujet proche, éventuellement
   entre sections). Fusionner :
   - conserver **tous les `id` source** (ex. `STACK-01 + AICONF-03`),
   - faire l'**union des `open_questions`** (ne jamais perdre une question),
   - `confidence` fusionnée = **la plus basse** (prudence), `needs_human` = `true` si l'un l'est,
   - cumuler les sections concernées.
4. **Priorisation** — trier les `needs_human` par criticité : **sécurité/IP (`SECU-`) en tête**, puis
   prescriptif, puis faible confiance. À criticité égale, un point soulevé par plusieurs sections passe
   devant.
5. **Détection de conflits** — si deux extracteurs divergent (ex. deux stacks différentes, un seuil de
   couverture contradictoire) → créer un **point d'arbitrage** explicite listant les positions et la
   décision attendue en Phase 5. Ne **pas** trancher.
6. **Génération** — produire `gaps.md` selon la structure ci-dessous.

## Règles de fusion (dédup)

- **Critère** : même `key` **ou** sujet très proche dans la même section. En cas de doute → **ne pas
  fusionner** (mieux vaut deux points qu'une question perdue).
- **Invariant** : la fusion est une **union** — aucune `open_question`, aucune `source` n'est supprimée.

## Structure de `gaps.md` (sortie)

```markdown
# gaps.md — Inventaire des incertitudes (Phase 3)
- Source : facts.md + sections/ (<sections présentes>)
- Sections manquantes : <le cas échéant, sur les 10 attendues>
- Points non conformes / à reformater : <le cas échéant>

## 1. Récapitulatif de couverture
| Indicateur | Valeur |
| :--- | ---: |
| Sections attendues | 10 |
| Sections produites | <n> |
| Champs extraits (total) | <n> |
| Champs auto-remplissables (descriptif + haute conf. + sourcé) | <n> |
| Champs à valider (needs_human) | <n> |
| Champs écartés (sans source) | <n> |

## 2. Champs à valider, par priorité
| Rang | id(s) | Section | key | Raison (sécurité/prescriptif/faible conf.) |
| :--- | :--- | :--- | :--- | :--- |
<sécurité/IP d'abord>

## 3. Champs à faible confiance
| id | Section | key | confidence |
| :--- | :--- | :--- | :--- |

## 4. Sections laissées en placeholder (non automatisables — Phase 5)
- 2.3 Glossaire (définitions métier) · 3.2 Patterns (statut normatif) · 3.4 Idiomes ·
  5 Politique sécurité/IP (norme) · 6 Cas d'usage · 7 Comportement attendu

## 5. Signaux sécurité — À VÉRIFIER (remontés tels quels, jamais des verdicts)
- <SECU-NN · indice · fichier:ligne>

## 6. Questions ouvertes consolidées
- (<section>) <question>

## 7. Conflits / arbitrages
- <positions divergentes + décision attendue en Phase 5>
```

## Garde-fous de consolidation

- **0 décision prise à la place de l'humain** : le master consolide des questions et des incertitudes,
  il ne tranche aucune norme.
- **Traçabilité** : chaque point consolidé conserve ses `sources` et `id` source (préservation explicite
  des IDs lors des fusions).
- **Complétude visible** : sections manquantes, points non conformes et champs écartés sont **signalés**,
  jamais masqués (pas de troncature silencieuse).
- **Sécurité = signaux** : les `SECU-` sont remontés comme « indices à vérifier », jamais comme des
  verdicts ; aucune valeur de secret n'est recopiée (localisation seulement).
- **Priorité absolue à la sécurité/IP** dans le tri des points à valider.
