# Tests du backend

| Ce que vous voulez vérifier | Où aller |
| --- | --- |
| Démarrage du contexte Spring | [MddApiApplicationTests.java](java/com/openclassrooms/mddapi/MddApiApplicationTests.java) |
| Parcours HTTP et contrat OpenAPI sur MySQL | [Tests de l’API](java/com/openclassrooms/mddapi/api) |
| Règles internes du module d’identité | [Tests du module](java/com/openclassrooms/mddapi/identity/internal) |
| Frontières entre modules et accès aux données | [Tests d’architecture](java/com/openclassrooms/mddapi/architecture) |
| Temps de réponse du fil sous charge | [Scénario, commande et résultats k6](k6/README.md) |

## Exécuter les tests Java

Depuis `back/`, avec Docker accessible, lancer la suite et le contrôle de couverture JaCoCo. Le profil de test démarre une base MySQL jetable. [Configuration de test](resources/application-test.properties)

```bash
mise exec -- sh mvnw -B clean verify
```

Pour exécuter uniquement les tests du fil d’articles, passer le nom de la classe à Maven.

```bash
mise exec -- sh mvnw -B -Dtest=FeedApiTests test
```

Le test de charge se lance séparément. La [préparation Java des données](java/com/openclassrooms/mddapi/k6/FeedLoadFixtureIT.java) crée les lecteurs et les articles, puis [k6](k6/feed.js) mesure les appels HTTPS.
