/*
 * Exercises the Android branch of the window.storage shim.
 *
 * A stand-in AndroidLedgerStore returns the same JSON envelopes as
 * LedgerBridge.kt, backed by a store that survives reloads the way files on
 * disk do. If the envelope contract in LedgerBridge changes, this test is what
 * catches the shim drifting away from it.
 */
import { startServer, launch, reporter, waitForLedger } from './harness.mjs';

const { server, url } = await startServer();
const { check, section, finish } = reporter();
const errors = [];

const browser = await launch();
const ctx = await browser.newContext({ viewport: { width: 412, height: 915 } });

await ctx.addInitScript(() => {
  const disk = (window.__disk = window.__disk || {});
  const SAFE_KEY = /^[A-Za-z0-9_-]{1,64}$/; // LedgerStore.SAFE_KEY
  window.AndroidLedgerStore = {
    get(key) {
      if (!SAFE_KEY.test(key)) {
        return JSON.stringify({ ok: false, error: `Unsupported ledger key: '${key}'` });
      }
      return JSON.stringify({
        ok: true,
        value: Object.prototype.hasOwnProperty.call(disk, key) ? disk[key] : null
      });
    },
    set(key, value) {
      if (!SAFE_KEY.test(key)) {
        return JSON.stringify({ ok: false, error: `Unsupported ledger key: '${key}'` });
      }
      disk[key] = String(value);
      window.sessionStorage.setItem('disk', JSON.stringify(disk)); // stands in for durability
      return JSON.stringify({ ok: true });
    }
  };
  const saved = window.sessionStorage.getItem('disk');
  if (saved) Object.assign(disk, JSON.parse(saved));
});

const page = await ctx.newPage();
page.on('pageerror', e => errors.push(e.message));
page.on('dialog', d => d.accept());
await page.goto(url, { waitUntil: 'networkidle' });
await waitForLedger(page);

section('backend selection');
check('shim binds to the native bridge when present',
  await page.evaluate(() => window.storage.backend) === 'android');
check('an empty store reads as a fresh start, not an error',
  (await page.textContent('#bt-storage-banner')).includes('fresh start'));

section('writes through the envelope');
await page.fill('#total-input', '4500');
await page.locator('#cat-rows .cat-amt').nth(1).fill('800');
await page.click('#save-budget-btn');
await page.waitForTimeout(200);
await page.click('.bt-tab[data-tab="add"]');
await page.selectOption('#exp-cat', 'Food');
await page.fill('#exp-amt', '123.45');
await page.fill('#exp-note', 'bridge test');
await page.click('#add-exp-btn');
await page.waitForTimeout(200);

const disk = await page.evaluate(() => window.__disk);
check('budget stored as JSON under its own key', JSON.parse(disk.budget).total === 4500);
check('expenses stored as JSON under their own key', JSON.parse(disk.expenses).length === 1);
check('the amount is stored exactly', JSON.parse(disk.expenses)[0].amount === 123.45);

section('reads back after a restart');
await page.reload({ waitUntil: 'networkidle' });
await waitForLedger(page);
check('budget restored', (await page.textContent('#plate-budget')).trim() === '$4,500.00');
check('spend restored', (await page.textContent('#plate-spent')).trim() === '$123.45');
check('banner counts the restored expenses',
  (await page.textContent('#bt-storage-banner')).includes('1 expense(s)'));

section('failures reach the user');
await page.evaluate(() => {
  window.AndroidLedgerStore.set = () =>
    JSON.stringify({ ok: false, error: 'No space left on device' });
});
await page.click('.bt-tab[data-tab="add"]');
await page.selectOption('#exp-cat', 'Food');
await page.fill('#exp-amt', '10');
await page.click('#add-exp-btn');
await page.waitForTimeout(300);
check('a failed save is reported, not swallowed',
  (await page.textContent('#bt-storage-banner')).includes('No space left on device'));

section('errors');
check('no JS errors', errors.length === 0, errors.join(' | '));

await browser.close();
server.close();
process.exit(finish() ? 0 : 1);
