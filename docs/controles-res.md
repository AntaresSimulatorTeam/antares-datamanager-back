# Contrôles des données RES dans Pegase

Cette page décrit les contrôles du **back-end Pegase** sur les trajectoires RES, à l'import, à la sélection d'une trajectoire existante et lors de la préparation de la génération d'une étude. Elle ne décrit ni les contrôles propres à l'interface ni ceux du service externe appelé ensuite pour générer l'étude.

Les libellés ci-dessous sont ceux définis par le back-end, sans traduction. Les éléments entre chevrons représentent des valeurs variables ; les `{0}`, `{1}`, etc. sont les paramètres des modèles de messages du code. Lorsqu'il y a des paramètres, le back-end utilise `MessageFormat` : notamment, les apostrophes simples autour de `node` dans certains modèles ne sont pas conservées dans la réponse API. Les arguments de message de plus de 255 caractères peuvent être tronqués. L'affichage exact dans l'interface dépend du client.

Une erreur métier interrompt l'opération ; une erreur technique signale un problème d'accès ou de traitement. Un contrôle ignoré ne prouve pas que les données sont cohérentes. Les messages de journal ne sont pas nécessairement affichés à l'utilisateur.

## Périmètre et technologies

| Terme | Type de trajectoire | Données |
|---|---|---|
| IP | `RES_CAPACITY` | Installed power : puissance installée |
| LF | `RES_LOAD` | Load factor : séries de facteurs de charge |
| TD | `RES_TECHNOLOGY_DISTRIBUTION` | Technology distribution : répartition technologique |
| DZ | `RES_ZONAL_DISTRIBUTION` | Zonal distribution : répartition zonale |

Les contrôles communs s'appliquent aux quatre technologies : éolien terrestre (`wind_onshore`, appelé onshore), photovoltaïque (`solar_pv`), solaire thermodynamique (`solar_thermo`) et éolien en mer (`wind_offshore`, appelé offshore). Ce sont les codes de groupe RES ; `Techno_PECD` est une technologie plus détaillée et ne doit pas être confondue avec eux.

| Contrôle | Onshore | Solar PV | Solar thermo | Offshore |
|---|---|---|---|---|
| Import IP, LF, TD, DZ et contrôles croisés ci-dessous | Commun | Commun | Commun | Commun, avec particularités IP/LF ci-dessous |
| IP : colonnes et doublons | Area / Group / Cluster / Category | Idem | Idem | PECD_Zone / Group / Cluster au lieu de Area / Group / Cluster pour les doublons ; `PECD_Zone` remplace `Category` |
| Génération : agrégation par zones et technologies | FR | FR | FR | FR |
| Génération : une série par area / groupe / cluster | Hors FR | Hors FR | Hors FR | Hors FR |

Pour l'IP, le choix du format offshore dépend de la présence de la chaîne **sensible à la casse** `offshore` dans le nom du fichier lu, et non uniquement de la technologie sélectionnée. Les règles de génération s'appliquent aux groupes réellement présents dans les puissances installées ; elles ne vérifient pas que les quatre groupes sont tous présents dans l'étude.

## Import des fichiers

Les trois fichiers tabulaires IP, TD et DZ sont lus dans leur première feuille. Les noms d'en-têtes sont comparés sans tenir compte de la casse, mais les données des premières colonnes sont lues dans l'ordre indiqué ci-dessous. La colonne de l'année recherchée correspond à la **seconde année** de l'horizon demandé.

| Données | Colonnes de données attendues, dans l'ordre de lecture |
|---|---|
| IP standard | `ToUse`, `Area`, `Group`, `Cluster`, `Category` |
| IP offshore | `ToUse`, `Area`, `PECD_Zone`, `Group`, `Cluster` |
| TD | `Group`, `Cluster`, `Area`, `PECD_Zone`, `Techno_PECD` |
| DZ | `Area`, `PECD_Zone`, `Group` |

Les contrôles de contenu portent sur les lignes retenues par les filtres de zone et de technologie. En IP, une ligne dont `ToUse` vaut faux est ignorée. En TD, si une technologie est sélectionnée, les lignes d'un autre groupe sont ignorées ; en DZ, le filtre de technologie n'est pas appliqué. Les doublons sont comparés sans tenir compte de la casse ni des espaces en début ou fin de valeur.

### Contrôles communs et structure des fichiers IP, TD et DZ

Dans les messages suivants, le libellé de type vaut `RES Installed power` pour IP, `Technological repartition` pour TD et `RES Zonal repartition` pour DZ.

