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
   - le résultat final est une ligne JSON normalisée par partie, tandis que les fichiers
     intermédiaires restent en TSV interne pour le shuffle et la déduplication.

Le format nettoyé final respecte ainsi le contrat JSON de la partie I. Les champs émis sont
`playerA`, `playerB`, `deckA`, `deckB`, `round`, `time`, `winner`, `bucketOne` et `bucketTwo`.
Le job graphe lit ces objets JSON directement.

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

`python/analyse.py` lit le fichier `;`-séparé, effectue la régression linéaire de l'observé sur le prévu et calcule `R²`, la pente, l'ordonnée à l'origine, la moyenne des prévisions et les cinq plus grands outliers. Il produit un SVG sans dépendance externe ou un PNG Matplotlib si `requirements.txt` est installé.

Résultats sur l'échantillon (non représentatif, 123 points) :

- pente = `2.126528`
- ordonnée = `0.880780`
- `R² = 0.291313`
- prévision moyenne = `0.075`
- outliers principaux : `00;5b`, `21;5b`, `3c;5b`, `5b;5c` (prévu `0.188`, observé `2.000`), `12;5b` (prévu `0.281`, observé `2.000`).

Ces valeurs servent uniquement à valider la chaîne de traitement. L'interprétation statistique doit être faite sur le master dataset.

## 6 bis. Analyse statistique par taille

Tous les jeux ont été recalculés après passage à la sortie nettoyée JSON, avec
`ple.archetype.sizes=1`. Les fichiers `stats_<taille>_json.csv` correspondants sont dans
`data/generated/`.

| Jeu | Paires | Pente | Ordonnée | R² | χ²/ddl |
|---|---:|---:|---:|---:|---:|
| 100K | 7 375 | 7,647053 | 26,224214 | 0,971616 | 5 197,2573 |
| 200K | 7 375 | 7,647053 | 26,224214 | 0,971616 | 5 197,2573 |
| 500K | 7 381 | 7,689302 | 110,840210 | 0,972993 | 26 024,5581 |
| 1M | 7 381 | 7,693081 | 217,950448 | 0,973548 | 52 055,1038 |
| 10M | 7 381 | 7,724535 | 1 877,675121 | 0,973878 | 524 357,0102 |
| Master | 7 381 | 7,689723 | 8 279,296479 | 0,972713 | 1 992 564,1057 |

Le 100K et le 200K produisent exactement les mêmes sorties statistiques; le run 200K compte
100 262 doublons exacts. Cela indique un fort recouvrement entre ces deux fichiers d'échantillon.

### Détails du run 1M

Le pipeline complet a été exécuté sur LSD le 2 décembre 2026 avec `ple.archetype.sizes=1` sur
`raw_data_1M.json`. Le fichier [stats_1M_json.csv](../data/generated/stats_1M_json.csv) contient
7 381 couples observés. Les compteurs principaux sont :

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

### Master dataset

Le fichier source comportait 37 804 227 lignes. Après nettoyage, 37 567 098 parties restent;
le graphe de cartes a 7 381 lignes statistiques. La régression donne une pente de `7.689723`,
une ordonnée à l'origine de `8279.296479` et `R² = 0.972713`.

![Nuage de points observé/prévu sur le master dataset](../data/generated/resultat_full.png)

La pente nettement supérieure à 1 et les grands écarts observés, notamment sur les auto-matchs
`69;69`, `5b;5b`, `65;65`, `0a;0a` et `5a;5a`, suggèrent que le modèle d'indépendance simple
ne décrit pas bien ces échantillons. Le ratio χ²/ddl est uniquement descriptif ici : aucun
calcul de p-value ni contrôle complet des hypothèses n'est réalisé. La conclusion est donc
exploratoire; un test adapté aux comptes, tenant compte des hypothèses et des dépendances,
reste nécessaire pour conclure formellement.

## 6 ter. Benchmarks multi-tailles

Le temps mur couvre le pipeline complet (trois jobs de nettoyage, deux jobs du graphe et le job
de statistiques). Les octets lus/écrits sont la somme des compteurs Hadoop `Bytes Read` et
`Bytes Written` de ces jobs; les émissions sont les records produits par les mappers.

| Jeu | Lignes brutes | Parties propres | Temps (s) | Octets lus (GB) | Octets écrits (GB) | Émissions arêtes (M) |
|---|---:|---:|---:|---:|---:|---:|
| 100K | 100 000 | 98 174 | 151 | 0,127 | 0,050 | 6,283 |
| 200K | 200 000 | 98 174 | 155 | 0,182 | 0,050 | 6,283 |
| 500K | 500 000 | 492 031 | 232 | 0,641 | 0,251 | 31,490 |
| 1M | 1 000 000 | 984 624 | 265 | 1,283 | 0,502 | 63,016 |
| 10M | 10 000 000 | 9 897 667 | 357 | 12,882 | 5,041 | 633,451 |
| Master | 37 804 227 | 37 567 098 | 458 | 48,732 | 19,130 | 2 404,294 |

