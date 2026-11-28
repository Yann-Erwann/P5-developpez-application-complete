# Mesures du fil du 28 novembre 2026

Les deux piles ont tourné successivement sur la même machine Linux amd64 (Xeon E5-2670 v3, 8 processeurs disponibles). Chacune avait sa propre base neuve. Le client JUnit de `c10b716` utilise Java 21.0.13.1+2. Le moteur Docker est en version 29.9.1, Compose en 5.6.0 et le serveur MySQL renvoie 8.4.13. Les deux passages utilisent la même image MySQL, `8c233bad33d5`. [Protocole et jeu de données](../src/test/k6/README.md)

La référence `a19666b` précède les sondes applicatives. La révision `6607f8d` les inclut. Les deux versions servent la même requête de fil avec les mêmes index. [Diff des révisions](https://github.com/Yann-Erwann/P5-developpez-application-complete/compare/a19666b54dd374e1b333877761e091a7b62694d1...6607f8d63ade3205db2b6c564b8fc59f0dd25be0)

| Révision | Lectures réussies | Erreurs | Lectures/s | Médiane | p95 |
| --- | ---: | ---: | ---: | ---: | ---: |
| `a19666b` | 15 783 | 0 | 262,9 | 73,4 ms | 109,1 ms |
| `6607f8d` | 15 580 | 0 | 259,4 | 74,5 ms | 110,0 ms |

Le p95 augmente de 0,9 ms sur cette paire. Il faut plusieurs passages dans les deux ordres pour distinguer cet écart de la variabilité du poste. Aucun seuil de latence n’a été retenu pour la CI.

## Passage de JUnit à k6

Sur la même révision applicative `8f5bf9c`, chaque générateur a lu la première page en HTTP/1.1 sur sa propre pile neuve. Chaque essai utilise 20 comptes, 10 000 articles, les deux tris et une fenêtre de 60 secondes après échauffement. Chaque réponse comptabilisée contient les 20 identifiants attendus. [Scénario k6](../src/test/k6/feed.js)

| Générateur | Lectures réussies | Erreurs | Lectures/s | Médiane | p95 |
| --- | ---: | ---: | ---: | ---: | ---: |
| JUnit | 15 458 | 0 | 257,4 | 75,7 ms | 108,7 ms |
| k6 2.4.0 | 15 396 | 0 | 256,4 | 75 ms | 110 ms |

Cette paire valide la reprise du parcours par k6. Les mesures de durée de k6 sont arrondies à la milliseconde par le scénario. Un essai indépendant avec des réponses synthétiques a compté une page valide, une erreur HTTP, une erreur de transport et une page invalide. k6 a produit le rapport et renvoyé le code 99.

## Plans MySQL

Pour chacun des deux tris, MySQL parcourt les 10 000 lignes de `mdd_article`. Le filtre en retient 6 667 pour les thèmes suivis. Le tri fournit les 21 lignes demandées, puis les jointures retrouvent le thème et l’auteur par clé primaire. L’API livre les 20 premiers articles et utilise le vingt-et-unième pour renseigner `hasNext`. Sur ces données, l’optimiseur choisit un parcours complet malgré la présence de l’index `ix_article_topic_date`.

Les arbres ci-dessous proviennent de l’exécution de `EXPLAIN ANALYZE` sur le SQL échantillonné après chaque passage. Les temps sont en millisecondes.

### a19666b · ASC

```text
-> Limit: 21 row(s)  (cost=6346 rows=21) (actual time=14.1..14.1 rows=21 loops=1)
    -> Nested loop inner join  (cost=6346 rows=9800) (actual time=14.1..14.1 rows=21 loops=1)
        -> Nested loop inner join  (cost=3699 rows=9800) (actual time=14.1..14.1 rows=21 loops=1)
            -> Sort: a.created_at, a.id  (cost=1052 rows=9800) (actual time=14.1..14.1 rows=21 loops=1)
                -> Filter: (a.topic_id in (1,2))  (cost=1052 rows=9800) (actual time=0.0224..7.4 rows=6667 loops=1)
                    -> Table scan on a  (cost=1052 rows=9800) (actual time=0.0206..6.31 rows=10000 loops=1)
            -> Single-row index lookup on t using PRIMARY (id=a.topic_id)  (cost=0.25 rows=1) (actual time=0.00155..0.00158 rows=1 loops=21)
        -> Single-row index lookup on u using PRIMARY (id=a.author_id)  (cost=0.25 rows=1) (actual time=0.00132..0.00136 rows=1 loops=21)
```

### a19666b · DESC

```text
-> Limit: 21 row(s)  (cost=6346 rows=21) (actual time=13.7..13.8 rows=21 loops=1)
    -> Nested loop inner join  (cost=6346 rows=9800) (actual time=13.7..13.8 rows=21 loops=1)
        -> Nested loop inner join  (cost=3699 rows=9800) (actual time=13.7..13.8 rows=21 loops=1)
            -> Sort: a.created_at DESC, a.id DESC  (cost=1052 rows=9800) (actual time=13.7..13.7 rows=21 loops=1)
                -> Filter: (a.topic_id in (1,2))  (cost=1052 rows=9800) (actual time=0.0183..7.29 rows=6667 loops=1)
                    -> Table scan on a  (cost=1052 rows=9800) (actual time=0.0166..6.19 rows=10000 loops=1)
            -> Single-row index lookup on t using PRIMARY (id=a.topic_id)  (cost=0.25 rows=1) (actual time=0.0015..0.00154 rows=1 loops=21)
        -> Single-row index lookup on u using PRIMARY (id=a.author_id)  (cost=0.25 rows=1) (actual time=0.00133..0.00137 rows=1 loops=21)
```

### 6607f8d · ASC

```text
-> Limit: 21 row(s)  (cost=6346 rows=21) (actual time=14.3..14.4 rows=21 loops=1)
    -> Nested loop inner join  (cost=6346 rows=9800) (actual time=14.3..14.3 rows=21 loops=1)
        -> Nested loop inner join  (cost=3699 rows=9800) (actual time=14.3..14.3 rows=21 loops=1)
            -> Sort: a.created_at, a.id  (cost=1052 rows=9800) (actual time=14.3..14.3 rows=21 loops=1)
                -> Filter: (a.topic_id in (1,2))  (cost=1052 rows=9800) (actual time=0.019..7.45 rows=6667 loops=1)
                    -> Table scan on a  (cost=1052 rows=9800) (actual time=0.012..6.31 rows=10000 loops=1)
            -> Single-row index lookup on t using PRIMARY (id=a.topic_id)  (cost=0.25 rows=1) (actual time=0.00166..0.0017 rows=1 loops=21)
        -> Single-row index lookup on u using PRIMARY (id=a.author_id)  (cost=0.25 rows=1) (actual time=0.00143..0.00147 rows=1 loops=21)
```

### 6607f8d · DESC

```text
-> Limit: 21 row(s)  (cost=6346 rows=21) (actual time=13.8..13.9 rows=21 loops=1)
    -> Nested loop inner join  (cost=6346 rows=9800) (actual time=13.8..13.9 rows=21 loops=1)
        -> Nested loop inner join  (cost=3699 rows=9800) (actual time=13.8..13.8 rows=21 loops=1)
            -> Sort: a.created_at DESC, a.id DESC  (cost=1052 rows=9800) (actual time=13.8..13.8 rows=21 loops=1)
                -> Filter: (a.topic_id in (1,2))  (cost=1052 rows=9800) (actual time=0.0156..7.31 rows=6667 loops=1)
                    -> Table scan on a  (cost=1052 rows=9800) (actual time=0.014..6.23 rows=10000 loops=1)
            -> Single-row index lookup on t using PRIMARY (id=a.topic_id)  (cost=0.25 rows=1) (actual time=0.00146..0.00149 rows=1 loops=21)
        -> Single-row index lookup on u using PRIMARY (id=a.author_id)  (cost=0.25 rows=1) (actual time=0.00128..0.00132 rows=1 loops=21)
```
