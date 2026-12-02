# Contexte — Projet PLE 2025-2026

## Objectif

Analyser la distribution des match-ups dans Clash Royale et vérifier si le choix de l'adversaire est uniforme compte tenu des fréquences d'utilisation des decks.

Hypothèse testée pour chaque couple d'archétypes `(u,v)` :

```text
E[N(u,v)] = N(u) * N(v) / N_all
```

Un écart important entre `observé` et `prévu` indique un biais de matchmaking.

## Données

- Datasets dans HDFS sur LSD : `/user/auber/data_ple/clash_royale/` :
  `raw_data.json` (21,5 Go, ~35 M parties), `raw_data_10M.json`, `raw_data_1M.json`,
  `raw_data_500K.json`, `raw_data_200K.json`, `raw_data_100K.json`.
- `/home/auber/best_deck.json` (11 Mo) est un fichier agrégé, pas le master dataset.
- Format JSONL, champs principaux : `date`, `game`, `mode`, `round`, `winner` (index 0/1 du gagnant), `players[2]` avec `utag`, `ctag`, `exp`, `deck`.
- `deck` = 16 caractères hexadécimaux = 8 cartes codées sur 2 hex, ex. `00010512213c5b5c` → `00,01,05,12,21,3c,5b,5c`.
- Le parseur gère aussi un schéma générique à deux tableaux de 8 cartes pour les tests unitaires.

## Choix validés

- Stack : Java Hadoop MapReduce pour les jobs, Python pour l'analyse finale.
- Livrables : code + rapport + slides.
- Symétrie `A vs B` / `B vs A` : arête non orientée, clé canonique `(min,max)`, avec `winU` / `winV`.
- Archétypes : taille 1 par défaut ; tailles 1..8 configurables via `ple.archetype.sizes`.
- Encodage des cartes en sortie : 2 hex par défaut ; 4 hex (`0001`) avec `ple.archetype.hex=true`.
- Accès LSD : utilisateur `mpetry`, mot de passe dans `lsd.txt` (ignoré par Git).
- Contrainte : ne rien créer dans `/home/auber/`. Fichiers de travail LSD uniquement dans `/home/mpetry/projetPLE/`.

## État actuel

### Fait

- `git init` effectué dans `/home/leyllio/Documents/Uni/M2/ple/projet` (aucun commit).
- Projet Maven créé : `pom.xml`, jar `target/ple-projet.jar` compilé en Java 8 (obligatoire sur LSD).
- `ple.Main` : commandes `clean`, `graph`, `stats`, `all`.
- `CleaningJob` : 3 jobs (normalisation/dédup exacte, dédup miroirs, dédup finale).
- `GraphJob` : nœuds et arêtes non orientées avec combiner.
- `StatsJob` : calcul `observé / prévu` avec cache des nœuds.
- `JsonGameParser`, `Archetypes`, `GameRecord`, `CountsWritable`, `Config`.
- `python/analyse.py` : régression, R², outliers, SVG (PNG si matplotlib).
- Données de test : `data/sample.jsonl`, `data/sample_raw.jsonl`.
- Tests JUnit présents et `mvn test package` passe.
- Pipeline validé sur LSD en mode local :
  - 4 lignes JSON → 2 parties propres ;
  - 24 nœuds, 123 arêtes, 123 lignes de stats ;
  - `points=123`, `pente=2.126528`, `ordonnee=0.880780`, `R²=0.291313`.
- Livrables écrits : `report/rapport.md`, `slides/slides.md`, README mis à jour.

### Problèmes déjà corrigés

- `UnsupportedClassVersionError` sur LSD : jar recompilé en release 8.
- `getSubject is not supported` avec Java 25 en local : tests jobs faits sur LSD.
- `SecureIOUtils` en local : ajout de `-Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native`.
- Stats vides malgré 123 arêtes : correction du parsing (`u;v<TAB>count<TAB>winU<TAB>winV`) et chargement générique du cache.
- Parties miroirs non dédupliquées à cause des deux buckets : ajout d'un 3e job de dédup finale.

## Commande de test qui fonctionne sur LSD

```bash
java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  -Dmapreduce.framework.name=local \
  -Dmapreduce.cluster.local.dir=/home/mpetry/projetPLE/localdir \
  all file:///home/mpetry/projetPLE/sample_raw.jsonl file:///home/mpetry/projetPLE/out
```

## Fichiers principaux

- `README.md`
- `pom.xml`
- `src/main/java/ple/Main.java`
- `src/main/java/ple/common/JsonGameParser.java`
- `src/main/java/ple/common/Archetypes.java`
- `src/main/java/ple/cleaning/CleaningJob.java`
- `src/main/java/ple/graph/GraphJob.java`
- `src/main/java/ple/stats/StatsJob.java`
- `python/analyse.py`
- `report/rapport.md`
- `slides/slides.md`
