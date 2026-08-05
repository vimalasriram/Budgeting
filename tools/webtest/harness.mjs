/*
 * Shared plumbing for the browser-side tests: a tiny static server over
 * app/src/main/assets, a Chromium launcher, and an assertion counter.
 *
 * These tests drive the real bundled asset, so they cover the ledger's own
 * logic and the window.storage shim. What they cannot cover is the Kotlin side
 * (LedgerStore/LedgerBridge) — that is what app/src/test covers.
 */
import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { chromium } from 'playwright';

const ASSETS = path.resolve(
  path.dirname(fileURLToPath(import.meta.url)),
  '../../app/src/main/assets'
);

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.woff2': 'font/woff2',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8'
};

export async function startServer() {
  const server = createServer(async (req, res) => {
    const rel = decodeURIComponent(req.url.split('?')[0]).replace(/^\/+/, '') || 'index.html';
    const file = path.join(ASSETS, rel);
    // Refuse anything that escapes the assets directory.
    if (!file.startsWith(ASSETS)) { res.writeHead(403).end(); return; }
    try {
      const body = await readFile(file);
      res.writeHead(200, { 'Content-Type': MIME[path.extname(file)] || 'application/octet-stream' });
      res.end(body);
    } catch {
      res.writeHead(404, { 'Content-Type': 'text/plain' }).end('Not Found');
    }
  });
  await new Promise(r => server.listen(0, '127.0.0.1', r));
  return { server, url: `http://127.0.0.1:${server.address().port}/index.html` };
}

export function launch() {
  // PLAYWRIGHT_BROWSERS_PATH is set in CI images; fall back to Playwright's own
  // resolution when running locally.
  return chromium.launch();
}

export function reporter() {
  let pass = 0, fail = 0;
  return {
    check(name, cond, extra = '') {
      if (cond) { pass++; console.log('  PASS', name); }
      else { fail++; console.log('  FAIL', name, extra); }
    },
    section(title) { console.log('\n== ' + title + ' =='); },
    finish() {
      console.log(`\n${pass} passed, ${fail} failed`);
      return fail === 0;
    }
  };
}

/** The ledger renders asynchronously after storage resolves. */
export async function waitForLedger(page) {
  await page.waitForFunction(
    () => !document.getElementById('bt-panel').textContent.includes('Loading')
  );
}
