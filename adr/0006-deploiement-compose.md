# ADR-0006 · Déployer la démonstration complète avec Compose

| Statut | Date de consignation | Exigences concernées |
| --- | --- | --- |
| Appliquée au MVP | 2026-11-28 | ENV-001, ENV-002, ENV-003, SEC-002 |

## Contexte et options

Le démarrage de développement utilise trois processus et demande Java et Node sur le poste. Pour reproduire une livraison, il faut également maîtriser la construction des fichiers Angular, le JAR servi et l’origine HTTPS utilisée par les sessions. Une image unique qui embarquerait la base couplerait la durée de vie des données à celle du code.

## Décision et conséquences

Le projet Compose `mdd` conserve son service MySQL. Deux étapes de construction produisent le JAR Spring et les fichiers Angular à partir du wrapper Maven, du lockfile npm et d’images de base épinglées par empreinte. Caddy sert Angular sur la boucle locale et transmet `/api` à Spring. Le navigateur utilise ainsi la même origine HTTPS pour les pages et les écritures protégées par CSRF. [Images](../docker/Dockerfile) · [Routage](../docker/Caddyfile) · [Composition des services](../docker/compose.yaml)

Le frontal interdit l’intégration des pages Angular dans un cadre avec `Content-Security-Policy: frame-ancestors 'none'` et `X-Frame-Options: DENY`. Il fixe `X-Content-Type-Options: nosniff` sur les ressources statiques. Le contrôle de déploiement vérifie ces en-têtes sur la page d’inscription. [Vérification HTTPS](../.github/workflows/deployment.yml)

Le volume MySQL conserve les comptes. Un second volume conserve l’autorité de certification de la démonstration entre deux créations du frontal. Spring lit uniquement le secret du compte applicatif. Les changements de versions de Java ou Node doivent être répercutés dans les manifestes mise et les images de construction. Une diffusion sur un domaine partagé demanderait de revoir les certificats, l’exposition réseau et la maintenance des versions.

Pour le retour arrière, associer la sauvegarde MySQL au commit déployé. Une sauvegarde logique peut être rechargée sur un volume neuf avec ses propres secrets. Une copie du volume à chaud demanderait de coordonner les écritures InnoDB. Les comptes, publications, abonnements et migrations sont restaurés ensemble. Seule la structure des tables Spring Session est conservée, pour que les membres se reconnectent sur la pile restaurée. [Procédure de reprise](../docker/README.md)

## Vérification

Depuis une révision identifiée, lancer `docker compose -f docker/compose.yaml up -d --build --wait` après la préparation des secrets. Ouvrir directement `/register`, créer un compte, se connecter et retrouver le fil. Arrêter puis relancer la pile et vérifier la connexion avec le même compte et le même certificat d’autorité. [Préparation et lancement](../README.md#préparer-les-secrets)

La CI sauvegarde un membre et son article, importe la base sur un volume neuf et vérifie que le membre retrouve le même article après reconnexion. Elle vérifie aussi le refus d’un import dans la base remplie et le rejet de l’ancienne session. [Vérification du déploiement](../.github/workflows/deployment.yml)
