# À faire — Projet PLE 2025-2026

## Reste à faire

- [ ] Extraire le master dataset sur LSD sans écrire dans `/home/auber/` :
  ```bash
  ssh -o ForwardX11=no lsd
  kinit
  mkdir -p /home/mpetry/projetPLE/data
  tar -xzf /home/auber/data_12_11_2025.tgz -C /home/mpetry/projetPLE/data
  ```
- [ ] Mettre `raw_data.json` dans HDFS (ou garder un chemin `file://` si le cluster n'est pas disponible) :
  ```bash
  hadoop fs -mkdir -p /user/mpetry/projetPLE/input
  hadoop fs -put -f /home/mpetry/projetPLE/data/data/raw_data.json /user/mpetry/projetPLE/input/
  ```
- [ ] Recompiler et réuploader le jar après chaque modification Java :
  ```bash
  mvn test package
  scp target/ple-projet.jar lsd:/home/mpetry/projetPLE/
  ```
- [ ] Lancer le pipeline complet sur le master dataset (commencer par `ple.archetype.sizes=1`) :
  ```bash
  hadoop jar /home/mpetry/projetPLE/ple-projet.jar ple.Main \
    -Dple.archetype.sizes=1 \
    all /user/mpetry/projetPLE/input/raw_data.json /user/mpetry/projetPLE/out_full
  ```
  Variante locale LSD si nécessaire :
  ```bash
  java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
    -cp "$(hadoop classpath):/home/mpetry/projetPLE/ple-projet.jar" ple.Main \
    -Dmapreduce.framework.name=local \
    -Dmapreduce.cluster.local.dir=/home/mpetry/projetPLE/localdir \
    -Dple.archetype.sizes=1 \
    all file:///home/mpetry/projetPLE/data/data/raw_data.json file:///home/mpetry/projetPLE/out_full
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
