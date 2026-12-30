# À faire — Projet PLE 2025-2026

## Reste à faire

### Livrables du sujet (PDF 3 pages)

- [ ] **Rendu 3** : mettre à jour `slides/slides.md` avec les chiffres finaux (`full k=1`, `100K k=2`,
  `full k=8` 31,18 M paires de decks, benchmarks 9 runs, correction de normalisation et graphiques),
  transformer le brouillon en vraie présentation et préparer la soutenance orale.

### Améliorations optionnelles & ménage Git

- [ ] Ne pas commiter `data/generated/stats_100K_k2.csv` (299 Mo, actuellement non suivi) : l'ajouter
  à `.gitignore` ou le supprimer localement maintenant que `resultat_100K_k2.png` et `benchmark.md`
  sont générés.
- [ ] Optionnel : récupérer une table de correspondance des identifiants de cartes pour remplacer les codes hex (`00`..`7d`).
- [ ] Vérifier `data/sample.jsonl` (s'assurer que la ligne de test `{not json` est bien présente si on relance les tests locaux).
- [ ] Commiter les nouvelles modifications Git uniquement lorsque l'utilisateur le demande.

## Déjà fait

- [x] Cadrage du sujet et lecture du PDF `PROJET_PLE 2025_26.pdf`.
- [x] Choix de la stack (Java Hadoop MapReduce + Python) et des livrables.
- [x] Arête non orientée avec clé canonique `(min, max)` et gestion de `winU` / `winV`.
- [x] Datasets identifiés dans HDFS sur LSD : `/user/auber/data_ple/clash_royale/`
  (`raw_data.json`, `raw_data_10M.json`, `raw_data_1M.json`, `raw_data_500K.json`,
  `raw_data_200K.json`, `raw_data_100K.json`).
- [x] Projet Maven (Java 8), jobs MapReduce (`CleaningJob`, `GraphJob`, `StatsJob`) et tests unitaires (`mvn test package` : 14/14).
- [x] Correction des bugs initiaux de déduplication, parsing des stats et cache HDFS.
- [x] Correction de la normalisation des prévisions dans `Archetypes.countPerDeck()` et `StatsJob.expectedCount()`
  (division par $2G = N_{\text{all}}/m$, et $4G$ pour les auto-matchs $u = v$), tests unitaires ajoutés (`StatsJobTest`).
- [x] Ajout du test statistique χ² et de l'analyse des résidus dans `python/analyse.py`.
- [x] Création des scripts personnels génériques `my_deploy_lsd.sh` et `my_run_pipeline.sh` (via `yarn jar`,
  sans login codé en dur, sans modifier les scripts du partenaire `deploy_lsd.sh` / `run_pipeline.sh`).
- [x] Exécution complète du pipeline corrigé sur LSD pour **9 runs** : les 6 tailles en `k=1` (`100K` à `full`
  37,8 M lignes en `604 s`), `100K` en `k=2` (`385 s`, `9 462 992` couples), ainsi que `100K` (`148 s`, `86 883` couples)
  et `full` (`650 s`, `13 190 816` decks distincts, `31 182 348` couples) en `k=8`, tous avec `MISSING_NODE = 0`.
- [x] Création et exécution de `python/parse_benchmark.py` (`data/generated/benchmark.md`, `benchmark.csv`,
  `benchmark_k1.png`).
- [x] **Rendu 2.a, 2.b, 2.c, 2.d** : rédaction complète de `report/rapport.md` (architecture, analyse théorique
  des performances, benchmarks multi-tailles + comparaison `k=1`/`k=2`/`k=8`, analyse statistique corrigée jusqu'au
  master dataset en `k=1` et `k=8` + `100K k=2`, conclusion, limites et perspectives).

## Commandes utiles

```bash
# Régénérer les tableaux et graphiques de benchmark depuis logs_lsd/
python3 python/parse_benchmark.py logs_lsd \
  --markdown data/generated/benchmark.md \
  --csv data/generated/benchmark.csv \
  --plot data/generated/benchmark_k1.png

# Analyser un fichier de stats
python3 python/analyse.py --chi2 --details data/generated/stats_full_k1.csv data/generated/resultat_full_k1.png
```
