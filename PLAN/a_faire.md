> **Note 2026-12-03** : les chiffres de ce document sont historiques (ancienne clé de dédup et anciens runs). Les résultats finaux sont dans `PLAN/progress_2026-12-03.md` et `report/rapport.md`.

# Suivi — Projet PLE 2025-2026

Le PDF du sujet fait trois pages, mais il n’impose pas que le rapport fasse trois pages.
Le rapport doit couvrir les quatre éléments du rendu 2 (solution, performances théoriques,
benchmarks multi-tailles et analyse statistique).

## Reste à faire

### Finalisation (état au 2026-12-03)

- [ ] **Relire** `report/rapport.md`, `slides/slides.md` et `slides/notes-orales.md` avec les nouveaux chiffres.
- [ ] **Décider pour l'étude 1–8 sur 100K** : accepter la limite documentée (ancienne clé, écart marginal)
  ou relancer le graphe avec la clé decks (coût estimé : plusieurs heures).
- [ ] **Commit/push** : tout est prêt mais non commité ; à faire seulement après validation explicite.
- [ ] **Optionnel** : expliquer l'écart A/B 1M historique (1 vs 3 reducers) et trouver une table
  officielle hex → nom des cartes.
- [ ] **Soutenance** : vérifier le PPTX régénéré et répéter l'oral avec les nouvelles valeurs master taille 8.

### Livrables demandés

- [x] **Rendu 2.a** : expliquer la solution MapReduce mise en œuvre dans `report/rapport.md`.
- [x] **Rendu 2.b** : analyse théorique des performances ajoutée dans `report/rapport.md`
  (complexité des maps, coût des shuffles/reducers, `2^8 - 1 = 255` archétypes avec `1-8`,
  trois jobs de nettoyage, intérêt de la compression et du parallélisme).
- [x] **Rendu 2.c** : benchmark multi-tailles complet (`100K`, `200K`, `500K`, `1M`, `10M`, master),
  avec temps mur, compteurs Map/Reduce et octets par job dans `data/generated/benchmark_size1_jobs.csv`;
  résumé ajouté au rapport.
- [x] **Rendu 2.d — analyse exploratoire** : statistiques 100K et 1M produites, nuage Matplotlib et χ²/ddl.
- [x] **Rendu 2.d — analyse master** : résultats complets calculés et ajoutés au rapport/slides; le χ²/ddl
  est qualifié d'indicatif, sans p-value ni validation complète des hypothèses.
- [x] **Archétypes — terminé** : étudier les sous-decks (tailles 1 à 7) et les decks complets
  (taille 8) avec `ple.archetype.sizes=1-8` sur le jeu 100K. Le premier job d'arêtes a échoué dans
  le buffer de shuffle Hadoop; le réglage de cluster `mapreduce.task.io.sort.mb=2047` était très élevé
  pour un heap mapper de 3 276 MiB. Le nouvel essai, avec un buffer de 256 MiB, des splits de 1 MiB
  et 32 reducers, a réussi. Le job nœuds a réussi et le job arêtes YARN
  `application_1795163323163_0716` est terminé avec succès; son dossier HDFS contient 122,1 Go
  logiques (131,1 Go décimaux; 366,3 Go avec réplication). Le quota de `/user/mpetry/projetPLE`
  est illimité. Le job a traité 98 174 parties en 31 min 56 s, émis 6 383 764 350 arêtes, puis
  écrit 4 154 904 411 arêtes agrégées. Le graphe contient 5 811 543 nœuds agrégés. HDFS dispose
  d'environ 324,82 To restants; le volume de calcul était élevé (jusqu'à 65 025 émissions d'arête
  par partie). Le job stats `application_1795163323163_0717` a réussi en 16 min 25 s :
  4 154 904 411 lignes, zéro nœud manquant, sorties gzip de 29,9 Go logiques (89,6 Go avec réplication), sous
  `/user/mpetry/projetPLE/out_archetypes_100K_json_20261202_retry/stats_gzip/`. Une première
  analyse en flux est terminée et son résumé/échantillon sont récupérés dans `data/generated/`.
  Attention : `StatsJob` sérialise `expected` à trois décimales (`%.3f`); la première analyse
  utilise donc des valeurs arrondies, parfois `0.000`, et ses métriques ne sont pas finales.
  Le job agrégé `stats-agg` a ensuite produit le résultat exact en **957 s** (0 échec) :
  pente `256,284364`, ordonnée `0,898479`, R² `0,959188`, χ²/ddl `1 161 048,60`, espérance
  moyenne `0,002489`; fichier `data/generated/archetype_stats_agg_100K.tsv`.
