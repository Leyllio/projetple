# Projet PLE 2025-2026 — Analyse des match-ups Clash Royale

### Mathéo Petry, Duc Huy LY 

## 1. Objectif

Le sujet demande de vérifier si le choix de l’adversaire en matchmaking est aléatoire, donc uniforme compte tenu des fréquences d’utilisation des decks. Pour chaque couple d’archétypes `(u, v)`, on compare le nombre de rencontres observé au nombre attendu sous l’hypothèse d’indépendance :

$$
\mathbb{E}[N_{u,v}] = \frac{N(u) \times N(v)}{N_{\text{all}}}
$$

où `N(u)` est le nombre d’apparitions de l’archétype `u`, `N(v)` celui de `v`, et `N_all` le nombre total d’apparitions d’archétypes (formule généralisée ci-dessous en section 5 pour tenir compte de la taille d’archétype $k$ et de la non-orientation des arêtes). Un écart systématique entre observé et prévu indique soit un biais de matchmaking, soit l’influence d’un facteur confondant (arène/trophées, niveau d’expérience, clan, mode de jeu).

L’analyse porte sur trois niveaux de granularité complémentaires : les cartes individuelles (`ple.archetype.sizes=1`) sur l’ensemble des 6 tailles disponibles jusqu’au master dataset complet, les paires de cartes (`ple.archetype.sizes=2`) sur `100K`, et les decks complets (`ple.archetype.sizes=8`) sur `100K` et sur le master dataset complet (`full`).

## 2. Données

Le master dataset est `raw_data.json`, disponible dans HDFS sur LSD sous `/user/auber/data_ple/clash_royale/` (`20,12 Gio` sur HDFS, exactement **37 804 227** lignes brutes), accompagné des échantillons `100K`, `200K`, `500K`, `1M` et `10M`. Chaque ligne est un objet JSON avec notamment :

- `date` : date ISO-8601 de la partie ;
- `game`, `mode`, `round`, `type` ;
- `winner` : index `0` ou `1` du joueur gagnant dans le tableau `players` ;
- `players[0]`, `players[1]` : `utag`, `ctag`, `exp`, `deck` (16 caractères hexadécimaux = 8 cartes codées sur 2 hex), `evo`, `tower`, etc.

Exemple : `deck = "00010512213c5b5c"` correspond aux cartes `00,01,05,12,21,3c,5b,5c`. Le fichier `/home/auber/best_deck.json` (11 Mo) est un agrégat de meilleurs decks et n’est pas le master dataset.

Le parseur (`JsonGameParser`) gère aussi un schéma générique à deux tableaux de huit cartes, ce qui a permis les tests unitaires avant la découverte du schéma réel.

## 3. Préprocessing MapReduce

`CleaningJob` enchaîne trois jobs :

1. **Normalisation et dédup exacte** (`NormalizeMapper` + `LineSumCombiner` + `UniqueLineReducer`) :
   - extraction JSON tolérante (champs imbriqués ou plats) et rejet des lignes invalides ou des decks n’ayant pas exactement 8 cartes (`INVALID_RECORD`) ;
   - tri canonique des cartes du deck ;
   - génération des buckets temporels `bucketOne = date // window`, `bucketTwo = (date + tolerance) // window` (défauts : `window = 5000 ms`, `tolerance = 3000 ms`) ;
   - suppression des lignes strictement identiques (`EXACT_DUPLICATES`).
2. **Dédup des parties miroirs** (`GameKeyMapper` + `UniqueGameReducer`) :
   - les joueurs sont triés par `utag` (`playerA <= playerB`) et le gagnant est inversé si nécessaire ;
   - clé = `playerA, playerB, round, bucket` ;
   - émission sur `bucketOne` et `bucketTwo` (s’ils diffèrent) pour rapprocher deux enregistrements d’une même partie séparés de quelques secondes autour d’une frontière de bucket.
3. **Dédup finale** (`SingleGameKeyMapper` + `UniqueGameReducer`) :
   - l’émission sur deux buckets dans le job 2 produit deux copies pour les parties proches d’une frontière (~60 % des parties) ;
   - un dernier passage avec clé sur `bucketOne` uniquement élimine ces copies (`CLEAN_RECORDS`).

Sur l’échantillon `data/sample_raw.jsonl`, compteurs obtenus : `EXACT_DUPLICATES=1`, `GAME_DUPLICATES=1`, `CLEAN_RECORDS=2`.

