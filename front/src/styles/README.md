# Fondations visuelles MDD

Ces fondations regroupent les valeurs partagées par les écrans du MVP. Elles conservent le rendu existant, établi à partir des exports des [planches accueil, authentification et fil](https://www.figma.com/design/ZdYicktMLu5xuwBtzmcvV4/Maquettes-MDD--desktop-et-mobile---Copy-?node-id=6-233) et [thèmes, articles et profil](https://www.figma.com/design/ZdYicktMLu5xuwBtzmcvV4/Maquettes-MDD--desktop-et-mobile---Copy-?node-id=6-2). Le visa graphique de Juana reste ouvert. Le critère de recette local est UI-001.

## Valeurs communes

Les variables CSS sont définies dans [`styles.scss`](styles.scss). Les noms décrivent l'usage dans l'interface. Les dimensions particulières à un écran restent dans sa feuille de style.

| Usage | Variables |
| --- | --- |
| Couleurs | `--mdd-accent`, `--mdd-ink`, `--mdd-alert`, `--mdd-field-border`, `--mdd-surface-page`, `--mdd-surface-card` |
| Typographie | Police Inter et `--mdd-text-small`, `--mdd-text-body`, `--mdd-text-large`, `--mdd-text-heading` |
| Espacements récurrents | `--mdd-space-small`, `--mdd-space-medium`, `--mdd-space-large`, `--mdd-space-section` |
| Angles | `--mdd-radius-medium` |

Le seuil mobile de 600 px et les styles communs des cartes et des champs sont définis dans [`_foundations.scss`](_foundations.scss). Les composants importent ce module Sass avec `@use` pour employer `$mobile-max`, `card-surface` ou `outlined-field`. Les cartes gardent leurs hauteurs et leurs espacements propres à chaque parcours.

## Usage dans les composants

- Garder les règles de mise en page dans le SCSS du composant Angular
- Utiliser les variables globales pour les valeurs partagées et les mixins Sass lorsque plusieurs composants ont les mêmes déclarations
- Employer `.sr-only` pour un libellé utile aux technologies d'assistance mais absent du rendu visuel
- Garder une étiquette visible au-dessus des champs du profil, de l’éditeur et du commentaire pendant la saisie. Associer les messages d’erreur aux champs avec `aria-describedby`
- Commencer le nom accessible d’une action par son texte visible pour permettre son activation par commande vocale, comme « Trier par date »
- Conserver le focus visible défini globalement et traiter les états propres au composant, notamment `:disabled`, `[aria-busy]` et `[role="alert"]`
- Réserver les noms BEM aux blocs dont les éléments et variantes deviennent difficiles à identifier, sans renommer les classes locales uniquement pour suivre une convention

Après un changement visuel, comparer les écrans concernés aux deux formats de la maquette, vérifier le clavier et les états interactifs, puis exécuter la construction Angular. Les captures de recette existantes sont dans le rapport local du MVP.
