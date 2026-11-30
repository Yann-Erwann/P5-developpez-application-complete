import { formats } from '../support/formats';
import { logIn, openNavigation, registerMember } from '../support/member';

describe('Publication d’un article', () => {
  for (const format of formats) {
    it(`publie, relit puis retrouve son article dans le fil sur ${format.name}`, () => {
      const author = registerMember('auteur');
      const headline = 'Pratiques de typage – ' + author.username;
      const content = 'Voici un exemple de composant.\n\n<em>Ce texte reste littéral.</em>';
      const { TAB, ENTER, SPACE } = Cypress.Keyboard.Keys;

      cy.viewport(format.width, format.height);
      cy.visit('/articles/new');
      cy.location('pathname').should('equal', '/login');
      logIn(author.username, author.password);
      cy.getByRole('link', { name: 'Créer un article' }).focus();
      cy.press(ENTER);
      cy.getByRole('combobox', { name: 'Thème' }).select('TypeScript');
      cy.getByRole('combobox', { name: 'Thème' }).focus();
      cy.press(TAB);
      cy.getByRole('textbox', { name: 'Titre de l’article' }).should('be.focused').type(headline);
      cy.press(TAB);
      cy.getByRole('textbox', { name: 'Contenu de l’article' }).should('be.focused')
        .type(content.replaceAll('\n', '{enter}'));
      cy.screenshot(`${format.name}/creation`, { capture: 'viewport' });
      cy.press(TAB);
      cy.getByRole('button', { name: 'Créer' }).should('be.focused');
      cy.press(SPACE);

      cy.location('pathname').should('match', /^\/articles\/\d+$/);
      cy.reload();
      cy.getByRole('article').within(() => {
        cy.getByRole('heading').should('have.text', headline);
        cy.contains('bdi', author.username).should('be.visible');
        cy.contains('span', 'TypeScript').should('be.visible');
        cy.get('.body').should('have.text', content);
        cy.get('em').should('not.exist');
        cy.get('time').should('have.attr', 'datetime').and('match', /Z$/);
      });
      cy.getByRole('region', { name: 'Commentaires' }).should('contain.text', 'Aucun commentaire');
      cy.window().should(win => {
        expect(win.document.documentElement.scrollWidth).to.be.at.most(win.innerWidth);
      });
      cy.screenshot(`${format.name}/detail`, { capture: 'viewport' });

      cy.getByRole('link', { name: 'Retour aux articles' }).focus();
      cy.press(ENTER);
      cy.getByRole('status', { native: false }).should('contain.text', 'Aucun article');
      cy.getByRole('article').should('not.exist');
      openNavigation(format.mobile);
      cy.getByRole('link', { name: 'Thèmes' }).focus();
      cy.press(ENTER);
      cy.contains('article h2', /^TypeScript$/).closest('article').within(() => {
        cy.getByRole('button', { name: 'S’abonner' }).focus();
        cy.press(SPACE);
        cy.getByRole('button', { name: 'Déjà abonné' }).should('be.disabled');
      });
      openNavigation(format.mobile);
      cy.getByRole('link', { name: 'Articles' }).focus();
      cy.press(ENTER);
      cy.getByRole('link', { name: headline }).focus();
      cy.press(ENTER);
      cy.getByRole('heading', { name: headline }).should('be.visible');
    });
  }
});
