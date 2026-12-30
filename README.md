# Projet PLE 2025-2026 — Clash Royale match-ups

Analyse de la distribution des match-ups : nettoyage MapReduce, graphe nœuds/arêtes,
statistiques observé/prévu et analyse locale.

## Arborescence

- `src/main/java/ple/cleaning/CleaningJob.java` — partie I, trois jobs (lignes exactes, parties miroirs, dédup finale)
- `src/main/java/ple/graph/GraphJob.java` — partie II, nœuds et arêtes non orientées
- `src/main/java/ple/stats/StatsJob.java` — partie III, fichier observé/prévu
- `src/main/java/ple/common/JsonGameParser.java` — extraction tolerant du schéma JSON
- `python/analyse.py` — partie IV, nuage de points, régression linéaire et test χ²
- `python/parse_benchmark.py` — extraction des métriques de benchmark (temps, E/S Map/Reduce, graphiques) depuis les logs Hadoop
- `my_deploy_lsd.sh`, `my_run_pipeline.sh` — scripts génériques de déploiement et d'exécution sur LSD via `yarn jar`
- `data/sample.jsonl` — petit jeu synthétique générique pour les tests unitaires
- `data/sample_raw.jsonl` — extrait au format réel de `raw_data.json`
- `report/rapport.md`, `slides/slides.md` — livrables écrits

## Construction

```bash
mvn test package
```

Le jar produit est `target/ple-projet.jar`.

## Exécution sur LSD

### Via les scripts génériques (recommandé)

```bash
# 1. En local : transfert du jar et du script sur LSD
./my_deploy_lsd.sh <TON_LOGIN>@lsd

# 2. Sur LSD : exécution sur la taille souhaitée (100K, 200K, 500K, 1M, 10M, full) et taille k
ssh -o ForwardX11=no <TON_LOGIN>@lsd
kinit
cd ~/projetPLE
./my_run_pipeline.sh 100K 1
./my_run_pipeline.sh full 1
./my_run_pipeline.sh 100K 2
./my_run_pipeline.sh full 8
```

### Exécution directe sur le cluster Hadoop (`yarn jar`)

`Main-Class: ple.Main` est déjà déclaré dans le manifeste de `target/ple-projet.jar` (il ne faut donc pas répéter `ple.Main` après le jar avec `yarn jar`) :

```bash
ssh -o ForwardX11=no <TON_LOGIN>@lsd
kinit

# Exécution sur le master dataset déjà présent sur HDFS
yarn jar ~/projetPLE/ple-projet.jar \
  -Dple.archetype.sizes=1 \
  -Dple.compress.intermediate=true \
  all \
  hdfs:///user/auber/data_ple/clash_royale/raw_data.json \
  hdfs:///user/<TON_LOGIN>/projetPLE/out_full_k1

# Récupération du fichier de statistiques fusionné
hdfs dfs -getmerge /user/<TON_LOGIN>/projetPLE/out_full_k1/stats stats_full_k1.csv
```

### Test local sur LSD (petit échantillon)

```bash
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  -Dmapreduce.framework.name=local \
  -Dmapreduce.cluster.local.dir=/home/<TON_LOGIN>/projetPLE/localdir \
  all file:///home/<TON_LOGIN>/projetPLE/sample_raw.jsonl file:///home/<TON_LOGIN>/projetPLE/out
```

### Benchmarks et analyse statistique locale

```bash
# Extraction des tableaux et graphiques de benchmark depuis les logs Hadoop
python3 python/parse_benchmark.py logs_lsd \
  --markdown data/generated/benchmark.md \
  --csv data/generated/benchmark.csv \
  --plot data/generated/benchmark_k1.png

# Analyse statistique (SVG sans dépendance, ou PNG avec Matplotlib)
python3 -m pip install -r requirements.txt
python3 python/analyse.py --chi2 --details data/generated/stats_full_k1.csv data/generated/resultat_full_k1.png
```

Le format SVG fonctionne sans dépendance supplémentaire. Le format PNG utilise Matplotlib
et montre les valeurs attendues en abscisse, les valeurs observées en ordonnée, la droite
de régression linéaire ainsi que la diagonale d’égalité.

Le job `clean` attend quatre arguments : `clean <rawInput> <temporaryLines> <temporaryGames> <output>`.

Le master dataset est disponible directement sur HDFS dans `/user/auber/data_ple/clash_royale/raw_data.json`
(`20,12 Gio` sur HDFS, 37 804 227 lignes brutes), avec les échantillons `100K`, `200K`, `500K`, `1M` et `10M`.
Chaque ligne contient `date`, `round`, `winner` (index 0/1 du joueur gagnant) et `players[2]` avec `utag`, `ctag`
et `deck` (16 hexadécimales, soit 8 cartes). `best_deck.json` est un fichier agrégé de 11 Mo, pas le master dataset.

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
| `ple.reducer.bytes` | `268435456` | octets d'entrée visés par reducer (256 Mo) |
| `ple.reducers.max` | `200` | plafond du nombre de reducers auto |
| `ple.compress.intermediate` | `false` | compresse (gzip) les sorties intermédiaires de nettoyage |

Le nombre de reducers est calculé automatiquement à partir de la taille d'entrée :
`reducers = min(ple.reducers.max, ceil(octets / ple.reducer.bytes))`. Sur le master
dataset (~20 Gio), cela produit ~84 reducers au lieu d'un seul, exploitant les 70 nœuds
du cluster LSD. Les jobs `nodes` et `edges` du graphe sont soumis en parallèle.

Exemple avec tous les archétypes (très coûteux sur le master dataset) :

```bash
yarn jar ~/projetPLE/ple-projet.jar -Dple.archetype.sizes=1-8 all ple-input.jsonl ple-output
```
