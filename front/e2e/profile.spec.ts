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
    await expect(page.locator('dl').getByText(identifier, { exact: true })).toBeVisible();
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
