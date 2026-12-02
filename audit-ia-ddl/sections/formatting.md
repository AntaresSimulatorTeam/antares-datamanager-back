# Section 3.1 — Style et formatage
agent: rte-extract-formatting
généré: 2026-12-01T16:14:51+01:00

## FMT-01 · formatter_reference
- **value** : Spotless et Checkstyle non détectés dans `pom.xml` ; aucun `.editorconfig` détecté lors du repérage
- **nature** : descriptif
- **confidence** : haute
- **sources** : `facts.md:formatting_lint`
- **needs_human** : false

## FMT-02 · formatter_config_location
- **value** : aucune configuration `.editorconfig` ou `checkstyle*.xml` détectée lors du repérage
- **nature** : descriptif
- **confidence** : haute
- **sources** : `facts.md:formatting_lint`
- **needs_human** : false

## open_questions
- Aucun de ces outils ni aucune règle explicite de largeur de ligne, indentation ou ordre des imports n'a été détecté dans les faits collectés ; cela ne prouve pas l'absence d'autres outils.