## 4. Construction du graphe

`GraphJob` soumet **en parallèle** deux jobs MapReduce lisant les données propres (`clean/`) :

- **Nœuds** (`NodeMapper` + `SumCombiner` + `SumReducer`) : clé = archétype, valeur = `count`, `winU`, `winV`. Pour `k=1`, un nœud est une carte (121 cartes distinctes dans le jeu).
- **Arêtes** (`EdgeMapper` + `SumCombiner` + `SumReducer`) : clé = `u;v` avec `u <= v` (arête non orientée), valeur = `count`, `winU` (victoires de `u`), `winV` (victoires de `v`). La symétrie `deckA vs deckB` / `deckB vs deckA` est ainsi fusionnée.

Les archétypes sont générés par masques de bits sur les 8 cartes triées (`Archetypes`), ce qui permet de sélectionner dynamiquement n’importe quelle combinaison de tailles via `ple.archetype.sizes` (`1`, `2`, `8`, `1-8`, etc.). L’option `ple.archetype.hex=true` formate les cartes numériques sur 4 hexadécimales (`0001`).

Sur l’échantillon `sample_raw.jsonl` : 24 nœuds et 123 arêtes.

## 5. Statistiques observé / prévu

`StatsJob` est un job **map-only** (`setNumReduceTasks(0)`) réalisant une jointure côté Map (*Map-Side Join*) :

1. calcule `N_all` côté driver en sommant les counts des nœuds et écrit un cache `nodes.tsv` dans HDFS ;
2. charge ce cache dans chaque mapper via le DistributedCache dans une `HashMap<String, Long>` (lookup en $O(1)$) ;
3. pour chaque arête `u;v`, calcule la prévision corrigée sous indépendance pour des arêtes non orientées. Avec $m = \sum_{k \in \text{sizes}} \binom{8}{k}$ archétypes émis par deck (`Archetypes.countPerDeck`), le nombre total de decks joués vaut $2G = N_{\text{all}} / m$ :
   - si $u \neq v$ : $\text{prevision}(u,v) = \dfrac{N(u) \times N(v)}{2G} = \dfrac{m \times N(u) \times N(v)}{N_{\text{all}}}$ ;
   - si $u = v$ (auto-match) : $\text{prevision}(u,u) = \dfrac{N(u)^2}{4G} = \dfrac{m \times N(u)^2}{2 N_{\text{all}}}$ ;
4. écrit `u;v;count;winU;winV;countU;countV;prevision`.

Le cache est chargé depuis tous les fichiers du DistributedCache (et non plus seulement par correspondance de nom), garantissant `MISSING_NODE = 0` sur l’ensemble des runs.

## 6. Analyse théorique des performances attendues

Notons $N$ le nombre de lignes JSON brutes, $G \le N$ le nombre de parties propres, $m = \sum_{k \in \text{sizes}} \binom{8}{k}$ le nombre d’archétypes extraits d’un deck de 8 cartes, et $V \le \binom{121}{k}$ le nombre d’archétypes distincts rencontrés dans le dataset. Le nombre maximal d’arêtes non orientées (auto-matchs inclus) vaut $E_{\max} = \frac{V(V+1)}{2}$.

### Complexité des 6 jobs MapReduce

| Phase / Job | Entrée Map | Émissions Map | Effet du Combiner | Entrée Reduce / Shuffle | Sortie finale |
|---|---|---|---|---|---|
| `clean-normalize` | $N$ lignes JSON | $\le N$ lignes | Déduplique les doublons exacts locaux | $\approx G$ lignes | $\approx G$ lignes |
| `clean-dedup-games` | $\approx G$ lignes | $\approx 1{,}6\,G$ *(double bucket)* | Aucun | $\approx 1{,}6\,G$ lignes | $\approx 1{,}6\,G$ lignes |
| `clean-final-dedup` | $\approx 1{,}6\,G$ lignes | $\approx 1{,}6\,G$ lignes | Aucun | $\approx 1{,}6\,G$ lignes | $G$ parties propres |
| `graph-nodes` | $G$ parties | $2 m G$ | Réduit à $\le V$ clés / mapper | $\le M \cdot V$ | $V$ nœuds |
| `graph-edges` | $G$ parties | $m^2 G$ | Réduit à $\le E$ clés / mapper | $\le M \cdot E$ | $E \le \min(m^2 G, E_{\max})$ |
| `stats` *(map-only)* | $E$ arêtes | $E$ lignes | Sans objet (`0` reducer) | **0** *(pas de shuffle)* | $E$ lignes |

