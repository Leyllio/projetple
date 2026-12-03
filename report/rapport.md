# Projet PLE 2025-2026 — Analyse des match-ups Clash Royale

## 1. Objectif

Le sujet demande de vérifier si le choix de l'adversaire en matchmaking est aléatoire, donc uniforme compte tenu des fréquences d'utilisation des decks. Pour chaque couple d'archétypes `(u,v)`, on compare le nombre de rencontres observé au nombre attendu sous l'hypothèse d'indépendance :

\[
\mathbb{E}[N_{u,v}] = \frac{N(u) \times N(v)}{N_{\text{all}}}
\]

où `N(u)` est le nombre d'apparitions de l'archétype `u`, `N(v)` celui de `v`, et `N_all` le nombre total d'apparitions d'archétypes. Un écart systématique entre observé et prévu indique un biais de matchmaking.

L'analyse principale est menée sur le master dataset avec les **decks complets** (`ple.archetype.sizes=8`), puis avec les cartes individuelles (`ple.archetype.sizes=1`) pour les benchmarks multi-tailles. Les sous-decks de taille 1 à 8 (`ple.archetype.sizes=1-8`, soit 255 archétypes par deck) sont étudiés sur le jeu 100K, le master complet étant hors de portée pour 4,15 milliards d'arêtes.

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
   - les cartes de chaque deck sont triées canoniquement ;
   - clé = `deckA, deckB, round, bucket`, avec la paire de decks triée elle aussi ;
   - les tags joueurs ne sont pas utilisés : deux enregistrements A vs B et B vs A du même
     match partagent la même paire de decks, le même round et le même bucket temporel ;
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
| 100K | 7 375 | 7,647041 | 26,226532 | 0,971618 | 5 197,4025 |
| 200K | 7 375 | 7,647041 | 26,226532 | 0,971618 | 5 197,4025 |
| 500K | 7 381 | 7,689280 | 110,852747 | 0,972994 | 26 024,5062 |
| 1M | 7 381 | 7,693069 | 217,953838 | 0,973549 | 52 052,0917 |
| 10M | 7 381 | 7,724537 | 1 877,620915 | 0,973878 | 524 346,1891 |
| Master | 7 381 | 7,689722 | 8 279,166715 | 0,972713 | 1 992 527,0761 |

La ligne master est calculée par `stats-agg` en double précision; les autres proviennent des CSV
par arête, dont les espérances sont arrondies à trois décimales, d'où de légers écarts d'arrondi.

Le 100K et le 200K produisent exactement les mêmes sorties statistiques; le run 200K compte
100 262 doublons exacts et conserve 98 177 parties propres. Cela indique un fort recouvrement
entre ces deux fichiers d'échantillon.

### Détails du run 1M

Le pipeline complet a été exécuté sur LSD le 3 décembre 2026 avec `ple.archetype.sizes=1` sur
`raw_data_1M.json`. Le fichier [stats_1M_json.csv](../data/generated/stats_1M_json.csv) contient
7 381 couples observés. Les compteurs principaux sont :

- `RAW_LINES = 1 000 000`
- `INVALID_RECORD = 6 919`
- `EXACT_DUPLICATES = 7 410`
- `CLEAN_RECORDS = 984 568` sur le job final
- `GAME_DUPLICATES = 589 283` sur le job final
- `NODE_EMISSIONS = 15 753 088`
- `EDGE_EMISSIONS = 63 012 352`
- `STATS_ROWS = 7 381`
- `MISSING_NODE = 0`
- `LOADED_NODES = 242` (121 nœuds distincts chargés par 2 mappers)

L’analyse locale donne :

- pente = `7.693069`
- ordonnée = `217.953838`
- `R² = 0.973549`
- prévision moyenne = `1081.382`
- χ² = `384092384.8160`
- degrés de liberté = `7379`
- χ²/ddl = `52052.0917`

Le nuage de points ci-dessous a été généré avec Matplotlib : l’axe horizontal représente
les rencontres attendues et l’axe vertical les rencontres observées. La droite rouge est
la régression linéaire ; la diagonale grise représente l’égalité observé-attendu.

![Nuage de points des rencontres observées et attendues, avec régression linéaire](../data/generated/resultat_1M.png)

