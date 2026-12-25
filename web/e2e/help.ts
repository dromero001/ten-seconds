import AxeBuilder from '@axe-core/playwright';
import { Page, expect } from '@playwright/test';

export const BANK_B = 'http://localhost:8102';
export const JON = 'ES4590020000000000000001';
export const BAKERY = 'ES1890020000000000000002';

export async function signIn(page: Page, username: string, bank = '') {
  await page.goto(`${bank}/sign-in`);
  await page.locator('#username').fill(username);
  await page.locator('#password').fill('ten-seconds');
  await page.locator('form button.main').click();
  await page.waitForURL(url => url.pathname !== '/sign-in');
}

export async function fillPayment(page: Page, payee: string, name: string, amount: string) {
  await page.locator('#payee').fill(payee);
  await page.locator('#name').fill(name);
  await page.locator('#amount').fill(amount);
  await page.locator('form button.main').click();
}

/** From the result of the name check to the last button. */
export async function confirm(page: Page) {
  await page.locator('main h2 ~ button.main').click();
  const code = /\d{6}/.exec(await page.locator('.info').innerText())![0];
  await page.locator('#code').fill(code);
  await page.locator('form button.main').click();
}

/** What a machine can tell of WCAG 2.2 AA, in both colour schemes, and that nothing has to be scrolled sideways at 320 pixels. */
export async function accessible(page: Page, where: string) {
  for (const colorScheme of ['light', 'dark'] as const) {
    await page.emulateMedia({ colorScheme });
    const { violations } = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice']).analyze();
    expect(violations.map(v => `${v.id}: ${v.nodes.map(n => n.html).join(' ')}`), `${where}, ${colorScheme}`).toEqual([]);
  }
  await page.emulateMedia({ colorScheme: 'light' });
  const size = page.viewportSize()!;
  await page.setViewportSize({ width: 320, height: 640 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth), `${where}, sideways at 320`).toBeLessThanOrEqual(320);
  await page.setViewportSize(size);
}