### Explosion combinatoire selon la taille d’archétype $k$

Le coût de la phase `GraphJob` dépend quadratiquement de $m = \binom{8}{k}$ :

| `ple.archetype.sizes` | Archétypes / deck ($m$) | Nœuds / partie ($2m$) | Arêtes / partie ($m^2$) | Nœuds max ($V_{\max}$) | Arêtes distinctes max ($E_{\max}$) | Goulot principal |
|---|---:|---:|---:|---:|---:|---|
| `1` *(cartes seules)* | 8 | 16 | 64 | 121 | 7 381 | Nettoyage (I/O + shuffle) |
| `2` *(paires)* | 28 | 56 | 784 | 7 260 | 26 357 430 | Shuffle et sortie `graph-edges` |
| `3` *(triplets)* | 56 | 112 | 3 136 | 287 980 | $4{,}15 \times 10^{10}$ | Explosion des arêtes |
| `4` *(demi-decks)* | 70 | 140 | 4 900 | $8{,}5 \times 10^6$ | $3{,}6 \times 10^{13}$ | Explosion des arêtes + RAM `nodes` |
| `8` *(decks complets)* | 1 | 2 | 1 | $\le 2G$ *(observés)* | $\le G$ *(observées)* | RAM du DistributedCache (`nodes.tsv`) |
| `1-8` *(tous)* | $2^8 - 1 = 255$ | 510 | 65 025 | $\sim 10^{12}$ | $\sim 2{,}3 \times 10^{12}$ émises sur 35M | Impraticable sans filtrage |

### Optimisations intégrées et compromis attendus

1. **Rôle décisif du `SumCombiner`** : en `k=1`, malgré $64G$ émissions dans `graph-edges` ($2{,}4$ milliards sur le master dataset), chaque mapper agrège localement en au plus $7\,381$ clés. Le trafic réseau de shuffle est donc théoriquement réduit de plusieurs ordres de grandeur. En `k=2`, la cardinalité $E_{\max} \approx 26{,}3\text{ M}$ dépasse la capacité du buffer mémoire d’un mapper (spills multiples), ce qui réduit l’efficacité du combiner et augmente fortement le shuffle.
2. **Parallélisme** :
   - `JobUtil.configureReducers` dimensionne automatiquement les reducers selon la taille d’entrée (`ceil(octets / 256 Mio)`, plafonné à 200), exploitant le cluster LSD au lieu d’un reducer unique.
   - `graph-nodes` et `graph-edges` sont soumis en parallèle (`submit()` puis `waitForCompletion()`), masquant le temps de `graph-nodes` derrière celui de `graph-edges`.
3. **Jointure côté Map dans `StatsJob`** : avec `0` reducer, le coût de `StatsJob` est négligeable tant que `nodes.tsv` tient en mémoire (`121` entrées en `k=1`, `7 222` en `k=2`). Pour des tailles à forte cardinalité (`k=4..8` sur 35M), un Reduce-Side Join ou un filtrage des archétypes rares deviendrait nécessaire.

## 7. Benchmarks multi-tailles et entrées/sorties Map/Reduce

L’ensemble des 6 jeux de données disponibles sur HDFS (`100K`, `200K`, `500K`, `1M`, `10M`, `full`) a été exécuté sur le cluster LSD avec `k=1`, complété par `100K` avec `k=2` et par `100K` et `full` avec `k=8` (decks complets) pour mesurer expérimentalement l’effet de la taille d’archétype. Les métriques ci-dessous ont été extraites automatiquement des logs Hadoop via [parse_benchmark.py](../python/parse_benchmark.py) ([benchmark.md](../data/generated/benchmark.md), [benchmark.csv](../data/generated/benchmark.csv)).

### Synthèse multi-tailles (`k=1`, `k=2` et `k=8`)

