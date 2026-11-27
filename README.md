# P5 · Monde de Dév (MDD)

MDD est le projet de réseau social pour développeurs d’ORION. Ce dépôt contient le starter fourni pour construire son MVP interne. Les parcours métier et la sécurité restent à développer.

## État du dépôt

| Partie | État actuel |
| --- | --- |
| `front/` | Angular 14 avec Angular Material. La seule route affiche l’accueil de démonstration. |
| `back/` | Spring Boot 2.7.3, Java 11, Web, JPA et pilote MySQL. Le seul test charge le contexte Spring. |
| Données et sécurité | Aucune base, authentification ou API métier n’est encore configurée dans le starter. |

La cible de conception étudiée pour le P5 est Angular 19, Java 21 et Spring Boot 3 avec NgRx et Spring Modulith si le découpage métier le justifie. Les manifestes et le code n’ont pas encore été migrés vers cette cible.

La [maquette MDD sur ordinateur et mobile](https://www.figma.com/design/ZdYicktMLu5xuwBtzmcvV4/Maquettes-MDD--desktop-et-mobile---Copy-?node-id=0-1) sert de référence pour les futurs parcours.

## Vérifier le starter

L’installation npm écrit dans le répertoire utilisé. Pour préserver le frontend fourni, effectuer les vérifications dans une copie temporaire depuis la racine du dépôt. Le starter Angular 14 utilise Node 16 dans cet exemple avec `mise`.

```bash
mdd_front_check=$(mktemp -d)
cp -R front/. "$mdd_front_check/"
cd "$mdd_front_check"
mise exec node@16.20.2 -- npm ci
mise exec node@16.20.2 -- npm run build
```

Le backend exige le JDK 11 indiqué dans son POM. `back/src/main/resources/application.properties` est vide. Fournir une base MySQL de test et les variables `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` et `SPRING_DATASOURCE_PASSWORD` avant d’exécuter le test de contexte ou de démarrer l’API. Depuis la racine du dépôt, dans un autre shell :

```bash
cd back
mise exec java@11 -- sh mvnw -B verify
```

Les règles de contribution figurent dans [CONTRIBUTING.md](CONTRIBUTING.md).
