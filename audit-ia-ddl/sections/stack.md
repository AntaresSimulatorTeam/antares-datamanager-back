# Section 2.1 — Identité technique
agent: rte-extract-stack
généré: 2026-12-01T16:20:40+01:00

## STACK-01 · detected_stack
- **value** : stack Java avec build Maven
- **nature** : descriptif
- **confidence** : haute
- **sources** : `facts.md:stack.stacks détectées`, `facts.md:stack.build tool`
- **needs_human** : false

## STACK-02 · primary_language
- **value** : Java (421 fichiers dans `src/main/java` ; 171 fichiers dans `src/test/java`, auxiliaires inclus)
- **nature** : descriptif
- **confidence** : haute
- **sources** : `facts.md:stack.langage primaire`, `facts.md:stack.sources Java totales`
- **needs_human** : false

## STACK-03 · java_version
- **value** : Java 21
- **nature** : descriptif
- **confidence** : haute
- **sources** : `pom.xml:30-32`, `facts.md:stack.version Java`
- **needs_human** : false

## STACK-04 · build_tool
- **value** : Maven, avec wrapper `mvnw` présent
- **nature** : descriptif
- **confidence** : haute
- **sources** : `facts.md:stack.build tool`
- **needs_human** : false

## STACK-05 · spring_boot
- **value** : Spring Boot 3.2.7
- **nature** : descriptif
- **confidence** : haute
- **sources** : `pom.xml:5-9`, `facts.md:stack.Spring`
- **needs_human** : false

## STACK-06 · execution_target
- **value** : compilation Java configurée avec source et cible 21
- **nature** : descriptif
- **confidence** : haute
- **sources** : `pom.xml:30-32`
- **needs_human** : false

## open_questions
- La cible d’exécution/runtime (JVM, conteneur ou plateforme de déploiement) n’est pas explicitement documentée dans `facts.md` ni dans l’extrait consulté du `pom.xml`.