| Dataset | `k` | Lignes brutes | Parties propres | Durée totale (s) | CPU cumulé (s) | HDFS lu | HDFS écrit | Shuffle total | `STATS_ROWS` | `MISSING_NODE` |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `100K` | `1` | 100 000 | 98 174 | 149 | 69.1 | 102.43 Mo | 38.89 Mo | 56.28 Mo | 7 375 | 0 |
| `100K` | `2` | 100 000 | 98 174 | 385 | 412.3 | 268.27 Mo | 503.21 Mo | 399.20 Mo | 9 462 992 | 0 |
| `100K` | `8` | 100 000 | 98 174 | 148 | 66.0 | 108.33 Mo | 50.22 Mo | 65.15 Mo | 86 883 | 0 |
| `200K` | `1` | 200 000 | 98 174 | 157 | 76.7 | 155.53 Mo | 38.89 Mo | 56.28 Mo | 7 375 | 0 |
| `500K` | `1` | 500 000 | 492 031 | 211 | 215.8 | 519.62 Mo | 193.49 Mo | 281.29 Mo | 7 381 | 0 |
| `1M` | `1` | 1 000 000 | 984 624 | 296 | 395.4 | 1.02 Go | 386.71 Mo | 562.70 Mo | 7 381 | 0 |
| `10M` | `1` | 10 000 000 | 9 897 611 | 520 | 3 996.8 | 8.24 Go | 1.84 Go | 5.52 Go | 7 381 | 0 |
| `full` | `1` | 37 804 227 | 37 567 151 | 604 | 14 965.7 | 31.34 Go | 7.21 Go | 20.94 Go | 7 381 | 0 |
| `full` | `8` | 37 804 227 | 37 567 151 | 650 | 13 557.4 | 38.03 Go | 11.11 Go | 24.62 Go | 31 182 348 | 0 |

![Benchmarks MapReduce — temps d’exécution par phase et volumes E/S cumulés](../data/graphiques/benchmark_k1.png)

### Détail des 6 jobs sur le master dataset (`full`, comparaison `k=1` vs `k=8`)

**`full` (`k=1`, 37,8 M lignes)** :

| Job | Durée (s) | Maps | Reduces | HDFS lu | HDFS écrit | Map in | Map out | Combine in → out | Reduce out | Shuffle |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `clean-normalize` | 82 | 161 | 81 | 20.12 Go | 1.31 Go | 37 804 227 | 37 659 151 | 37 659 151 → 37 587 699 | 37 587 698 | 4.21 Go |
| `clean-dedup-games` | 119 | 81 | 6 | 1.31 Go | 1.91 Go | 37 587 698 | 60 072 149 | — | 60 040 180 | 8.37 Go |
| `clean-final-dedup` | 175 | 6 | 8 | 1.91 Go | 4.00 Go | 60 040 180 | 60 040 180 | — | 37 567 151 | 8.36 Go |
| `graph-nodes` | 58 | 32 | 16 | 4.00 Go | 2.46 Ko | 37 567 151 | 601 074 416 | 601 074 416 → 3 872 | 121 | 112.66 Ko |
| `graph-edges` | 198 | 32 | 16 | 4.00 Go | 184.02 Ko | 37 567 151 | 2 404 297 664 | 2 405 006 204 → 944 732 | 7 381 | 7.21 Mo |
| `stats` | 17 | 16 | 0 | 206.90 Ko | 377.33 Ko | 7 381 | 7 381 | — | 0 | 0 o |

**`full` (`k=8`, decks complets, 37,8 M lignes)** :

| Job | Durée (s) | Maps | Reduces | HDFS lu | HDFS écrit | Map in | Map out | Combine in → out | Reduce out | Shuffle |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `clean-normalize` | 80 | 161 | 81 | 20.12 Go | 1.31 Go | 37 804 227 | 37 659 151 | 37 659 151 → 37 587 699 | 37 587 698 | 4.21 Go |
| `clean-dedup-games` | 129 | 81 | 6 | 1.31 Go | 1.91 Go | 37 587 698 | 60 072 149 | — | 60 040 180 | 8.37 Go |
| `clean-final-dedup` | 177 | 6 | 8 | 1.91 Go | 4.00 Go | 60 040 180 | 60 040 180 | — | 37 567 151 | 8.36 Go |
| `graph-nodes` | 48 | 32 | 16 | 4.00 Go | 378.31 Mo | 37 567 151 | 75 134 302 | 75 134 302 → 27 536 588 | 13 190 816 | 1.28 Go |
| `graph-edges` | 57 | 32 | 16 | 4.00 Go | 1.57 Go | 37 567 151 | 37 567 151 | 37 567 151 → 34 885 106 | 31 182 348 | 2.40 Go |
| `stats` | 148 | 16 | 0 | 6.69 Go | 1.96 Go | 31 182 348 | 31 182 348 | — | 0 | 0 o |

