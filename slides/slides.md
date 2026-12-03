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
| 100K | 7 375 | 7,647053 | 0,971616 | 5 197,2573 |
| 200K | 7 375 | 7,647053 | 0,971616 | 5 197,2573 |
| 500K | 7 381 | 7,689302 | 0,972993 | 26 024,5581 |
| 1M | 7 381 | 7,693081 | 0,973548 | 52 055,1038 |
| 10M | 7 381 | 7,724535 | 0,973878 | 524 357,0102 |
| Master (37,8 M lignes) | 7 381 | 7,689723 | 0,972713 | 1 992 564,1057 |

La pente reste nettement supérieure à 1 à toutes les tailles. Le χ²/ddl est uniquement descriptif :
aucune p-value n'est calculée et les hypothèses du test ne sont pas validées.

### Observé vs attendu — 100K

![Nuage de points et régression 100K](../data/generated/resultat_100K.png)

### Observé vs attendu — Master

![Nuage de points et régression sur les 37,8 M lignes master](../data/generated/resultat_full.png)

## 6. Performance et travail restant

Temps de référence avant optimisation :

| Jeu | Temps mur | Parties propres | Émissions arêtes |
|---|---:|---:|---:|
| 100K | 151 s | 98 174 | 6,28 M |
| 1M | 265 s | 984 624 | 63,02 M |
| 10M | 357 s | 9 897 667 | 633,45 M |
| Master | 458 s | 37 567 098 | 2 404,29 M |

Après combinaison en mémoire, compression Snappy du shuffle et cible de 128 Mo par reducer,
le master passe de 458 s à **326 s** (−29 %) et le 100K de 151 s à **148 s**, à sortie identique.

Avec `a` archétypes par deck, le mapper émet `2a` observations de nœuds et jusqu'à `a²` observations d'arêtes
par partie. Pour huit cartes, les tailles 1 à 8 donnent jusqu'à 255 archétypes et 65 025 émissions d'arête
par partie. Sur 100K, le graphe 1–8 compte 5 811 543 nœuds et 4 154 904 411 arêtes; le job agrégé
`stats-agg` le traite en **957 s** sans échec et donne une pente de **256,284**, un **R² de 0,959**
et un χ²/ddl de **1 161 048,6** (contre une pente de 7,647 en mode size-1).

Les compteurs d'E/S et Map/Reduce par job sont consignés dans `data/generated/benchmark_size1_jobs.csv`;
le résumé exact des archétypes est dans `data/generated/archetype_stats_agg_100K.tsv`.
Les diapositives PowerPoint sont générées par
`python/create_slides.py` dans `slides/presentation.pptx`; elles devront être régénérées avec les résultats finaux.
