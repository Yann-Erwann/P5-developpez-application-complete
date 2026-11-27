import { randomUUID } from 'node:crypto';
import { expect, Page, test } from '@playwright/test';

function nextRegistration(page: Page) {
  return page.waitForResponse(response =>
    new URL(response.url()).pathname === '/api/users' && response.request().method() === 'POST');
}

test('l’accueil permet de créer un compte puis de se connecter avec celui-ci', async ({
  page, isMobile,
}, testInfo) => {
  const username = `recette-${randomUUID()}`;
  const email = `${username}@example.test`;
  const password = `Ab9!${randomUUID()}`;
  await page.goto('/');
  const login = page.getByRole('link', { name: 'Se connecter' });
  const register = page.getByRole('link', { name: 'S’inscrire' });
  await expect(login).toBeVisible();
  await expect(register).toBeVisible();
  const [first, second] = await page.getByRole('navigation').getByRole('link').evaluateAll(links =>
    links.map(link => {
      const { x, y, right, bottom } = link.getBoundingClientRect();
      return { x, y, right, bottom };
    }));
  if (isMobile) {
    expect(second.x).toBe(first.x);
    expect(second.y).toBeGreaterThanOrEqual(first.bottom);
  } else {
    expect(second.y).toBe(first.y);
    expect(second.x).toBeGreaterThanOrEqual(first.right);
  }
  await page.screenshot({ path: testInfo.outputPath('accueil.png'), fullPage: true });
  await page.keyboard.press('Tab');
  await expect(login).toBeFocused();
  await login.press('Enter');
  await expect(page).toHaveURL(/\/login$/);
  await page.getByRole('link', { name: 'Retour à l’accueil' }).click();
  await login.focus();
  await login.press('Tab');
  await expect(register).toBeFocused();
  await register.press('Enter');
  await expect(page.getByRole('heading', { name: 'Inscription' })).toBeVisible();
  await expect(page).toHaveURL(/\/register$/);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await page.screenshot({ path: testInfo.outputPath('inscription.png'), fullPage: true });

  const nameField = page.getByLabel('Nom d’utilisateur', { exact: true });
  const emailField = page.getByLabel('Adresse e-mail', { exact: true });
  const passwordField = page.getByLabel('Mot de passe', { exact: true });
  const submit = page.getByRole('button', { name: 'S’inscrire' });
  await nameField.fill(username);
  await nameField.press('Tab');
  await expect(emailField).toBeFocused();
  await emailField.fill(email);
  await emailField.press('Tab');
  await expect(passwordField).toBeFocused();
  await passwordField.fill('court');
  await passwordField.press('Tab');
  await expect(passwordField).toHaveAttribute('aria-invalid', 'true');
  await passwordField.fill(password);
  const registrationResponse = nextRegistration(page);
  await passwordField.press('Enter');
  expect((await registrationResponse).status()).toBe(201);
  await expect(page).toHaveURL(/\/login$/);
  await expect(page.getByRole('status')).toContainText('Votre compte a été créé');

  await page.getByRole('link', { name: 'Retour à l’accueil' }).click();
  await register.click();
  await nameField.fill(`${username}-bis`);
  await emailField.fill(email);
  await passwordField.fill(password);
  const duplicateResponse = nextRegistration(page);
  await submit.click();
  expect((await duplicateResponse).status()).toBe(409);
  await expect(page.getByRole('alert')).toContainText('déjà utilisé');
  await expect(nameField).toHaveValue(`${username}-bis`);
  await page.getByRole('link', { name: 'Retour à l’accueil' }).click();

  await login.click();
  await page.getByLabel('E-mail ou nom d’utilisateur').fill(isMobile ? email : username);
  await passwordField.fill(password);
  const topics = page.waitForResponse(response => new URL(response.url()).pathname === '/api/topics');
  await passwordField.press('Enter');
  expect((await topics).status()).toBe(200);
  await expect(page).toHaveURL(/\/topics$/);
});
