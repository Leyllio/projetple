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
- `my_run_pipeline.sh` — script générique d'exécution sur LSD
- `data/sample.jsonl` — petit jeu synthétique générique pour les tests unitaires
- `data/sample_raw.jsonl` — extrait au format réel de `raw_data.json`
- `report/rapport.md`, `slides/PLE_oral_matchmaking.pptx`, `slides/PLE_oral_matchmaking.pdf` — livrables écrits

## Construction

```bash
mvn test package
```

Le jar produit est `target/ple-projet.jar`.

## Exécution sur LSD

### Pipeline via le script générique (`./my_run_pipeline.sh`)

```bash
# 1. En local : construction du jar et transfert avec le script sur LSD
mvn test package
ssh -o ForwardX11=no <TON_LOGIN>@lsd "mkdir -p ~/projetPLE/logs"
scp target/ple-projet.jar my_run_pipeline.sh <TON_LOGIN>@lsd:~/projetPLE/
ssh -o ForwardX11=no <TON_LOGIN>@lsd "chmod +x ~/projetPLE/my_run_pipeline.sh"

# 2. Sur LSD : exécution sur la taille souhaitée (100K, 200K, 500K, 1M, 10M, full) et taille k
ssh -o ForwardX11=no <TON_LOGIN>@lsd
kinit
cd ~/projetPLE
./my_run_pipeline.sh 100K 1
./my_run_pipeline.sh full 1
./my_run_pipeline.sh 100K 2
./my_run_pipeline.sh full 8
```

`./my_run_pipeline.sh [taille] [archetype_sizes]` vérifie le jar et l'entrée HDFS, lance le
pipeline MapReduce, contrôle les sorties HDFS puis fusionne les statistiques dans
`~/projetPLE/stats_<taille>_k<k>.csv` (le journal est écrit dans `~/projetPLE/logs/`).
Les variables d'environnement `HDFS_USER`, `WORK_DIR`, `JAR_PATH`, `COMPRESS_INTERMEDIATE`
et `CLEAN_OUTPUT` permettent d'adapter l'exécution sans modifier le script
(`./my_run_pipeline.sh --help`).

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

Tous les archétypes (`ple.archetype.sizes=1-8`) peuvent être passés en second argument de
`./my_run_pipeline.sh` (très coûteux sur le master dataset).
