# P5 · Monde de Dév (MDD)

MDD est le réseau social de développeurs d’ORION. Le premier parcours permet de se connecter avec un e-mail ou un nom d’utilisateur et de consulter le catalogue des thèmes. Chaque compte voit tous les thèmes, avec son propre état d’abonnement. L’inscription, la modification des abonnements, le profil et les articles appartiennent aux lots suivants. [Maquette ordinateur et mobile](https://www.figma.com/design/ZdYicktMLu5xuwBtzmcvV4/Maquettes-MDD--desktop-et-mobile---Copy-?node-id=0-1)

## Démarrer le parcours

Le projet cible une démonstration pédagogique isolée. Le frontend utilise Angular 19 et NgRx Signals avec Node 22. Le backend utilise Java 21, Spring Boot 3.5 et MySQL 8.4. Angular 19 et Spring Boot 3.5 ont atteint la fin du support communautaire. [Support Angular](https://angular.dev/reference/versions) · [Annonce Spring](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/)

1. Préparer un schéma MySQL 8.4.13.1 dédié à MDD et un compte ayant les droits de migration et de lecture/écriture sur ce schéma. Renseigner les variables `SPRING_DATASOURCE_URL` (par exemple `jdbc:mysql://127.0.0.1:3306/mdd`), `SPRING_DATASOURCE_USERNAME` et `SPRING_DATASOURCE_PASSWORD` dans le shell du backend.
2. Depuis la racine, démarrer l’API. Flyway crée les tables des comptes, des sessions, des thèmes et des abonnements au premier démarrage.

   ```bash
   cd back
   mise trust mise.toml
   mise install
   SERVER_ADDRESS=127.0.0.1 mise exec -- sh mvnw spring-boot:run
   ```

3. Dans un second terminal, démarrer le client depuis la racine. Ouvrir `https://localhost:4200` et accepter le certificat local du serveur de développement. Le proxy transmet `/api` à l’API sur `127.0.0.1:8080`. HTTPS permet au navigateur d’envoyer le cookie de session `Secure`.

   ```bash
   cd front
   mise trust mise.toml
   mise install
   mise exec -- npm ci
   mise exec -- npm start
   ```

## Préparer deux comptes de recette

Les migrations applicatives créent un schéma vide. Pour reproduire le parcours dans une **base de démonstration neuve**, choisir un mot de passe de recette et générer son hachage Argon2id. Exemple avec Bash, OpenSSL et l’outil en ligne de commande `argon2` du projet Argon2.

```bash
read -rsp 'Mot de passe de recette : ' MDD_E2E_PASSWORD
printf '\n'
printf '%s' "$MDD_E2E_PASSWORD" | argon2 "$(openssl rand -hex 16)" -id -m 14 -t 2 -p 1 -e
```

Dans le client MySQL connecté à la base de démonstration, remplacer `<hachage Argon2id>` par la chaîne encodée obtenue. Les deux comptes fictifs partagent le mot de passe uniquement pour cet essai.

```sql
START TRANSACTION;
SET @demo_hash = '<hachage Argon2id>';
INSERT INTO mdd_account (username, email, password_hash) VALUES
  ('alice', 'alice@example.test', @demo_hash),
  ('bob', 'bob@example.test', @demo_hash);
INSERT INTO mdd_topic (name, description) VALUES
  ('Java', 'Échanges autour du langage Java.'),
  ('TypeScript', 'Partager ses pratiques de typage.');
INSERT INTO mdd_subscription (account_id, topic_id)
SELECT a.id, t.id FROM mdd_account a CROSS JOIN mdd_topic t
WHERE a.username = 'alice' AND t.name = 'Java';
COMMIT;
```

Se connecter avec `alice`, puis avec `bob@example.test` après déconnexion. Tous deux voient Java et TypeScript. Seule Alice voit « Déjà abonné » sur Java. La fermeture du navigateur conserve la session jusqu’à son expiration. La déconnexion la révoque immédiatement.

## Vérifier le projet

**Backend.** Depuis `back/`, le wrapper exécute les contrôles Modulith et ArchUnit et les tests HTTP, CSRF, session et catalogue. Par défaut, Testcontainers démarre MySQL sur un moteur Docker accessible. Pour utiliser une instance MySQL existante, fournir explicitement `MDD_TEST_MYSQL_URL`, `MDD_TEST_MYSQL_USERNAME` et `MDD_TEST_MYSQL_PASSWORD` pour une **base dédiée aux tests, avec catalogue vide**, distincte de la démonstration. Flyway y applique les migrations.

```bash
mise exec -- sh mvnw -B clean verify
```

**Frontend.** Depuis `front/`, construire la version de production puis exécuter Jasmine avec Chrome ou Chromium. Définir `CHROME_BIN` si son exécutable n’est pas détecté.

```bash
mise exec -- npm run build
mise exec -- npm test -- --watch=false --browsers=ChromeHeadless --code-coverage
```

Les rapports de couverture sont disponibles après exécution dans `back/target/site/jacoco/index.html` et `front/coverage/front/index.html`.

**Parcours navigateur.** Garder les serveurs et la base de démonstration en fonctionnement. Depuis `front/`, reprendre le mot de passe de recette dans le shell, puis exécuter Playwright. Sur chaque format, le scénario à deux comptes utilise la vraie API. Un second scénario intercepte la lecture du catalogue pour reproduire une erreur réseau suivie d’une liste vide. Les captures sont écrites dans `dist/e2e-results/`.

```bash
export MDD_E2E_ACCOUNT_A=alice MDD_E2E_ACCOUNT_B=bob@example.test
export MDD_E2E_PASSWORD
mise exec -- npx playwright install chromium
mise exec -- npx playwright test
```

**Recette HTTP avec Postman.** Importer la collection, régler `baseUrl` sur l’origine HTTPS de la démonstration et saisir les identifiants fictifs dans des variables locales. Garder le gestionnaire de cookies actif. Après chaque `GET /api/csrf`, copier le champ `token` dans la valeur locale de `csrfToken` avant la prochaine écriture. Les sept requêtes vérifient l’accès anonyme, la connexion, le catalogue, la déconnexion et le refus de la session révoquée. [Collection Postman](back/postman/catalogue.postman_collection.json) · [Contrat OpenAPI](back/openapi.yaml) · [Conventions de contribution](CONTRIBUTING.md)
