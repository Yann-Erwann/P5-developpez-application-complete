import { formats } from '../support/formats';
import { logIn, membersWithDifferentSubscriptions, openNavigation, registerMember } from '../support/member';

function openSection(name: 'Profil' | 'Thèmes', mobile: boolean) {
  openNavigation(mobile);
  cy.getByRole('link', { name }).focus();
  cy.press(Cypress.Keyboard.Keys.ENTER);
}

function topicCard(name: 'Java' | 'TypeScript') {
  return cy.getByRole('heading', { name }).closest('article');
}

function hasJavaSubscription(subscribed: boolean) {
  const label = subscribed ? 'Déjà abonné' : 'S’abonner';
  topicCard('Java').getByRole('button', { name: label }).should(subscribed ? 'be.disabled' : 'be.enabled');
}

function clearBrowserState() {
  cy.clearAllCookies({ log: false });
  cy.clearAllLocalStorage({ log: false });
  cy.clearAllSessionStorage({ log: false });
}

function reopenCatalogue(cookieAlias: `@${string}`) {
  clearBrowserState();
  cy.get<Cypress.Cookie>(cookieAlias, { log: false }).then(({ name, value, ...attributes }) => {
    cy.setCookie(name, value, { ...attributes, log: false });
  });
  cy.visit('/topics');
}

function pressEscapeInDialog() {
  // Cypress 16.4 omet le code virtuel dont Chromium a besoin pour fermer un <dialog> natif.
  const key = { key: 'Escape', code: 'Escape', windowsVirtualKeyCode: 27, nativeVirtualKeyCode: 27 };
  cy.then(async () => {
    for (const type of ['keyDown', 'keyUp']) {
      await Cypress.automation('remote:debugger:protocol', { command: 'Input.dispatchKeyEvent', params: { ...key, type } });
    }
  });
}

describe('Catalogue des thèmes', () => {
  for (const format of formats) {
    describe(format.name, () => {
      beforeEach(() => cy.viewport(format.width, format.height));

      it('conserve la session et isole les abonnements de deux comptes', () => {
        const [first, second] = membersWithDifferentSubscriptions();
        cy.visit('/topics');
        cy.location('pathname').should('equal', '/login');
        cy.getByRole('heading', { name: 'Se connecter' }).should('be.visible');
        cy.screenshot(`${format.name}/connexion`, { capture: 'viewport' });
        logIn(first.username, first.password);
        openSection('Thèmes', format.mobile);
        hasJavaSubscription(true);
        cy.reload();
        hasJavaSubscription(true);
        cy.getByRole('article').should(($cards) => {
          expect($cards.length).to.be.at.least(2);
          const firstBox = $cards[0].getBoundingClientRect();
          const secondBox = $cards[1].getBoundingClientRect();
          if (format.mobile) {
            expect(secondBox.x).to.equal(firstBox.x);
            expect(secondBox.y).to.be.at.least(firstBox.bottom);
          } else {
            expect(secondBox.y).to.equal(firstBox.y);
            expect(secondBox.x).to.be.at.least(firstBox.right);
          }
        });
        cy.window().should(win => expect(win.document.documentElement.scrollWidth).to.be.at.most(win.innerWidth));
        cy.screenshot(`${format.name}/themes`, { capture: 'viewport' });
        cy.getCookie('SESSION', { log: false }).should((cookie) => {
          expect(cookie?.expiry).to.be.greaterThan(Date.now() / 1000);
          expect(cookie?.httpOnly).to.equal(true);
          expect(cookie?.secure).to.equal(true);
          expect(cookie?.sameSite).to.equal('lax');
        }).as('firstCookie', { type: 'static' });
        reopenCatalogue('@firstCookie');
        hasJavaSubscription(true);

        clearBrowserState();
        cy.visit('/topics');
        cy.location('pathname').should('equal', '/login');
        logIn(second.email, second.password);
        openSection('Thèmes', format.mobile);
        hasJavaSubscription(false);
        cy.getCookie('SESSION', { log: false }).should('exist').as('secondCookie', { type: 'static' });

        reopenCatalogue('@firstCookie');
        hasJavaSubscription(true);
        if (format.mobile) {
          openNavigation(true);
          pressEscapeInDialog();
          cy.get('dialog').should('not.be.visible');
          cy.getByRole('button', { name: 'Ouvrir le menu' }).should('be.focused');
          openNavigation(true);
          cy.screenshot(`${format.name}/menu`, { capture: 'viewport' });
        }
        cy.getByRole('button', { name: 'Se déconnecter' }).focus();
        cy.press(Cypress.Keyboard.Keys.SPACE);
        cy.location('pathname').should('equal', '/login');
        reopenCatalogue('@firstCookie');
        cy.location('pathname').should('equal', '/login');
        reopenCatalogue('@secondCookie');
        hasJavaSubscription(false);
        cy.request('/api/me').its('body.username').should('equal', second.username);
      });

      it('permet de réessayer après une panne et affiche le catalogue vide', () => {
        let reads = 0;
        cy.intercept('GET', '/api/topics', (request) => {
          reads++;
          if (reads === 1) request.destroy();
          else request.reply({ statusCode: 200, body: [] });
        });
        cy.visit('/topics');
        cy.getByRole('alert').should('have.text', 'Les thèmes n’ont pas pu être chargés.');
        cy.get('article').should('not.exist');
        cy.screenshot(`${format.name}/themes-erreur`, { capture: 'viewport' });
        cy.getByRole('button', { name: 'Réessayer' }).click();
        cy.getByRole('status', { native: false }).should('have.text', 'Aucun thème pour le moment.');
        cy.getByRole('alert').should('not.exist');
        cy.get('article').should('not.exist');
        cy.then(() => expect(reads).to.equal(2));
        cy.screenshot(`${format.name}/themes-vides`, { capture: 'viewport' });
      });

      it('suit un thème au clavier puis le quitte depuis le profil', () => {
        const member = registerMember('theme');
        cy.visit('/login');
        logIn(member.username, member.password);
        openSection('Thèmes', format.mobile);
        topicCard('TypeScript').getByRole('button', { name: 'S’abonner' }).focus();
        cy.press(Cypress.Keyboard.Keys.SPACE);
        topicCard('TypeScript').getByRole('button', { name: 'Déjà abonné' }).should('be.disabled');
        cy.reload();
        topicCard('TypeScript').getByRole('button', { name: 'Déjà abonné' }).should('be.disabled');
        cy.screenshot(`${format.name}/theme-suivi`, { capture: 'viewport' });
        openSection('Profil', format.mobile);
        topicCard('TypeScript').getByRole('button', { name: 'Se désabonner' }).should('be.visible');
        cy.screenshot(`${format.name}/profil-abonnement`, { capture: 'viewport' });
        const draft = member.username + '-bis';
        const username = () => cy.getByRole('textbox', { name: 'Nom d’utilisateur' });
        username().clear();
        username().type(draft);
        topicCard('TypeScript').getByRole('button', { name: 'Se désabonner' }).focus();
        cy.press(Cypress.Keyboard.Keys.SPACE);
        cy.getByRole('heading', { name: 'Abonnements' }).should('be.focused');
        cy.getByRole('status', { native: false }).should('contain.text', 'aucun thème');
        username().should('have.value', draft);
        cy.reload();
        cy.getByRole('status', { native: false }).should('contain.text', 'aucun thème');
        openSection('Thèmes', format.mobile);
        topicCard('TypeScript').getByRole('button', { name: 'S’abonner' }).should('be.enabled');
      });
    });
  }
});