### Master dataset

Le fichier source comportait 37 804 227 lignes. Après nettoyage avec la clé de déduplication
`deckA, deckB, round, bucket`, 37 566 428 parties restent ; le graphe de cartes (taille 1) a
7 381 lignes statistiques. La régression donne une pente de `7.689722`, une ordonnée à
l'origine de `8279.166715` et `R² = 0.972713`. Ces valeurs sont calculées en double précision
par `stats-agg` (espérance non arrondie) ; elles coïncident à mieux que `1e-5` avec l'analyse
du fichier par arête.

![Nuage de points observé/prévu sur le master dataset](../data/generated/resultat_full.png)

La pente nettement supérieure à 1 et les grands écarts observés, notamment sur les auto-matchs
(`5b;5b`, `65;65`, `29;29`, `40;40`, `0a;0a`), suggèrent que le modèle d'indépendance simple ne
décrit pas bien le master. Le ratio χ²/ddl est uniquement descriptif ici : aucun
calcul de p-value ni contrôle complet des hypothèses n'est réalisé. La conclusion est donc
exploratoire ; un test adapté aux comptes, tenant compte des hypothèses et des dépendances,
reste nécessaire pour conclure formellement.

### Master dataset — decks complets (taille 8)

Pour répondre directement à l'objectif du sujet, le master a aussi été analysé avec un
archétype par **deck complet** (`ple.archetype.sizes=8`). Le graphe contient 13 190 816 decks
distincts et 31 182 348 paires de decks observées, pour 37 566 428 parties propres.

| Grandeur | Valeur |
|---|---:|
| Parties propres | 37 566 428 |
| Decks distincts (nœuds) | 13 190 816 |
| Paires de decks observées | 31 182 348 |
| Occurrences totales `N_all` | 75 132 856 |
| Pente | 1,149610 |
| Ordonnée | 0,993149 |
| R² | 0,869603 |
| χ² | 3,6662 × 10¹³ |
| ddl | 31 182 346 |
| χ²/ddl | 1 175 714,85 |
| Espérance moyenne | 0,184049 |
| Espérances nulles | 0 |

![Nuage de points observé/prévu sur le master, decks complets](../data/generated/resultat_full_size8.png)

Le nuage ci-dessus est un échantillon de 31 183 paires (une toutes les 1 000) pour rester
lisible ; les métriques du tableau proviennent du résumé exact `stats-agg` en double précision
(`data/generated/archetype_stats_agg_full_size8.tsv`). Le cache des 13,2 M de nœuds pèse environ
378 Mo ; le job `stats-agg` a nécessité 8 Go de mémoire par mapper et un timeout porté à 3 600 s.

Sur les paires observées, le modèle donne `observé ≈ 1,149610 × attendu + 0,993149` avec
`R² = 0,869603`. L'hypothèse d'uniformité est massivement rejetée : `χ²/ddl ≈ 1,18 × 10⁶`.
Les plus grands écarts absolus concernent notamment le couple
`0a,0e,15,1e,26,4d,5a,65` vs `0a,1e,3b,45,4d,65,68,6c` (7 607 observés pour 6 901,33
attendus) et des couples rares comme
`0a,18,2c,32,3d,4a,5a,69` vs `28,32,35,38,3a,51,69,7d` (737 observés pour 22,60 attendus,
soit ×32,6). Le matchmaking du master n'est donc pas uniforme au sens du modèle d'indépendance
des fréquences de decks : certains couples de decks complets sont nettement sur-représentés.

Le χ²/ddl reste descriptif : le graphe ne contient que les paires observées, pas les cellules
vides, et aucune p-value n'est calculée. Les cellules vides ne feraient qu'augmenter le rejet,
mais un test formel adapté aux comptes et aux dépendances reste une perspective.

### Sous-decks de tailles 1 à 8 sur 100K

Cette étude a été lancée avant le changement de clé de déduplication et utilise donc l'ancienne
clé par tags joueurs. Le re-run avec la clé decks a été interrompu : le graphe 1–8 est trop long
à recalculer, et l'écart attendu est marginal (3 parties sur 98 177).