### Analyse des performances mesurées

1. **Passage à l’échelle sous-linéaire sur le cluster** : entre `100K` et `full`, le volume d’entrée est multiplié par **378×** (`100 000` $\rightarrow$ `37 804 227` lignes), tandis que la durée wall-clock n’est multipliée que par **4,05×** (`149 s` $\rightarrow$ `604 s`, soit ~10 minutes pour l’ensemble du master dataset). Sur `full`, le cluster délivre `14 965,7 s` de temps CPU en `604 s` réels, soit un **facteur de parallélisme effectif de ~24,8×** (alors que sur `100K` l’overhead d’ordonnancement YARN domine : `69,1 s` CPU pour `149 s` réels).
2. **Efficacité massive du `SumCombiner`** : sur `full`, `graph-nodes` compresse `601 074 416` enregistrements en `3 872` (**facteur ~155 000×**, shuffle de `112,66 Ko`) et `graph-edges` compresse `2 405 006 204` enregistrements en `944 732` (**facteur ~2 545×**, shuffle réduit à seulement `7,21 Mo`). De plus, `graph-nodes` (`58 s`) s’exécute intégralement en parallèle de `graph-edges` (`198 s`).
3. **Coût dominant de la phase de nettoyage** : l’enchaînement des trois jobs de `CleaningJob` représente ~62 % du temps total sur `full` (`376 s / 604 s`) et ~58 % sur `10M` (`300 s / 520 s`), en raison des trois lectures/écritures successives sur HDFS et de la duplication temporaire sur deux buckets temporels (`60 M` d’enregistrements en shuffle sur `full`).
4. **Déplacement du goulot selon $k$ — validation expérimentale (`k=1` vs `k=2` vs `k=8`)** :
   - **`100K k=1` vs `100K k=2`** : sur les mêmes `98 174` parties propres, passer à `k=2` multiplie les nœuds par **60×** (`121` $\rightarrow$ `7 222`), les arêtes par **1 283×** (`7 375` $\rightarrow$ `9 462 992`), le shuffle de `graph-edges` par **1 524×** (`230,47 Ko` $\rightarrow$ `342,94 Mo`) et le fichier `stats` par **1 152×** (`265,71 Ko` $\rightarrow$ `298,90 Mo`), faisant passer la durée totale de `149 s` à `385 s`.
   - **`full k=1` vs `full k=8` (decks complets)** : en `k=8`, chaque partie n’émet qu’une seule arête (`37,57 M` au lieu de `2,40 Md`), donc `graph-edges` passe de **`198 s` à `57 s`** (3,5× plus rapide !). En contrepartie, les **`13 190 816` decks complets distincts** (`378 Mo` pour `nodes/`) déplacent le goulot vers **`stats`**, qui passe de **`17 s` à `148 s`** (16 mappers chargeant chacun le cache `nodes.tsv` en RAM, `6,69 Go` lus sur HDFS et **`1,96 Go`** écrits pour les `31 182 348` couples, le tout avec `MISSING_NODE = 0`). Au final, `full k=8` s’exécute en **`650 s`** (~10 min 50 s) — quasiment le même temps que `full k=1` (`604 s`), confirmant exactement l’analyse théorique de la section 6.
5. **Anomalie de données détectée sur `raw_data_200K.json`** : bien que le fichier contienne `200 000` lignes brutes (`106,20 Mo`), la déduplication exacte ramène `clean-normalize` à exactement `98 250` lignes puis `98 174` parties propres — les mêmes compteurs que `raw_data_100K.json` (`raw_data_200K.json` correspond au fichier `100K` dupliqué). Cela confirme empiriquement l’efficacité de la déduplication exacte dans `CleaningJob`.

## 8. Analyse statistique des résultats

`python/analyse.py` lit les fichiers `stats` (`;`-séparés), calcule la régression linéaire de l’observé sur le prévu (`pente`, `ordonnée`, `R²`), le test d’ajustement du $\chi^2$ ($\chi^2 = \sum \frac{(\text{obs} - \text{prev})^2}{\text{prev}}$, $\text{ddl} = n - 2$) et les plus grands outliers, puis génère un graphique SVG ou PNG (Matplotlib).

