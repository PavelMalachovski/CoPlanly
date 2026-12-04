/**
 * The hosted site's security headers (security audit, December 2026): `firebase.json` sets one
 * Content-Security-Policy for every path, and its `script-src` names each inline `<script>` under
 * `web/` by its SHA-256 rather than allowing inline script outright. So an edit to one of those
 * scripts must come with its new hash, or the browser refuses to run it on the live page; this
 * test fails first, with the hash to paste. It also holds the headers every page must carry.
 * Run with `node --test tools/test/*.test.js`.
 */
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const ROOT = path.join(__dirname, '..', '..');
const WEB = path.join(ROOT, 'web');
const HOSTING = JSON.parse(fs.readFileSync(path.join(ROOT, 'firebase.json'), 'utf8')).hosting;

/**
 * Every HTML page under `web/`.
 *
 * @param {string} dir A directory.
 * @return {!Array<string>} The pages, as absolute paths.
 */
function pages(dir) {
  return fs.readdirSync(dir, {withFileTypes: true}).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return pages(full);
    return entry.name.endsWith('.html') ? [full] : [];
  });
}

/** The headers `firebase.json` sets on every path (`source: "**"`). */
function everywhere() {
  const block = (HOSTING.headers || []).find((h) => h.source === '**');
  assert.ok(block, 'firebase.json sets no headers for "**"');
  return Object.fromEntries(block.headers.map(({key, value}) => [key, value]));
}

test('every inline script under web/ is named by its hash in the site\'s CSP', () => {
  const csp = everywhere()['Content-Security-Policy'];
  const scriptSrc = csp.split(';').map((d) => d.trim()).find((d) => d.startsWith('script-src'));
  assert.ok(scriptSrc, 'the CSP has no script-src');
  assert.ok(!scriptSrc.includes("'unsafe-inline'"), 'script-src must not allow inline script outright');
  for (const page of pages(WEB)) {
    const html = fs.readFileSync(page, 'utf8');
    for (const match of html.matchAll(/<script([^>]*)>([\s\S]*?)<\/script>/g)) {
      assert.ok(!/\bsrc=/.test(match[1]), `${path.relative(ROOT, page)} loads a script file; give it a source in the CSP`);
      const hash = `'sha256-${crypto.createHash('sha256').update(match[2], 'utf8').digest('base64')}'`;
      assert.ok(scriptSrc.includes(hash),
          `${path.relative(ROOT, page)} has an inline script the CSP does not name: add ${hash} to ` +
          'script-src in firebase.json (and drop the hash it replaces)');
    }
  }
});

test('every path carries the framing, sniffing, referrer and permission headers', () => {
  const headers = everywhere();
  const csp = headers['Content-Security-Policy'];
  assert.match(csp, /frame-ancestors 'none'/);
  assert.match(csp, /default-src 'none'/);
  assert.match(csp, /base-uri 'none'/);
  assert.equal(headers['X-Frame-Options'], 'DENY');
  assert.equal(headers['X-Content-Type-Options'], 'nosniff');
  assert.equal(headers['Referrer-Policy'], 'no-referrer');
  assert.match(headers['Permissions-Policy'], /camera=\(\)/);
});
