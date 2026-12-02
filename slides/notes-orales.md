# Fil oral — soutenance PLE

Version de travail à synchroniser avec les résultats de l'étude des archétypes 1–8,
lancée sur l'échantillon 100K mais encore à confirmer.

## 1. Question et hypothèse — diapositive 2

« Nous avons étudié le matchmaking de Clash Royale. La question est de savoir si les
adversaires sont choisis indépendamment des decks, une fois leur popularité prise en
compte. Pour chaque paire de cartes, nous comparons le nombre observé au nombre attendu
sous indépendance, calculé à partir des fréquences marginales. Une pente observé/prévu
proche de 1 serait cohérente avec ce modèle. »

## 2. Données et qualité — diapositive 3

« Le jeu de données est constitué de parties en JSONL. Avant l'analyse, le pipeline
valide et normalise les enregistrements, supprime les doublons exacts, puis rapproche
les parties miroir grâce aux joueurs, au round et à des buckets temporels. Le résultat
est un enregistrement JSON par partie nettoyée. Les compteurs de nettoyage permettent
de rendre cette étape vérifiable. »

## 3. Méthode MapReduce — diapositive 4

« Nous avons séparé le traitement en nœuds, arêtes et statistiques. Les nœuds
comptabilisent les apparitions et victoires; les arêtes représentent les rencontres
avec une clé canonique non orientée. Un combiner réduit le volume local avant le
shuffle. Le job statistique charge ensuite les totaux des nœuds et calcule une valeur
attendue pour chaque arête. »

## 4. Résultat principal — diapositive 5

« Sur le master, qui contient 37,8 millions de lignes brutes, le pipeline conserve
37,6 millions de parties et produit 7 381 paires de cartes. La pente vaut 7,690 et le
coefficient R² vaut 0,973 : l'association linéaire est forte, mais la pente est loin
de 1. Cela indique que le modèle d'indépendance simple n'explique pas les rencontres.
Le ratio χ²/ddl est très grand, mais nous le présentons uniquement à titre descriptif :
nous n'avons pas calculé de p-value ni validé toutes les hypothèses d'un test formel. »

## 5. Lecture des graphiques — diapositives 6 et 7

« Chaque point représente une paire. L'axe horizontal est le nombre attendu et l'axe
vertical le nombre observé. La diagonale grise représente l'égalité; la droite rouge
est la régression. L'échantillon 100K sert à illustrer la méthode, tandis que le
graphique master montre que l'écart à la diagonale persiste à grande échelle. Les
auto-matchs comptent parmi les écarts les plus importants. »

## 6. Passage à l'échelle et archétypes — diapositive 8

« Les benchmarks size-1 vont de 151 secondes sur 100K à 458 secondes sur le master.
Avec huit cartes par deck, le mode taille 1 émet jusqu'à 64 occurrences d'arête par
partie. L'étude des sous-decks de tailles 1 à 8 considère jusqu'à 255 archétypes par
deck, soit jusqu'à 65 025 émissions d'arête par partie. Ce coût justifie de la mener
sur 100K plutôt que sur le master. »

**À compléter après la fin du job :** durée de l'étude 1–8, compteurs MapReduce,
nombre de nœuds/arêtes et résultats statistiques, puis comparaison avec le mode size-1.

## 7. Conclusion et limites — diapositives 8 et 9

« Le pipeline Hadoop permet de nettoyer les données et de mesurer les rencontres à
plusieurs échelles. Les résultats size-1 montrent un écart important avec l'hypothèse
d'indépendance, mais ils ne suffisent pas à établir une causalité ni à conclure par un
test statistique formel. L'étude 1–8 apporte une analyse plus fine des sous-decks; elle
doit être interprétée en tenant compte de son coût et de la taille de l'échantillon.
Une suite possible est de construire un test statistique adapté aux comptes et à leurs
dépendances, puis de remplacer les identifiants de cartes par leurs noms. »

## Questions probables

- **Pourquoi nettoyer les parties miroir ?** Pour ne pas compter deux fois une même
  rencontre enregistrée dans l'ordre inverse.
- **Pourquoi une arête non orientée ?** L'analyse porte sur l'association des deux
  archétypes; les victoires sont conservées séparément.
- **Pourquoi ne pas conclure avec le χ²/ddl ?** Le ratio seul ne fournit pas une
  p-value et ses hypothèses ne sont pas vérifiées ici.
- **Pourquoi l'étude 1–8 est-elle limitée à 100K ?** Le nombre d'émissions d'arêtes
  croît comme le carré du nombre d'archétypes produits par deck.
