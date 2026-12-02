# 📋 Guide d'Exécution - Projet PLE Clash Royale

## 🎯 **Résumé de la nouvelle configuration**

### **Avant vs Maintenant**

| Aspect | Ancienne méthode | Nouvelle méthode |
|--------|------------------|------------------|
| **Données** | Extraire 21 Go sur LSD | Déjà sur HDFS |
| **Temps préparation** | 1-2 heures | 2 minutes |
| **Espace disque** | Besoin 25 Go sur LSD | Aucun espace nécessaire |
| **Complexité** | Extraction tar + HDFS | Copie HDFS uniquement |

---

## 📝 **Scripts mis à jour**

### **1. `run_pipeline.sh` ✅ (À UTILISER)**

**Fonction** : Lance le pipeline sur LSD avec données HDFS

**Usage** :
```bash
# Sur LSD, dans /home/mpetry/projetPLE
sh run_pipeline.sh
```

**Options** (éditez la variable `DATA_SIZE` en haut du script) :
- `DATA_SIZE="100K"` → 100K parties, ~57 Mo (rapidissimo)
- `DATA_SIZE="1M"` → 1M parties, ~570 Mo (recommandé pour test)
- `DATA_SIZE="500K"` → 500K parties, ~285 Mo (bon compromis)
- `DATA_SIZE="200K"` → 200K parties, ~111 Mo (très rapide)
- `DATA_SIZE=""` → Dataset complet 21 Go (production)

**Fonctionnalités** :
- ✅ Copie automatique des données HDFS
- ✅ Vérification des fichiers
- ✅ Exécution du pipeline
- ✅ Affichage des résultats
- ✅ Instructions de récupération

---

### **2. `deploy_lsd.sh` ⚠️ (OBSOLÈTE)**

**Pourquoi obsolète ?**
- Les données sont **déjà sur HDFS**
- Plus besoin d'extraction locale → transfert HDFS
- Script remplacé par la procédure simple ci-dessous

**Quand l'utiliser ?**
- Uniquement pour transférer le jar depuis votre machine
- Avec l'option `--force` : `sh deploy_lsd.sh --force`

**Méthode recommandée (sans le script)** :
```bash
# Sur votre machine locale
mvn package
scp target/ple-projet.jar mpetry@lsd:/home/mpetry/projetPLE/
```

---

## 🚀 **Procédure complète étape par étape**

### **Étape 0 : Compilation locale (1 minute)**

```bash
cd /net/travail/mpetry/mpetry/m2/ple/projetple
mvn clean package
```

### **Étape 1 : Transfert du jar (10 secondes)**

```bash
scp target/ple-projet.jar mpetry@lsd:/home/mpetry/projetPLE/
```

### **Étape 2 : Connexion LSD (instantané)**

```bash
ssh mpetry@lsd
cd /home/mpetry/projetPLE
```

### **Étape 3 : Lancer le pipeline (30 min - 4 heures)**

```bash
# Tester avec 1M de parties
sh run_pipeline.sh

# Ou éditer le script pour changer DATA_SIZE
nano run_pipeline.sh  # modifier DATA_SIZE="1M" vers DATA_SIZE=""
sh run_pipeline.sh
```

### **Étape 4 : Récupération des résultats (1 minute)**

```bash
# Télécharger les stats
hdfs dfs -getmerge /user/mpetry/projetPLE/out_1M/stats /home/mpetry/projetPLE/stats_full.csv
hdfs dfs -getmerge /user/mpetry/projetPLE/out_1M/nodes /home/mpetry/projetPLE/nodes_full.csv
hdfs dfs -getmerge /user/mpetry/projetPLE/out_1M/edges /home/mpetry/projetPLE/edges_full.csv

# Quitter LSD
exit
```

### **Étape 5 : Analyse locale (instantanée)**

```bash
cd /net/travail/mpetry/mpetry/m2/ple/projetple
python3 python/analyse.py --chi2 --details stats_full.csv resultat_final.svg
```

---

## 📊 **Tableau des échantillons recommandés**

| Dataset | Taille | Parties | Temps estimé | Usage |
|---------|--------|---------|--------------|-------|
| `raw_data_100K.json` | 57 Mo | ~100K | 5-10 min | Test rapide |
| `raw_data_200K.json` | 111 Mo | ~200K | 10-15 min | Validation |
| `raw_data_500K.json` | 285 Mo | ~500K | 20-30 min | Test intermédiaire |
| `raw_data_1M.json` | 573 Mo | ~1M | 30-60 min | **Recommandé** |
| `raw_data_10M.json` | ~5,7 Go | ~10M | 1-2 heures | Test à grande échelle |
| `raw_data.json` | 21,5 Go | ~35M | 2-4 heures | Production |

---

## 💡 **Conseils pratiques**

### **Pour le test initial**
```bash
# Utiliser 1M parties
DATA_SIZE="1M"
```

**Pourquoi ?**
- Temps raisonnable (30-60 min)
- Résultats statistiquement significatifs
- Suffisant pour valider le pipeline
- Si ça plante, perte de temps minime

### **Pour la production**
```bash
# Dataset complet
DATA_SIZE=""
```

**Précautions** :
- Lancez le soir ou en fond d'écran
- Vérifiez que vous avez assez de temps
- Surveillez l'avancement avec `hdfs dfs -du -h /user/mpetry/projetPLE/out_*`

### **Pour comparer plusieurs échantillons**
```bash
# Lancer plusieurs fois avec différents datasets
sh run_pipeline.sh  # 1M par défaut
# Modifier DATA_SIZE="100K"
sh run_pipeline.sh
# Comparer les résultats
```

---

## 🐛 **Dépannage**

### **Erreur : "Fichier introuvable"**
```bash
# Vérifier que les données existent
hdfs dfs -ls /user/auber/data_ple/clash_royale/

# Vérifier les permissions
hdfs dfs -ls /user/mpetry/projetPLE/
```

### **Erreur : "Out of memory"**
```bash
# Augmenter la mémoire Java
java -Xmx4g -Djava.library.path=/usr/bigtop/3.3.0/usr/lib/hadoop/lib/native \
  -cp "$(hadoop classpath):ple-projet.jar" ple.Main ...
```

### **Le pipeline est trop lent**
- Vérifiez la charge du cluster Hadoop
- Essayez un échantillon plus petit d'abord
- Contactez l'admin si le cluster est saturé

### **Script ne trouve pas les données**
```bash
# Vérifier le chemin
echo $INPUT_FILE  # Dans le script
# Doit afficher : /user/auber/data_ple/clash_royale/raw_data_*.json
```

---

## 📞 **Résumé : que faire maintenant ?**

1. ✅ **Sur votre machine** : `mvn clean package`
2. ✅ **Sur votre machine** : `scp target/ple-projet.jar mpetry@lsd:/home/mpetry/projetPLE/`
3. ✅ **SSH sur LSD** : `ssh mpetry@lsd`
4. ✅ **Sur LSD** : `cd /home/mpetry/projetPLE && sh run_pipeline.sh`
5. ⏳ **Attendez** : 30-60 minutes pour 1M parties
6. ✅ **Sur LSD** : `hdfs dfs -getmerge ... stats_full.csv`
7. ✅ **Chez vous** : `python3 python/analyse.py --chi2 stats_full.csv resultat.svg`

---

**Dernière mise à jour** : 2026-12-01  
**Dataset utilisé** : `/user/auber/data_ple/clash_royale/raw_data_*.json`  
**Version du guide** : 2.0 (HDFS-native)