| Contrôle et contexte | Modèle ou libellé du message |
|---|---|
| Fichier introuvable ou chemin résolu hors du répertoire prévu. Vérifier le fichier et son emplacement. | `File not found: <chemin>` |
| IP France : dossier de trajectoire sortant du répertoire autorisé. | `Invalid trajectory path: <trajectoire>` |
| IP France : aucun fichier `.xlsx` correspondant au préfixe et, si précisé, à la technologie dans le dossier recherché à deux niveaux. | `No FR res capacity file found in directory: <chemin>` |
| IP hors FR : nom ne commençant pas par `installedres_` ; TD : nom ne commençant pas par `repartition_techno_` ; comparaison insensible à la casse. Cette vérification de préfixe n'est pas appliquée à DZ. | `The trajectory file name must start with {0}` |
| Classeur sans feuille, quel que soit le type tabulaire. | `InstalledRes file has no sheet: <fichier>` |
| Première feuille sans en-tête. | `Missing header in {0} file: {1}` |
| En-tête trop court pour les colonnes obligatoires. `{0}` est le type technique de trajectoire. | `{0} trajectory header is invalid` |
| Colonne obligatoire absente. | `Missing columns {0} in {1} trajectory {2}` |
| Année de fin de l'horizon absente de l'en-tête. | `Horizon {0} does not exist {1} trajectory {2}` |
| Aucune ligne non vide après l'en-tête. | `No data found in {0} trajectory {1}` |
| Une valeur de colonne obligatoire est absente dans une ligne retenue. | `<colonnes> values can't be empty in <type> trajectory <trajectoire>` |
| Aucune zone du fichier ne correspond aux zones de la trajectoire AREA de l'étude. | `None of the areas of trajectory AREA are present in {0} trajectory {1}` |
| La zone sélectionnée, lorsqu'elle n'est pas `OTHERS`, est absente du fichier. | `Selected area {0} is not present in the 'node' column of {1} trajectory {2}` |
| IP ou TD : technologie sélectionnée absente des lignes retenues. Ce contrôle n'est pas exécuté pour DZ. | `Selected technology {1}/{0} is not present in the 'node' column of {2} trajectory {3}` |
| Valeur annuelle de type non pris en charge ou non convertible sur une ligne retenue. Les clés signalées dépendent du type : IP `area/group/cluster`, TD `PECD_Zone/group/cluster`, DZ `area/PECD_Zone/group`. Voir ci-dessous l'exception pour une chaîne DZ vide. | `Values for node/group/cluster <clés> are not numeric in <type> trajectory <trajectoire>` |
| Contenu déjà importé pour la même trajectoire, le même horizon, la même zone et la même technologie. | `File already processed with same content {0}` |
| Erreur de lecture IP. | `Could not process RES installed power trajectory` |
| Erreur de lecture TD ou DZ, respectivement. | `Could not import RES technology distribution trajectory` ; `Could not import RES zonal distribution trajectory` |

Pour DZ, une valeur numérique est acceptée ; une chaîne peut contenir `%`, auquel cas elle est divisée par 100, puis arrondie à deux décimales. Une chaîne vide après suppression de `%` et des espaces conduit à ignorer la ligne sans ajouter d'erreur numérique ; une cellule absente est en revanche signalée comme non numérique. Pour TD, une chaîne doit être directement convertible en nombre ; un signe `%` n'est pas accepté par ce parseur. Les sommes de répartition ne sont pas contrôlées à cette étape : voir la génération.

Le contrôle des valeurs obligatoires associe les valeurs lues aux libellés de colonnes dans l'ordre de l'énumération du code, qui diffère de l'ordre de lecture indiqué ci-dessus : le nom de colonne mentionné dans une erreur de valeur vide peut donc ne pas correspondre à la colonne physique à corriger. Il faut vérifier l'ensemble des colonnes obligatoires de la ligne.

### Contrôles propres aux données tabulaires

| Données et contrôle | Modèle du message |
|---|---|
| IP : doublon de `area/group/cluster` ; pour une ligne offshore avec zone PECD, doublon de `PECD zone/group/cluster`. L'IP France vérifie également les doublons entre fichiers regroupés. | `Duplicate row detected in RES capacity trajectory {0} for {1} {2}, group {3}, cluster {4}. Only one row is allowed per {1}/group/cluster combination for the selected horizon.` |
| TD : doublon de `area/PECD zone/group/cluster/technology`. | `Duplicate row detected in RES technology distribution trajectory {0} for area {1}, PECD zone {2}, group {3}, cluster {4}, technology {5}. Only one row is allowed per area/PECD zone/group/cluster/technology for the selected horizon.` |
| DZ : doublon de `area/PECD zone/group`. | `Duplicate row detected in RES zonal distribution trajectory {0} for area {1}, PECD zone {2}, group {3}. Only one row is allowed per area/PECD zone/group for the selected horizon.` |
| IP offshore, TD et DZ : zone PECD non reconnue. Le code accepte actuellement une zone FR numérotée de 1 à 26, par exemple `FR01`. | `Invalid PECD zone {0} in RES trajectory {1}. Expected a zone numbered 01 to 26 for: {2}.` |
| TD sans technologie sélectionnée : groupe non présent dans les codes RES configurés. | `Wrong group {0} in the 'node' column of {1} trajectory {2}` |
| TD : area manquante sur une ligne examinée après filtrage du groupe. | `Area column must be specified for all rows in RES technology distribution trajectory {0}` |

