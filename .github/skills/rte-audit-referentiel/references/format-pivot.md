---
owner: "RTE — DDL / CoreTeam IA"
version: "2026-06.3"
date: "2026-06-29"
---
# format-pivot.md — contrat de sortie partagé (Markdown)

> **Rôle.** Schéma **commun** que tout point/champ extrait par un sous-skill DOIT respecter. C'est le
> contrat d'interface entre les extracteurs (Phase 2), la consolidation (Phase 3) et l'assemblage
> (Phase 4). Équivalent du `template-revue.md` du POC LCL, en **Markdown** (pas de JSON, pas de parseur).
> **Faisant foi** : ce fichier prime sur la mécanique JSON décrite dans l'ancienne ORCHESTRATION.

---

## Pourquoi un contrat unique

Chaque extracteur a un contexte isolé, mais tous écrivent dans le même bus (`audit-ia-ddl/sections/`).
Sans format commun, la consolidation et l'assemblage devraient deviner. Le contrat garantit que chaque
valeur porte sa **traçabilité** (source), sa **nature** (descriptif/prescriptif) et son **niveau de
confiance** — les trois informations dont dépendent les garde-fous du pack.

## Champs imposés (pour CHAQUE point)

| Champ | Obligatoire | Valeurs / forme | Règle |
|---|---|---|---|
| `key` | oui | identifiant court `snake_case` | nom stable du champ (ex. `build_tool`, `line_width`) |
| `id` | oui | `PREFIXE-NN` | **préfixe imposé par section** (voir table) ; séquence à 2 chiffres |
| `value` | oui | texte court factuel | la valeur observée ; **jamais** une valeur inventée |
| `nature` | oui | `descriptif` \| `prescriptif` | `descriptif` = fait observé ; `prescriptif` = norme/règle proposée |
| `confidence` | oui | `haute` \| `moyenne` \| `faible` | `haute` réservée à un fait directement lu et non ambigu |
| `sources` | **oui, ≥1** | liste de `fichier:ligne` ou clé de `facts.md` | **sans source ⇒ le champ est écarté** (voir règles) |
| `needs_human` | oui | `true` \| `false` | `true` dès que `nature=prescriptif` **OU** `confidence≠haute` |
| `open_questions` | non | liste de phrases | incertitudes, valeurs non extractibles, conflits à signaler |

## Règles dures (invariants — hérités de `design-pack.md`)

1. **Pas de source = champ écarté.** Une valeur sans `sources` vérifiable n'est **pas émise** comme
   champ : on la bascule en `open_questions` (« X évoqué mais non localisable dans le code »).
2. **Prescriptif ⇒ `needs_human:true`.** Toute formulation de règle/norme/recommandation (« doit »,
   « imposé », « interdit », « seuil attendu ») est `nature: prescriptif`, `needs_human: true`, et sa
   valeur reste un libellé `[à trancher]` — jamais une décision.
3. **`confidence: haute` ⇒ `needs_human: false` autorisé** uniquement si `nature=descriptif`. Toute autre
   combinaison force `needs_human:true`.
4. **Le silence vaut mieux que l'invention.** En cas de doute : `confidence` basse + `open_questions`,
   ou rien. Ne jamais combler.
5. **Aucune valeur sensible recopiée.** Un secret/PII détecté est cité par sa **localisation**
   (`fichier:ligne`), jamais par sa valeur.

## Préfixes d'ID par section

| Extracteur | Section référentiel | Préfixe |
|---|---|---|
| `rte-extract-stack` | 2.1 Identité technique | `STACK-` |
| `rte-extract-structure` | 2.2 Structure | `STRUCT-` |
| `rte-extract-glossary` | 2.3 Glossaire | `GLOSS-` |
| `rte-extract-formatting` | 3.1 Style/formatage | `FMT-` |
| `rte-extract-patterns` | 3.2 Patterns | `PATTERN-` |
| `rte-extract-errors-logs` | 3.3 Erreurs/logs | `ERRLOG-` |
| `rte-extract-tests` | 4 Tests | `TEST-` |
| `rte-extract-scoping` | 8 Scoping par chemin | `SCOPE-` |
| `rte-extract-ai-config` | 10 État configs IA | `AICONF-` |
| `rte-detect-security` | 5 Sécurité (détection) | `SECU-` |

## Forme Markdown d'un fichier `sections/<id>.md`

En-tête + un bloc par point. Forme imposée :

```markdown
# Section 3.1 — Style et formatage
agent: rte-extract-formatting
généré: <horodatage si disponible, sinon "n/a">

## FMT-01 · formatter_reference
- **value** : Spotless (plugin configuré dans le build)
- **nature** : descriptif
- **confidence** : haute
- **sources** : `pom.xml:42`, `facts.md:formatting_lint.spotless`
- **needs_human** : false

## FMT-02 · line_width
- **value** : aucune largeur de ligne explicite trouvée
- **nature** : descriptif
- **confidence** : moyenne
- **sources** : `facts.md:formatting_lint`
- **needs_human** : true

## open_questions
- Spotless est présent mais aucune règle de largeur de ligne explicite : à confirmer en Phase 5.
```

## Exemple — champ **DESCRIPTIF** (rempli automatiquement à l'assemblage)

```markdown
## TEST-03 · test_file_count
- **value** : 0 fichier de test détecté (ratio tests/source = 0)
- **nature** : descriptif
- **confidence** : haute
- **sources** : `facts.md:tests.test_file_count`
- **needs_human** : false
```
→ À l'assemblage : `0 fichier de test détecté (ratio tests/source = 0)  _(source : facts.md:tests.test_file_count)_`

## Exemple — champ **PRESCRIPTIF** (toujours `[À VALIDER]`, décision humaine)

```markdown
## PATTERN-02 · constructor_injection_status
- **value** : injection par constructeur observée dans 47/52 composants — statut imposé/proscrit [à trancher]
- **nature** : prescriptif
- **confidence** : haute
- **sources** : `src/main/java/.../OrderService.java:18`, `facts.md` (échantillon)
- **needs_human** : true
- **open_questions** : un pattern fréquent peut être une dette, pas une convention voulue.
```
→ À l'assemblage : `[À VALIDER : « injection par constructeur observée dans 47/52 composants — statut imposé/proscrit [à trancher] » · source : src/.../OrderService.java:18 · norme proposée ; revue requise]`

> Note : le **fait** « observé dans 47/52 composants » est descriptif et vrai ; c'est le **statut
> normatif** (« faut-il l'imposer ? ») qui est prescriptif. On reporte le fait, on laisse trancher la
> norme. C'est l'illustration canonique de descriptif ≠ prescriptif.
