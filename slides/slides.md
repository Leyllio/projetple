# PLE 2025-2026 — Clash Royale match-ups

---

## Problème

Vérifier si l'adversaire est choisi uniformément, compte tenu de la popularité des decks.

Hypothèse : `E[N(u,v)] = N(u) × N(v) / N_all`

Si `observé ≠ prévu`, le matchmaking est biaisé.

---

## Données

`raw_data.json` — 21,5 Go, ~35 M parties

Chaque ligne :

- `date`, `round`, `winner` (0 ou 1)
- `players[2]` avec `utag` et `deck`
- `deck` = 16 hex = 8 cartes

Exemple : `00010512213c5b5c` → `00 01 05 12 21 3c 5b 5c`

---

## Pipeline MapReduce

`clean` → `graph` → `stats` → analyse Python

Trois jobs de nettoyage :

1. normalisation + dédup exacte
2. dédup parties miroirs (`min(playerA,playerB)`)
3. dédup finale (buckets multiples)

---

## Graphe

Nœuds = archétypes (cartes seules par défaut)

Arêtes non orientées :

`(u,v)` avec `u < v`

Valeurs : `count`, `winU`, `winV`

Un seul couple pour `A vs B` et `B vs A`.

---

## Statistiques

Sortie par arête :

`u;v;count;winU;winV;countU;countV;prevision`

`prevision = countU × countV / N_all`

Cache des nœuds chargé dans chaque mapper.

---

## Analyse

Régression observé vs prévu :

- pente
- ordonnée
- `R²`
- outliers

Sortie SVG (ou PNG si matplotlib).

---

## Validation sur échantillon

4 lignes JSON réelles → 2 parties propres → 24 nœuds → 123 arêtes → 123 lignes de stats.

Tests JUnit : `mvn test package` OK.

---

## Résultats échantillon (non représentatifs)

`points=123`, `pente=2.1265`, `ordonnee=0.8808`, `R²=0.2913`

Outliers : `00;5b`, `21;5b`, `3c;5b`, `5b;5c`

À refaire sur le master dataset avant conclusion.

---

## Benchmark 1M

`raw_data_1M.json` — 1 000 000 lignes

- 984 624 parties propres finales
- 7 381 couples statistiques
- pente `7.693081`
- ordonnée `217.950448`
- R² `0.973548`
- χ²/ddl `52055.1038`

Les auto-matchs présentent les écarts les plus importants.

Résultat 1M : rejet fort de l’uniformité.
À confirmer sur le benchmark 10M puis le master dataset.

Graphique Matplotlib : [nuage observé vs attendu avec régression](../data/generated/resultat_1M.png)

---

## Perspectives

- tester toutes les tailles d'archétypes (`1-8`)
- ajouter un test χ² sur les résidus
- récupérer la table des identifiants de cartes
- passage à l'échelle sur 35 M parties
