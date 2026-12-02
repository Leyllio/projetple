# À faire — Projet PLE 2025-2026

## Reste à faire

### Livrables du sujet (PDF 3 pages) — à traiter juste après le benchmark 1M

- [ ] **Rendu 2.b** : ajouter l'analyse théorique des performances attendues dans `report/rapport.md`
  (complexité des maps, coût des shuffles/reducers, `2^8 - 1 = 255` archétypes avec `1-8`,
  trois jobs de nettoyage, intérêt de la compression et du parallélisme).
- [ ] **Rendu 2.c** : benchmark multi-tailles (`100K`, `200K`, `500K`, `1M`, `10M`, master) avec temps
  d'exécution **et** compteurs d'E/S map/reduce (`Bytes Read`, `Bytes Written`, records) à insérer dans
  `report/rapport.md`. Le benchmark 1M est terminé ; les résultats sont disponibles dans
  `data/generated/stats_1M.csv` et `data/generated/resultat_1M.svg`. Les tailles restantes sont à exécuter.
- [ ] **Partie IV / rendu 2.d** : refaire l'analyse statistique sur le master dataset (35 M parties)
  et conclure sur l'uniformité. Référence 100K : pente `7.647053`, R² `0.971616`, χ²/ddl ≈ `5197`
  (rejet, dominé par les auto-matchs `u;u`).
- [ ] **Rendu 3** : remplacer les valeurs d'échantillon dans `slides/slides.md`, transformer ce brouillon
  en vraie présentation et préparer la soutenance orale (à faire par l'utilisateur).

### Pipeline et données

- [x] Datasets déjà présents dans HDFS sur LSD (aucune extraction nécessaire) :
  `/user/auber/data_ple/clash_royale/` → `raw_data.json` (21,5 Go, ~35M parties),
  `raw_data_10M.json`, `raw_data_1M.json`, `raw_data_500K.json`, `raw_data_200K.json`, `raw_data_100K.json`.
- [x] Recompiler et réuploader le jar pour le benchmark 1M :
  ```bash
  mvn test package
  scp target/ple-projet.jar lsd:/home/mpetry/projetPLE/
  ```
- [ ] Lancer le pipeline complet sur le master dataset (commencer par `ple.archetype.sizes=1`) :
  ```bash
  hadoop jar /home/mpetry/projetPLE/ple-projet.jar ple.Main \
    -Dple.archetype.sizes=1 \
    all hdfs:///user/auber/data_ple/clash_royale/raw_data.json hdfs:///user/mpetry/projetPLE/out_full
  ```
  Variante pour un échantillon (ex. 1M) :
  ```bash
  java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
    -cp "$(hadoop classpath):/home/mpetry/projetPLE/ple-projet.jar" ple.Main \
    -Dple.archetype.sizes=1 \
    all hdfs:///user/auber/data_ple/clash_royale/raw_data_1M.json hdfs:///user/mpetry/projetPLE/out_1M
  ```
- [ ] Récupérer les sorties et lancer l'analyse :
  ```bash
  hadoop fs -getmerge /user/mpetry/projetPLE/out_full/stats data/generated/stats_full.csv
  python3 python/analyse.py data/generated/stats_full.csv data/generated/resultat_full.svg
  ```
- [ ] Vérifier les compteurs Hadoop : `EXACT_DUPLICATES`, `GAME_DUPLICATES`, `CLEAN_RECORDS`, `STATS_ROWS`, `MISSING_NODE` (doit rester à 0 ou proche de 0).
- [ ] Interpréter les résultats réels et remplacer les valeurs d'échantillon dans `report/rapport.md` et `slides/slides.md`.
- [ ] Ajouter un test statistique (par exemple χ² sur les résidus) avant de conclure sur l'uniformité.
- [ ] Optionnel : récupérer une table de correspondance des identifiants de cartes pour remplacer les codes hex.
- [ ] Optionnel : relancer avec `ple.archetype.sizes=1-8` sur un échantillon ou un cluster dimensionné.
- [ ] Commiter le dépôt Git (à faire uniquement si l'utilisateur le demande explicitement).

## Déjà fait

- [x] Cadrage du sujet et lecture du PDF via `pdftotext`.
- [x] Choix des stack et livrables avec l'utilisateur.
- [x] Décision arête non orientée et gestion de `winU` / `winV`.
- [x] Exploration LSD et découverte du master dataset dans `data_12_11_2025.tgz`.
- [x] Création du projet Maven, des jobs Java et du script Python.
- [x] Écriture des tests unitaires et validation `mvn test package`.
- [x] Correction des bugs de dédup, parsing des stats et cache HDFS.
- [x] Validation du pipeline complet sur `data/sample_raw.jsonl`.
- [x] Rédaction de `report/rapport.md`, `slides/slides.md` et mise à jour du README.
- [x] Écriture du contexte dans `PLAN/context.md`.

## Commande de validation rapide

```bash
mvn test package
sshpass -f lsd.txt scp target/ple-projet.jar lsd:/home/mpetry/projetPLE/
```

Puis relancer la commande « test local » de `PLAN/context.md` et vérifier :

```text
clean = 2 lignes
nodes = 24 lignes
edges = 123 lignes
stats = 123 lignes
STATS_ROWS = 123
```
