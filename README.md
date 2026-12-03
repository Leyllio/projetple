# Projet PLE 2025-2026 — Clash Royale match-ups

Analyse de la distribution des match-ups : nettoyage MapReduce, graphe nœuds/arêtes,
statistiques observé/prévu et analyse locale.

## Arborescence

- `src/main/java/ple/cleaning/CleaningJob.java` — partie I, trois jobs (lignes exactes, parties miroirs, dédup finale)
- `src/main/java/ple/graph/GraphJob.java` — partie II, nœuds et arêtes non orientées
- `src/main/java/ple/stats/StatsJob.java` — partie III, fichier observé/prévu
- `src/main/java/ple/stats/AggregateStatsJob.java` — partie III en mode agrégé (résumé + top outliers) pour les graphes volumineux
- `src/main/java/ple/common/JsonGameParser.java` — extraction tolerant du schéma JSON
- `python/analyse.py` — partie IV, nuage de points et régression
- `data/sample.jsonl` — petit jeu synthétique générique pour les tests unitaires
- `data/sample_raw.jsonl` — extrait au format réel de `raw_data.json`
- `report/rapport.md`, `slides/slides.md` — rapport et source des slides
- `slides/presentation.pptx` — présentation PowerPoint générée
- `data/generated/benchmark_size1_summary.csv`, `benchmark_size1_jobs.csv` — synthèse des benchmarks size-1

## Construction

```bash
mvn test package
```

Le jar produit est `target/ple-projet.jar`.

## Exécution sur LSD

```bash
ssh -o ForwardX11=no lsd
kinit

# Sur le cluster Hadoop
hadoop fs -put -f target/ple-projet.jar .
hadoop fs -put -f data/sample_raw.jsonl ple-input.jsonl
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  all ple-input.jsonl ple-output
hadoop fs -getmerge ple-output/stats stats.csv

# Test local sur LSD (nécessaire pour le petit échantillon)
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  -Dmapreduce.framework.name=local \
  -Dmapreduce.cluster.local.dir=/home/mpetry/projetPLE/localdir \
  all file:///home/mpetry/projetPLE/sample_raw.jsonl file:///home/mpetry/projetPLE/out

python3 python/analyse.py stats.csv resultat.svg

# Graphique Matplotlib au format PNG (nuage de points + régression linéaire)
python3 -m pip install -r requirements.txt
python3 python/analyse.py stats.csv resultat.png
python3 python/create_slides.py
```

Le format SVG fonctionne sans dépendance supplémentaire. Le format PNG utilise Matplotlib
et montre les valeurs attendues en abscisse, les valeurs observées en ordonnée, la droite
de régression linéaire ainsi que la diagonale d’égalité.
La commande `create_slides.py` produit `slides/presentation.pptx` à partir des graphiques
100K et 1M présents dans `data/generated/`.

Pour un résultat volumineux, ne pas utiliser `getmerge` ni `analyse.py`, qui charge toutes
les lignes en mémoire. Le script `python/analyse_stream.py` calcule les métriques en flux
et écrit un résumé JSON ainsi qu'un échantillon de points :

```bash
hadoop fs -text ple-output/stats_gzip/part-* |
  python3 python/analyse_stream.py - \
    --summary data/generated/stats_summary.json \
    --sample data/generated/stats_sample.csv
python3 python/analyse.py data/generated/stats_sample.csv data/generated/stats_sample.png
```

Le résumé JSON porte sur toutes les lignes valides. Le CSV est un échantillon systématique
(une ligne sur un million par défaut) destiné à visualiser la tendance; sa régression ne remplace
pas les métriques calculées sur l'ensemble des données.
Si les espérances en sortie ont été arrondies, `--total-occurrences N` les recalcule à partir des
colonnes `count_u` et `count_v`, avec `expected = count_u * count_v / N`.

Le job `clean` attend quatre arguments : `clean <rawInput> <temporaryLines> <temporaryGames> <output>`.
Sa sortie finale contient désormais un objet JSON normalisé par ligne; les fichiers intermédiaires
de déduplication restent au format TSV interne et sont consommés par les jobs suivants.

Pour un graphe d'arêtes trop volumineux pour écrire une ligne par arête (par exemple
`ple.archetype.sizes=1-8`), utiliser `stats-agg` au lieu de `stats` :

```bash
ple.Main stats-agg <nodesDir> <edgesDir> <output> <cacheFile>
```

Il calcule les mêmes espérances en double précision mais n'écrit qu'une ligne `SUMMARY`
(points, pente, ordonnée, R², χ², χ²/ddl, espérance moyenne, espérances nulles) et les
`outliers` du top-K. Le format de sortie est documenté par les préfixes `SUMMARY` et
`OUTLIER`. Le paramètre `ple.stats.topk` règle la taille du top-K (défaut 50).

