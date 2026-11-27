import { randomUUID } from 'node:crypto';
import { expect, Page, test } from '@playwright/test';

async function openNavigation(page: Page, mobile: boolean): Promise<void> {
  if (mobile) await page.getByRole('button', { name: 'Ouvrir le menu' }).press('Enter');
}

test('le profil affiche uniquement les informations et abonnements du titulaire', async ({ page, isMobile }, testInfo) => {
  const first = process.env['MDD_E2E_ACCOUNT_A'];
  const second = process.env['MDD_E2E_ACCOUNT_B'];
  const password = process.env['MDD_E2E_PASSWORD'];
  if (!first || !second || !password) throw new Error('Configurer les deux comptes du catalogue et leur mot de passe.');

  await page.goto('/profile');
  await expect(page).toHaveURL(/\/login$/);
  for (const [index, identifier] of [first, second].entries()) {
    await page.getByLabel('E-mail ou nom d’utilisateur').fill(identifier);
    await page.getByLabel('Mot de passe').fill(password);
    await page.getByRole('button', { name: 'Se connecter' }).press('Enter');
    await expect(page).toHaveURL(/\/topics$/);
    await openNavigation(page, isMobile);
    await page.getByRole('link', { name: 'Profil', exact: true }).press('Enter');
    await expect(page.getByRole('heading', { name: 'Profil utilisateur' })).toBeVisible();
    await expect(page.getByLabel(index ? 'Adresse e-mail' : 'Nom d’utilisateur', { exact: true })).toHaveValue(identifier);
    const subscriptions = page.getByRole('region', { name: 'Abonnements' });
    if (index === 0) {
      await expect(subscriptions.getByRole('heading', { name: 'Java', exact: true })).toBeVisible();
      await page.reload();
      await expect(subscriptions.getByRole('heading', { name: 'Java', exact: true })).toBeVisible();
    } else {
      await expect(subscriptions.getByRole('article')).toHaveCount(0);
      await expect(subscriptions.getByRole('status')).toContainText('aucun thème');
    }
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: testInfo.outputPath(index ? 'profil-vide.png' : 'profil.png'), fullPage: true });
    await openNavigation(page, isMobile);
    await page.getByRole('button', { name: 'Se déconnecter' }).press('Enter');
    await expect(page).toHaveURL(/\/login$/);
  }
});

test('le titulaire sauvegarde son profil et se reconnecte après un changement de mot de passe', async ({ page }, testInfo) => {
  const username = 'profil-' + randomUUID();
  const email = username + '@example.test';
  const password = 'Aa9!' + randomUUID();
  const token = await (await page.request.get('/api/csrf')).json();
  const created = await page.request.post('/api/users', {
    headers: { 'X-CSRF-TOKEN': token.token }, data: { username, email, password },
  });
  expect(created.status()).toBe(201);

  await page.goto('/login');
  const identifier = page.getByLabel('E-mail ou nom d’utilisateur');
  const secret = page.getByLabel('Mot de passe', { exact: true });
  await identifier.fill(email);
  await secret.fill(password);
  await secret.press('Enter');
  await expect(page).toHaveURL(/\/topics$/);
  await page.goto('/profile');

  const name = page.getByLabel('Nom d’utilisateur', { exact: true });
  const emailField = page.getByLabel('Adresse e-mail', { exact: true });
  const newPassword = page.getByLabel('Nouveau mot de passe', { exact: true });
  const save = page.getByRole('button', { name: 'Sauvegarder' });
  await name.fill(username + '-bis');
  await name.press('Tab');
  await expect(emailField).toBeFocused();
  const newEmail = 'bis-' + email;
  await emailField.fill(newEmail);
  await save.press('Enter');
  await expect(page.getByRole('status').filter({ hasText: 'sauvegardé' })).toBeVisible();
  await page.reload();
  await expect(name).toHaveValue(username + '-bis');
  await expect(emailField).toHaveValue(newEmail);
  await page.screenshot({ path: testInfo.outputPath('edition-profil.png'), fullPage: true });
  await newPassword.fill(password + '2');
  await newPassword.press('Tab');
  const current = page.getByLabel('Mot de passe actuel', { exact: true });
  await expect(current).toBeFocused();
  await current.fill(password);
  await save.press('Enter');
  await expect(page).toHaveURL(/\/login$/);
  await expect(page.getByRole('status')).toContainText('Mot de passe modifié');
  await identifier.fill(newEmail);
  await secret.fill(password + '2');
  await secret.press('Enter');
  await expect(page).toHaveURL(/\/topics$/);
  await page.goto('/profile');
  await expect(emailField).toHaveValue(newEmail);
});
