# ADR-0006 · Déployer la démonstration complète avec Compose

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | ENV-001, ENV-002, SEC-002 |

## Contexte et options

Le démarrage de développement utilise trois processus et demande Java et Node sur le poste. Pour reproduire une livraison, il faut également maîtriser la construction des fichiers Angular, le JAR servi et l’origine HTTPS utilisée par les sessions. Une image unique qui embarquerait la base couplerait la durée de vie des données à celle du code.

## Décision et conséquences

Le projet Compose `mdd` conserve son service MySQL. Deux étapes de construction produisent le JAR Spring et les fichiers Angular à partir du wrapper Maven, du lockfile npm et d’images de base épinglées par empreinte. Caddy sert Angular sur la boucle locale et transmet `/api` à Spring. Le navigateur utilise ainsi la même origine HTTPS pour les pages et les écritures protégées par CSRF. [Images](../docker/Dockerfile) · [Routage](../docker/Caddyfile) · [Composition des services](../docker/compose.yaml)

Le volume MySQL conserve les comptes. Un second volume conserve l’autorité de certification de la démonstration entre deux créations du frontal. Spring lit uniquement le secret du compte applicatif. Les changements de versions de Java ou Node doivent être répercutés dans les manifestes mise et les images de construction. Une diffusion sur un domaine partagé demanderait de revoir les certificats, l’exposition réseau et la maintenance des versions.

## Vérification

Depuis une révision identifiée, lancer `docker compose -f docker/compose.yaml up -d --build --wait` après la préparation des secrets. Ouvrir directement `/register`, créer un compte, se connecter et retrouver le fil. Arrêter puis relancer la pile et vérifier la connexion avec le même compte et le même certificat d’autorité. [Préparation et lancement](../README.md#préparer-les-secrets)