### Validation sur l’échantillon synthétique (`sample_raw.jsonl`)

Sur les 4 lignes réelles de `data/sample_raw.jsonl` (2 parties propres, 24 nœuds, 123 arêtes), la chaîne produit `points=123`, `pente=2.126528`, `ordonnée=0.880780`, `R²=0.291313` — valeurs non représentatives servant uniquement à valider le pipeline de bout en bout.

### Erreur de normalisation identifiée et correction (retour sur le premier run `1M`)

Lors d’une première exécution sur `raw_data_1M.json` (2 décembre 2026, archive [stats_1M.csv](../data/generated/stats_1M.csv)), `StatsJob` appliquait la formule brute `countU * countV / N_all`. Les indicateurs obtenus semblaient rejeter massivement l’uniformité (`pente = 7.693081`, `R² = 0.973548`, `χ²/ddl = 52 055.10`), avec les 5 plus gros outliers tous situés sur les auto-matchs (`69;69`, `5b;5b`, `65;65`, `0a;0a`, `5a;5a`).

**Cause mathématique.** Pour des archétypes de taille $k$ avec $m = \sum_{k \in \text{sizes}} \binom{8}{k}$ archétypes générés par deck ($m = 8$ pour $k = 1$), on a $N_{\text{all}} = 2G \cdot m$ occurrences pour $2G$ decks joués, et `GraphJob` agrège les arêtes de façon **non orientée** :

- pour $u \neq v$, les deux orientations `u vs v` et `v vs u` sont fusionnées : $\mathbb{E}[N_{\text{obs}}(u,v)] = 2G \cdot \frac{N(u)}{2G} \cdot \frac{N(v)}{2G} = \frac{m \cdot N(u) N(v)}{N_{\text{all}}}$ ;
- pour $u = v$ (auto-match), il n’y a pas de facteur 2 de symétrie : $\mathbb{E}[N_{\text{obs}}(u,u)] = G \cdot \left(\frac{N(u)}{2G}\right)^2 = \frac{m \cdot N(u)^2}{2 N_{\text{all}}}$.

La formule brute introduisait donc un biais multiplicatif purement mathématique de **$\times m$** ($\times 8$ en `k=1`) sur $u \neq v$ et de **$\times m/2$** ($\times 4$ en `k=1`) sur les auto-matchs $u = v$, expliquant à la fois la pente $\approx 8$ et l’écart systématique des auto-matchs.

**Correction et vérification.** Après correction dans `Archetypes.countPerDeck()` et `StatsJob.expectedCount()` (couverte par `StatsJobTest`) et réexécution sur LSD ([stats_1M_k1.csv](../data/generated/stats_1M_k1.csv)), l’effet est immédiat :

| Indicateur (`1M`, `k=1`) | Avant correction (`stats_1M.csv`) | Après correction (`stats_1M_k1.csv`) |
|---|---:|---:|
| Pente | `7.693081` | **`1.003027`** |
| Ordonnée à l’origine | `217.950448` | **`-25.845835`** |
| $R^2$ | `0.973548` | **`0.994187`** |
| Prévision moyenne | `1081.444` | **`8537.588`** |
| $\chi^2$ | `384 114 611.02` | **`260 662.07`** |
| $\chi^2 / \text{ddl}$ (`ddl = 7379`) | `52 055.10` | **`35.32`** |

### Résultats statistiques corrigés sur toutes les tailles (`k=1`, `k=2` et `k=8`)

