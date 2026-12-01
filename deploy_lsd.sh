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

# 4. Extraire le master dataset (nécessite kinit)
echo "Étape 4: Extraction du master dataset (nécessite authentification Kerberos)..."
echo "Veuillez exécuter manuellement sur LSD :"
echo ""
echo "  ssh mpetry@lsd"
echo "  kinit"
echo "  mkdir -p /home/mpetry/projetPLE/data"
echo "  tar -xzf /home/auber/data_12_11_2025.tgz -C /home/mpetry/projetPLE/data"
echo ""

# 5. Mettre les données dans HDFS (optionnel)
echo "Étape 5: Mise dans HDFS (optionnel, à faire manuellement si nécessaire)..."
echo ""
echo "  hadoop fs -mkdir -p /user/mpetry/projetPLE/input"
echo "  hadoop fs -put -f /home/mpetry/projetPLE/data/data/raw_data.json /user/mpetry/projetPLE/input/"
echo ""

# 6. Lancer le pipeline complet (commande prêt)
echo "=== Commande pour lancer le pipeline sur LSD ==="
echo ""
echo "Test sur petit échantillon :"
echo "java -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \\"
echo "  -cp \"\$(hadoop classpath):ple-projet.jar\" ple.Main \\"
echo "  -Dmapreduce.framework.name=local \\"
echo "  -Dmapreduce.cluster.local.dir=/home/mpetry/projetPLE/localdir \\"
echo "  -Dple.archetype.sizes=1 \\"
echo "  all file:///home/mpetry/projetPLE/data/data/raw_data.json file:///home/mpetry/projetPLE/out_test"
echo ""
echo "=== Fin du script de déploiement ==="
