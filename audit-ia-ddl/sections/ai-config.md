# Section 10 — État des configs IA existantes
agent: rte-extract-ai-config
généré: 2026-12-01T16:22:51+01:00

## AICONF-01 · rte_audit_pack
- **value** : installation récente d'un pack de skills IA sous `.github/skills/`, comprenant un skill conducteur `rte-audit-referentiel`, des skills de collecte, d'extraction (stack, structure, glossaire, formatage, patterns, erreurs/logs, tests, scoping et configs IA), un détecteur de signaux de sécurité et un assembleur de référentiel ; le pack inclut également des références de format, de procédure et de template
- **nature** : descriptif
- **confidence** : haute
- **sources** : `.github/skills/rte-audit-referentiel/SKILL.md:1-4`, `.github/skills/rte-collect-facts/SKILL.md:1-4`, `.github/skills/rte-assemble-referentiel/SKILL.md:1-4`
- **needs_human** : false
- **open_questions** : ces skills ayant été installés avant l'audit dans cette session, ils ne décrivent pas l'état du dépôt antérieur à leur installation.

## AICONF-02 · functional_documentation_skill
- **value** : skill IA de documentation fonctionnelle Pegase sous `.github/skills/functional_documentation/` ; il décrit une démarche d'identification des flux d'import, entités, transformations, génération et règles métier, avec production d'un fichier Markdown en français dans `docs/functional-documentation/`
- **nature** : descriptif
- **confidence** : haute
- **sources** : `.github/skills/functional_documentation/SKILL.md:1-12`
- **needs_human** : false

## AICONF-03 · conventional_agent_configs_absence
- **value** : aucun `.junie/` n'est présent (vérification directe du chemin), et aucun `.junie/guidelines.md`, `.github/copilot-instructions.md`, fichier `*.instructions.md`, `.mcp.json` ou `.vscode/mcp.json` n'a été trouvé
- **nature** : descriptif
- **confidence** : haute
- **sources** : `facts.md:existing_ai_config`, `.junie/` (chemin absent vérifié directement), `.github/` (arborescence observée), `.github/skills/` (arborescence observée)
- **needs_human** : false

## open_questions
- Le pack `rte-*` a été installé dans cette session avant l'audit et ne représente pas nécessairement la configuration antérieure du dépôt.
- Le dépôt dispose donc de mécanismes IA locaux (pack de skills et skill de documentation fonctionnelle), sans déclinaison Junie, instruction Copilot dédiée ou configuration MCP détectée.
- Aucune divergence de contenu Copilot/Junie ne peut être comparée ; le déséquilibre entre le pack `.github/skills/` et l'absence de `.junie/` est constaté factuellement, sans conclusion normative.
