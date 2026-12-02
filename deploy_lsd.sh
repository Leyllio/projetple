#!/bin/bash
# Script de déploiement sur LSD - Projet PLE Clash Royale

echo "=== Déploiement sur LSD ==="

# 1. Créer le répertoire de travail si nécessaire
echo "Étape 1: Préparation du répertoire sur LSD..."
ssh mpetry@lsd "mkdir -p /home/mpetry/projetPLE"
ssh mpetry@lsd "mkdir -p /home/mpetry/projetPLE/data"

# 2. Transférer le jar
echo "Étape 2: Transfert du jar..."
scp target/ple-projet.jar mpetry@lsd:/home/mpetry/projetPLE/

# 3. Transférer les données d'exemple
echo "Étape 3: Transfert des données d'exemple..."
scp data/sample_raw.jsonl mpetry@lsd:/home/mpetry/projetPLE/

# 4. Données déjà disponibles dans HDFS (pas d'extraction locale nécessaire)
echo "Étape 4: Les datasets sont déjà présents dans HDFS, aucun transfert de données nécessaire."
echo "  Emplacement : /user/auber/data_ple/clash_royale/"
echo "  Fichiers    : raw_data.json (21,5 Go, ~35M), raw_data_10M.json, raw_data_1M.json,"
echo "                raw_data_500K.json, raw_data_200K.json, raw_data_100K.json"
echo ""

# 5. Lancer le pipeline (commande prête)
echo "=== Commandes pour lancer le pipeline sur LSD ==="
echo ""
echo "Dataset complet (HDFS) :"
echo "java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \\"
echo "  -cp \"\$(hadoop classpath):ple-projet.jar\" ple.Main \\"
echo "  -Dple.archetype.sizes=1 \\"
echo "  all hdfs:///user/auber/data_ple/clash_royale/raw_data.json hdfs:///user/mpetry/projetPLE/out_full"
echo ""
echo "Ou via le script : sh run_pipeline.sh (voir DATA_SIZE dans le script)"
echo ""
echo "=== Fin du script de déploiement ==="