- [x] **Rendu 3 — slides** : source mise à jour avec résultats master/1–8 et présentation
  PowerPoint régénérée dans `slides/presentation.pptx`.
- [x] **Rendu 3 — oral** : [notes-orales.md](../slides/notes-orales.md) complété avec les résultats
  exacts de l'étude 1–8, les temps optimisés et le fil de la soutenance.

### Pipeline et données

- [x] Datasets déjà présents dans HDFS sur LSD (aucune extraction nécessaire) :
  `/user/auber/data_ple/clash_royale/` → `raw_data.json` (21,5 Go, ~35M parties),
  `raw_data_10M.json`, `raw_data_1M.json`, `raw_data_500K.json`, `raw_data_200K.json`, `raw_data_100K.json`.
- [x] Recompiler et réuploader le jar pour le benchmark 1M :
  ```bash
  mvn test package
  scp target/ple-projet.jar lsd:/home/mpetry/projetPLE/
  ```
- [x] La sortie finale de nettoyage a été modifiée pour être du JSON valide, testée en intégration LSD,
  puis les benchmarks ont été refaits avec ce jar.
- [x] Exécuter le pipeline complet sur le master dataset avec `ple.archetype.sizes=1` :
  ```bash
  java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
    -cp "$(hadoop classpath):/home/mpetry/projetPLE/ple-projet.jar" ple.Main \
    -Dple.archetype.sizes=1 \
    all hdfs:///user/auber/data_ple/clash_royale/raw_data.json hdfs:///user/mpetry/projetPLE/out_full
  ```
  Variante pour un échantillon (ex. 1M) :
  ```bash
  java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
    -cp "$(hadoop classpath):/home/mpetry/projetPLE/ple-projet.jar" ple.Main \
    -Dple.archetype.sizes=1 \
    all hdfs:///user/auber/data_ple/clash_royale/raw_data_1M.json hdfs:///user/mpetry/projetPLE/out_1M
  ```
- [x] Récupérer les sorties des six tailles et lancer l'analyse; les graphiques Matplotlib sont disponibles.
  ```bash
  hadoop fs -getmerge /user/mpetry/projetPLE/out_full/stats data/generated/stats_full.csv
  python3 python/analyse.py data/generated/stats_full.csv data/generated/resultat_full.svg
  ```
- [x] Capturer par application/job les temps, Map/Reduce bytes read/written, records et compteurs
  dans `data/generated/benchmark_size1_jobs.csv`.
- [x] Interpréter les résultats et remplacer les anciennes valeurs d'échantillon dans le rapport/slides;
  documenter les limites du χ²/ddl.