### Load factor : répertoires et noms de fichiers

| Contrôle et contexte | Modèle ou libellé du message |
|---|---|
| Sans technologie sélectionnée, le dossier de trajectoire doit exister. | `Trajectory folder not found for load factor res trajectory: <trajectoire>` |
| Avec une technologie sélectionnée, son dossier doit exister. | `No technology folder found for: <technologie>` |
| Avec une technologie sélectionnée, au moins un sous-dossier direct de ce dossier doit contenir un CSV, éventuellement dans ses descendants. | `No subdirectory with CSV files found for technology: <technologie>` |
| Sans technologie sélectionnée, chaque technologie configurée doit avoir un dossier et au moins un sous-dossier contenant un CSV. Le libellé contient bien « misc » dans le code RES. | `Missing required technologies for load factor misc trajectory '<trajectoire>'. The following technologies are required with at least one subdirectory containing CSV files: <technologies>` |
| Un fichier de la trajectoire présente le jeton `FR` sans numéro de zone dans son nom. La recherche descend jusqu'à trois niveaux et considère `.csv`, `.txt` et `.xlsx`, hors dossiers `old` et fichiers de verrouillage `.~lock.`. | `Invalid file detected in trajectory {0}. Zonal areas ({1}) must include a PECD zone (e.g. {2}). File found: {3}` |
| Contenu du dossier déjà importé pour la même trajectoire, le même horizon, la même zone et la même technologie. | `File already processed with same content {0}` |
| Chemin de trajectoire ou de technologie hors du répertoire autorisé, ou impossible à résoudre de façon sûre. | `Resolved path is outside of the allowed directory` |

La présence d'un CSV dans un sous-dossier ne garantit ni que toutes les séries attendues existent ni qu'elles sont exploitables à la génération.

### Paramètres communs de la requête

Les quatre endpoints RES vérifient aussi le nom de trajectoire et les paramètres de la requête. Le nom, après retrait éventuel d'un préfixe reconnu, ne doit pas dépasser 60 caractères ni être vide ou composé uniquement d'espaces : `Trajectory name cannot exceed 60 characters excluding its prefix` (avec éventuellement ` '<préfixe>'` à la fin) ou `The name of the trajectory cannot contain only spaces`. La technologie ne peut contenir que lettres ASCII, chiffres, espaces, `_` et `-` : `Technology contains invalid characters`. L'horizon doit respecter `AAAA-AAAA` ; le libellé de validation associé provient de la validation de requête et n'est pas spécifique aux RES.

## Cohérence entre trajectoires : import et sélection

Ces contrôles sont appelés lors de l'import ou de la sélection d'une trajectoire liée à l'étude. Ils ne sont pas des contrôles systématiques de tous les fichiers. En particulier, si les prérequis ci-dessous ne sont pas réunis, le contrôle correspondant est **ignoré sans erreur métier**. Les trajectoires prises en compte et les technologies filtrées dépendent de la zone et de la technologie de la trajectoire en cours.

Pour IP et LF, le prérequis est la présence, pour chaque type concerné, de quatre combinaisons : une area autre que `OTHERS` avec et sans technologie et `OTHERS` avec et sans technologie. Si aucune technologie n'est sélectionnée, au moins une technologie doit être commune aux trajectoires avec technologie des deux catégories ; le code ne requiert pas que les trajectoires « area » correspondent toutes à une même area. Pour TD, deux combinaisons sont recherchées pour l'area concernée : avec et sans technologie. Le contrôle n'est appliqué que pour une area reconnue dans la configuration par défaut ou `OTHERS`.

