import { expect, test } from '@playwright/test';
import { BAKERY, BANK_B, JON, accessible, confirm, fillPayment, signIn } from './help';

test('only with the keyboard: signs in, pays and learns that it arrived', async ({ page }) => {
  await page.goto('/');
  await expect(page).toHaveURL(/sign-in/);
  await page.keyboard.press('Tab');
  await expect(page.locator('.skip')).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.locator('main')).toBeFocused();
  await page.keyboard.press('Tab');
  await page.keyboard.type('ane');
  await page.keyboard.press('Tab');
  await page.keyboard.type('ten-seconds');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'Mi cuenta' })).toBeVisible();
  await expect(page.locator('main')).toBeFocused();
  await expect(page).toHaveTitle('Mi cuenta · Ten Seconds');

  await page.getByRole('link', { name: 'Enviar dinero' }).last().press('Enter');
  await expect(page.locator('main')).toBeFocused();
  await page.keyboard.press('Tab');
  await page.keyboard.press('Tab');
  await page.keyboard.type(JON);
  await page.keyboard.press('Tab');
  await page.keyboard.type('Jon Goikoetxea Saez');
  await page.keyboard.press('Tab');
  await page.keyboard.type('12,50');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'El nombre coincide' })).toBeFocused();
  await page.keyboard.press('Tab');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'Confirma el pago' })).toBeFocused();
  await page.keyboard.press('Tab');
  await page.keyboard.type(/\d{6}/.exec(await page.locator('.info').innerText())![0]);
  await page.keyboard.press('Enter');
  await expect(page.getByRole('status').filter({ hasText: 'El dinero ha llegado' })).toBeVisible();

  await page.getByRole('link', { name: 'Movimientos' }).click();
  await expect(page.locator('.movements li').first()).toContainText('Transferencia enviada');
  await expect(page.locator('.movements li').first()).toContainText('Jon Goikoetxea Saez');
  await expect(page.locator('.movements li').first()).toContainText('-12,50');
});

// how long each thing takes is checked in ThreeProgramsTest; here, what the customer sees
test('the question of the project: ten seconds without an answer, and then it had arrived', async ({ page, browser }) => {
  const context = await browser.newContext({ locale: 'es-ES' });
  const office = await context.newPage();
  await signIn(office, 'operations');
  await office.getByRole('radio', { name: 'La respuesta se pierde siempre' }).check();
  await expect(office.getByRole('status').filter({ hasText: 'Hecho' })).toBeVisible();
  try {
    await signIn(page, 'ane');
    await page.goto('/pay');
    await fillPayment(page, BAKERY, 'Panaderia Goizalde', '20');
    await expect(page.locator('main h2')).toHaveText('El nombre no es exactamente igual');
    await expect(page.locator('section')).toContainText('Panadería Goizalde S.L.');
    await confirm(page);
    await expect(page.locator('main h2')).toHaveText('Aún no sabemos si ha llegado', { timeout: 20_000 });
    await expect(page.locator('section')).toContainText('No lo repitas');
    await accessible(page, 'a payment without an answer');
    // whoever leaves the page is told anyway
    await page.getByRole('link', { name: 'Mi cuenta' }).click();
    await expect(page.locator('.to-know')).toContainText('Aún no sabemos si ha llegado');
    await office.getByRole('radio', { name: 'Nada, todo funciona' }).check();
    await expect(page.locator('.to-know')).toContainText('El dinero sí había llegado', { timeout: 20_000 });
    await expect(office.locator('table')).toContainText('Completados tarde');
    await accessible(office, 'operations with something to look at');
  } finally {
    await office.getByRole('radio', { name: 'Nada, todo funciona' }).check();
    await expect(office.getByRole('status').filter({ hasText: 'Hecho' })).toBeVisible();
    await context.close();
  }
});

test('a payment that was in doubt and did not happen after all is told in "My account"', async ({ page, browser }) => {
  const context = await browser.newContext({ locale: 'es-ES' });
  const office = await context.newPage();
  await signIn(office, 'operations');
  await office.getByRole('radio', { name: 'Todo llega ocho segundos tarde' }).check();
  await expect(office.getByRole('status').filter({ hasText: 'Hecho' })).toBeVisible();
  try {
    await signIn(page, 'ane');
    await page.goto('/pay');
    await fillPayment(page, JON, 'Jon Goikoetxea Saez', '7');
    await confirm(page);
    // the order reaches the other bank too late and the answer too: unconfirmed at ten, and the rejection only at fifteen
    await expect(page.locator('main h2')).toHaveText('Aún no sabemos si ha llegado', { timeout: 20_000 });
    await expect(page.locator('main h2')).toHaveText('El pago no se ha hecho', { timeout: 20_000 });
    await page.getByRole('link', { name: 'Mi cuenta' }).click();
    await expect(page.locator('.to-know')).toContainText('Finalmente no se hizo');
    await expect(page.locator('.to-know')).toContainText('Tu dinero ya estaba en la cuenta');
  } finally {
    await office.getByRole('radio', { name: 'Nada, todo funciona' }).check();
    await expect(office.getByRole('status').filter({ hasText: 'Hecho' })).toBeVisible();
    await context.close();
  }
});