- [x] Calculer le χ² exploratoire sur 100K et 1M; ce ratio seul ne constitue pas un test de significativité
  complet (pas de p-value ni validation des conditions d'application).
- [x] Lancer l'étude autorisée `ple.archetype.sizes=1-8` sur le jeu 100K après le benchmark size-1;
  premier essai échoué, puis réussi sous
  `/user/mpetry/projetPLE/out_archetypes_100K_json_20261202_retry/`. Les commandes
  `hadoop jar ... ple.Main` affichaient l'usage; l'entrée directe
  `java -cp ... ple.Main -D...` a été vérifiée et utilisée.
- [x] **Métriques exactes 1–8 via `stats-agg`** : le streaming séquentiel de 4,15 milliards de
  lignes (arrêté à ~65 % après 2 h 20) a été remplacé par le job MapReduce agrégé, qui calcule en
  double précision sans écrire une ligne par arête. Résultat : **957 s**, 0 échec, 131,2 Go lus
  (cache localisé), 50 592 records de sortie de map, 1 `SUMMARY` + 50 outliers. Fichier
  `data/generated/archetype_stats_agg_100K.tsv`; résultats intégrés au rapport, aux slides et aux
  notes orales. L'échantillon corrigé reste disponible
  (`data/generated/archetype_stats_sample_100K_exact.csv`,
  `data/generated/resultat_archetypes_100K_sample.png`). L'ancien résumé arrondi à trois décimales
  est invalide et n'est plus utilisé.
- [x] Optionnel — **non retenu** : aucune table de correspondance officielle des identifiants
  de cartes n'est fournie dans le sujet ni dans les données; les archétypes restent donc en
  hexadécimal. Cette limite est documentée dans le rapport (§8).
- [x] Commit et push demandés : `39cc8c7` (`origin/master`). Les changements après ce commit devront être
  commités et poussés séparément si demandé.

## Déjà fait

- [x] **Optimisations A+B+E (combinage en mémoire, compression shuffle, parallélisme)** :
  `GraphJob` agrège localement dans un `HashMap` borné à 200 000 clés ; compression Snappy de la
  sortie des mappers (`ple.compress.map.output=true`) ; cible 128 MiB/reducer et plafond 280.
  Validation 100K : 7 375 lignes de stats **byte-identiques** à la référence, temps 148 s.
  Master : temps 458 s → **326 s (−29 %)** ; records shufflés arêtes 2 404 298 624 → **767 487**,
  nœuds 601 074 656 → **12 584**.
- [x] **Optimisation D (`stats-agg`)** : `AggregateStatsJob` + `NodeCache` produisent un résumé
  global et un top-K d'outliers. 100K en 28 s, master en **29 s** ; pente master exacte
  `7.689724339`, ordonnée `8279.254134`, `R² = 0.972713276`, χ²/ddl `1 992 567.86`.
- [x] **Correctif `stats-agg` pour 1–8** : la première version construisait une chaîne de 8 champs
  et un objet `Outlier` pour **chaque** arête (4,15 Md) et relisait le cache de 101 Mo depuis HDFS
  dans chaque map. Résultat : livelock (2 402 maps tués par timeout à 300 s, ~4 % traité).
  Correctifs : formatage paresseux (seulement si le score entre dans le top-K), lecture du cache
  **localisé** (0 relecture HDFS, vérifié : 4,10 Go lus pour un fichier de 4,10 Go), timeout porté
  à 600 s. Test sur 1/32 du graphe : 31 maps, 0 échec, 8 min, résumé partiel cohérent.
  Relance complète réussie : **957 s**, 0 échec, 992 maps, résumé exact
  (pente 256,284364, R² 0,959188, χ²/ddl 1 161 048,60).
- [x] Cadrage du sujet et lecture du PDF via `pdftotext`.
- [x] Choix des stack et livrables avec l'utilisateur.
- [x] Décision arête non orientée et gestion de `winU` / `winV`.
- [x] Exploration LSD et découverte du master dataset dans `data_12_11_2025.tgz`.
- [x] Création du projet Maven, des jobs Java et du script Python.
- [x] Écriture des tests unitaires et validation `mvn test package`.
- [x] Correction des bugs de dédup, parsing des stats et cache HDFS.
- [x] Validation du pipeline complet sur `data/sample_raw.jsonl`.
- [x] Rédaction de `report/rapport.md`, `slides/slides.md` et mise à jour du README.
- [x] Écriture du contexte dans `PLAN/context.md`.

## Commande de validation rapide

```bash
mvn test package
sshpass -f lsd.txt scp target/ple-projet.jar lsd:/home/mpetry/projetPLE/
```

Puis relancer la commande « test local » de `PLAN/context.md` et vérifier :

```text
clean = 2 lignes
nodes = 24 lignes
edges = 123 lignes
stats = 123 lignes
STATS_ROWS = 123
```