| Dataset | `k` | Points (`n`) | Pente | Ordonnée | $R^2$ | Prévision moy. | $\chi^2$ | $\chi^2 / \text{ddl}$ |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| `100K` | `1` | 7 375 | `1.002132` | `-1.815` | `0.994301` | `851.95` | `29 831.02` | `4.05` |
| `200K` *(dup. 100K)* | `1` | 7 375 | `1.002132` | `-1.815` | `0.994301` | `851.95` | `29 831.02` | `4.05` |
| `500K` | `1` | 7 381 | `1.002996` | `-12.782` | `0.993588` | `4 266.36` | `141 710.77` | `19.20` |
| `1M` | `1` | 7 381 | `1.003027` | `-25.846` | `0.994187` | `8 537.59` | `260 662.07` | `35.32` |
| `10M` | `1` | 7 381 | `1.002085` | `-178.977` | `0.991593` | `85 821.31` | `4 242 418.92` | `574.93` |
| **`full` (37,8 M)** | **`1`** | **7 381** | **`1.008203`** | **`-2672.173`** | **`0.995241`** | **`325 741.45`** | **`20 312 392.20`** | **`2 752.73`** |
| **`100K`** | **`2`** | **9 462 992** | **`1.016944`** | **`0.243`** | **`0.970453`** | **`7.76`** | **`32 156 326.27`** | **`3.40`** |
| `100K` | `8` | 86 883 | `1.044771` | `0.976` | `0.838223` | `0.15` | `12 361 819.51` | `142.28` |
| **`full` (37,8 M)** | **`8`** | **31 182 348** | **`1.204485`** | **`0.984`** | **`0.864344`** | **`0.18`** | **`3 688 776 084.40`** | **`118.30`** |

### Focus sur le master dataset (`full`, `k=1`)

Sur les **37 567 151 parties propres** ([stats_full_k1.csv](../data/generated/stats_full_k1.csv)), les 7 381 couples de cartes s’alignent remarquablement sur la diagonale d’égalité `observé = attendu` (`pente = 1.008203`, `R² = 0.995241`) :

![Matchmaking Clash Royale — observé vs attendu sur le master dataset (37,8 M lignes, k=1)](../data/graphiques/resultat_full_k1.png)

Les 5 plus grands écarts absolus sur `full` sont :

- `37;40` : prévu `2 719 630,7`, observé `3 200 526` (`+480 895`, **+17,7 %**) ;
- `40;69` : prévu `2 125 296,0`, observé `1 768 817` (`-356 479`, **-16,8 %**) ;
- `69;7d` : prévu `330 479,7`, observé `695 689` (`+365 209`, **+110,5 %**) ;
- `5b;5b` : prévu `4 153 115,6`, observé `4 505 574` (`+352 458`, **+8,5 %**) ;
- `40;40` : prévu `1 557 985,8`, observé `1 873 903` (`+315 917`, **+20,3 %**).

### Focus sur les paires de cartes (`100K`, `k=2`)

L’extension aux sous-decks de 2 cartes sur `100K` produit **9 462 992 couples observés** et confirme la même tendance linéaire (`y = 1.017x + 0.243`, `R² = 0.970`, `χ²/ddl = 3.40`) :

![Matchmaking Clash Royale — observé vs attendu sur 100K avec k=2 (9,46 M couples)](../data/graphiques/resultat_100K_k2.png)

### Focus sur les decks complets (`full`, `k=8`)

Sur les **37 567 151 parties propres**, l’analyse des decks complets ([stats_full_k8_resume.md](../data/generated/stats_full_k8_resume.md)) dénombre **13 190 816 decks distincts** et **31 182 348 paires distinctes observées** :

![Matchmaking Clash Royale — observé vs attendu sur le master dataset avec k=8 (31,18 M paires de decks complets)](../data/graphiques/resultat_full_k8.png)

Deux effets caractéristiques des données creuses (*sparse*) apparaissent nettement en `k=8` :

- **Ordonnée proche de 1 (`0.984`) et prévision moyenne faible (`0.183`)** : ~83 % des parties correspondent à une paire de decks rencontrée une seule fois (`observé >= 1`), tandis que toutes les paires jamais rencontrées (`observé = 0`) ne figurent pas dans `edges/` (**troncature à zéro**).
- **Pente supérieure à 1 (`1.204`, `R² = 0.864`) tirée par les decks « méta »** : 4 des 5 plus grands outliers absolus impliquent le même deck très populaire `0a,1e,3b,45,4d,65,68,6c` (en auto-match : prévu `3 808,7`, observé `7 388`, soit **×1,94** ; contre trois autres decks méta : **×1,7 à ×2,2**). Les decks méta de haut niveau se concentrent dans les mêmes ligues/trophées et s’affrontent donc plus souvent entre eux que ne le prédit une moyenne calculée sur toute la population des joueurs.

### Interprétation statistique

La confrontation des trois granularités (`k=1`, `k=2`, `k=8`) et du test $\chi^2$ met en évidence deux niveaux de lecture complémentaires :

