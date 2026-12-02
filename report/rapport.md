# Projet PLE 2025-2026 — Analyse des match-ups Clash Royale

## 1. Objectif

Le sujet demande de vérifier si le choix de l'adversaire en matchmaking est aléatoire, donc uniforme compte tenu des fréquences d'utilisation des decks. Pour chaque couple d'archétypes `(u,v)`, on compare le nombre de rencontres observé au nombre attendu sous l'hypothèse d'indépendance :

\[
\mathbb{E}[N_{u,v}] = \frac{N(u) \times N(v)}{N_{\text{all}}}
\]

où `N(u)` est le nombre d'apparitions de l'archétype `u`, `N(v)` celui de `v`, et `N_all` le nombre total d'apparitions d'archétypes. Un écart systématique entre observé et prévu indique un biais de matchmaking.

L'analyse porte d'abord sur les cartes individuelles (`ple.archetype.sizes=1`), puis peut être étendue à tous les sous-decks de taille 1 à 8 (`ple.archetype.sizes=1-8`, soit 255 archétypes par deck de 8 cartes).

## 2. Données

Le master dataset est `raw_data.json`, disponible dans HDFS sur LSD sous `/user/auber/data_ple/clash_royale/` (21,5 Go, environ 35 millions de parties), avec des échantillons `100K`, `200K`, `500K`, `1M` et `10M`. Chaque ligne est un objet JSON avec notamment :

- `date` : date ISO-8601 de la partie ;
- `game`, `mode`, `round`, `type` ;
- `winner` : index `0` ou `1` du joueur gagnant dans le tableau `players` ;
- `players[0]`, `players[1]` : `utag`, `ctag`, `exp`, `deck` (16 caractères hexadécimaux = 8 cartes codées sur 2 hex), `evo`, `tower`, etc.

Exemple : `deck = "00010512213c5b5c"` correspond aux cartes `00,01,05,12,21,3c,5b,5c`. Le fichier `/home/auber/best_deck.json` (11 Mo) est un agrégat de meilleurs decks et n'est pas le dataset master.

Le parseur (`JsonGameParser`) gère aussi un schéma générique à deux tableaux de huit cartes, ce qui a permis les tests unitaires avant la découverte du schéma réel.

## 3. Préprocessing MapReduce

`CleaningJob` enchaîne trois jobs :

1. **Normalisation et dédup exacte** (`NormalizeMapper` + combiner + `UniqueLineReducer`) :
   - extraction JSON tolérante (champs imbriqués ou plats) ;
   - tri canonique des cartes du deck ;
   - génération des buckets temporels `bucketOne = date // window`, `bucketTwo = (date + tolerance) // window` ;
   - suppression des lignes strictement identiques.
2. **Dédup des parties miroirs** (`GameKeyMapper` + `UniqueGameReducer`) :
   - les joueurs sont triés par `utag` (`playerA < playerB`) et le gagnant est inversé si nécessaire ;
   - clé = `playerA, playerB, round, bucket` ;
   - émission sur `bucketOne` et `bucketTwo` pour rapprocher deux enregistrements séparés de quelques secondes autour d'une frontière de bucket.
3. **Dédup finale** (`SingleGameKeyMapper` + `UniqueGameReducer`) :
   - l'émission sur deux buckets peut produire deux copies d'une même partie ;
   - un dernier passage avec un bucket unique élimine ces copies.

Sur l'échantillon `data/sample_raw.jsonl`, compteurs obtenus : `EXACT_DUPLICATES=1`, `GAME_DUPLICATES=1`, `CLEAN_RECORDS=2`.

## 4. Construction du graphe

`GraphJob` produit deux jeux de données :

- **Nœuds** : clé = archétype, valeur = `count`, `winU`, `winV`. Pour la taille 1, un nœud est une carte.
- **Arêtes** : clé = `u;v` avec `u < v` (arête non orientée), valeur = `count`, `winU` (victoires de `u`), `winV` (victoires de `v`). La symétrie `deckA vs deckB` / `deckB vs deckA` est ainsi fusionnée.

Les archétypes sont générés par masques de bits sur les 8 cartes (`Archetypes`), puis triés de façon déterministe. L'option `ple.archetype.hex=true` formate les cartes en quatre hexadécimales (`0001`) pour correspondre aux exemples du sujet.

Sur l'échantillon : 24 nœuds et 123 arêtes.

## 5. Statistiques observé / prévu

`StatsJob` :