| Déclencheur | Contrôle, prérequis supplémentaires et message |
|---|---|
| Import/sélection IP ou TD | **IP → TD** : lorsque les combinaisons IP et TD sont présentes et qu'une trajectoire de l'autre type existe, les clés IP `area/group/cluster` retenues doivent exister dans TD. `Cohérence IP/TD échouée. Clés manquantes dans Technology Distribution: {0}` |
| Import/sélection IP ou LF | **IP → LF** : lorsque les quatre combinaisons IP et LF sont présentes et qu'une trajectoire de l'autre type existe, recherche d'un fichier LF pour les clés IP retenues. `Cohérence IP/Load Factor échouée. Fichiers Load Factor manquants pour les clés: {0}` |
| Import/sélection LF ou TD | **TD → LF** : lorsque les combinaisons LF et TD sont présentes et qu'une trajectoire de l'autre type existe, recherche d'un fichier LF pour les clés TD `area/group/cluster/PECD_Zone/Techno_PECD` retenues. `Cohérence LF/Distribution Technology échouée. Fichiers Load Factor manquants pour les clés: {0}` |
| Import/sélection TD ou DZ | **TD → DZ** : avec les deux combinaisons TD et exactement une trajectoire DZ selon le décompte du contrôle, chaque clé TD `area/group/PECD_Zone` retenue doit exister dans DZ. `Cohérence DT/DZ échouée. Clés manquantes dans Distribution Zonal: {0}` |

Pour les recherches LF, le code utilise le répertoire NAS `RES/load factor/<trajectoire>/<groupe>/<cluster>/`. Pour TD → LF, le nom recherché est `<cluster>_<PECD_Zone>_<Techno_PECD>_<horizon>.csv`. Pour IP → LF en FR, la recherche utilise un préfixe `<cluster>_FR` et le suffixe `_<horizon>.csv` ; pour `wind_offshore` en FR, le préfixe utilise la zone PECD lorsqu'elle est renseignée. Les vérifications de fichiers peuvent être ignorées si l'area ou l'horizon manque ; certains filtres de technologie peuvent aussi réduire l'ensemble de clés vérifiées. Vérifier les clés indiquées et les trajectoires liées avant de corriger les fichiers.

## Après le bouton de génération

La génération commence par assembler les données RES dans le JSON d'étude. En l'absence de puissance installée RES, cet assemblage renvoie une carte vide. Sinon, il recherche les séries LF liées à l'horizon de l'étude et assemble les clusters par zone et groupe. Les contrôles ci-dessous concernent cette préparation dans le back-end, avant l'appel au service externe.

### Toutes les technologies : groupe et séries LF

| Contrôle et contexte | Libellé |
|---|---|
| Groupe RES vide ou non reconnu lors de l'assemblage. Les variantes d'espaces, tirets et underscores sont normalisées. | `RES group is missing` ; `Unsupported RES group: <groupe>` |
| Hors FR, aucune série LF trouvée pour l'area, le groupe et le cluster. | `No load-factor series found for area '<area>', group '<groupe>', cluster '<cluster>'. Link a load-factor trajectory that contains a series file for this area and group.` |
| FR, aucune série LF trouvée pour la zone PECD, le cluster et la technologie PECD d'une zone active. | `No load-factor series found for FR zone '<zone>', cluster '<cluster>', technology '<technologie>'. The load-factor trajectory must include a series file for this zone and technology.` |
| Plusieurs séries de même priorité correspondent à une clé. La priorité favorise une area spécifique par rapport à `OTHERS`, puis une trajectoire avec technologie par rapport à une trajectoire sans technologie. Ce contrôle concerne aussi les séries FR. | `Multiple load-factor series found for area '<area>', group '<groupe>', cluster '<cluster>'. Two trajectories linked to this area, group and cluster both contain a series for it: trajectory '<trajectoire 1>' and trajectory '<trajectoire 2>'. Only one trajectory should provide a load-factor series per area, RES group and cluster. (conflicting file: '<fichier>')` |
| Dossier LF lié inexistant ou chemin LF invalide. Le premier cas est une erreur métier ; un chemin non sûr donne une erreur technique avec le même libellé. | `Invalid RES load trajectory path: <trajectoire>` |
| Impossible de parcourir les fichiers LF. Erreur technique. | `Could not list RES load trajectory files for <trajectoire>` |
| Impossible de produire le fichier Arrow à partir de la série. Erreur technique. | `Could not generate RES arrow file from <chemin>` |

La recherche des séries ignore les répertoires `old`, les fichiers de verrouillage et les extensions autres que `.csv`, `.txt` et `.xlsx`. Les fichiers doivent être sous `<groupe>/<cluster>/`, commencer par le nom du cluster et correspondre à l'horizon de la trajectoire. En FR, le nom doit aussi fournir une zone et une technologie PECD. Une série FR mal nommée avec `FR` sans numéro est ignorée et produit le journal `Malformed zonal series skipped. Expected zone (like: {}01), but found global zone: {}`. Un échec de lecture des attributs d'un fichier produit le journal `Could not read attributes for RES load file {}, skipping`. Ces deux journaux ne sont pas des messages métier ; une série ignorée peut ensuite provoquer une erreur de série manquante.

