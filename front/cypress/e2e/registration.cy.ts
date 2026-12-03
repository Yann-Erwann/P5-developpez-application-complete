import { formats } from '../support/formats';

describe('Inscription et connexion', () => {
  for (const format of formats) {
    it(`ouvre le fil avec le compte créé sur ${format.name}`, () => {
      const username = `recette-${crypto.randomUUID()}`;
      const email = `${username}@example.test`;
      const password = `Ab9!${crypto.randomUUID()}`;
      const login = () => cy.getByRole('link', { name: 'Se connecter' });
      const register = () => cy.getByRole('link', { name: 'S’inscrire' });
      const home = () => cy.getByRole('link', { name: 'Retour à l’accueil' });
      const nameField = () => cy.getByRole('textbox', { name: 'Nom d’utilisateur' });
      const emailField = () => cy.getByRole('textbox', { name: 'Adresse e-mail' });
      const passwordField = () => cy.get<HTMLInputElement>('input[type="password"]').should(($input) => {
        expect($input[0].labels?.[0]?.textContent).to.equal('Mot de passe');
      });
      const { TAB, ENTER } = Cypress.Keyboard.Keys;

      cy.viewport(format.width, format.height);
      cy.intercept({ method: 'POST', pathname: '/api/users' }).as('registration');
      cy.intercept({ method: 'POST', pathname: '/api/session' }).as('login');
      cy.intercept({ method: 'GET', pathname: '/api/feed' }).as('feed');
      cy.visit('/');
      login().should('be.visible');
      register().should('be.visible');
      cy.getByRole('navigation').getByRole('link').should(($links) => {
        expect($links).to.have.length(2);
        const first = $links[0].getBoundingClientRect();
        const second = $links[1].getBoundingClientRect();
        if (format.mobile) {
          expect(second.x).to.equal(first.x);
          expect(second.y).to.be.at.least(first.bottom);
        } else {
          expect(second.y).to.equal(first.y);
          expect(second.x).to.be.at.least(first.right);
        }
      });
      cy.screenshot(`${format.name}/accueil`, { capture: 'viewport' });
      cy.press(TAB);
      login().should('be.focused');
      cy.press(ENTER);
      cy.location('pathname').should('equal', '/login');
      home().click();
      login().focus();
      cy.press(TAB);
      register().should('be.focused');
      cy.press(ENTER);
      cy.location('pathname').should('equal', '/register');
      cy.getByRole('heading', { name: 'Inscription' }).should('be.visible');
      cy.window().should((win) => {
        expect(win.innerWidth).to.equal(format.width);
        expect(win.innerHeight).to.equal(format.height);
        expect(win.document.documentElement.scrollWidth).to.be.at.most(win.innerWidth);
      });
      cy.screenshot(`${format.name}/inscription`, { capture: 'viewport' });

      nameField().type(username);
      cy.press(TAB);
      emailField().should('be.focused').type(email);
      cy.press(TAB);
      passwordField().should('be.focused').type('court', { log: false });
      cy.press(TAB);
      passwordField().should('have.attr', 'aria-invalid', 'true');
      passwordField().clear();
      passwordField().type(password, { log: false });
      passwordField().should('have.attr', 'aria-invalid', 'false');
      passwordField().type('{enter}');
      cy.wait('@registration').its('response.statusCode').should('equal', 201);
      cy.location('pathname').should('equal', '/login');
      cy.getByRole('status', { native: false }).should('contain.text', 'Votre compte a été créé');

      home().click();
      register().click();
      nameField().type(`${username}-bis`);
      emailField().type(email);
      passwordField().type(password, { log: false });
      cy.getByRole('button', { name: 'S’inscrire' }).click();
      cy.wait('@registration').its('response.statusCode').should('equal', 409);
      cy.getByRole('alert').should('contain.text', 'déjà utilisé');
      nameField().should('have.value', `${username}-bis`);

      home().click();
      login().click();
      cy.getByRole('textbox', { name: 'E-mail ou nom d’utilisateur' }).type(format.mobile ? email : username);
      passwordField().type(password + '{enter}', { log: false });
      cy.wait('@login').its('response.statusCode').should('equal', 204);
      cy.wait('@feed').its('response.statusCode').should('equal', 200);
      cy.location('pathname').should('equal', '/feed');
      cy.getByRole('link', { name: 'Consulter les thèmes' }).should('be.visible');
    });
  }
});