Les compteurs par job — temps soumission→fin, Map/Reduce input/output records et octets lus/écrits —
sont détaillés dans [benchmark_size1_jobs.csv](../data/generated/benchmark_size1_jobs.csv);
le résumé complet est dans [benchmark_size1_summary.csv](../data/generated/benchmark_size1_summary.csv).
Les jobs nœuds et arêtes sont soumis en parallèle; leurs durées peuvent se recouvrir, le temps mur
n'est donc pas la somme de toutes les durées par job.

## 7. Commandes

Construction :

```bash
mvn test package
```

Exécution sur le cluster :

```bash
hadoop fs -put -f target/ple-projet.jar .
hadoop fs -put -f data/sample_raw.jsonl ple-input.jsonl
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  all ple-input.jsonl ple-output
hadoop fs -getmerge ple-output/stats stats.csv
python3 python/analyse.py stats.csv resultat.svg
python3 -m pip install -r requirements.txt
python3 python/analyse.py stats.csv resultat.png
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
- Pour conclure sur l'uniformité, il faudra compléter l'analyse exploratoire par un test
  statistique adapté aux comptes, avec p-value et vérification des hypothèses et dépendances,
  sur le dataset complet.

## 9. Analyse théorique des performances

Soit `N` le nombre de parties valides, `L` la taille moyenne d'une ligne JSON et `a` le
nombre d'archétypes produits par deck. Le parseur lit chaque caractère une fois (`O(L)`);
le tri d'un deck porte sur huit cartes et a donc un coût borné par `O(8 log 8)`.

### Nettoyage

La normalisation traite `N` lignes. Le shuffle/regroupement de la première étape est
asymptotiquement `O(N log N)` pour le tri des clés MapReduce et écrit jusqu'à `N` records
avant l'effet du combiner. La déduplication des parties miroirs émet au plus deux clés par
partie afin de rapprocher les timestamps autour d'une frontière de bucket (`≤ 2N` records).
La troisième étape regroupe ces copies et produit au plus `N` parties propres. Ces trois
étapes impliquent des lectures, écritures intermédiaires et shuffles HDFS; leur coût réel
dépend des doublons, des invalides, de la taille des lignes, du nombre de reducers et du
débit disponible du cluster.

### Nœuds et arêtes

Pour chaque partie, le job nœuds émet `2a` occurrences. Le job arêtes calcule le produit
cartésien des archétypes des deux decks et émet `a²` occurrences avant agrégation. Avec
les cartes seules (`a=8`), cela représente 16 émissions de nœuds et jusqu'à 64 émissions
d'arêtes par partie. Avec les 255 sous-decks de tailles 1 à 8 (`a=255`), cela monte à 510
émissions de nœuds et 65 025 émissions d'arêtes par partie, soit environ 1 016 fois le
volume brut d'émissions d'arêtes du mode cartes seules. C'est pourquoi l'analyse complète
1–8 sur 100K est un benchmark coûteux; ses temps et compteurs doivent être rapportés,
pas extrapolés à partir du mode taille 1.

Les combiner réduisent les valeurs répétées localement avant le shuffle, mais chaque
émission de mapper entraîne tout de même du travail CPU et des données temporaires.
Les reducers agrègent ensuite les clés identiques et écrivent les nœuds/arêtes distincts.
Les jobs nœuds et arêtes sont soumis en parallèle : cela peut réduire le temps mur si le
cluster dispose de ressources, mais augmente la concurrence et peut ralentir chaque job.

### Statistiques, reducers et compression

Le job de statistiques fusionne les nœuds en un cache de taille `O(V)`, où `V` est le
nombre d'archétypes, puis chaque mapper charge ce cache en mémoire. Le traitement des
arêtes est `O(E)` pour `E` lignes, avec une recherche moyenne `O(1)` par endpoint et sans
shuffle de reducers. La mémoire du mapper croît avec `V`.

Le nombre de reducers des jobs concernés est estimé par
`max(1, min(ple.reducers.max, ceil(input_bytes / ple.reducer.bytes)))`; par défaut la cible
est 256 MiB par reducer et le plafond 200. Un nombre plus élevé augmente le parallélisme,
mais aussi les tâches, la gestion de fichiers et la concurrence sur les ressources.
La compression gzip des sorties intermédiaires de nettoyage peut diminuer les octets écrits
et transférés, au prix d'un coût CPU supplémentaire; elle est désactivée par défaut. Le
benchmark devra comparer les compteurs d'E/S et le temps réel avant de conclure à son intérêt.
