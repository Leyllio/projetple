> **Note 2026-12-03** : les chiffres de ce document sont historiques (ancienne clé de dédup et anciens runs). Les résultats finaux sont dans `PLAN/progress_2026-12-03.md` et `report/rapport.md`.

# Contexte — Projet PLE 2025-2026

## Objectif

Analyser la distribution des match-ups dans Clash Royale et vérifier si le choix de l'adversaire est uniforme compte tenu des fréquences d'utilisation des decks.

Hypothèse testée pour chaque couple d'archétypes `(u,v)` :

```text
E[N(u,v)] = N(u) * N(v) / N_all
```

Un écart important entre `observé` et `prévu` indique un biais de matchmaking.

## Données

- Datasets dans HDFS sur LSD : `/user/auber/data_ple/clash_royale/` :
  `raw_data.json` (21,5 Go, ~35 M parties), `raw_data_10M.json`, `raw_data_1M.json`,
  `raw_data_500K.json`, `raw_data_200K.json`, `raw_data_100K.json`.
- `/home/auber/best_deck.json` (11 Mo) est un fichier agrégé, pas le master dataset.
- Format JSONL, champs principaux : `date`, `game`, `mode`, `round`, `winner` (index 0/1 du gagnant), `players[2]` avec `utag`, `ctag`, `exp`, `deck`.
- `deck` = 16 caractères hexadécimaux = 8 cartes codées sur 2 hex, ex. `00010512213c5b5c` → `00,01,05,12,21,3c,5b,5c`.
- Le parseur gère aussi un schéma générique à deux tableaux de 8 cartes pour les tests unitaires.

## Choix validés

- Stack : Java Hadoop MapReduce pour les jobs, Python pour l'analyse finale.
- Livrables : code + rapport + slides.
- Symétrie `A vs B` / `B vs A` : arête non orientée, clé canonique `(min,max)`, avec `winU` / `winV`.
- Archétypes : taille 1 par défaut ; tailles 1..8 configurables via `ple.archetype.sizes`.
- Encodage des cartes en sortie : 2 hex par défaut ; 4 hex (`0001`) avec `ple.archetype.hex=true`.
- Accès LSD : utilisateur `mpetry`, mot de passe dans `lsd.txt` (ignoré par Git).
- Contrainte : ne rien créer dans `/home/auber/`. Fichiers de travail LSD uniquement dans `/home/mpetry/projetPLE/`.

## État actuel

### Fait

