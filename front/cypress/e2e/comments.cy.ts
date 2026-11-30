import { formats } from '../support/formats';
import { csrfRequest, loginViaApi, Member, registerMember } from '../support/member';

function resume(member: Member) {
  cy.session(member.username, () => { loginViaApi(member); });
}

describe('Commentaires d’un article', () => {
  for (const format of formats) {
    it(`permet à deux membres de relire le commentaire saisi au clavier sur ${format.name}`, () => {
      const writer = registerMember('publication');
      const commenter = registerMember('lecteur');
      const text = 'On peut utiliser une interface.\n\n<em>Voici mon exemple.</em>';
      const thread = () => cy.getByRole('region', { name: 'Commentaires' });
      const input = () => thread().getByRole('textbox', { name: 'Votre commentaire' });
      const submit = () => thread().getByRole('button', { name: 'Envoyer le commentaire' });
      const { TAB, SPACE } = Cypress.Keyboard.Keys;

      cy.viewport(format.width, format.height);
      resume(writer);
      cy.request<{ id: number; name: string }[]>('/api/topics').then(({ body: topics }) => {
        const topic = topics.find(item => item.name === 'TypeScript');
        if (!topic) throw new Error('Le catalogue de recette doit contenir TypeScript.');
        for (const [alias, title] of [
          ['firstArticle', 'Une question sur TypeScript'], ['otherArticle', 'Une autre discussion'],
        ]) {
          csrfRequest<{ id: number }>('POST', '/api/articles', {
            topicId: topic.id, title, body: 'Comment typer ce composant ?',
          }).then(response => {
            expect(response.status).to.equal(201);
            return response.body.id;
          }).as(alias, { type: 'static' });
        }
      });

      resume(commenter);
      cy.get<number>('@firstArticle').then(id => cy.visit('/articles/' + id));
      input().type('   ');
      cy.press(TAB);
      submit().should('be.focused');
      cy.press(SPACE);
      input().should('have.attr', 'aria-invalid', 'true');
      input().clear();
      input().type(text.replaceAll('\n', '{enter}'));
      submit().focus();
      cy.press(SPACE);
      thread().getByRole('status', { native: false }).should('have.text', 'Commentaire publié.');
      input().should('have.value', '');
      cy.reload();
      thread().getByRole('listitem').should('have.length', 1).within(() => {
        cy.get('bdi').should('have.text', commenter.username);
        cy.get('p').should('have.text', text);
        cy.get('em').should('not.exist');
        cy.get('time').should('have.attr', 'datetime').and('match', /Z$/);
      });
      cy.window().should(win => {
        expect(win.document.documentElement.scrollWidth).to.be.at.most(win.innerWidth);
      });
      cy.screenshot(`${format.name}/discussion`, { capture: 'viewport' });

      resume(writer);
      cy.get<number>('@firstArticle').then(id => {
        cy.request('/api/articles/' + id).then(({ body }) => {
          expect(body.comments).to.have.length(1);
          expect(body.comments[0].author.username).to.equal(commenter.username);
          expect(body.comments[0].body).to.equal(text);
        });
      });
      resume(commenter);
      cy.get<number>('@otherArticle').then(id => cy.visit('/articles/' + id));
      thread().should('contain.text', 'Aucun commentaire');
      thread().getByRole('listitem').should('not.exist');
    });
  }
});
