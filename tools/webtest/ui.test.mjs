/*
 * Drives the bundled ledger UI in Chromium: budget entry, expense CRUD,
 * persistence across reloads, chart, insights, and the Android back hook.
 *
 * Storage runs on the localStorage fallback here. bridge.test.mjs covers the
 * Android branch.
 */
import { startServer, launch, reporter, waitForLedger } from './harness.mjs';

const { server, url } = await startServer();
const { check, section, finish } = reporter();
const errors = [];

const browser = await launch();
const ctx = await browser.newContext({ viewport: { width: 412, height: 915 }, deviceScaleFactor: 2 });
const page = await ctx.newPage();

page.on('pageerror', e => errors.push('pageerror: ' + e.message));
page.on('console', m => {
  const src = (m.location() && m.location().url) || '';
  // /favicon.ico is a dev-server artefact; the app answers it locally,
  // see LedgerWebViewClient.shouldInterceptRequest.
  if (m.type() === 'error' && !src.includes('favicon')) errors.push('console: ' + m.text() + ' @ ' + src);
});
page.on('dialog', d => d.accept());

await page.goto(url, { waitUntil: 'networkidle' });
await waitForLedger(page);

section('bundled assets');
check('storage falls back to localStorage in a browser',
  await page.evaluate(() => window.storage.backend) === 'localStorage');
const fonts = await page.evaluate(async () => {
  await document.fonts.ready;
  return [...document.fonts].map(f => `${f.family}|${f.weight}|${f.status}`);
});
check('all four @font-face rules load from assets/fonts',
  fonts.length === 4 && fonts.every(f => f.endsWith('loaded')), fonts.join(', '));

section('budget');
check('seeded with five default categories',
  await page.locator('#cat-rows .bt-cat-row').count() === 5);
await page.fill('#total-input', '3000');
for (const [i, v] of [[0, '1200'], [1, '600'], [2, '300'], [3, '200'], [4, '150']]) {
  await page.locator('#cat-rows .cat-amt').nth(i).fill(v);
}
await page.click('#save-budget-btn');
await page.waitForTimeout(300);
check('header plate shows the total', (await page.textContent('#plate-budget')).trim() === '$3,000.00');
check('summary sums the categories', (await page.textContent('#budget-summary')).includes('$2,450.00'));

section('adding expenses');
const today = await page.evaluate(() => {
  const d = new Date();
  return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
});
await page.click('.bt-tab[data-tab="add"]');
check('date defaults to the local calendar day, not UTC',
  await page.inputValue('#exp-date') === today, await page.inputValue('#exp-date'));

async function add(cat, amt, note) {
  await page.selectOption('#exp-cat', cat);
  await page.fill('#exp-amt', String(amt));
  await page.fill('#exp-note', note);
  await page.click('#add-exp-btn');
  await page.waitForTimeout(200);
}
await add('Food', 250, 'Groceries');
await add('Food', 500, 'Restaurants');
await add('Transport', 120, 'Fuel');

await page.selectOption('#exp-cat', '__other__');
check('choosing Other reveals the custom-category field',
  await page.locator('#exp-cat-custom-wrap').isVisible());
await page.fill('#exp-cat-custom', 'Pet care');
await page.fill('#exp-amt', '80');
await page.fill('#exp-note', 'Vet visit');
await page.click('#add-exp-btn');
await page.waitForTimeout(200);

check('spent plate totals the month', (await page.textContent('#plate-spent')).trim() === '$950.00');
check('remaining plate subtracts', (await page.textContent('#plate-remaining')).trim() === '$2,050.00');
check('recent list shows all four', await page.locator('#last10-wrap .bt-expense-item').count() === 4);

section('persistence');
await page.reload({ waitUntil: 'networkidle' });
await waitForLedger(page);
check('budget survives a reload', (await page.textContent('#plate-budget')).trim() === '$3,000.00');
check('expenses survive a reload', (await page.textContent('#plate-spent')).trim() === '$950.00');
check('banner reports what was loaded',
  (await page.textContent('#bt-storage-banner')).includes('4 expense(s)'));

const fresh = await ctx.newPage();
await fresh.goto(url, { waitUntil: 'networkidle' });
await waitForLedger(fresh);
check('a brand-new page sees the same data',
  (await fresh.textContent('#plate-spent')).trim() === '$950.00');
await fresh.close();

section('editing and deleting');
await page.click('.bt-tab[data-tab="all"]');
await page.waitForTimeout(150);
check('all entries listed', await page.locator('#all-list .bt-expense-item').count() === 4);
await page.locator('#all-list [data-edit]').first().click();
await page.waitForTimeout(150);
check('edit form opens inline', await page.locator('.bt-edit-form').count() === 1);
await page.fill('.bt-edit-form .edit-amt', '95');
await page.click('.bt-edit-form [data-save]');
await page.waitForTimeout(250);
check('edited amount reaches the plate', (await page.textContent('#plate-spent')).trim() === '$965.00');

await page.locator('#all-list [data-del]').first().click();
await page.waitForTimeout(250);
check('delete removes the row', await page.locator('#all-list .bt-expense-item').count() === 3);

section('android back hook');
check('back is consumed while off the Budget tab',
  await page.evaluate(() => window.btHandleBack()) === true);
await page.waitForTimeout(100);
check('back lands on the Budget tab',
  await page.locator('.bt-tab.active').textContent() === 'Budget');
check('back is not consumed on the Budget tab — the app may exit',
  await page.evaluate(() => window.btHandleBack()) === false);

section('chart');
await page.click('.bt-tab[data-tab="chart"]');
await page.waitForTimeout(200);
check('chart renders', await page.locator('#chart-wrap svg').count() === 1);
// One bar per category in the union of budgeted and spent; Pet care was deleted.
check('a bar per category', await page.locator('#chart-wrap svg rect').count() === 5);
check('the over-budget category is red',
  (await page.innerHTML('#chart-wrap')).includes('var(--red)'));

section('insights');
await page.click('.bt-tab[data-tab="insights"]');
await page.waitForTimeout(150);
await page.click('#dev-btn');
await page.waitForTimeout(150);
const dev = await page.textContent('#insight-result');
check('budget-vs-actual card renders', dev.includes('Budget check'));
check('Food flagged over budget', /Food — spent \$750\.00 of \$600\.00/.test(dev));
check('overall still on track', dev.includes('On track'));
await page.click('#tips-btn');
await page.waitForTimeout(150);
check('tips target the overspent category',
  (await page.textContent('#insight-result')).includes('Food'));

section('errors');
check('no JS or resource errors', errors.length === 0, errors.join(' | '));

await browser.close();
server.close();
process.exit(finish() ? 0 : 1);