### France : répartition et agrégation

Pour un cluster FR de puissance installée strictement positive, la somme des coefficients zonaux du groupe et la somme des coefficients technologiques par zone examinée doivent chacune valoir 100 %, avec une tolérance numérique de `0,000001` sur la somme normalisée. Les coefficients supérieurs à 1 sont divisés par 100, puis arrondis à six décimales avant la somme. Une zone de coefficient nul ou négatif n'est pas utilisée pour rechercher ses technologies et séries ; un coefficient négatif est cependant rejeté lors de sa normalisation. Les sommes et la présence de correspondances technologiques ne sont pas exigées pour une puissance installée nulle ou négative ; d'autres contrôles peuvent néanmoins s'appliquer aux données traitées. Pour une zone active, la résolution des séries a lieu avant la vérification de la somme technologique : une série manquante peut donc être signalée en premier.

| Contrôle et contexte | Modèle ou libellé du message |
|---|---|
| Somme zonale du groupe différente de 100 %. Corriger DZ. Une répartition vide donne une somme nulle et déclenche d'abord ce contrôle. | `Invalid zonal distribution for RES group {0}, cluster {1}: PECD zone coeffs sum to {2}, but must be equal to exactly 100%. Check the zonal distribution file for this group/cluster and correct the zone percentages so they total exactly 100%.` |
| Somme des technologies d'une zone différente de 100 %. Corriger TD pour le groupe, le cluster et la zone. | `Invalid technology distribution for RES group {0}, cluster {1}, zone {2}: technology coeffs sum to {3}, but must be equal to exactly 100%. Check the technology distribution file for this zone and correct the technology percentages so they total exactly 100%.` |
| Zone active sans ligne de répartition technologique pour le groupe et le cluster. | `Missing FR technology mapping for zone <zone> in RES group <groupe>, cluster <cluster>` |
| Données d'agrégation FR absentes pour une puissance positive. Dans le flux actuel, le contrôle de somme zonale vide intervient avant cette vérification. | `Missing FR aggregation data for RES group <groupe>, cluster <cluster>` |
| Clé de zone FR vide ou ne correspondant pas à `FR` suivi de chiffres lors de l'assemblage. Ce contrôle de génération ne vérifie pas lui-même la plage 1–26. | `Invalid FR zone key: <zone>` |
| Coefficient zonal ou technologique manquant. | `Missing RES <zonal ou technology> weight for <zone>/<clé>` |
| Coefficient zonal ou technologique négatif. | `Negative RES <zonal ou technology> weight is forbidden for <zone>/<clé>` |
| Zone ou groupe manquant lors de la résolution d'une série FR : garde interne, précédée dans le flux normal par d'autres traitements de normalisation. | `Invalid or missing zone for FR aggregation (group: <groupe>, cluster: <cluster>, tech: <technologie>)` ; `Invalid or missing group for FR aggregation (zone: <zone>, cluster: <cluster>, tech: <technologie>)` |

## Sources

- [Import RES](../src/main/java/com/rte_france/antares/datamanager_back/service/res/impl/ResFileProcessorServiceImpl.java), [colonnes](../src/main/java/com/rte_france/antares/datamanager_back/util/excel_file_validators/columns_enum/ResColumns.java), [validateurs communs](../src/main/java/com/rte_france/antares/datamanager_back/util/Utils.java) et [endpoints](../src/main/java/com/rte_france/antares/datamanager_back/controller/ResController.java).
- [Contrôles croisés](../src/main/java/com/rte_france/antares/datamanager_back/service/res/impl/ResCoherenceCheckService.java) et [sélection des trajectoires](../src/main/java/com/rte_france/antares/datamanager_back/service/common/impl/TrajectoryServiceImpl.java).
- [Assemblage RES pour la génération](../src/main/java/com/rte_france/antares/datamanager_back/service/res/impl/ResGenerationAssemblerServiceImpl.java), [règles de domaine](../src/main/java/com/rte_france/antares/datamanager_back/service/res/impl/ResDomainRules.java) et [groupes](../src/main/java/com/rte_france/antares/datamanager_back/repository/model/ResGroupEnum.java).
- [Formatage des exceptions](../src/main/java/com/rte_france/antares/datamanager_back/exception/AntaresExceptionHandler.java) et [lancement de la génération](../src/main/java/com/rte_france/antares/datamanager_back/service/study/impl/StudyServiceImpl.java).
