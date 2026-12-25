# À faire — Projet PLE 2025-2026

## Reste à faire

### Livrables du sujet (PDF 3 pages)

- [ ] **Rendu 2.b** : ajouter l'analyse théorique des performances attendues dans `report/rapport.md`
  (complexité des maps, coût des shuffles/reducers, `2^8 - 1 = 255` archétypes avec `1-8`,
  trois jobs de nettoyage, facteur de réduction massif du `SumCombiner` sur `graph-edges` (~2 545× sur `full`)
  et `graph-nodes` (~155 000× sur `full`), effet des fichiers `.gz` non splittables sur `clean-final-dedup`
  — seulement 2 maps sur `10M` et 6 maps sur `full` —, parallélisme automatique).
- [ ] **Rendu 2.c** : benchmark multi-tailles (`100K`, `200K`, `500K`, `1M`, `10M`, `full`) avec temps
  d'exécution **et** compteurs d'E/S map/reduce à insérer dans `report/rapport.md`.
  - Les runs corrigés `100K`, `200K`, `500K`, `10M` et `full` sont **terminés** et agrégés dans
    `data/generated/benchmark_k1.csv` et `data/generated/benchmark_k1.png` (via `python/parse_benchmark.py`).
  - **Reste à faire** :
    1. Relancer `1M` avec le jar corrigé sur LSD (`./my_run_pipeline.sh 1M`), rapatrier son log dans
       `logs_lsd/` et `stats_1M_k1.csv` dans `data/generated/`, puis relancer `python/parse_benchmark.py`.
    2. Insérer les tableaux Markdown et `data/generated/benchmark_k1.png` dans `report/rapport.md`.
    3. Documenter l'anomalie observée sur `raw_data_200K.json` (200 000 lignes brutes → 98 174 parties propres,
       identiques à `100K` après déduplication exacte).
- [ ] **Partie IV / rendu 2.d** : intégrer dans `report/rapport.md` l'analyse statistique corrigée sur les
  données générées (`100K`, `200K`, `500K`, `10M`, `full` ; `full` = 37 804 227 lignes brutes / 37 567 151 parties
  propres) et conclure sur l'uniformité.
  - Résultats déjà produits sur `data/generated/stats_full_k1.csv` (`data/generated/resultat_full_k1.png`) :
    `points=7381`, pente `1.008203`, ordonnée `-2672.173`, R² `0.995241`, χ²/ddl `2752.73`.
  - Résultats `100K` corrigés (`stats_100K_k1.csv`) : `points=7375`, pente `1.002132`, R² `0.994301`, χ²/ddl `4.05`.
  - Résultats `10M` corrigés (`stats_10M_k1.csv`) : `points=7381`, pente `1.002085`, R² `0.991593`, χ²/ddl `574.93`.
- [ ] **Rendu 3** : mettre à jour `slides/slides.md` avec les vrais chiffres (`full` 37,8 M lignes + benchmarks
  multi-tailles + correction de normalisation), transformer le brouillon en vraie présentation et préparer
  la soutenance orale.

### Améliorations optionnelles

- [ ] Lancer un run avec `k=8` (decks complets) : `./my_run_pipeline.sh 1M 8` pour comparer avec `k=1`.
- [ ] Récupérer une table de correspondance des identifiants de cartes pour remplacer les codes hex (`00`..`7d`).
- [ ] Tester `ple.archetype.sizes=1-8` (ou `2`) sur un petit échantillon pour illustrer l'explosion combinatoire.
- [ ] Décider si `logs_lsd/` doit être ajouté à `.gitignore` ou conservé dans le dépôt.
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
  (division par $2G = N_{\text{all}}/m$, et $4G$ pour les auto-matchs $u = v$), tests unitaires ajoutés (`StatsJobTest`)
  et erreur documentée avant/après dans `report/rapport.md`.
- [x] Ajout du test statistique χ² et de l'analyse des résidus dans `python/analyse.py`.
- [x] Création des scripts personnels génériques `my_deploy_lsd.sh` et `my_run_pipeline.sh` (via `yarn jar`,
  sans login codé en dur, sans modifier les scripts du partenaire `deploy_lsd.sh` / `run_pipeline.sh`).
- [x] Exécution du pipeline corrigé (`k=1`) sur LSD pour `100K`, `200K`, `500K`, `10M` et `full` (37,8 M lignes, 604 s),
  et récupération des CSV, graphiques PNG et logs Hadoop dans `logs_lsd/` (`MISSING_NODE = 0` sur tous les runs).
- [x] Création et exécution de `python/parse_benchmark.py` pour extraire les métriques multi-tailles
  (`data/generated/benchmark_k1.csv` et `data/generated/benchmark_k1.png`).
- [x] Mise à jour de `report/rapport.md` (section 5 et erreur de normalisation en section 6 bis).

## Commandes utiles

```bash
# Déployer et lancer le run 1M manquant avec les scripts personnels
./my_deploy_lsd.sh dly@lsd
ssh -o ForwardX11=no dly@lsd "cd ~/projetPLE && ./my_run_pipeline.sh 1M"
scp dly@lsd:~/projetPLE/logs/run_1M_k1_*.log logs_lsd/
scp dly@lsd:~/projetPLE/stats_1M_k1.csv data/generated/

# Régénérer le benchmark complet
python3 python/parse_benchmark.py logs_lsd \
  --csv data/generated/benchmark_k1.csv \
  --plot data/generated/benchmark_k1.png

# Analyser un fichier de stats
python3 python/analyse.py --chi2 --details data/generated/stats_full_k1.csv data/generated/resultat_full_k1.png
```