1. **À l’échelle macroscopique, le matchmaking est très proche d’une distribution indépendante des decks** : sur toutes les tailles de `100K` à `37,8 M` en `k=1` (`pente = 1.008`, `R² = 0.995`) comme sur 9,46 M de paires en `k=2` (`pente = 1.017`, `R² = 0.970`), la droite de régression colle presque parfaitement à `observé = attendu`. Même sur les **31,18 M de paires de decks complets (`full k=8`)**, le modèle d’indépendance explique encore **86,4 % de la variance** (`R² = 0.864`), malgré la forte troncature à zéro.
2. **À l’échelle fine, l’hypothèse d’indépendance stricte est rejetée statistiquement ($\chi^2/\text{ddl} > 1$)** : en `k=1`, $\chi^2/\text{ddl}$ croît presque proportionnellement à la taille de l’échantillon (`4.05` sur `100K` $\rightarrow$ `2 752.73` sur `full`), signe d’**écarts relatifs stables et reproductibles** (±10 à ±20 %, et jusqu’à +110 % sur certains couples comme `69;7d`). En `k=8`, cet effet se traduit par une sur-représentation (×1,7 à ×2,2) des confrontations entre decks méta populaires.
3. **Origine probable — facteurs confondants structurels** : comme le souligne le sujet, la comparaison globale mélange tous les joueurs indépendamment de leur **niveau d’expérience / arène / trophées**, du **niveau moyen des cartes**, du **mode de jeu** et de la **règle d’exclusion intra-clan**. Les cartes d’une même arène et les decks méta d’une même ligue se concentrent dans les mêmes tranches de joueurs, ce qui fait mécaniquement se rencontrer ces decks plus souvent entre eux que ne le prédit une moyenne globale — sans qu’il soit nécessaire d’invoquer un biais volontaire du matchmaking sur les decks.

## 9. Conclusion, limites et perspectives

### Conclusion

Le pipeline Hadoop MapReduce conçu traite l’intégralité du master dataset (**37,8 M de lignes brutes**, `20,12 Gio` sur HDFS) en **~10 minutes** sur le cluster LSD (`604 s` en `k=1`, `650 s` en `k=8`, parallélisme effectif `~24,8×`, `MISSING_NODE = 0`), en démontrant l’apport majeur du `SumCombiner` (réduction jusqu’à **2 545×** sur `graph-edges` et **155 000×** sur `graph-nodes` en `k=1`) ainsi que le déplacement du goulot vers `StatsJob` en `k=8` (`13,19 M` de decks complets dans le DistributedCache).

Sur le plan statistique, après correction d’une erreur initiale de normalisation liée au nombre d’archétypes par deck ($m = \binom{8}{k}$) et à la non-orientation des arêtes, nos résultats convergent sur trois granularités : **cartes seules** (`full k=1` : `pente = 1.008`, `R² = 0.995`), **paires de cartes** (`100K k=2` : `pente = 1.017`, `R² = 0.970` sur 9,46 M couples) et **decks complets** (`full k=8` : `pente = 1.204`, `R² = 0.864` sur 31,18 M couples). À l’échelle globale, **la distribution des match-ups suit très fidèlement le modèle d’indépendance** ; les écarts locaux significatifs au test $\chi^2$ et la sur-représentation des confrontations entre decks méta en `k=8` sont cohérents avec des **facteurs confondants structurels** (ligues/arènes, niveaux de cartes, modes de jeu et saisons) plutôt qu’avec un biais systématique du matchmaking.

### Limites et perspectives

- **Déduplication temporelle** : le double bucket temporel réduit fortement les doublons miroirs à cheval sur une frontière de 5 s, mais un décalage supérieur à `tolerance` (3 s) ou un choix arbitraire dans le job 2 peut laisser passer une infime fraction de doublons.
- **Stratification statistique** : filtrer ou stratifier les parties par tranche d’expérience (`exp`), `mode` et période temporelle permettrait d’isoler l’effet des facteurs confondants et de tester l’indépendance *à niveau égal* (en réduisant notamment la sur-représentation des decks méta observée en `full k=8`).
- **Lisibilité et passage à l’échelle sur `StatsJob`** : associer une table de correspondance des identifiants hexadécimaux vers les noms réels de cartes Clash Royale faciliterait l’interprétation métier des outliers ; pour des cardinalités encore plus élevées (ex. `k=3` ou `k=4` sur `full`), il faudrait filtrer les archétypes rares ou remplacer le DistributedCache de `StatsJob` par un Reduce-Side Join.
