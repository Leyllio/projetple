# Fil oral — soutenance PLE

Version de travail alignée sur les résultats finaux de l'étude des archétypes 1–8
sur l'échantillon 100K (`stats-agg`, 957 s).

## 1. Question et hypothèse — diapositive 2

« Nous avons étudié le matchmaking de Clash Royale. La question est de savoir si les
adversaires sont choisis indépendamment des decks, une fois leur popularité prise en
compte. Pour chaque paire de cartes, nous comparons le nombre observé au nombre attendu
sous indépendance, calculé à partir des fréquences marginales. Une pente observé/prévu
proche de 1 serait cohérente avec ce modèle. »

## 2. Données et qualité — diapositive 3

« Le jeu de données est constitué de parties en JSONL. Avant l'analyse, le pipeline
valide et normalise les enregistrements, supprime les doublons exacts, puis rapproche
les parties miroir grâce à la paire de decks, au round et à des buckets temporels. Le résultat
est un enregistrement JSON par partie nettoyée. Les compteurs de nettoyage permettent
de rendre cette étape vérifiable. »

## 3. Méthode MapReduce — diapositive 4

« Nous avons séparé le traitement en nœuds, arêtes et statistiques. Les nœuds
comptabilisent les apparitions et victoires; les arêtes représentent les rencontres
avec une clé canonique non orientée. Un combiner réduit le volume local avant le
shuffle. Le job statistique charge ensuite les totaux des nœuds et calcule une valeur
attendue pour chaque arête. »

## 4. Résultat principal — diapositive 6

« Sur le master, qui contient 37,8 millions de lignes brutes, le pipeline conserve
37,6 millions de parties. En mode cartes, il produit 7 381 paires, avec une pente de 7,690
et un R² de 0,973. En mode decks complets, il produit 31 182 348 paires, avec une pente de
1,149610 et un R² de 0,870. Dans les deux cas, l'écart à la diagonale est massif : le modèle
d'indépendance simple n'explique pas les rencontres. Le χ²/ddl vaut 1 992 527 en cartes et
1 175 715 en decks complets ; nous le présentons à titre descriptif, sans p-value ni
validation complète des hypothèses. »

## 5. Lecture des graphiques — diapositives 7 à 9

« Chaque point représente une paire. L'axe horizontal est le nombre attendu et l'axe
vertical le nombre observé. La diagonale grise représente l'égalité; la droite rouge
est la régression. L'échantillon 100K sert à illustrer la méthode, tandis que les deux
graphiques master montrent que l'écart à la diagonale persiste à grande échelle, en cartes
comme en decks complets. En decks complets, les couples rares sont parfois observés plus de
trente fois au-dessus de l'attendu. »

## 6. Passage à l'échelle et archétypes — diapositive 10

« Les benchmarks size-1 vont de 147 secondes sur 100K à 326 secondes sur le master après
combinaison en mémoire et compression du shuffle, contre 458 secondes avant optimisation.
Avec huit cartes par deck, le mode taille 1 émet jusqu'à 64 occurrences d'arête par
partie. L'étude des sous-decks de tailles 1 à 8 considère jusqu'à 255 archétypes par
deck, soit jusqu'à 65 025 émissions d'arête par partie. Ce coût justifie de la mener
sur 100K plutôt que sur le master.

Le graphe 1–8 du 100K contient 5 811 543 nœuds et 4 154 904 411 arêtes. Il a été calculé
avec l'ancienne clé de déduplication ; l'écart avec la clé decks est marginal (3 parties sur
98 177) et n'a pas justifié un re-run complet, trop coûteux. Le job agrégé
`stats-agg` l'a traité en 957 secondes sans échec, avec seulement 50 592 records de sortie
de map grâce au cache localisé et au formatage paresseux des outliers. Le résumé exact
donne une pente de 256,284, une ordonnée de 0,898, un R² de 0,959 et un χ²/ddl de
1 161 048,6 pour 4,154 904 411 paires. En mode size-1 sur le même jeu, la pente est 7,647
et le R² 0,9716 : la pente 1–8 est bien plus grande car les espérances des sous-decks sont
minuscules (moyenne 0,002489), donc la régression est dominée par les paires rares. Les
premiers outliers absolus sont des paires de cartes seules comme `5a;62` et `62;65`,
attendues vers 25 mais observées plus de 6 600 fois. Le χ²/ddl reste descriptif, sans
p-value. »

## 7. Conclusion et limites — diapositive 10

« Le pipeline Hadoop permet de nettoyer les données et de mesurer les rencontres à
plusieurs échelles. Les résultats en cartes et en decks complets montrent un écart important
avec l'hypothèse d'indépendance, mais ils ne suffisent pas à établir une causalité ni à
conclure par un test statistique formel. L'étude 1–8 apporte une analyse plus fine des sous-decks; elle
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
