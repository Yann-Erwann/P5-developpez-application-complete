import { randomUUID } from 'node:crypto';
import { APIRequestContext, expect, test } from '@playwright/test';

async function csrf(request: APIRequestContext): Promise<Record<string, string>> {
  const response = await request.get('/api/csrf');
  expect(response.status()).toBe(200);
  return { 'X-CSRF-TOKEN': (await response.json()).token };
}

async function openMemberSession(request: APIRequestContext, prefix: string): Promise<string> {
  const username = prefix + randomUUID().slice(0, 8);
  const password = 'Aa9!' + randomUUID();
  const registered = await request.post('/api/users', {
    headers: await csrf(request), data: { username, email: username + '@example.test', password },
  });
  expect(registered.status()).toBe(201);
  const session = await request.post('/api/session', {
    headers: await csrf(request), data: { identifier: username, password },
  });
  expect(session.status()).toBe(204);
  return username;
}

test('un autre membre commente au clavier et les deux comptes relisent la même discussion', async ({ page, playwright, baseURL, ignoreHTTPSErrors }, testInfo) => {
  const writer = await playwright.request.newContext({ baseURL, ignoreHTTPSErrors });
  try {
    await openMemberSession(writer, 'publication-');
    const topics = await writer.get('/api/topics');
    const topic = (await topics.json()).find((item: { name: string }) => item.name === 'TypeScript');
    expect(topic).toBeDefined();
    const links: string[] = [];
    for (const title of ['Une question sur TypeScript', 'Une autre discussion']) {
      const article = await writer.post('/api/articles', {
        headers: await csrf(writer), data: { topicId: topic.id, title, body: 'Comment typer ce composant ?' },
      });
      expect(article.status()).toBe(201);
      links.push('/articles/' + (await article.json()).id);
    }

    const author = await openMemberSession(page.request, 'lecteur-');
    await page.goto(links[0]);
    const thread = page.getByRole('region', { name: 'Commentaires' });
    const input = thread.getByLabel('Votre commentaire');
    const submit = thread.getByRole('button', { name: 'Envoyer le commentaire' });
    await input.fill('   ');
    await input.press('Tab');
    await expect(submit).toBeFocused();
    await submit.press('Enter');
    await expect(input).toHaveAttribute('aria-invalid', 'true');
    const body = 'On peut utiliser une interface.\n<em>Voici mon exemple.</em>';
    await input.fill(body);
    await submit.press('Enter');
    await expect(thread.getByRole('status')).toHaveText('Commentaire publié.');
    await expect(input).toHaveValue('');
    await page.reload();
    const row = thread.getByRole('listitem');
    await expect(row).toHaveCount(1);
    await expect(row).toContainText(author);
    await expect(row.locator('p')).toHaveText(body);
    await expect(row.locator('em')).toHaveCount(0);
    await expect(row.locator('time')).toHaveAttribute('datetime', /Z$/);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: testInfo.outputPath('discussion.png'), fullPage: true, scale: 'css' });
    const persisted = await writer.get('/api' + links[0]);
    expect((await persisted.json()).comments).toMatchObject([{ author: { username: author }, body }]);
    await page.goto(links[1]);
    await expect(thread).toContainText('Aucun commentaire');
    await expect(thread.getByRole('listitem')).toHaveCount(0);
  } finally {
    await writer.dispose();
  }
});
