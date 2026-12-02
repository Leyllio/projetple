#!/bin/bash
# Script d'exécution du pipeline sur LSD (avec HDFS)

# Variables - CHOISISSEZ VOTRE ÉCHANTILLON
DATA_SIZE="1M"  # Options : 100K, 200K, 500K, 1M, 10M, ou vide pour le full dataset

INPUT_FILE="/user/auber/data_ple/clash_royale/raw_data_${DATA_SIZE}.json"
if [ "$DATA_SIZE" = "" ]; then
    INPUT_FILE="/user/auber/data_ple/clash_royale/raw_data.json"
    echo "⚠️  ATTENTION : Utilisation du dataset complet (21,5 Go, ~35M parties)"
    echo "   Cela peut prendre plusieurs heures !"
else
    SIZE_DISPLAY=$(hdfs dfs -du -h "$INPUT_FILE" | awk '{print $1}')
    echo "✓ Dataset de $DATA_SIZE (taille: $SIZE_DISPLAY)"
fi

# Vos répertoires de travail
INPUT_DIR="/user/mpetry/projetPLE/input"
OUTPUT_DIR="/user/mpetry/projetPLE/out_${DATA_SIZE}"

echo "==================================================="
echo "  EXÉCUTION DU PIPELINE PLE SUR LSD (HDFS)"
echo "==================================================="
echo "Entrée : $INPUT_FILE"
echo "Sortie : $OUTPUT_DIR"
echo "==================================================="
echo ""

# Étape 1 : Créer les répertoires HDFS
echo "[1/5] Création des répertoires HDFS..."
hdfs dfs -mkdir -p $INPUT_DIR
hdfs dfs -mkdir -p $OUTPUT_DIR

# Étape 2 : Copier les données dans VOTRE dossier HDFS (si pas déjà fait)
echo "[2/5] Copie des données..."
if hdfs dfs -test -f "$INPUT_DIR/raw_data.json"; then
    echo "  ✓ Données déjà copiées dans $INPUT_DIR"
else
    echo "  → Copie de $INPUT_FILE ..."
    hdfs dfs -cp "$INPUT_FILE" "$INPUT_DIR/raw_data.json"
    echo "  ✓ Données copiées"
fi

# Vérifier que le fichier existe
if ! hdfs dfs -test -f "$INPUT_DIR/raw_data.json"; then
    echo "ERREUR : Fichier introuvable: $INPUT_DIR/raw_data.json"
    echo "Vérifiez le chemin : $INPUT_FILE"
    exit 1
fi

# Étape 3 : Lancer le pipeline
echo ""
echo "[3/5] Lancement du pipeline MapReduce..."
echo "  Commande :"
echo "  java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \\\""
echo "    -cp \"\$(hadoop classpath):ple-projet.jar\" ple.Main \\\""
echo "    -Dple.archetype.sizes=1 \\\""
echo "    all hdfs://$INPUT_DIR/raw_data.json hdfs://$OUTPUT_DIR"
echo ""

java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main \
  -Dple.archetype.sizes=1 \
  all hdfs://$INPUT_DIR/raw_data.json hdfs://$OUTPUT_DIR

# Vérifier le succès
if [ $? -ne 0 ]; then
    echo ""
    echo "✗ ERREUR : Le pipeline a échoué"
    exit 1
fi

echo ""
echo "[4/5] Vérification des résultats..."

# Vérifier les sorties
if ! hdfs dfs -test -d $OUTPUT_DIR; then
    echo "ERREUR : Dossier de sortie introuvable: $OUTPUT_DIR"
    exit 1
fi

echo "  ✓ Pipeline terminé avec succès !"
echo ""
echo "==================================================="
echo "  RÉSULTATS DISPO DANS HDFS : $OUTPUT_DIR"
echo "==================================================="

# Afficher les infos sur les fichiers de sortie
if [ "$DATA_SIZE" != "" ]; then
    echo ""
    echo "Taille des sorties :"
    hdfs dfs -du -h $OUTPUT_DIR/*
fi

# Étape 5 : Instructions de récupération
echo ""
echo "==================================================="
echo "  PROCHAINES ÉTAPES"
echo "==================================================="
echo ""
echo "1. Télécharger les résultats sur votre machine :"
echo "   hdfs dfs -getmerge $OUTPUT_DIR/stats /home/mpetry/projetPLE/stats_full.csv"
echo ""
echo "2. Analyser avec le script Python :"
echo "   python3 python/analyse.py --chi2 --details stats_full.csv resultat_final.svg"
echo ""
echo "==================================================="
