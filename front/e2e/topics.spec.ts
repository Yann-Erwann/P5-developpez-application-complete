import { expect, Page, test } from '@playwright/test';

function setting(name: string): string {
  const value = process.env[name];
  if (!value) throw new Error(`La variable ${name} est requise pour la recette du catalogue.`);
  return value;
}

async function logIn(page: Page, identifier: string, password: string): Promise<void> {
  const identity = page.getByLabel('E-mail ou nom d’utilisateur');
  const secret = page.getByLabel('Mot de passe');
  await identity.fill(identifier);
  await identity.press('Tab');
  await expect(secret).toBeFocused();
  await secret.fill(password);
  await secret.press('Enter');
  await expect(page).toHaveURL(/\/topics$/);
}

async function expectJavaSubscription(page: Page, subscribed: boolean): Promise<void> {
  const java = page.getByRole('article').filter({ has: page.getByRole('heading', { name: 'Java', exact: true }) });
  await expect(java.getByText(subscribed ? 'Déjà abonné' : 'Non abonné', { exact: true })).toBeVisible();
}

test('le catalogue conserve la session et isole les abonnements de deux comptes', async ({
  browser, page, context, baseURL, ignoreHTTPSErrors, isMobile,
}, testInfo) => {
  const accountA = setting('MDD_E2E_ACCOUNT_A');
  const accountB = setting('MDD_E2E_ACCOUNT_B');
  const password = setting('MDD_E2E_PASSWORD');
  await page.goto('/topics');
  await expect(page).toHaveURL(/\/login$/);
  await expect(page.getByRole('heading', { name: 'Se connecter' })).toBeVisible();
  await page.screenshot({ path: testInfo.outputPath('connexion.png'), fullPage: true });
  await logIn(page, accountA, password);
  await expectJavaSubscription(page, true);
  await page.reload();
  await expectJavaSubscription(page, true);
  const [first, second] = await page.getByRole('article').evaluateAll(cards => cards.slice(0, 2).map(card => {
    const { x, y, right, bottom } = card.getBoundingClientRect();
    return { x, y, right, bottom };
  }));
  expect(second).toBeDefined();
  if (isMobile) {
    expect(second.x).toBe(first.x);
    expect(second.y).toBeGreaterThanOrEqual(first.bottom);
  } else {
    expect(second.y).toBe(first.y);
    expect(second.x).toBeGreaterThanOrEqual(first.right);
  }
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await page.screenshot({ path: testInfo.outputPath('themes.png'), fullPage: true });

  const persistent = (await context.cookies()).filter(cookie => cookie.name === 'SESSION' && cookie.expires > Date.now() / 1000);
  expect(persistent).toHaveLength(1);
  expect(persistent[0]).toMatchObject({ httpOnly: true, secure: true, sameSite: 'Lax' });
  const reopened = await browser.newContext({ baseURL, ignoreHTTPSErrors });
  const other = await browser.newContext({ baseURL, ignoreHTTPSErrors });
  try {
    await reopened.addCookies(persistent);
    const returningPage = await reopened.newPage();
    await returningPage.goto('/topics');
    await expectJavaSubscription(returningPage, true);

    const otherPage = await other.newPage();
    await otherPage.goto('/topics');
    await expect(otherPage).toHaveURL(/\/login$/);
    await logIn(otherPage, accountB, password);
    await expectJavaSubscription(otherPage, false);

    if (isMobile) {
      const menu = page.getByRole('button', { name: 'Ouvrir le menu' });
      await menu.click();
      await expect(page.getByRole('dialog')).toBeVisible();
      await page.keyboard.press('Escape');
      await expect(menu).toBeFocused();
      await menu.press('Enter');
      await page.screenshot({ path: testInfo.outputPath('menu.png'), fullPage: true });
    }
    await page.getByRole('button', { name: 'Se déconnecter' }).press('Enter');
    await expect(page).toHaveURL(/\/login$/);
    await returningPage.reload();
    await expect(returningPage).toHaveURL(/\/login$/);
    await otherPage.reload();
    await expectJavaSubscription(otherPage, false);
  } finally {
    await reopened.close();
    await other.close();
  }
});

test('une panne de lecture permet de réessayer et de voir le catalogue vide', async ({ page }, testInfo) => {
  let reads = 0;
  await page.route('**/api/topics', async route => {
    if (route.request().method() !== 'GET') return route.continue();
    reads++;
    if (reads === 1) return route.abort('failed');
    return route.fulfill({ status: 200, contentType: 'application/json', body: '[]' });
  });
  await page.goto('/topics');
  await expect(page.getByRole('alert')).toHaveText('Les thèmes n’ont pas pu être chargés.');
  await expect(page.getByRole('article')).toHaveCount(0);
  await page.screenshot({ path: testInfo.outputPath('themes-erreur.png'), fullPage: true });
  await page.getByRole('button', { name: 'Réessayer' }).click();
  await expect(page.getByRole('status')).toHaveText('Aucun thème pour le moment.');
  await expect(page.getByRole('alert')).toHaveCount(0);
  await expect(page.getByRole('article')).toHaveCount(0);
  expect(reads).toBe(2);
  await page.screenshot({ path: testInfo.outputPath('themes-vides.png'), fullPage: true });
});