Le graphe 1–8 du jeu 100K contient 5 811 543 nœuds et 4 154 904 411 arêtes (122,1 Go logiques).
Le job agrégé `stats-agg` l'a analysé en **957 s** sans échec, en ne lisant que les arêtes
(131,2 Go) grâce au cache de nœuds localisé. Le résumé exact, en double précision et sans
arrondi des espérances, est dans
[archetype_stats_agg_100K.tsv](../data/generated/archetype_stats_agg_100K.tsv) :

| Grandeur | Valeur |
|---|---:|
| Occurrences totales `N_all` (98 174 × 2 × 255, ancienne clé) | 50 068 740 |
| Paires observées | 4 154 904 411 |
| Pente | 256,284364 |
| Ordonnée | 0,898479 |
| R² | 0,959188 |
| χ² | 4,8240 × 10¹⁵ |
| ddl | 4 154 904 409 |
| χ²/ddl | 1 161 048,60 |
| Espérance moyenne | 0,002489 |
| Espérances nulles | 0 |

Les plus grands écarts absolus concernent des paires de cartes seules (`5a;62`, `62;65`,
`37;5b`, `28;69`, `0a;3b`), attendues autour de 25 mais observées plus de 6 600 fois. La
pente est bien plus grande qu'en mode taille 1 (`7,647`) car les espérances des sous-decks
sont minuscules (moyenne `0,002489`) et la régression est dominée par les paires rares.
Le χ²/ddl reste descriptif et n'est pas un test de significativité. L'ancien résumé, calculé
sur des espérances arrondies à trois décimales et parfois nulles, est invalide et remplacé
par ces valeurs.

![Nuage de points indicatif des sous-decks 1–8 sur un échantillon du 100K](../data/generated/resultat_archetypes_100K_sample.png)

Le nuage ci-dessus est un échantillon indicatif (4 155 paires, une toutes les 10⁶ lignes) :
tracer les 4 154 904 411 arêtes n'aurait pas de sens. Le résumé exact reste celui du tableau
et du fichier `archetype_stats_agg_100K.tsv`.

## 6 ter. Benchmarks multi-tailles

Le temps mur couvre le pipeline complet (trois jobs de nettoyage, deux jobs du graphe et le job
de statistiques). Les octets lus/écrits sont la somme des compteurs Hadoop `Bytes Read` et
`Bytes Written` de ces jobs; les émissions sont les records produits par les mappers.

| Jeu | Lignes brutes | Parties propres | Temps (s) | Octets lus (GB) | Octets écrits (GB) | Émissions arêtes (M) |
|---|---:|---:|---:|---:|---:|---:|
| 100K | 100 000 | 98 177 | 147 | 0,127 | 0,050 | 6,283 |
| 200K | 200 000 | 98 177 | 149 | 0,182 | 0,050 | 6,283 |
| 500K | 500 000 | 492 030 | 203 | 0,641 | 0,251 | 31,490 |
| 1M | 1 000 000 | 984 568 | 218 | 1,283 | 0,502 | 63,012 |
| 10M | 10 000 000 | 9 897 473 | 276 | 12,882 | 5,041 | 633,438 |
| Master | 37 804 227 | 37 566 428 | 326 | 48,730 | 19,130 | 2 404,251 |

Les nuages de points correspondants sont dans `data/generated/resultat_<taille>.png`
(`100K`, `200K`, `500K`, `1M`, `10M`, `full`) et sont générés par
`python3 python/analyse.py data/generated/stats_<taille>_json.csv <sortie>.png --chi2`.

Le jeu 200K ne contient pas de nouvelles parties uniques par rapport au 100K :
100 262 doublons exacts sont éliminés et les 98 177 parties propres sont identiques.
Ses métriques et son graphique sont donc logiquement identiques à ceux du 100K.

Les compteurs par job — temps soumission→fin, Map/Reduce input/output records et octets lus/écrits —
sont détaillés dans [benchmark_size1_jobs.csv](../data/generated/benchmark_size1_jobs.csv);
le résumé complet est dans [benchmark_size1_summary.csv](../data/generated/benchmark_size1_summary.csv).
Les jobs nœuds et arêtes sont soumis en parallèle; leurs durées peuvent se recouvrir, le temps mur
n'est donc pas la somme de toutes les durées par job.

### Effet des optimisations

