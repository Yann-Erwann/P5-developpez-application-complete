import { formats } from '../support/formats';
import { logIn, membersWithDifferentSubscriptions, openNavigation, registerMember, signOut } from '../support/member';

const username = () => cy.getByRole('textbox', { name: 'Nom d’utilisateur' });
const email = () => cy.getByRole('textbox', { name: 'Adresse e-mail' });
const subscriptions = () => cy.getByRole('region', { name: 'Abonnements', native: false });

function save() {
  cy.getByRole('button', { name: 'Sauvegarder' }).focus();
  cy.press(Cypress.Keyboard.Keys.SPACE);
}

describe('Profil', () => {
  for (const format of formats) {
    describe(format.name, () => {
      beforeEach(() => cy.viewport(format.width, format.height));

      it('affiche uniquement les informations et les abonnements du titulaire', () => {
        const [first, second] = membersWithDifferentSubscriptions();
        cy.visit('/profile');
        cy.location('pathname').should('equal', '/login');
        for (const member of [first, second]) {
          logIn(member === first ? member.username : member.email, member.password);
          openNavigation(format.mobile);
          cy.getByRole('link', { name: 'Profil' }).focus();
          cy.press(Cypress.Keyboard.Keys.ENTER);
          cy.getByRole('heading', { name: 'Profil utilisateur' }).should('be.visible');
          username().should('have.value', member.username);
          email().should('have.value', member.email);
          if (member === first) {
            subscriptions().getByRole('heading', { name: 'Java' }).should('be.visible');
            cy.reload();
            subscriptions().getByRole('heading', { name: 'Java' }).should('be.visible');
          } else {
            subscriptions().find('article').should('not.exist');
            subscriptions().getByRole('status', { native: false }).should('contain.text', 'aucun thème');
          }
          cy.window().should(win => expect(win.document.documentElement.scrollWidth).to.be.at.most(win.innerWidth));
          cy.screenshot(`${format.name}/${member === first ? 'profil' : 'profil-vide'}`, { capture: 'viewport' });
          signOut(format.mobile);
        }
      });

      it('sauvegarde le profil et se reconnecte avec le nouveau mot de passe', () => {
        const member = registerMember('profil');
        const newEmail = 'bis-' + member.email;
        const newPassword = member.password + '2';
        cy.visit('/login');
        logIn(member.email, member.password);
        cy.visit('/profile');
        username().clear();
        username().type(member.username + '-bis');
        cy.press(Cypress.Keyboard.Keys.TAB);
        email().should('be.focused').clear();
        cy.press(Cypress.Keyboard.Keys.TAB);
        email().should('have.attr', 'aria-invalid', 'true');
        email().should('have.attr', 'aria-describedby', 'profile-email-error');
        cy.get('#profile-email-error').should('be.visible').and('contain.text', 'adresse e-mail valide');
        email().type(newEmail);
        email().should('not.have.attr', 'aria-describedby');
        save();
        cy.get('form').getByRole('status', { native: false }).should('be.visible').and('contain.text', 'sauvegardé');
        cy.reload();
        username().should('have.value', member.username + '-bis');
        email().should('have.value', newEmail);
        cy.screenshot(`${format.name}/edition-profil`, { capture: 'viewport' });
        cy.get('input[autocomplete="new-password"]').type(newPassword, { log: false });
        cy.press(Cypress.Keyboard.Keys.TAB);
        cy.get('input[autocomplete="current-password"]').should('be.focused').type(member.password, { log: false });
        save();
        cy.location('pathname').should('equal', '/login');
        cy.getByRole('status', { native: false }).should('contain.text', 'Mot de passe modifié');
        logIn(newEmail, newPassword);
        cy.visit('/profile');
        email().should('have.value', newEmail);
      });
    });
  }
});