- Dépôt poussé sur GitHub, branche `master`; dernier commit connu avant les changements en cours :
  `39cc8c7` (résultats 1M et artefacts d'analyse).
- Projet Maven créé : `pom.xml`, jar `target/ple-projet.jar` compilé en Java 8 (obligatoire sur LSD).
- `ple.Main` : commandes `clean`, `graph`, `stats`, `all`.
- `CleaningJob` : 3 jobs (normalisation/dédup exacte, dédup miroirs, dédup finale).
- La sortie finale de nettoyage est maintenant sérialisée en JSON normalisé; les deux sorties
  intermédiaires restent au format TSV interne. Build, tests et intégration LSD locale validés;
  la sortie propre a été vérifiée comme JSON valide.
- `GraphJob` : nœuds et arêtes non orientées avec combiner.
- `StatsJob` : calcul `observé / prévu` avec cache des nœuds.
- `JsonGameParser`, `Archetypes`, `GameRecord`, `CountsWritable`, `Config`.
- `python/analyse.py` : régression, R², outliers, SVG (PNG si matplotlib).
- Données de test : `data/sample.jsonl`, `data/sample_raw.jsonl`.
- Tests JUnit présents et `mvn test package` passe.
- Pipeline validé sur LSD en mode local :
  - 4 lignes JSON → 2 parties propres ;
  - 24 nœuds, 123 arêtes, 123 lignes de stats ;
  - `points=123`, `pente=2.126528`, `ordonnee=0.880780`, `R²=0.291313`.
- Benchmarks size-1 relancés avec la sortie JSON sur 100K, 200K, 500K, 1M, 10M et master.
  Temps mur de référence : 151 s, 155 s, 232 s, 265 s, 357 s et 458 s. Après combinaison en
  mémoire + compression Snappy + cible 128 Mo/reducer : 100K **148 s**, master **326 s** (−29 %).
- Master : 37 804 227 lignes brutes, 37 567 098 parties finales, 7 381 paires stats,
  pente `7.689723`, R² `0.972713`, χ²/ddl `1992564.1057` (sortie par arête). Le job `stats-agg`
  donne en double précision : pente `7.689724339`, ordonnée `8279.254134`, R² `0.972713276`,
  χ²/ddl `1 992 567.86` en 29 s.
- Les tableaux des compteurs détaillés Map/Reduce se trouvent dans
  `data/generated/benchmark_size1_jobs.csv` et `benchmark_size1_summary.csv`.
- Graphiques Matplotlib disponibles pour 100K, 1M, 10M et master; `slides/presentation.pptx`
  a été régénéré avec les résultats master.
- Étude `ple.archetype.sizes=1-8` **terminée** sur les parties nettoyées du jeu 100K (résultat
  exact ci-dessous via `stats-agg`). Le premier job
  d'arêtes a échoué dans `MapTask$MapOutputBuffer$Buffer.write` avec
  `ArrayIndexOutOfBoundsException`; aucun résultat d'arêtes n'a été produit.
- Le cluster expose `mapreduce.task.io.sort.mb=2047`, `mapreduce.map.memory.mb=4096` et
  `-Xmx3276m` pour les mappers. Le nouvel essai limite le buffer de tri à 256 MiB et les splits
  d'entrée à 1 MiB, avec 32 reducers, sous
  `/user/mpetry/projetPLE/out_archetypes_100K_json_20261202_retry/`.
- Le job nœuds du nouvel essai a réussi et le job arêtes
  `application_1795163323163_0716` est maintenant terminé avec succès. Les arêtes occupent 122,1 Go
  (131,1 Go décimaux; 366,3 Go avec réplication); le quota du dossier est illimité et HDFS indique environ
  324,82 To disponibles. Le graphe a lu 98 174 parties, émis 6 383 764 350 arêtes et réduit
  4 154 904 411 lignes en sortie en 31 min 56 s. Le dossier nodes contient 5 811 543 nœuds agrégés.
- Les chemins stats/cache étaient libres au lancement. Le job stats
  `application_1795163323163_0717` a réussi avec 992 splits : `STATS_ROWS=4 154 904 411`,
  `MISSING_NODE=0`, `LOADED_NODES=5 765 050 656` (compteur totalisé sur les mappers),
  `HDFS_BYTES_READ=231 917 277 070`, `HDFS_BYTES_WRITTEN=32 055 915 025`. Durée : 16 min 25 s.
  Les sorties gzip occupent 29,9 Go logiques sous
  `/user/mpetry/projetPLE/out_archetypes_100K_json_20261202_retry/stats_gzip/`.
- Le script `python/analyse_stream.py` a parcouru les 4 154 904 411 lignes depuis HDFS; le premier
  résumé JSON et son échantillon CSV sont récupérés dans `data/generated/`. Ces métriques sont
  provisoires : `StatsJob` formate `expected` en `%.3f`, ce qui arrondit de nombreuses valeurs à
  `0.000`. Recalculer `expected` depuis `count_u`, `count_v` et le total exact d'occurrences
  (`50 068 740`) avant de publier les résultats.
- L'utilisateur a choisi une seconde passe séquentielle. `analyse_stream.py` prend désormais
  `--total-occurrences` pour refaire le calcul en double précision à partir des comptes exacts;
  4 tests ciblés passent. La seconde passe exacte a été arrêtée à la demande de l'utilisateur
  après 2 h 20 et environ 126,5 Go lus (~65 % estimés); aucun résumé/échantillon complet exact
  n'a été écrit. Aucun processus d'analyse ne reste actif. Un échantillon de 4 155 lignes a été
  recalculé depuis `count_u`/`count_v`; son graphique indicatif est
  `data/generated/resultat_archetypes_100K_sample.png`. Le résumé de la première passe reste
  provisoire car ses espérances étaient arrondies.
- Vérification lecture seule : `raw_data_100K.json` (source Auber) et le dossier préexistant
  `out_100K_json_20261202/clean` n'ont pas été utilisés comme sorties. Toutes les nouvelles
  écritures sont sous `out_archetypes_100K_json_20261202*`.
- Le lancement avec `hadoop jar ... ple.Main` affichait l'usage de `ple.Main`; l'invocation directe
  `java -Djava.library.path=... -cp "$(hadoop classpath):...jar" ple.Main -D...` a été validée.
- Le job `stats-agg` a remplacé le streaming séquentiel : **957 s**, 0 échec, 992 maps,
  `MAP_OUTPUT_RECORDS=50 592`, `HDFS_BYTES_READ=131 246 138 094`, `SUMMARY_ROWS=1`,
  `OUTLIER_ROWS=50`. Résultat exact dans `data/generated/archetype_stats_agg_100K.tsv` :
  `N_all=50 068 740`, `points=4 154 904 411`, pente `256,284364`, ordonnée `0,898479`,
  R² `0,959188`, χ²/ddl `1 161 048,60`, espérance moyenne `0,002489`, 0 espérance nulle.
  L'ancien résumé arrondi (`%.3f`) est invalide.
- Le fil oral `slides/notes-orales.md` intègre désormais les résultats 1–8, les temps optimisés
  et les questions probables.
- Livrables écrits : `report/rapport.md`, `slides/slides.md`, `slides/presentation.pptx` (régénéré),
  README mis à jour.
- La limite de trois pages concerne le PDF du sujet, pas une contrainte explicite sur la longueur du rapport.

### Problèmes déjà corrigés

- `UnsupportedClassVersionError` sur LSD : jar recompilé en release 8.
- `getSubject is not supported` avec Java 25 en local : tests jobs faits sur LSD.
- `SecureIOUtils` en local : ajout de `-Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native`.
- Stats vides malgré 123 arêtes : correction du parsing (`u;v<TAB>count<TAB>winU<TAB>winV`) et chargement générique du cache.
- Parties miroirs non dédupliquées à cause des deux buckets : ajout d'un 3e job de dédup finale.

## Commande de test qui fonctionne sur LSD

```bash
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  -Dmapreduce.framework.name=local \
  -Dmapreduce.cluster.local.dir=/home/mpetry/projetPLE/localdir \
  all file:///home/mpetry/projetPLE/sample_raw.jsonl file:///home/mpetry/projetPLE/out
```

Commande de lancement de l'étude 1–8 (job graphe, avec réglages corrigés du buffer de tri) :

```bash
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):/home/mpetry/projetPLE/ple-projet.jar" ple.Main \
  -Dple.archetype.sizes=1-8 -Dple.reducers=32 \
  -Dmapreduce.task.io.sort.mb=256 \
  -Dmapreduce.input.fileinputformat.split.maxsize=1048576 \
  graph hdfs:///user/mpetry/projetPLE/out_100K_json_20261202/clean \
  hdfs:///user/mpetry/projetPLE/out_archetypes_100K_json_20261202_retry/nodes \
  hdfs:///user/mpetry/projetPLE/out_archetypes_100K_json_20261202_retry/edges
```

## Fichiers principaux

- `README.md`
- `pom.xml`
- `src/main/java/ple/Main.java`
- `src/main/java/ple/common/JsonGameParser.java`
- `src/main/java/ple/common/Archetypes.java`
- `src/main/java/ple/cleaning/CleaningJob.java`
- `src/main/java/ple/graph/GraphJob.java`
- `src/main/java/ple/stats/StatsJob.java`
- `python/analyse.py`
- `report/rapport.md`
- `slides/slides.md`