test('the fraud check: warns and lets the customer decide, or stops', async ({ page }) => {
  await signIn(page, 'jon', BANK_B);
  // most of whatever Jon has left: a high amount to somebody new, and most of the balance, whatever the other tests spent
  const accounts = await (await page.request.get(`${BANK_B}/api/accounts`)).json() as { balanceInCents: number }[];
  const mostOfIt = String(Math.floor(accounts[0].balanceInCents * 0.9 / 100));
  await page.goto(`${BANK_B}/pay`);
  const ane = 'ES7090010000000000000001';
  await fillPayment(page, ane, 'Ane Etxebarria Lopez', mostOfIt);
  await confirm(page);
  await expect(page.locator('main h2')).toHaveText('Antes de enviar, piénsalo un momento');
  await expect(page.locator('main h2')).toBeFocused();
  await expect(page.locator('.reasons li')).toHaveCount(2);
  await accessible(page, 'a warning');
  await page.getByRole('button', { name: 'No enviar' }).click();

  await fillPayment(page, ane, 'Otra Persona', mostOfIt);
  await expect(page.locator('main h2')).toHaveText('El nombre no coincide');
  await accessible(page, 'a name that does not match');
  await confirm(page);
  await expect(page.locator('main h2')).toHaveText('No vamos a enviar este pago');
  await expect(page.getByRole('button', { name: 'Lo he comprobado' })).toHaveCount(0);
  await page.getByRole('button', { name: 'No enviar' }).click();

  await fillPayment(page, ane, 'Ane Etxebarria Lopez', mostOfIt);
  await confirm(page);
  await page.getByRole('button', { name: 'Lo he comprobado' }).click();
  await expect(page.locator('main h2')).toHaveText('El dinero ha llegado');
});

test('mistakes are explained next to what caused them, and nothing written is lost', async ({ page }) => {
  await signIn(page, 'mikel');
  await page.goto('/pay');
  await fillPayment(page, 'ES12', 'Jon', '10');
  await expect(page.getByRole('alert')).toHaveText('Ese IBAN no es correcto. Revisa que no falte ni sobre ningún número.');
  await expect(page.locator('#payee')).toHaveAttribute('aria-invalid', 'true');
  await accessible(page, 'a form with a mistake');
  await fillPayment(page, JON, 'Jon', '1.234');
  await expect(page.getByRole('alert')).toContainText('Escribe un importe sin separar los miles');
  await fillPayment(page, JON, 'Jon', '9999');
  await confirm(page);
  await expect(page.getByRole('alert')).toHaveText('No tienes suficiente dinero en la cuenta.');
  await expect(page.locator('#amount')).toHaveValue('9999');

  await fillPayment(page, JON, 'Jon Goikoetxea Saez', '1');
  await page.locator('main h2 ~ button.main').click();
  const right = /\d{6}/.exec(await page.locator('.info').innerText())![0];
  await page.locator('#code').fill(right === '000000' ? '000001' : '000000');
  for (let i = 0; i < 3; i++) {
    await page.locator('form button.main').click();
    await expect(page.getByRole('alert')).toContainText('Ese código no es correcto');
    await expect(page.locator('form button.main')).toBeEnabled();
  }
  await page.locator('#code').fill(right);
  await page.locator('form button.main').click();
  await expect(page.getByRole('alert')).toHaveText('Ese código ya no sirve. Te hemos preparado uno nuevo.');
  await expect(page.locator('.info')).not.toContainText(right);
});

test('whoever is quicker than the bank is not told that they are wrong', async ({ page }) => {
  await signIn(page, 'mikel');
  await page.route('**/api/accounts', async route => {
    await new Promise(done => setTimeout(done, 1500));
    await route.continue();
  });
  await page.goto('/pay');
  await fillPayment(page, JON, 'Jon Goikoetxea Saez', '1');
  await expect(page.locator('main h2')).toHaveText('El nombre coincide');
});

test('nobody stays signed in for ever, and is warned before', async ({ page }) => {
  await page.clock.install();
  await signIn(page, 'mikel');
  await page.clock.runFor(4 * 60_000 + 5_000);
  await expect(page.getByRole('dialog', { name: '¿Sigues ahí?' })).toBeVisible();
  await accessible(page, 'the warning before signing out');
  await page.getByRole('button', { name: 'Seguir dentro' }).click();
  await expect(page.getByRole('dialog')).toBeHidden();
  await page.clock.runFor(5 * 60_000 + 5_000);
  await expect(page).toHaveURL(/sign-in/);
  await expect(page.getByRole('status')).toContainText('Hemos cerrado la sesión por seguridad');
  await expect.poll(async () => (await page.request.get('/api/accounts')).status(), 'the bank has closed it too').toBe(401);
});