1. calcule `N_all` en sommant les counts des nœuds et écrit un cache `nodes.tsv` dans HDFS ;
2. charge ce cache dans chaque mapper via DistributedCache ;
3. pour chaque arête `u;v`, calcule `prevision = countU * countV / N_all` ;
4. écrit `u;v;count;winU;winV;countU;countV;prevision`.

Le cache est chargé depuis tous les fichiers du DistributedCache (et non plus seulement par correspondance de nom), ce qui corrige le problème initial de 0 ligne produite malgré 123 arêtes en entrée.

## 6. Analyse locale

`python/analyse.py` lit le fichier `;`-séparé, régression linéaire de l'observé sur le prévu, calcule `R²`, la pente, l'ordonnée à l'origine, la moyenne des prévisions et les cinq plus grands outliers. Il produit un SVG sans dépendance externe ; un PNG est produit si matplotlib est disponible.

Résultats sur l'échantillon (non représentatif, 123 points) :

- pente = `2.126528`
- ordonnée = `0.880780`
- `R² = 0.291313`
- prévision moyenne = `0.075`
- outliers principaux : `00;5b`, `21;5b`, `3c;5b`, `5b;5c` (prévu `0.188`, observé `2.000`), `12;5b` (prévu `0.281`, observé `2.000`).

Ces valeurs servent uniquement à valider la chaîne de traitement. L'interprétation statistique doit être faite sur le master dataset.

## 6 bis. Résultats réels sur l’échantillon 1M

Le pipeline complet a été exécuté sur LSD le 2 décembre 2026 avec `ple.archetype.sizes=1` sur
`raw_data_1M.json`. Le fichier [stats_1M.csv](../data/generated/stats_1M.csv) contient 7 381
couples observés. Les compteurs principaux sont :

- `RAW_LINES = 1 000 000`
- `INVALID_RECORD = 6 919`
- `EXACT_DUPLICATES = 7 410`
- `CLEAN_RECORDS = 984 624` sur le job final
- `GAME_DUPLICATES = 589 299` sur le job final
- `NODE_EMISSIONS = 15 753 984`
- `EDGE_EMISSIONS = 63 015 936`
- `STATS_ROWS = 7 381`
- `MISSING_NODE = 0`
- `LOADED_NODES = 121`

L’analyse locale donne :

- pente = `7.693081`
- ordonnée = `217.950448`
- `R² = 0.973548`
- prévision moyenne = `1081.444`
- χ² = `384114611.0157`
- degrés de liberté = `7379`
- χ²/ddl = `52055.1038`

Le nuage de points ci-dessous a été généré avec Matplotlib : l’axe horizontal représente
les rencontres attendues et l’axe vertical les rencontres observées. La droite rouge est
la régression linéaire ; la diagonale grise représente l’égalité observé-attendu.

![Nuage de points des rencontres observées et attendues, avec régression linéaire](../data/generated/resultat_1M.png)

Ces résultats rejettent fortement l’hypothèse d’uniformité. Les plus grands écarts absolus sont
observés sur les auto-matchs `69;69`, `5b;5b`, `65;65`, `0a;0a` et `5a;5a`. La conclusion
reste limitée à l’échantillon 1M : elle doit être confirmée sur les benchmarks plus grands et
sur le master dataset.

## 7. Commandes

Construction :

```bash
mvn test package
```

Exécution sur le cluster :

```bash
hadoop fs -put -f target/ple-projet.jar .
hadoop fs -put -f data/sample_raw.jsonl ple-input.jsonl
hadoop jar ple-projet.jar ple.Main all ple-input.jsonl ple-output
hadoop fs -getmerge ple-output/stats stats.csv
python3 python/analyse.py stats.csv resultat.svg
```

Test local sur LSD (format du jar en Java 8, bibliothèques natives Hadoop requises) :

```bash
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  -Dmapreduce.framework.name=local \
  -Dmapreduce.cluster.local.dir=/home/mpetry/projetPLE/localdir \
  all file:///home/mpetry/projetPLE/sample_raw.jsonl file:///home/mpetry/projetPLE/out
```

## 8. Limites et perspectives

- La dédup repose sur un bucket temporel et peut manquer deux enregistrements séparés de quelques secondes à cheval sur une frontière de minute ; le mécanisme à deux buckets réduit ce risque.
- Sans table de correspondance des identifiants de cartes, les archétypes restent des codes hexadécimaux.
- Le passage à toutes les tailles d'archétypes multiplie fortement le nombre de nœuds/arêtes (255 archétypes par deck), à réserver à un échantillon ou à un cluster dimensionné.
- Pour conclure sur l'uniformité, il faudra compléter la régression par un test statistique (par exemple χ² sur les résidus) sur le dataset complet.
