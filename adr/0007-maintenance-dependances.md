# ADR-0007 · Migrer Angular vers une version maintenue et corriger les dépendances de Spring Boot 3

| Statut | Date | Exigences |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | TECH-002, SEC-003, SEC-004, API-001 |

## Contexte et options

Au commit `5fcabe8`, OSV relève 55 alertes sur le frontend Angular 19 et 18 sur le backend. Le projet autorise une migration majeure d’Angular et conserve Spring Boot 3 pour la démonstration. Angular 21 LTS prend en charge Node 22 et TypeScript 5.9. Angular 22 exige TypeScript 6, alors que le générateur `openapi-typescript` 7.13 utilisé pour vérifier les types du client déclare TypeScript 5 comme dépendance compatible. [Audit de référence](https://github.com/Yann-Erwann/P5-developpez-application-complete/actions/runs/46162273647) · [Compatibilité Angular](https://angular.dev/reference/versions)

## Décision et conséquences

Lors de la migration vers Angular 21, `@angular/build` compilait l’application et lançait Karma. La [commande de vérification actuelle](../README.md#vérifier-le-projet) utilise Jest pour les tests unitaires. Les fichiers à servir sont écrits directement dans `dist/front` pour Caddy. En développement, le proxy du nouveau serveur transmet `/api` et ses sous-chemins à Spring. Deux règles npm sélectionnent des versions corrigées de `glob` et `minimatch` pour les branches encore demandées par la CLI. Réexaminer ces règles à la prochaine mise à jour de la CLI. [Manifeste du client](../front/package.json) · [Compilation](../front/angular.json) · [Proxy](../front/proxy.conf.json)

Le 30 novembre, le projet adopte Jest pour suivre la recommandation de la mission. Le builder Jest pour Angular 21 conserve la commande `ng test` et initialise TestBed avec Zone.js. Les tests de composants utilisent jsdom. Cypress 16.4.0 vérifie les neuf parcours dans Chrome aux formats ordinateur et mobile. [Suite navigateur](../README.md#rejouer-les-parcours-cypress) Deux règles npm propres à l’outillage de test fixent la version de `glob` utilisée par `test-exclude` et celle de `uuid` utilisée par `sockjs`. Les réexaminer à la mise à jour de ces dépendances avec `npm audit` et la suite Jest avec couverture.

Spring Boot 3.5.16 gère les modules Jackson via le BOM 2.23.0 et Log4j via le BOM 2.26.1. Maven fixe aussi les versions de Commons Lang, Commons Compress et Guava utilisées par les outils de test. Deux avis restent ouverts sur Spring MVC 6.2.19. Ils nécessitent respectivement des vues XSLT et des fragments de vue diffusés en SSE. L’API du MVP échange du JSON. Réexaminer l’exposition si le rendu côté serveur évolue. Le correctif Spring Framework 6.2.20 relève du support entreprise. [POM](../back/pom.xml) · [Avis XSLT](https://spring.io/security/cve-2026-47884/) · [Avis SSE](https://spring.io/security/cve-2026-47890/)

Le 3 décembre 2026, le retrait de la dépendance de développement `tar`, visée par 16 alertes Dependabot, conserve Angular 21, Spring Boot 3.5.16 et le générateur OpenAPI sous TypeScript 5.9. La CLI Angular 21 dépend de `pacote` qui utilise `tar` 7. Le lanceur `@angular-devkit/architect` 0.2102.31 exécute directement les cibles de compilation, de développement et de test. Angular publie ce paquet avec le statut expérimental. La recette en copie isolée a validé le proxy HTTPS, le contrat OpenAPI, la compilation de production, 39 tests Jest et 18 essais Cypress sur Spring Boot 3.5.16 et MySQL. L’audit npm des dépendances de développement et de production a relevé zéro avis sur ce lockfile. Les commandes `ng add`, `ng generate` et `ng update` demandent désormais un outillage distinct. [Manifeste Angular Architect](https://registry.npmjs.org/@angular-devkit%2farchitect/0.2102.31)

## Vérification

Pour la recette sous Boot 3, le responsable technique suit les deux avis ci-dessous. Le contrat publie des réponses JSON et des statuts sans corps. Les six contrôleurs métier utilisent `@RestController`. Le code applicatif ne configure ni vue XSLT ni envoi de fragments de vue par SSE. La vérification a porté sur les contrôleurs, les ressources et le contrat. [Contrat HTTP](../back/openapi.yaml)

| Avis sur spring-webmvc 6.2.19 | Condition décrite par Spring | Décision pour la démonstration |
| --- | --- | --- |
| CVE-2026-47884 | Vue XSLT avec une route générique et un nom de vue implicite. | Le chemin décrit est absent du MVP. Réexaminer avant l’ajout d’une vue serveur ou d’un contrôleur générique. [Avis Spring](https://spring.io/security/cve-2026-47884/) |
| CVE-2026-47890 | Envoi de fragments de vue par événements serveur. | Le fil et la discussion chargent des pages JSON. Réexaminer avant l’ajout de SSE ou d’un moteur de rendu. [Avis Spring](https://spring.io/security/cve-2026-47890/) |

Les deux alertes restent ouvertes dans le bilan OSV. Pour une diffusion au-delà de la démonstration, réexaminer avec ORION l’accès au correctif Enterprise pour la branche 6.2 ou la migration vers un socle maintenu. L’accord pédagogique sur Angular 21 et la décision de diffusion restent à recueillir.

Lors de la recette du 28 novembre, OSV Scanner 2.7.1 relève deux alertes sur le POM et zéro sur le lockfile. Le wrapper Maven exécute 38 tests sur MySQL, dont le contrôle des journaux. Le contrôle des types Angular contre OpenAPI, le build et les 37 tests Jasmine réussissent. La recette Docker couvre 18 essais Playwright sur ordinateur et mobile. Le décompte publié par GitHub se vérifie après intégration sur la branche par défaut. [Commandes de vérification](../README.md#vérifier-le-projet) · [Workflow OSV](../.github/workflows/dependency-audit.yml)
