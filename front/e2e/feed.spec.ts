import { expect, test } from '@playwright/test';

test('le fil personnel trie les articles au clavier sur les deux formats', async ({ page, isMobile }, testInfo) => {
  const alice = process.env['MDD_E2E_ACCOUNT_A'];
  const bob = process.env['MDD_E2E_ACCOUNT_B'];
  const password = process.env['MDD_E2E_PASSWORD'];
  if (!alice || !bob || !password) throw new Error('Configurer les comptes et les articles de recette du fil.');

  await page.goto('/feed');
  await expect(page).toHaveURL(/\/login$/);
  for (const identifier of [alice, bob]) {
    await page.getByLabel('E-mail ou nom d’utilisateur').fill(identifier);
    await page.getByLabel('Mot de passe', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Se connecter' }).press('Enter');
    await expect(page).toHaveURL(/\/feed$/);
    if (identifier === alice) {
      const cards = page.getByRole('article');
      const titles = cards.getByRole('heading');
      await expect(titles).toHaveText(['Java récent', 'Java ancien']);
      const boxes = await cards.evaluateAll(nodes => nodes.map(node => node.getBoundingClientRect().top));
      expect(boxes[0] === boxes[1]).toBe(!isMobile);
      await page.getByRole('button', { name: 'Trier du plus ancien au plus récent' }).press('Enter');
      await expect(titles).toHaveText(['Java ancien', 'Java récent']);
      await page.getByRole('button', { name: 'Trier du plus récent au plus ancien' }).press('Enter');
      await expect(titles).toHaveText(['Java récent', 'Java ancien']);
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      await page.screenshot({ path: testInfo.outputPath('fil.png'), fullPage: true });
      await page.goto('/');
      await expect(page).toHaveURL(/\/feed$/);
      await expect(titles).toHaveText(['Java récent', 'Java ancien']);
    } else {
      await expect(page.getByRole('status')).toContainText('Aucun article');
      await expect(page.getByRole('article')).toHaveCount(0);
    }
    if (isMobile) await page.getByRole('button', { name: 'Ouvrir le menu' }).press('Enter');
    await page.getByRole('button', { name: 'Se déconnecter' }).press('Enter');
    await expect(page).toHaveURL(/\/login$/);
  }
});