Trois optimisations indépendantes ont été ajoutées puis validées : combinaison en mémoire dans
les mappers du graphe (un `HashMap` par mapper, vidé au-delà de 200 000 clés), compression Snappy
de la sortie des mappers avant le shuffle, et cible de 128 MiB par reducer avec un plafond de 280.
Sur le master, le nombre de records effectivement shufflés passe de 2 404 251 392 à 705 753 pour
les arêtes (facteur ≈ 3 407) et de 601 062 848 à 12 054 pour les nœuds (facteur ≈ 49 865). Le
temps mur du pipeline complet descend de 458 s à 326 s, soit environ −29 %, sans modifier la
sortie : sur 100K, les 7 375 lignes de statistiques restent identiques à la référence. Sur le
master, la déduplication par decks retient 37 566 428 parties ; les pentes, ordonnées et `R²`
sont calculées sur cette sortie exacte.

Le job `stats-agg` calcule les mêmes métriques sans écrire une ligne par arête : il ne produit
qu'une ligne `SUMMARY` et un top-K d'outliers (`ple.stats.topk`, 50 par défaut). Sur le master il
s'exécute en 29 s et retrouve pente, ordonnée et `R²` ci-dessus. Sur le graphe 1–8 du 100K
(4 154 904 411 arêtes, soit ~30 Go gzip en sortie par arête), il termine en **957 s** et produit
le résumé exact du §6 bis. Le cache de nœuds est lu depuis la copie localisée par YARN et les
outliers ne sont formatés que s'ils entrent dans le top-K.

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

- La dédup miroir utilise la paire de decks canonique, le round et un bucket temporel ; elle
  peut manquer deux enregistrements séparés de quelques secondes à cheval sur une frontière de
  bucket. Le mécanisme à deux buckets et le passage final à un bucket unique réduisent ce risque.
- Sans table de correspondance des identifiants de cartes — aucune source officielle n'est fournie
  dans le sujet ou les données — les archétypes restent des codes hexadécimaux.
- Le passage à toutes les tailles d'archétypes multiplie fortement le nombre de nœuds/arêtes
  (255 archétypes par deck, 4,15 milliards d'arêtes sur 100K). Le master complet n'est donc
  analysé qu'en decks complets (taille 8) et en cartes (taille 1). L'étude 1–8 reste sur 100K
  et utilise l'ancienne clé de déduplication ; l'écart avec la clé decks est marginal (3 parties
  sur 98 177) et n'a pas justifié un re-run complet, trop coûteux.
- Le graphe ne contient que les paires observées : les cellules vides ne sont pas représentées
  dans le nuage ni dans le χ²/ddl. Le rejet de l'uniformité est donc robuste, mais le χ²/ddl
  n'est pas un test formel avec p-value ; il faudrait un test adapté aux comptes et aux
  dépendances, incluant explicitement les zéros.
- La déduplication dépend légèrement de l'ordre des valeurs à l'intérieur des reducers. Avec
  l'ancienne clé par tags joueurs, deux exécutions du master différaient de 68 parties sur 37,8
  millions (moins de `2e-6`). La clé par decks n'a pas été rejouée deux fois pour mesurer cet
  effet ; une reproductibilité stricte exigerait de trier les valeurs ou de rendre les reducers
  indépendants de l'ordre.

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
est 128 MiB par reducer et le plafond 280. Un nombre plus élevé augmente le parallélisme,
mais aussi les tâches, la gestion de fichiers et la concurrence sur les ressources.

La combinaison en mémoire réduit la sortie de map avant le shuffle : chaque mapper agrège
localement les occurrences puis n'émet que les clés distinctes de son buffer. Le coût mémoire
est borné par `ple.graph.combine.entries` (200 000 clés) et les flushs intermédiaires ; en
contrepartie le shuffle décroît d'un facteur égal au nombre d'occurrences par clé et par mapper.
La compression Snappy de la sortie de map (`ple.compress.map.output`, active par défaut) réduit
encore les octets transférés au prix d'un coût CPU modéré. La compression gzip des sorties
intermédiaires de nettoyage reste optionnelle : elle diminue les octets écrits sur HDFS mais
ajoute du CPU, et n'a donc pas été activée par défaut.
