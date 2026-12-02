# Guide d'Analyse Statistique - Projet PLE

## Table des Matières
1. [Introduction](#introduction)
2. [Hypothèse Statistique](#hypothèse-statistique)
3. [Tests Implémentés](#tests-implémentés)
4. [Interprétation des Résultats](#interprétation-des-résultats)
5. [Guide Pratique](#guide-pratique)

---

## Introduction

Ce document décrit la méthodologie statistique pour analyser les résultats du pipeline MapReduce
et tester l'hypothèse d'uniformité du matchmaking dans Clash Royale.

### Objectif

Vérifier si les adversaires sont choisis uniformément parmi les joueurs disponibles,
compte tenu de la fréquence d'apparition des différents archétypes.

---

## Hypothèse Statistique

### Formulation

Pour chaque couple d'archétypes (u, v), on teste :

**Hypothèse nulle H₀** : Les rencontres suivent une distribution uniforme
```
E[N(u,v)] = N(u) × N(v) / N_all

où :
  - N(u) = nombre d'apparitions de l'archétype u
  - N(v) = nombre d'apparitions de l'archétype v  
  - N_all = nombre total d'apparitions d'archétypes
```

**Hypothèse alternative H₁** : Les rencontres ne suivent pas cette distribution
(un biais de matchmaking existe)

---

## Tests Implémentés

### 1. Régression Linéaire

**Objectif** : Mesurer la corrélation entre observé et prévu

**Indicateurs** :
- **Pente** : doit être proche de 1 pour une bonne adéquation
- **Ordonnée à l'origine** : doit être proche de 0
- **R²** : coefficient de détermination (proche de 1 = forte corrélation)

**Interprétation** :
- Pente > 1 : sous-estimation du modèle
- Pente < 1 : sur-estimation du modèle
- R² faible : autres facteurs influencent les rencontres

### 2. Test χ² (Chi-deux)

**Objectif** : Mesurer l'écart global entre observé et prévu

**Statistique** :
```
χ² = Σ (observé - prévu)² / prévu
```

**Degrés de liberté** : df = nombre de couples - 2

**Indicateur clé** : χ² / df
- ≈ 1 : bonne adéquation
- >> 1 : rejet de H₀ (biais significatif)
- << 1 : sur-ajustement

### 3. Analyse des Résidus

**Objectifs** :
- Détecter les outliers (couples atypiques)
- Identifier les biais spécifiques

**Mesures** :
- Résidu absolu : (observé - prévu)
- Erreur relative : |résidu| / prévu
- Distribution des résidus

---

## Interprétation des Résultats

### Scénarios Possibles

#### Scénario 1 : Matchmaking Uniforme ✓
```
Pente ≈ 1
Ordonnée ≈ 0
R² élevé (> 0.8)
χ²/dof ≈ 1
```
**Conclusion** : Pas de biais détecté, l'hypothèse H₀ est validée.

#### Scénario 2 : Biais Généralisé ⚠
```
Pente ≠ 1
R² faible
χ²/dof >> 1
```
**Conclusion** : Biais systématique détecté.
**Actions** : Examiner les causes (matchmaking par rang, régions, etc.)

#### Scénario 3 : Biais Localisé 🔍
```
R² moyen
Quelques outliers importants
```
**Conclusion** : Biais affectant certains couples spécifiques.
**Actions** : Analyser quels couples sont biaisés (mèmes, contre-mèmes, etc.)

### Détermination de la Significativité

Pour déterminer si un écart est statistiquement significatif :

1. **Test χ²** : Comparer χ² à la valeur critique du χ²-distribution
2. **P-value** : Calculer la probabilité d'observer un χ² aussi élevé sous H₀
3. **Seuil** : α = 0.05 (5%) standard

**Règle pratique** :
- χ²/dof > 2 : significatif (rejet H₀)
- χ²/dof entre 1.5 et 2 : à vérifier
- χ²/dof < 1.5 : acceptable

---

## Guide Pratique

### Étape 1 : Exécuter le Pipeline

```bash
# Sur LSD, les données sont déjà dans HDFS
hadoop jar ple-projet.jar ple.Main \
  -Dple.archetype.sizes=1 \
  all hdfs:///user/auber/data_ple/clash_royale/raw_data.json \
  hdfs:///user/mpetry/projetPLE/out_full
```

### Étape 2 : Récupérer les Résultats

```bash
hadoop fs -getmerge /user/mpetry/projetPLE/out_full/stats stats_full.csv
```

### Étape 3 : Exécuter l'Analyse

```bash
# Analyse de base
python3 python/analyse.py stats_full.csv resultat.svg

# Avec test χ²
python3 python/analyse.py --chi2 stats_full.csv resultat.svg

# Analyse complète
python3 python/analyse.py --chi2 --details stats_full.csv resultat.svg
```

### Étape 4 : Interpréter

Vérifier les indicateurs dans l'ordre :

1. **R²** : Corrélation globale
   - Si R² > 0.7 : bonne corrélation
   - Si R² < 0.5 : mauvaise corrélation

2. **Pente** : Biais systématique
   - Pente > 1.2 ou < 0.8 : biais important
   - Pente entre 0.9 et 1.1 : acceptable

3. **χ²/dof** : Significativité statistique
   - χ²/dof > 2 : rejet H₀ (biais significatif)
   - χ²/dof < 1.5 : acceptation H₀

4. **Outliers** : Biais locaux
   - Examiner les couples avec erreur relative > 100%
   - Vérifier s'il y a un motif (mêmes cartes, contre-mées, etc.)

### Étape 5 : Rédiger la Conclusion

Structure recommandée :

```
1. Présentation des résultats chiffrés
   - Pente = X, Ordonnée = Y, R² = Z
   - χ² = V, degrés de liberté = W, χ²/dof = Q

2. Interprétation
   - Conformité avec l'hypothèse d'uniformité
   - Significativité statistique

3. Constatations spécifiques
   - Outliers remarqués
   - Biais potentiels identifiés

4. Conclusion
   - Validation ou rejet de H₀
   - Recommandations éventuelles
```

---

## Exemple d'Interprétation

### Données Exemple
```
points = 123
pente = 1.05
ordonnee = 0.12
R² = 0.85
χ² = 145.6, dof = 121, χ²/dof = 1.20

TOP outliers :
- Carte A vs Carte B : erreur relative = 150%
- Carte C vs Carte D : erreur relative = 120%
```

### Conclusion Exemple
> "L'analyse de 123 couples d'archétypes révèle une forte corrélation entre 
> les rencontres observées et prévues (R² = 0.85). La pente de 1.05 indique 
> une légère sous-estimation du modèle, mais globalement acceptable.
>
> Le test χ² (χ²/dof = 1.20) suggère que les écarts ne sont pas statistiquement 
> significatifs au seuil de 5%. Nous ne rejetons donc pas l'hypothèse d'uniformité 
> du matchmaking.
>
> Cependant, deux couples montrent des écarts notables (>100%), suggérant 
> des biais locaux qui mériteraient une analyse plus approfondie."

---

## Annexes

### Commandes Utiles

#### Vérifier les compteurs Hadoop
```bash
hadoop job -history <job_id>
```

#### Extraire les top outliers
```bash
sort -t';' -k8 -n stats_full.csv | tail -20
```

#### Calculer la moyenne des prévisions
```bash
awk -F';' '{sum+=$8; count++} END {print sum/count}' stats_full.csv
```

### Ressources Complémentaires

- Rapport complet : `report/rapport.md`
- Slides : `slides/slides.md`
- Code source : `python/analyse.py`

---

*Dernière mise à jour : 2026-12-01*
