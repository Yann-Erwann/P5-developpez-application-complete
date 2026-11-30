# P5 · Monde de Dév (MDD)

MDD est le réseau social de développeurs d’ORION. Après connexion, le fil **Articles** affiche les publications des thèmes suivis. Le menu donne accès au catalogue **Thèmes** et au **Profil**, où le titulaire peut gérer ses identifiants et ses abonnements. Depuis le fil, un membre peut publier un article, ouvrir son détail et participer à la discussion. [Maquette ordinateur et mobile](https://www.figma.com/design/ZdYicktMLu5xuwBtzmcvV4/Maquettes-MDD--desktop-et-mobile---Copy-?node-id=0-1)

Les valeurs et styles partagés par l'interface sont décrits dans les [fondations visuelles](front/src/styles/README.md).

Le registre des décisions d’architecture explique les choix du MVP, les options examinées et les tests qui permettent de les vérifier. [Consulter les ADR](adr/README.md)

La Javadoc permet d’explorer les modules du backend et de rechercher une classe ou une méthode. [Ouvrir la Javadoc MDD](https://yann-erwann.github.io/P5-developpez-application-complete/) · [Rechercher dans l’API Java](https://yann-erwann.github.io/P5-developpez-application-complete/search.html)

## Démarrer le parcours

Pour l’exploitation du MVP sur VM, le [guide de supervision continue](docker/monitoring/README.md) décrit la collecte Docker, MySQL, Spring et Caddy, les sondes hors de la VM et le raccordement des alertes.

Le projet cible une démonstration pédagogique isolée. Le frontend utilise Angular 21 LTS et NgRx Signals 21 avec Node 22. Le backend utilise Java 21, Spring Boot 3.5 et MySQL 8.4. Spring Boot 3.5 a atteint la fin du support communautaire. Deux avis Spring MVC restent ouverts sur cette branche. [Choix de maintenance et vérifications](adr/0007-maintenance-dependances.md)

### Préparer les secrets

Depuis la racine du dépôt, créer les deux fichiers privés à la première utilisation. Si la base MDD existe déjà, utiliser les fichiers associés à son volume. Le compte qui possède le fichier `app-password` doit pouvoir le lire depuis le conteneur de l’API.

```bash
export MDD_MYSQL_SECRETS_DIR="${MDD_MYSQL_SECRETS_DIR:-$HOME/.config/mdd/mysql}"
export MDD_API_UID="$(id -u)"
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
```

Sur un poste où Docker exige `sudo`, reprendre le fichier `compose.env` de la démonstration. Pour un poste neuf, le créer une fois avec la commande suivante. Pour un fichier existant, conserver ses valeurs et vérifier que `MDD_API_UID` correspond au propriétaire du secret si son UID diffère de 1000.

```bash
if [ ! -e "$MDD_MYSQL_SECRETS_DIR/compose.env" ]; then
  (umask 077
   printf 'MDD_MYSQL_SECRETS_DIR=%s\nMDD_MYSQL_PORT=%s\nMDD_HTTPS_PORT=%s\nMDD_API_UID=%s\n' \
     "$MDD_MYSQL_SECRETS_DIR" "${MDD_MYSQL_PORT:-3307}" "${MDD_HTTPS_PORT:-8443}" "$MDD_API_UID" \
     > "$MDD_MYSQL_SECRETS_DIR/compose.env")
fi
```

Dans les commandes ci-dessous, utiliser alors le préfixe `sudo docker compose --env-file "$MDD_MYSQL_SECRETS_DIR/compose.env" -f docker/compose.yaml`.

### Déployer l’application complète avec Docker Compose

Depuis la racine, Docker avec Compose et BuildKit construit le JAR Spring et les fichiers Angular avec les versions de Java et Node du projet. Flyway applique les migrations au démarrage de l’API. Pour reproduire une livraison, utiliser la même révision Git. [Images de construction et d’exécution](docker/Dockerfile)

```bash
docker compose -f docker/compose.yaml up -d --build --wait
docker compose -f docker/compose.yaml ps
```

Ouvrir **https://localhost:8443**. Caddy sert l’application et transmet `/api` à Spring. Le certificat local est signé par l’autorité propre à cette démonstration. Pour vérifier HTTPS sans désactiver la validation TLS, copier **le certificat public** de cette autorité, puis demander la page d’inscription.

```bash
docker compose -f docker/compose.yaml exec -T web cat /data/caddy/pki/authorities/local/root.crt > "$MDD_MYSQL_SECRETS_DIR/mdd-local-ca.crt"
curl --cacert "$MDD_MYSQL_SECRETS_DIR/mdd-local-ca.crt" --fail -H 'Accept: text/html' \
  "https://localhost:${MDD_HTTPS_PORT:-8443}/register" -o /dev/null
```

Pour la recette navigateur, approuver ce certificat dans un profil de démonstration dédié. Créer un compte, se connecter et ouvrir le fil. Le port HTTPS et le port MySQL sont publiés sur la boucle locale. En cas de conflit, choisir `MDD_HTTPS_PORT` ou `MDD_MYSQL_PORT` avant le lancement et employer les mêmes valeurs pour la vérification. L’API est accessible par le frontal.

Pour arrêter la pile, exécuter `docker compose -f docker/compose.yaml stop`. Relancer la commande `up` ci-dessus pour retrouver les comptes dans `mdd_mysql-data` et la même autorité HTTPS dans `mdd_web-data`. Pour diagnostiquer un service, consulter par exemple `docker compose -f docker/compose.yaml logs --tail=60 api`. Le changement des mots de passe d’une base déjà initialisée requiert une rotation dans MySQL.

Avant une mise à jour, sauvegarder MySQL avec la révision déployée. La procédure de retour arrière restaure cette sauvegarde sur une pile isolée et vérifie la reconnexion d’un membre. [Sauvegarde et restauration](docker/README.md)

### Vérifier la santé de la pile

Depuis la racine, consulter les deux sondes internes avec les commandes suivantes. Une sonde répond avec le seul champ `status`.

```bash
docker compose -f docker/compose.yaml ps
docker compose -f docker/compose.yaml exec -T api curl -sS -w ' HTTP %{http_code}\n' http://127.0.0.1:8080/actuator/health/liveness
docker compose -f docker/compose.yaml exec -T api curl -sS -w ' HTTP %{http_code}\n' http://127.0.0.1:8080/actuator/health/readiness
```

En fonctionnement normal, les deux sondes renvoient `UP` et HTTP 200. Si MySQL s’arrête pendant l’exécution, la vie reste à 200 et la disponibilité passe à `DOWN` et HTTP 503. Après détection, Caddy renvoie 503 sur les routes de l’API et continue de servir Angular. Il reprend le trafic au retour de MySQL. Un appel anonyme à `/api/me` reçoit alors de nouveau 401 et un membre peut se connecter. Le workflow de déploiement reproduit cet essai sur sa propre base. [Décision et délais de détection](adr/0009-sondes-de-sante.md)

### Démarrer Angular et Spring depuis les sources

1. Démarrer uniquement MySQL 8.4.13.1 avec `docker compose -f docker/compose.yaml up -d --wait mysql`. Le serveur et le client SQL sont fournis par l’image du projet. Le port MySQL par défaut est `127.0.0.1:3307`.

2. Dans le même terminal, démarrer l’API. Flyway crée les tables des comptes, des sessions, des thèmes, des abonnements, des articles et des commentaires.

   ```bash
   cd back
   mise trust mise.toml
   mise install
   export SPRING_DATASOURCE_URL="jdbc:mysql://127.0.0.1:${MDD_MYSQL_PORT:-3307}/mdd?sslMode=REQUIRED"
   export SPRING_DATASOURCE_USERNAME=mdd
   export SPRING_DATASOURCE_PASSWORD="$(cat "$MDD_MYSQL_SECRETS_DIR/app-password")"
   DEBUG=false TRACE=false SERVER_ADDRESS=127.0.0.1 mise exec -- sh mvnw spring-boot:run
   ```

   Ces deux réglages désactivent le débogage et les traces pour ce lancement. L’API fixe également les journaux Spring Web et JDBC Core au niveau INFO. Un test de connexion et de lecture du profil contrôle que l’e-mail, le mot de passe, le cookie et le jeton CSRF témoins restent absents des journaux, même avec le débogage général de Spring Boot activé. [Test de confidentialité](back/src/test/java/com/openclassrooms/mddapi/api/ProfileLoggingTests.java)

3. Dans un second terminal, démarrer le client depuis la racine. Ouvrir `https://localhost:4200` et accepter le certificat local du serveur de développement. Le proxy transmet `/api` à l’API sur `127.0.0.1:8080`. HTTPS permet au navigateur d’envoyer le cookie de session `Secure`.

   ```bash
   cd front
   mise trust mise.toml
   mise install
   mise exec -- npm ci
   mise exec -- npm start
   ```

Pour arrêter MySQL en conservant le volume, exécuter `docker compose -f docker/compose.yaml stop mysql` depuis la racine. La commande `up` ci-dessus réutilise le volume et les comptes.

**TypeScript dans VS Code.** Ouvrir la racine du dépôt puis, après `npm ci` dans `front/`, ouvrir un fichier `.ts`. Dans la palette, lancer `TypeScript: Select TypeScript Version` et choisir `Use Workspace Version`. La version attendue est celle du [manifeste Angular](front/package.json), soit 5.9.3 pour cette remise.

## FAQ utilisateur

### Créer un compte

Ouvrir l’accueil et choisir **S’inscrire**. Saisir un nom d’utilisateur, un e-mail et un mot de passe d’au moins huit caractères contenant une minuscule, une majuscule, un chiffre et un caractère spécial. Une fois le compte créé, se connecter avec le nom d’utilisateur ou l’e-mail pour accéder au fil.

Si un identifiant est indisponible, vérifier les deux champs. Un nom d’utilisateur peut contenir `@`. Un e-mail et un nom d’utilisateur appartenant à deux personnes différentes doivent donc rester distincts, même si seule la casse change.

### Modifier son profil

Depuis **Profil**, modifier le nom d’utilisateur ou l’e-mail, puis choisir **Sauvegarder**. Le compte conserve ses abonnements et ses sessions ouvertes. Si un identifiant est déjà utilisé, le formulaire conserve la saisie pour la corriger.

Pour changer le mot de passe, entrer le nouveau, confirmer le mot de passe actuel et sauvegarder. Chaque appareil devra se reconnecter. Le client appelle `PATCH /api/me` avec les seuls champs modifiés et le jeton CSRF de sa session. [Contrat et réponses HTTP](back/openapi.yaml)

### Suivre ou quitter un thème

Dans **Thèmes**, choisir **S’abonner** sur la carte souhaitée. Après confirmation de l’API, le bouton devient **Déjà abonné** et se désactive. Dans **Profil → Abonnements**, choisir **Se désabonner** pour retirer la carte. Le thème redevient disponible dans le catalogue. Ces actions sont conservées au rechargement et concernent uniquement le compte connecté.

### Pourquoi mon fil est-il vide et comment le remplir ?

Dans **Articles**, les publications des thèmes suivis apparaissent de la plus récente à la plus ancienne. **Trier par date** inverse l’ordre et revient à la première page. Le fil affiche 20 articles par page. Un compte sans publication dans ses abonnements peut ouvrir **Consulter les thèmes** depuis le fil vide.

### Publier et commenter un article

Dans **Articles**, choisir **Créer un article**. Sélectionner un thème du catalogue, saisir le titre (255 caractères au maximum) et le contenu (10 000 caractères au maximum), puis choisir **Créer**. Le détail s’ouvre avec le texte complet, le thème, le nom de l’auteur connecté et la date de publication.

Un membre peut publier dans un thème avant de s’y abonner. Pour retrouver ensuite l’article dans son fil, suivre ce thème. Le titre dans le fil ouvre le détail. Les membres connectés peuvent aussi l’ouvrir directement par son adresse. Les commentaires y figurent dans l’ordre de publication, par pages de 20. Les boutons sous la discussion permettent de changer de page en conservant un brouillon.

Sous **Commentaires**, saisir le texte puis choisir **Envoyer le commentaire** (l’icône en forme d’avion en papier). Chaque commentaire accepte jusqu’à 10 000 caractères et appartient à l’article ouvert. Un membre peut envoyer dix commentaires par minute, tous articles confondus. Le nom du membre connecté et la date de publication apparaissent automatiquement. Au clavier, appuyer sur Tab pour atteindre le bouton, puis sur Entrée ou Espace pour envoyer le commentaire. [Contrat HTTP](back/openapi.yaml)

### Qui voit mon e-mail et comment me déconnecter ?

Les autres membres voient votre nom sur vos articles et commentaires. Votre e-mail se consulte dans votre profil. Sur un poste partagé, choisissez **Se déconnecter** dans la navigation, accessible depuis le menu sur mobile. Fermer la fenêtre conserve la session.

### Où sont conservées mes données de démonstration ?

Utilisez un pseudo, un e-mail et des contenus fictifs. Le serveur enregistre le profil, les abonnements, les articles et les commentaires dans MySQL pour afficher votre fil et les discussions. La base conserve une empreinte de votre mot de passe. Le navigateur reçoit un cookie de session. En recette, la session expire après 24 h d’inactivité ou sept jours après la connexion, à la première échéance atteinte.

Les comptes et contenus persistent dans le volume de démonstration après son arrêt. Vous pouvez modifier votre pseudo et votre e-mail dans **Profil**. Pour faire retirer un compte ou un contenu de démonstration, signalez-le à la personne qui organise la séance en indiquant le pseudo ou l’article concerné. Gardez votre mot de passe et votre cookie privés. Pour l’ouverture à de vrais utilisateurs, ORION doit désigner le contact chargé des demandes et fixer les durées de conservation et de purge des comptes, contenus et journaux.

## Routes de l’API

Le client et l’API partagent la même origine HTTPS. Le client récupère un jeton CSRF avant chaque écriture et le transmet dans l’en-tête `X-CSRF-TOKEN`. Le contrat précise les champs, les limites et les réponses d’erreur. [Contrat OpenAPI](back/openapi.yaml)

| Route | Utilisation |
| --- | --- |
| `GET /api/csrf` | Obtenir le jeton associé à la session. |
| `POST /api/users` | Créer un compte depuis l’accueil. |
| `POST /api/session`, `DELETE /api/session` | Se connecter et se déconnecter. |
| `GET /api/me`, `PATCH /api/me` | Consulter ou modifier son profil. |
| `GET /api/topics` | Consulter le catalogue ou ses abonnements avec `subscribed=true`. |
| `PUT /api/me/subscriptions/{topicId}`, `DELETE /api/me/subscriptions/{topicId}` | Suivre ou quitter un thème. |
| `GET /api/feed` | Lire son fil paginé dans l’ordre choisi. |
| `POST /api/articles` | Publier dans un thème. |
| `GET /api/articles/{id}` | Lire un article et sa discussion. |
| `POST /api/articles/{id}/comments` | Ajouter un commentaire à un article. |

## Préparer le catalogue et le fil de recette

Sur une **base de démonstration neuve**, créer deux comptes fictifs via le formulaire avec les noms `alice` et `bob` et les e-mails `alice@example.test` et `bob@example.test`. Le scénario Playwright du catalogue utilise un même mot de passe pour ces deux comptes de test. Depuis la racine du dépôt, ouvrir ensuite le client SQL du conteneur.

```bash
docker compose -f docker/compose.yaml exec mysql sh -c 'export MYSQL_PWD="$(cat /run/secrets/mysql_app_password)"; exec mysql --default-character-set=utf8mb4 --protocol=TCP --host=127.0.0.1 --ssl-mode=REQUIRED --user=mdd --database=mdd'
```

Insérer les thèmes, abonner Alice à Java et créer trois articles datés. Le fil d’Alice contient les deux articles Java. Celui de Bob est vide.

```sql
START TRANSACTION;
INSERT INTO mdd_topic (name, description) VALUES
  ('Java', 'Échanges autour du langage Java.'),
  ('TypeScript', 'Partager ses pratiques de typage.');
INSERT INTO mdd_subscription (account_id, topic_id)
SELECT a.id, t.id FROM mdd_account a CROSS JOIN mdd_topic t
WHERE a.username = 'alice' AND t.name = 'Java';
INSERT INTO mdd_article (topic_id, author_id, title, body, created_at)
SELECT t.id, a.id, 'Java ancien', 'Une première discussion sur les interfaces.', '2026-10-01 12:00:00'
FROM mdd_topic t CROSS JOIN mdd_account a WHERE t.name = 'Java' AND a.username = 'alice'
UNION ALL
SELECT t.id, a.id, 'Java récent', 'Un retour sur les tests de domaine.', '2026-11-01 12:00:00'
FROM mdd_topic t CROSS JOIN mdd_account a WHERE t.name = 'Java' AND a.username = 'bob'
UNION ALL
SELECT t.id, a.id, 'Types utilitaires', 'Comparer deux types.', '2026-11-02 12:00:00'
FROM mdd_topic t CROSS JOIN mdd_account a WHERE t.name = 'TypeScript' AND a.username = 'bob';
COMMIT;
```

Se connecter avec `alice`, puis avec `bob@example.test` après déconnexion. Tous deux voient Java et TypeScript. Seule Alice voit « Déjà abonné » sur Java. La fermeture du navigateur conserve la session jusqu’à son expiration. La déconnexion la révoque immédiatement.

## Vérifier le projet

**Backend.** Depuis `back/`, le wrapper exécute les contrôles Modulith et ArchUnit ainsi que les tests HTTP d’inscription, de CSRF, de session et de catalogue, ainsi que la sauvegarde du profil, les conflits entre identifiants et la révocation des sessions après changement de mot de passe. Il faut un moteur Docker accessible. Testcontainers lance un conteneur MySQL 8.4.13.1 éphémère avec son propre schéma, sur lequel Flyway applique les migrations. La suite peut être lancée même lorsque la démonstration Compose est arrêtée. [Guide des tests backend](back/src/test/README.md)

```bash
mise exec -- sh mvnw -B clean verify
```

La phase `verify` génère la Javadoc de l’application dans `back/target/reports/apidocs/index.html` et celle des tests dans `back/target/reports/testapidocs/index.html`. Le contrôle de l’application couvre les types et membres de visibilité publique, protégée ou de package. Une balise de paramètre manquante ou un lien Javadoc invalide fait échouer le build. Les méthodes privées sont documentées dans le code source. Pour les tests, les commentaires absents sont tolérés, notamment sur les constructeurs implicites de JUnit.

Pour régénérer uniquement la documentation de l’application depuis `back/`, exécuter `mise exec -- sh mvnw -B javadoc:javadoc`. Les contrats Angular sont documentés en TSDoc dans les sources TypeScript. [Décision d’architecture](adr/0001-monolithe-modulaire.md)

GitHub Pages sert la racine de la branche `gh-pages`. Pour publier une nouvelle version, exécuter `mise exec -- sh mvnw -B clean javadoc:javadoc` depuis `back/`. Dans un clone séparé de `gh-pages`, remplacer le contenu du site par celui de `back/target/reports/apidocs/`, conserver `.nojekyll`, puis committer et pousser. Le déploiement est terminé lorsque le workflow Pages réussit et que la recherche publique retrouve une classe de la version publiée. [Branche de publication](https://github.com/Yann-Erwann/P5-developpez-application-complete/tree/gh-pages)

Les tests HTTP valident chaque réponse reçue de Spring contre [le contrat OpenAPI](back/openapi.yaml), y compris les réponses de Spring Security. Ils vérifient la méthode et le chemin, le statut, le type de contenu, les en-têtes décrits et le schéma du corps. Les cas d’erreur et les réponses vides passent par le même contrôle.

Si le processus Java ne peut pas ouvrir le socket Docker, la suite accepte aussi un conteneur MySQL jetable démarré avec la CLI Docker. Dans ce cas, exporter son URL JDBC dans `MDD_TEST_MYSQL_URL`, son utilisateur dans `MDD_TEST_MYSQL_USERNAME` et son mot de passe dans `MDD_TEST_MYSQL_PASSWORD`. Utiliser un conteneur distinct avec un schéma vide réservé aux tests. Le volume de démonstration reste dédié aux données MDD.

**Frontend.** Depuis `front/`, installer les dépendances du lockfile, construire la version de production puis exécuter les tests unitaires Angular avec Jest. Les tests de composants utilisent le DOM simulé de jsdom. Le rapport `coverage/front/index.html` mesure les fichiers TypeScript de `src/app` hors tests, y compris ceux que la suite ne charge pas.

```bash
mise exec -- npm ci
mise exec -- npm run build
mise exec -- npm test -- --ci --run-in-band --coverage
```

**Validation OpenAPI.** Le job obligatoire `Backend verification` valide le document, ses références et ses exemples. Sur chaque PR, il compare aussi le contrat fusionnable à la révision exacte de la branche cible. Un changement incompatible signalé au niveau avertissement ou erreur bloque la fusion. Pour reproduire les vérifications depuis la racine avec oasdiff 1.41.0 et une référence `origin/main` à jour, lancer les commandes suivantes.

```bash
oasdiff validate --allow-external-refs=false --fail-on INFO back/openapi.yaml
oasdiff breaking --allow-external-refs=false --fail-on WARN origin/main:back/openapi.yaml back/openapi.yaml
```

**Contrat du client Angular.** Depuis `front/`, après `mise exec -- npm ci`, exécuter la commande ci-dessous. Elle génère les types depuis `back/openapi.yaml`, puis compile les [assertions du client Angular](front/tests/angular-http.contract.ts) pour vérifier la compatibilité des corps JSON envoyés et des réponses attendues.

```bash
mise exec -- npm run check:contract
```

Les rapports de couverture sont disponibles après exécution dans `back/target/site/jacoco/index.html` et `front/coverage/front/index.html`.

**CI GitHub Actions.** Le [workflow](.github/workflows/ci.yml) exécute les commandes ci-dessus sur les pull requests, sur les changements de `main` et à la demande. Les jobs `Backend verification` et `Frontend verification` conservent les rapports disponibles pendant 14 jours. Chacun échoue si la compilation ou les tests échouent, si son rapport de couverture manque ou si la couverture globale des lignes mesurées par son outil est inférieure à **70 %**. JaCoCo applique le seuil pendant `verify` et Jest pendant les tests avec `--coverage`. Le workflow de déploiement lance le parcours Playwright d’inscription et de connexion sur ordinateur et mobile à chaque PR. [Vérification du déploiement](.github/workflows/deployment.yml)

La [règle de fusion de main](.github/rulesets/main-quality.json) exige que `Backend verification`, `Frontend verification` et `Deployment verification` réussissent sur une révision à jour, y compris pour une PR documentaire. Pour vérifier la règle active, consulter **Settings → Rules → Rulesets → MDD quality checks** ou lancer `gh api repos/{owner}/{repo}/rules/branches/main` depuis le dépôt. Une modification du fichier JSON doit aussi être appliquée dans GitHub.

**Sécurité des pull requests.** Sur `main`, la règle **MDD security checks** exige le statut `Dependency review` et les résultats CodeQL. La revue bloque l’ajout d’une dépendance que le graphe GitHub associe à un avis élevé ou critique, y compris dans l’outillage de développement. CodeQL bloque les nouvelles alertes de sécurité de ces mêmes niveaux dans le code analysé. Sa configuration par défaut couvre Java, JavaScript/TypeScript et les workflows GitHub Actions. La protection au push détecte les formats de secrets reconnus par GitHub. [Workflow de sécurité](.github/workflows/dependency-review.yml) · [Règle à appliquer dans GitHub](.github/rulesets/main-security.json)

**Suivi des dépendances.** Dependabot signale les avis applicables au graphe de `main`. Chaque lundi à 05 h 23 UTC, OSV analyse aussi le lockfile npm et résout les dépendances transitives du POM Maven hors périmètre de test. Pour relancer cet audit, ouvrir **Actions → Dependency audit → Run workflow** sur `main`. Une exécution réussie indique que le rapport a été produit. Le mainteneur consulte les alertes dans **Security → Code scanning** et **Dependabot**, puis consigne pour chaque avis confirmé la version concernée, son exposition, le responsable et la correction ou la date de réexamen. Le rapport SARIF est téléchargeable depuis l’exécution. [Workflow d’audit](.github/workflows/dependency-audit.yml) · [Périmètre des manifestes OSV](https://google.github.io/osv-scanner/supported-languages-and-lockfiles/)

Chaque lundi, Dependabot recherche les nouvelles versions npm dans `front/`, Maven dans `back/` et les mises à jour des actions GitHub utilisées par les workflows. Il peut ouvrir deux PR de version à la fois par écosystème. Les paquets Angular et NgRx sont examinés ensemble pour vérifier leurs dépendances compatibles. Avant de fusionner une proposition, vérifier les contrôles de la PR et sa compatibilité avec les versions retenues pour la démonstration. [Configuration de Dependabot](.github/dependabot.yml) · [Décision de maintenance](adr/0007-maintenance-dependances.md)

**Performance du fil.** Le test k6 du backend compare deux révisions déployées sur des bases neuves, avec 20 lecteurs authentifiés et 10 000 articles identiques. Il archive le débit, les latences, les erreurs et les plans MySQL des deux tris. La sonde facultative `k6/browser` mesure aussi le délai entre le clic de tri et le premier titre affiché dans Chrome pendant la charge. Prometheus et Grafana conservent les mesures. [Protocole navigateur](back/src/test/k6/README.md#mesurer-le-clic-de-tri-pendant-la-charge) · [Rejouer la mesure](back/src/test/k6/README.md) · [Afficher les courbes](back/src/test/k6/README.md#afficher-les-mesures-dans-grafana)

**Parcours navigateur.** Utiliser les serveurs et une base Docker réservée à la recette. Le scénario d’inscription crée un compte fictif à chaque exécution sur ordinateur et mobile. Les scénarios du fil, du catalogue et du profil utilisent les comptes Alice et Bob. Celui du fil vérifie les deux ordres au clavier et les cartes visibles pour chaque compte. Le profil d’Alice affiche Java et celui de Bob affiche la liste vide. Le scénario d’édition crée son propre compte, sauvegarde deux identifiants et change le mot de passe avant de se reconnecter. Le scénario d’abonnement utilise un compte dédié, suit TypeScript au clavier, recharge la page, se désabonne depuis le profil et revient dans le catalogue. Le scénario de discussion fait commenter l’article par un second membre, recharge la page et vérifie que l’autre article reste vide. Un autre scénario intercepte la lecture du catalogue pour reproduire une erreur réseau suivie d’une liste vide. Depuis `front/`, saisir le mot de passe de recette et lancer Playwright. Les captures sont écrites dans `dist/e2e-results/`.

```bash
export MDD_E2E_ACCOUNT_A=alice MDD_E2E_ACCOUNT_B=bob@example.test
read -rsp 'Mot de passe des comptes de recette : ' MDD_E2E_PASSWORD
printf '\n'
export MDD_E2E_PASSWORD
mise exec -- npx playwright install chromium
mise exec -- npx playwright test
```

Pour tester uniquement l’accueil et l’inscription sur une base de recette neuve, exécuter `mise exec -- npx playwright test e2e/registration.spec.ts` depuis `front/`. Ce scénario génère ses propres identifiants.

### Rejouer les parcours Cypress

Cypress exécute chacun des neuf scénarios dans Chrome aux formats 1 440 × 900 et 390 × 844 pixels. Ils utilisent l’interface Angular, Caddy, l’API Spring et MySQL. Un scénario intercepte `GET /api/topics` pour afficher une erreur, réessayer et afficher un catalogue vide.

| Parcours | Comportement contrôlé |
| --- | --- |
| [Inscription et connexion](front/cypress/e2e/registration.cy.ts) | Créer un compte au clavier, vérifier la confirmation, le refus d’un doublon et l’accès au fil. |
| [Catalogue et abonnements](front/cypress/e2e/topics.cy.ts) | Comparer les thèmes de deux comptes et leurs sessions, réessayer après une panne, puis suivre un thème au clavier et le quitter depuis le profil. Trois scénarios. |
| [Profil](front/cypress/e2e/profile.cy.ts) | Vérifier les informations et les abonnements de deux membres, puis modifier les identifiants et le mot de passe d’un compte et s’y reconnecter. Deux scénarios. |
| [Fil personnel](front/cypress/e2e/feed.cy.ts) | Vérifier les deux ordres de tri au clavier, la disposition des cartes et le fil vide d’un lecteur sans abonnement. |
| [Publication](front/cypress/e2e/articles.cy.ts) | Publier un article, le relire après rechargement et le retrouver dans le fil après abonnement au thème. |
| [Discussion](front/cypress/e2e/comments.cy.ts) | Commenter au clavier depuis un deuxième compte, vérifier la persistance du texte pour les deux membres et l’absence de commentaire sur un autre article. |

Démarrer une pile Compose réservée à la recette et préparer le certificat public de Caddy. La suite crée ses comptes et leurs abonnements. Le catalogue doit contenir Java et TypeScript et le thème Java doit contenir exactement « Java ancien » et « Java récent », dans cet ordre chronologique. Prévoir aussi un article TypeScript pour vérifier le filtrage. L’exemple de démonstration fournit ces données. [Jeu de données](#préparer-le-catalogue-et-le-fil-de-recette)

Avec Chrome installé, exécuter depuis la racine du dépôt les commandes suivantes. La copie temporaire reçoit les dépendances et les captures de cet essai.

```bash
export MDD_E2E_BASE_URL="https://localhost:${MDD_HTTPS_PORT:-8443}"
export MDD_E2E_CA_CERT="${MDD_MYSQL_SECRETS_DIR:-$HOME/.config/mdd/mysql}/mdd-local-ca.crt"
export NODE_EXTRA_CA_CERTS="$MDD_E2E_CA_CERT"
recette=$(mktemp -d)
cp -R front/cypress front/cypress.config.ts front/package.json front/package-lock.json front/mise.toml front/tsconfig.json "$recette/"
cd "$recette"
mise trust mise.toml
mise install
mise exec -- npm ci
mise exec -- npm run e2e:cypress -- --browser chrome
```

Pour cibler l’inscription et la connexion dans cette copie, exécuter `mise exec -- npm run e2e:registration:cypress -- --browser chrome`. Les captures de la dernière exécution sont disponibles dans `dist/cypress/screenshots/`.

**Recette HTTP avec Postman.** Importer la collection, régler `baseUrl` sur l’origine HTTPS de la démonstration et saisir les identifiants fictifs dans des variables locales. Garder le gestionnaire de cookies actif. Après chaque `GET /api/csrf`, copier le champ `token` dans la valeur locale de `csrfToken` avant la prochaine écriture. Pour tester l’abonnement, copier dans `topicId` l’identifiant d’un thème initialement non suivi, par exemple TypeScript dans le jeu de recette. Les treize requêtes vérifient aussi que `PUT /api/me/subscriptions/{topicId}` ajoute le thème aux abonnements et que `DELETE` rétablit la liste initiale. Les deux écritures répondent 204, y compris en cas de répétition. [Collection Postman](back/postman/catalogue.postman_collection.json) · [Contrat OpenAPI](back/openapi.yaml) · [Conventions de contribution](CONTRIBUTING.md)
