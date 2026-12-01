import { formats } from '../support/formats';
import { logIn, membersWithDifferentSubscriptions, signOut } from '../support/member';

function expectTitles(first: string, second: string) {
  cy.getByRole('article').find('h2').should($headings => {
    expect($headings.toArray().map(heading => heading.textContent)).to.deep.equal([first, second]);
  });
}

describe('Fil personnel', () => {
  for (const format of formats) {
    it(`trie les articles au clavier pour un lecteur abonné et garde le second fil vide sur ${format.name}`, () => {
      const [subscriber, other] = membersWithDifferentSubscriptions();
      cy.viewport(format.width, format.height);
      cy.visit('/feed');
      cy.location('pathname').should('equal', '/login');
      logIn(subscriber.username, subscriber.password);
      expectTitles('Java récent', 'Java ancien');
      cy.getByRole('article').should($cards => {
        expect($cards).to.have.length(2);
        const [first, second] = $cards.toArray().map(card => card.getBoundingClientRect());
        if (format.mobile) expect(second.top).to.be.at.least(first.bottom);
        else expect(second.top).to.equal(first.top);
      });
      cy.getByRole('button', { name: 'Trier par date, du plus ancien au plus récent' }).focus();
      cy.press(Cypress.Keyboard.Keys.SPACE);
      expectTitles('Java ancien', 'Java récent');
      cy.getByRole('button', { name: 'Trier par date, du plus récent au plus ancien' }).focus();
      cy.press(Cypress.Keyboard.Keys.SPACE);
      expectTitles('Java récent', 'Java ancien');
      cy.window().should(win => {
        expect(win.document.documentElement.scrollWidth).to.be.at.most(win.innerWidth);
      });
      cy.screenshot(`${format.name}/fil`, { capture: 'viewport' });
      cy.visit('/');
      cy.location('pathname').should('equal', '/feed');
      expectTitles('Java récent', 'Java ancien');
      signOut(format.mobile);

      logIn(other.email, other.password);
      cy.getByRole('status', { native: false }).should('contain.text', 'Aucun article');
      cy.getByRole('article').should('not.exist');
      signOut(format.mobile);
    });
  }
});