Le job lit le cache de nœuds depuis la copie localisée par YARN (et non depuis HDFS pour chaque
mapper) et ne formate une ligne d'outlier que si son score entre dans le top-K. Sur le graphe 1–8
du 100K (4 154 904 411 arêtes), il s'exécute en 957 s avec 0 échec et ne lit que 131,2 Go
(les arêtes).

Le master dataset est `raw_data.json` dans HDFS sous `/user/auber/data_ple/clash_royale/`
(21,5 Go, ~35 M parties). Chaque ligne contient `date`, `round`, `winner` (index 0/1
du joueur gagnant) et `players[2]` avec `utag`, `ctag` et `deck` (16 hexadécimales,
soit 8 cartes). `best_deck.json` est un fichier agrégé de 11 Mo, pas le master dataset.
La déduplication miroir utilise la paire de decks canonique, le round et le bucket
temporel : les tags joueurs ne sont pas nécessaires pour reconnaître A vs B et B vs A.

## Analyse du master en decks complets

L'analyse principale demandée par le sujet se fait avec un archétype par deck de huit cartes :

```bash
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  -Dple.archetype.sizes=8 graph <cleanMaster> <nodesDir> <edgesDir>

java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  -Dmapreduce.map.memory.mb=8192 -Dmapreduce.map.java.opts=-Xmx7168m \
  -Dmapreduce.task.timeout=3600000 -Dple.archetype.sizes=8 \
  stats-agg <nodesDir> <edgesDir> <statsAggDir> <cacheFile>
```

Sur le master, le graphe taille 8 contient 13 190 816 decks distincts et 31 182 348 paires
observées. Le résumé exact (`stats-agg`) donne une pente de `1,149610`, une ordonnée de
`0,993149`, `R² = 0,869603` et `χ²/ddl = 1 175 714,85` : l'uniformité est rejetée, certains
couples de decks sont sur-représentés. Le cache de nœuds fait ~378 Mo ; 8 Go de mémoire par
mapper sont nécessaires pour charger ses 13,2 M d'entrées sans timeout.

Le parseur gère aussi un schéma générique à deux tableaux de huit cartes ; les chemins
de champs peuvent être adaptés dans `JsonGameParser`.

## Paramètres

| Propriété | Défaut | Rôle |
|---|---|---|
| `ple.time.window.ms` | `5000` | largeur du bucket temporel |
| `ple.time.tolerance.ms` | `3000` | tolérance entre deux enregistrements d'une même partie |
| `ple.archetype.sizes` | `1` | tailles des sous-decks (`1`, `1-8`, `1,2,4`) |
| `ple.archetype.hex` | `false` | encode les cartes numériques en 4 hexadécimales (`0001`) |
| `ple.deck.size` | `8` | nombre de cartes attendu par deck |
| `ple.reducers` | auto | nombre fixe de reducers (override du calcul auto) |
| `ple.reducer.bytes` | `134217728` | octets d'entrée visés par reducer (128 Mo) |
| `ple.reducers.max` | `280` | plafond du nombre de reducers auto |
| `ple.compress.intermediate` | `false` | compresse (gzip) les sorties intermédiaires de nettoyage |
| `ple.compress.map.output` | `true` | compresse (Snappy) la sortie des mappers avant le shuffle |
| `ple.graph.combine.entries` | `200000` | taille du buffer de combinaison en mémoire par mapper |
| `ple.stats.topk` | `50` | nombre d'outliers conservés par `stats-agg` |

Le nombre de reducers est calculé automatiquement à partir de la taille d'entrée :
`reducers = min(ple.reducers.max, ceil(octets / ple.reducer.bytes))`. Sur le master
dataset (~20 Gio), cela produit ~160 reducers au lieu d'un seul, exploitant les 70 nœuds
du cluster LSD. Les jobs `nodes` et `edges` du graphe sont soumis en parallèle et utilisent
un combinage en mémoire (un `HashMap` par mapper) : sur le master, les 2,4 milliards
d'émissions d'arêtes se réduisent à quelques milliers de records avant le shuffle.

Exemple avec tous les archétypes (très coûteux sur le master dataset). Pour 1–8, lancer
`clean` puis `graph`, et enfin `stats-agg` — et non `all`, qui déclencherait le job `stats`
par arête et écrirait des milliards de lignes :

```bash
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  -Dple.archetype.sizes=1-8 clean ple-input.jsonl tmp-lines tmp-games clean-output
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  -Dple.archetype.sizes=1-8 graph clean-output nodes edges
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  stats-agg nodes edges stats-agg-output cache-nodes.tsv
```
