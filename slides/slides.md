# PLE 2025-2026 — Analyse du matchmaking Clash Royale

## 1. Question étudiée

Le choix de l'adversaire est-il indépendant des decks joués, une fois la popularité de chaque deck prise en compte ?

Pour une paire `(u,v)`, l'espérance sous indépendance est :

`E[N(u,v)] = N(u) × N(v) / N_all`

Une pente observé/prévu proche de 1 est attendue si le modèle représente correctement les rencontres.

## 2. Données et nettoyage

- Master dataset : `raw_data.json`, environ 21,5 Go et 35 millions de parties.
- Entrée JSONL : date, round, gagnant et deux joueurs avec leurs decks de huit cartes.
- Pipeline : validation/normalisation, déduplication exacte, déduplication des parties miroirs, puis déduplication finale.
- La déduplication miroir utilise la paire de decks, le round et un bucket temporel.
- La sortie nettoyée finale est un enregistrement JSON normalisé par ligne; les intermédiaires restent en TSV.

## 3. Graphe des rencontres

- Nœuds : cartes ou archétypes, agrégés avec occurrences et victoires.
- Arêtes non orientées : une clé canonique par paire, avec nombre de rencontres et victoires des deux côtés.
- Les jobs d'agrégation des nœuds et arêtes sont exécutés en parallèle.

## 4. Statistiques et analyse

Le job de statistiques calcule le nombre attendu pour chaque paire à partir des fréquences des nœuds.
Le script Python produit pente, ordonnée à l'origine, R², résidus et un nuage de points Matplotlib.

## 5. Résultats statistiques

| Jeu | Paires | Pente | R² | χ²/ddl |
|---|---:|---:|---:|---:|
| 100K | 7 375 | 7,647041 | 0,971618 | 5 197,4025 |
| 200K | 7 375 | 7,647041 | 0,971618 | 5 197,4025 |
| 500K | 7 381 | 7,689280 | 0,972994 | 26 024,5062 |
| 1M | 7 381 | 7,693069 | 0,973549 | 52 052,0917 |
| 10M | 7 381 | 7,724537 | 0,973878 | 524 346,1891 |
| Master, cartes (37,6 M parties) | 7 381 | 7,689722 | 0,972713 | 1 992 527,0761 |
| Master, decks complets | 31 182 348 | 1,149610 | 0,869603 | 1 175 714,8515 |

La pente reste nettement supérieure à 1 à toutes les tailles en mode cartes. Pour les decks
complets du master, la pente vaut 1,149610 et le χ²/ddl 1 175 714,85 : l'uniformité est rejetée.
Le χ²/ddl est uniquement descriptif : aucune p-value n'est calculée et les hypothèses du test ne
sont pas validées.

### Observé vs attendu — 100K

![Nuage de points et régression 100K](../data/generated/resultat_100K.png)

### Observé vs attendu — Master, cartes

![Nuage de points et régression sur les 37,6 M parties master](../data/generated/resultat_full.png)

### Observé vs attendu — Master, decks complets

![Nuage de points et régression sur les decks complets du master](../data/generated/resultat_full_size8.png)

## 6. Performance et travail restant

Temps du pipeline final (nouvelle clé) :

| Jeu | Temps mur | Parties propres | Émissions arêtes |
|---|---:|---:|---:|
| 100K | 147 s | 98 177 | 6,28 M |
| 1M | 218 s | 984 568 | 63,01 M |
| 10M | 276 s | 9 897 473 | 633,44 M |
| Master | 326 s | 37 566 428 | 2 404,25 M |

Après combinaison en mémoire, compression Snappy du shuffle et cible de 128 Mo par reducer,
le master passe de 458 s à **326 s** (−29 %) et le 100K de 151 s à **147 s**, à sortie identique.

Le master en decks complets contient 13 190 816 nœuds et 31 182 348 arêtes. Le cache de nœuds
pèse environ 378 Mo et le job `stats-agg` nécessite 8 Go de mémoire par mapper pour charger ses
13,2 M d'entrées sans timeout.

Avec `a` archétypes par deck, le mapper émet `2a` observations de nœuds et jusqu'à `a²` observations d'arêtes
par partie. Pour huit cartes, les tailles 1 à 8 donnent jusqu'à 255 archétypes et 65 025 émissions d'arête
par partie. Sur 100K, le graphe 1–8 compte 5 811 543 nœuds et 4 154 904 411 arêtes
(ancienne clé de dédup) ; le job agrégé
`stats-agg` le traite en **957 s** sans échec et donne une pente de **256,284**, un **R² de 0,959**
et un χ²/ddl de **1 161 048,6** (contre une pente de 7,647 en mode size-1).

Les compteurs d'E/S et Map/Reduce par job sont consignés dans `data/generated/benchmark_size1_jobs.csv`;
le résumé exact des archétypes est dans `data/generated/archetype_stats_agg_100K.tsv`.
Les diapositives PowerPoint sont générées par
`python/create_slides.py` dans `slides/presentation.pptx` et intègrent les résultats finaux.
