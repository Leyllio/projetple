# Projet PLE 2025-2026 — Clash Royale match-ups

Analyse de la distribution des match-ups : nettoyage MapReduce, graphe nœuds/arêtes,
statistiques observé/prévu et analyse locale.

## Arborescence

- `src/main/java/ple/cleaning/CleaningJob.java` — partie I, trois jobs (lignes exactes, parties miroirs, dédup finale)
- `src/main/java/ple/graph/GraphJob.java` — partie II, nœuds et arêtes non orientées
- `src/main/java/ple/stats/StatsJob.java` — partie III, fichier observé/prévu
- `src/main/java/ple/common/JsonGameParser.java` — extraction tolerant du schéma JSON
- `python/analyse.py` — partie IV, nuage de points et régression
- `data/sample.jsonl` — petit jeu synthétique générique pour les tests unitaires
- `data/sample_raw.jsonl` — extrait au format réel de `raw_data.json`
- `report/rapport.md`, `slides/slides.md` — livrables écrits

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
hadoop jar ple-projet.jar ple.Main all ple-input.jsonl ple-output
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
```

Le format SVG fonctionne sans dépendance supplémentaire. Le format PNG utilise Matplotlib
et montre les valeurs attendues en abscisse, les valeurs observées en ordonnée, la droite
de régression linéaire ainsi que la diagonale d’égalité.

Le job `clean` attend quatre arguments : `clean <rawInput> <temporaryLines> <temporaryGames> <output>`.

Le master dataset est `data/raw_data.json` dans `/home/auber/data_12_11_2025.tgz`
(21,5 Go, ~35 M parties). Chaque ligne contient `date`, `round`, `winner` (index 0/1
du joueur gagnant) et `players[2]` avec `utag`, `ctag` et `deck` (16 hexadécimales,
soit 8 cartes). `best_deck.json` est un fichier agrégé de 11 Mo, pas le master dataset.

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
hadoop jar ple-projet.jar ple.Main all -D ple.archetype.sizes=1-8 ple-input.jsonl ple-output
```
