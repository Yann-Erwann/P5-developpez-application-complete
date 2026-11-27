# P5 · Monde de Dév (MDD)

MDD est le réseau social de développeurs d’ORION. Le premier parcours permet de se connecter avec un e-mail ou un nom d’utilisateur et de consulter le catalogue des thèmes. Chaque compte voit tous les thèmes, avec son propre état d’abonnement. L’inscription, la modification des abonnements, le profil et les articles appartiennent aux lots suivants. [Maquette ordinateur et mobile](https://www.figma.com/design/ZdYicktMLu5xuwBtzmcvV4/Maquettes-MDD--desktop-et-mobile---Copy-?node-id=0-1)

## Démarrer le parcours

Le projet cible une démonstration pédagogique isolée. Le frontend utilise Angular 19 et NgRx Signals avec Node 22. Le backend utilise Java 21, Spring Boot 3.5 et MySQL 8.4. Angular 19 et Spring Boot 3.5 ont atteint la fin du support communautaire. [Support Angular](https://angular.dev/reference/versions) · [Annonce Spring](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/)

1. Depuis la racine du dépôt, démarrer MySQL 8.4.13.1 dans Docker avec Compose. Le serveur et le client SQL sont fournis par l’image du projet. À la première utilisation, créer les deux mots de passe dans un dossier privé hors du dépôt. Si un volume MDD existe déjà, reprendre ses fichiers de secrets avant de lancer ces commandes.

   ```bash
   export MDD_MYSQL_SECRETS_DIR="${MDD_MYSQL_SECRETS_DIR:-$HOME/.config/mdd/mysql}"
   (
     set -eu
     umask 077
     mkdir -p "$MDD_MYSQL_SECRETS_DIR"
     for secret in root-password app-password; do
       if [ ! -e "$MDD_MYSQL_SECRETS_DIR/$secret" ]; then
         openssl rand -hex -out "$MDD_MYSQL_SECRETS_DIR/$secret" 32
       fi
     done
   )
   docker compose -f compose.yaml up -d --wait mysql
   ```

   Compose attend qu’une requête SQL du compte `mdd` réussisse dans la base `mdd`. Le port publié est `127.0.0.1:3307`. S’il est occupé, définir par exemple `export MDD_MYSQL_PORT=3308` avant le démarrage. Le volume Docker `mdd_mysql-data` conserve les données. MySQL crée les comptes à la première initialisation du volume.

   Sur un poste où Docker exige `sudo`, transmettre explicitement le chemin des secrets du compte utilisateur. Depuis la racine, les commandes équivalentes sont les suivantes. Le fichier `compose.env` contient uniquement le chemin et le port.

   ```bash
   printf 'MDD_MYSQL_SECRETS_DIR=%s\nMDD_MYSQL_PORT=%s\n' \
     "$MDD_MYSQL_SECRETS_DIR" "${MDD_MYSQL_PORT:-3307}" > "$MDD_MYSQL_SECRETS_DIR/compose.env"
   sudo docker compose --env-file "$MDD_MYSQL_SECRETS_DIR/compose.env" -f compose.yaml up -d --wait mysql
   ```

   Utiliser le même préfixe `sudo docker compose --env-file "$MDD_MYSQL_SECRETS_DIR/compose.env" -f compose.yaml` pour les commandes `exec`, `ps` et `stop` de ce guide.

2. Dans le même terminal, démarrer l’API. Flyway crée les tables des comptes, des sessions, des thèmes et des abonnements.

   ```bash
   cd back
   mise trust mise.toml
   mise install
   export SPRING_DATASOURCE_URL="jdbc:mysql://127.0.0.1:${MDD_MYSQL_PORT:-3307}/mdd?sslMode=REQUIRED"
   export SPRING_DATASOURCE_USERNAME=mdd
   export SPRING_DATASOURCE_PASSWORD="$(cat "$MDD_MYSQL_SECRETS_DIR/app-password")"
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

Pour arrêter MySQL en conservant le volume, exécuter `docker compose -f compose.yaml stop mysql` depuis la racine. La commande `up` ci-dessus réutilise le volume et les comptes.

## Préparer deux comptes de recette

Les migrations applicatives créent un schéma vide. Pour reproduire le parcours dans une **base de démonstration neuve**, choisir un mot de passe de recette et générer son hachage Argon2id. Exemple avec Bash, OpenSSL et l’outil en ligne de commande `argon2` du projet Argon2.

```bash
read -rsp 'Mot de passe de recette : ' MDD_E2E_PASSWORD
printf '\n'
printf '%s' "$MDD_E2E_PASSWORD" | argon2 "$(openssl rand -hex 16)" -id -m 14 -t 2 -p 1 -e
```

Depuis la racine du dépôt, ouvrir le client SQL du conteneur.

```bash
docker compose -f compose.yaml exec mysql sh -c 'export MYSQL_PWD="$(cat /run/secrets/mysql_app_password)"; exec mysql --protocol=TCP --host=127.0.0.1 --ssl-mode=REQUIRED --user=mdd --database=mdd'
```

Dans ce client, remplacer `<hachage Argon2id>` par la chaîne encodée obtenue. Les deux comptes fictifs partagent le mot de passe uniquement pour cet essai.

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

**Backend.** Depuis `back/`, le wrapper exécute les contrôles Modulith et ArchUnit et les tests HTTP, CSRF, session et catalogue. Il faut un moteur Docker accessible. Testcontainers lance un conteneur MySQL 8.4.13.1 éphémère avec son propre schéma, sur lequel Flyway applique les migrations. La suite peut être lancée même lorsque la démonstration Compose est arrêtée.

```bash
mise exec -- sh mvnw -B clean verify
```

Si le processus Java ne peut pas ouvrir le socket Docker, la suite accepte aussi un conteneur MySQL jetable démarré avec la CLI Docker. Dans ce cas, exporter son URL JDBC dans `MDD_TEST_MYSQL_URL`, son utilisateur dans `MDD_TEST_MYSQL_USERNAME` et son mot de passe dans `MDD_TEST_MYSQL_PASSWORD`. Utiliser un conteneur distinct avec un schéma vide réservé aux tests. Le volume de démonstration reste dédié aux données MDD.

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
