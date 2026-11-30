export interface Member {
  username: string;
  email: string;
  password: string;
}

export function csrfRequest<T = unknown>(method: 'POST' | 'PUT' | 'DELETE', url: string, body?: Cypress.RequestBody) {
  return cy.request<{ token: string }>({ url: '/api/csrf', log: false }).then(({ body: csrf }) =>
    cy.request<T>({ method, url, body, headers: { 'X-CSRF-TOKEN': csrf.token }, failOnStatusCode: false, log: false }),
  );
}

export function registerMember(prefix: string): Member {
  const username = `${prefix}-${crypto.randomUUID().slice(0, 12)}`;
  const member = { username, email: username + '@example.test', password: 'Aa9!' + crypto.randomUUID() };
  csrfRequest('POST', '/api/users', member).its('status').should('equal', 201);
  return member;
}

export function loginViaApi(member: Member) {
  return csrfRequest('POST', '/api/session', { identifier: member.username, password: member.password })
    .its('status').should('equal', 204);
}

export function logIn(identifier: string, password: string) {
  cy.getByRole('textbox', { name: 'E-mail ou nom d’utilisateur' }).type(identifier);
  cy.press(Cypress.Keyboard.Keys.TAB);
  cy.get('input[autocomplete="current-password"]').should('be.focused').type(password + '{enter}', { log: false });
  cy.location('pathname').should('equal', '/feed');
}

export function openNavigation(mobile: boolean) {
  if (mobile) {
    cy.getByRole('button', { name: 'Ouvrir le menu' }).focus();
    cy.press(Cypress.Keyboard.Keys.SPACE);
    cy.getByRole('dialog').should('be.visible');
  }
}

export function signOut(mobile: boolean) {
  openNavigation(mobile);
  cy.getByRole('button', { name: 'Se déconnecter' }).focus();
  cy.press(Cypress.Keyboard.Keys.SPACE);
  cy.location('pathname').should('equal', '/login');
}

export function membersWithDifferentSubscriptions() {
  const first = registerMember('abonne');
  const second = registerMember('sans-theme');
  loginViaApi(first);
  cy.request<{ id: number; name: string }[]>('/api/topics').then(({ body }) => {
    const java = body.find(topic => topic.name === 'Java');
    if (!java) throw new Error('Le catalogue de recette doit contenir le thème Java.');
    csrfRequest('PUT', '/api/me/subscriptions/' + java.id).its('status').should('equal', 204);
  });
  csrfRequest('DELETE', '/api/session').its('status').should('equal', 204);
  return [first, second] as const;
}
