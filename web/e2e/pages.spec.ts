import { expect, test } from '@playwright/test';
import { accessible, signIn } from './help';

const LANGUAGES = { Español: 'es', Euskara: 'eu', English: 'en', Français: 'fr' };

test('every page in every language', async ({ page }) => {
  test.setTimeout(180_000);
  const problems: string[] = [];
  page.on('pageerror', e => problems.push(e.message));
  page.on('console', m => { if (/Content Security Policy|NG\d+/.test(m.text())) problems.push(m.text()); });
  const titles: Record<string, Set<string>> = {};
  const look = async (path: string) => {
    await page.goto(path);
    await expect(page.locator('h1')).toBeVisible();
    await page.waitForLoadState('networkidle').catch(() => { /* some pages keep asking */ });
    for (const [name, lang] of Object.entries(LANGUAGES)) {
      await page.getByRole('button', { name, exact: true }).click(); // without reloading
      await expect(page.locator('html')).toHaveAttribute('lang', lang);
      (titles[path] ??= new Set()).add(await page.title());
      await accessible(page, `${path} in ${name}`);
    }
  };
  await look('/sign-in');
  await signIn(page, 'mikel');
  for (const path of ['/accounts', '/pay', '/history']) await look(path);
  await page.locator('.who button').click();
  await signIn(page, 'operations');
  await look('/operations');
  for (const [path, seen] of Object.entries(titles)) expect(seen.size, `titles of ${path}`).toBe(4);
  expect(problems).toEqual([]);
});

test('says that Basque and French have not been reviewed', async ({ page }) => {
  await page.goto('/sign-in');
  await expect(page.locator('.notice')).not.toContainText('revisado');
  await page.getByRole('button', { name: 'Euskara' }).click();
  await expect(page.locator('.notice')).toContainText('ez du oraindik');
  await page.reload();
  await expect(page.locator('html'), 'and remembers the choice').toHaveAttribute('lang', 'eu');
});

test('each person has their own pages', async ({ page }) => {
  await signIn(page, 'mikel');
  await page.goto('/operations');
  await expect(page).toHaveURL(/accounts/);
  await page.locator('.who button').click();
  await signIn(page, 'operations');
  await page.goto('/pay');
  await expect(page).toHaveURL(/operations/);
});
