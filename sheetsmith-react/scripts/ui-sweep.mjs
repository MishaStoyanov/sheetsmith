#!/usr/bin/env node
/* global process, console, setTimeout, fetch, WebSocket, URL */
// Opens every screen as every role in headless Chrome and prints what is wrong, as text:
// console errors, failed requests, sideways overflow, clipped labels, buttons without a name.
//
//   node scripts/ui-sweep.mjs [http://localhost:5173]
//
// Needs the app running with accounts on. SWEEP_ADMIN=name:password signs in the superadmin
// (default admin:admin, a fresh instance); the other two roles are created and removed again.
import { spawn } from 'node:child_process';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { randomBytes } from 'node:crypto';

const url = process.argv[2] || 'http://localhost:5173';
const [adminName, adminPassword] = (process.env.SWEEP_ADMIN || 'admin:admin').split(':');
const binary = process.env.CHROME || 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const profile = mkdtempSync(join(tmpdir(), 'ui-sweep-'));
const chrome = spawn(binary, ['--headless=new', '--remote-debugging-port=9334', `--user-data-dir=${profile}`,
  '--no-first-run', 'about:blank'], { stdio: 'ignore' });
const wait = (ms) => new Promise(r => setTimeout(r, ms));

let page;
for (let i = 0; i < 30 && !page; i++) {
  await wait(400);
  page = (await fetch('http://127.0.0.1:9334/json').then(r => r.json()).catch(() => [])).find(t => t.type === 'page');
}
const ws = new WebSocket(page.webSocketDebuggerUrl);
await new Promise(r => { ws.onopen = r; });
let seq = 0;
let problems = [];
let quiet = true;
const pending = new Map();
ws.onmessage = (e) => {
  const m = JSON.parse(e.data);
  if (m.id) return pending.get(m.id)?.(m);
  if (quiet) return;
  if (m.method === 'Runtime.exceptionThrown') problems.push('exception: ' + (m.params.exceptionDetails.exception?.description || m.params.exceptionDetails.text).split('\n')[0]);
  if (m.method === 'Runtime.consoleAPICalled' && m.params.type === 'error') problems.push('console: ' + m.params.args.map(a => a.value ?? a.description).join(' ').slice(0, 220));
  if (m.method === 'Network.responseReceived' && m.params.response.status >= 400) problems.push(`http ${m.params.response.status}: ${new URL(m.params.response.url).pathname}`);
};
const send = (method, params = {}) => new Promise(r => { const id = ++seq; pending.set(id, r); ws.send(JSON.stringify({ id, method, params })); });
const js = async (expression) => (await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true })).result?.result?.value;
for (const d of ['Runtime', 'Network', 'Page']) await send(`${d}.enable`);

const signIn = (name, password) => js(`fetch('/api/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json' },
  body: ${JSON.stringify(JSON.stringify({ name, password }))} }).then(r => r.ok ? r.json().then(b => b.accessToken) : 'HTTP ' + r.status)`);
const api = (token, method, path, body) => js(`fetch(${JSON.stringify(path)}, { method: ${JSON.stringify(method)},
  headers: { Authorization: 'Bearer ${token}', 'Content-Type': 'application/json' }${body ? `, body: ${JSON.stringify(JSON.stringify(body))}` : ''} })
  .then(async r => ({ status: r.status, body: await r.text() }))`);

const inspect = `(() => {
  const out = [];
  const wide = document.documentElement.scrollWidth - innerWidth;
  if (wide > 1) out.push('page scrolls sideways by ' + wide + 'px');
  for (const el of document.querySelectorAll('body *')) {
    const box = el.getBoundingClientRect();
    if (!box.width || !box.height) continue;
    const style = getComputedStyle(el);
    if (el.matches('button') && !(el.innerText.trim() || el.getAttribute('aria-label') || el.title)) out.push('button without a name: ' + el.outerHTML.slice(0, 140));
    const own = [...el.childNodes].some(n => n.nodeType === 3 && n.textContent.trim());
    if (own && style.overflowX === 'hidden' && style.textOverflow !== 'ellipsis' && el.scrollWidth > el.clientWidth + 2 && el.clientWidth > 4)
      out.push('text cut off: "' + el.innerText.trim().slice(0, 80) + '"');
    if (el.matches('button, input, select') && box.right > innerWidth + 2 && !el.closest('[style*="overflow"], table')) out.push('control off the right edge: "' + (el.innerText || el.getAttribute('aria-label') || el.tagName).slice(0, 60) + '"');
  }
  return [...new Set(out)];
})()`;

const made = [];
let boss;
let total = 0;
try {
  await send('Page.navigate', { url });
  await wait(2500);
  boss = await signIn(adminName, adminPassword);
  if (!boss || boss.startsWith('HTTP')) throw new Error(`Cannot sign in as ${adminName}: ${boss}`);
  const password = 'Sw!' + randomBytes(12).toString('hex');
  const roles = [['superadmin', adminName, adminPassword]];
  for (const role of ['ADMIN', 'USER']) {
    const name = `sweep-${role.toLowerCase()}`;
    const r = await api(boss, 'POST', '/api/users', { name, password, role });
    if (r.status >= 300) throw new Error(`Cannot create ${name}: ${r.status} ${r.body}`);
    made.push(JSON.parse(r.body).id);
    roles.push([role.toLowerCase(), name, password]);
  }
  for (const [role, name, pass] of roles) {
    for (const width of [1440, 960]) {
      quiet = true;
      await send('Network.clearBrowserCookies');
      await send('Emulation.setDeviceMetricsOverride', { width, height: 900, deviceScaleFactor: 1, mobile: false });
      await signIn(name, pass);
      await send('Page.reload');
      await wait(2800);
      const labels = await js(`[...document.querySelectorAll('nav .ss-nav-item')].map(b => b.getAttribute('aria-label') || b.title || b.innerText.trim())`) || [];
      const screens = labels.filter(l => l && !/sign out|log out|collapse|expand|theme|light|dark/i.test(l));
      if (!screens.length) console.log(`${role} ${width}: no navigation found`);
      for (const label of screens) {
        problems = []; quiet = false;
        await js(`[...document.querySelectorAll('nav .ss-nav-item')].find(b => (b.getAttribute('aria-label') || b.title || b.innerText.trim()) === ${JSON.stringify(label)})?.click()`);
        await wait(1300);
        const found = [...new Set([...problems, ...(await js(inspect) || [])])];
        quiet = true;
        total += found.length;
        console.log(`${role.padEnd(10)} ${width}  ${label.padEnd(10)} ${found.length ? '' : 'ok'}`);
        for (const f of found) console.log('    ' + f);
        if (label === 'Settings') {
          await js(`[...document.querySelectorAll('button')].find(b => b.textContent === '✕')?.click()`);
          await wait(300);
        }
      }
    }
  }
} catch (e) {
  console.log(e.message);
  process.exitCode = 1;
} finally {
  quiet = true;
  for (const id of made) {
    const r = await api(boss, 'DELETE', `/api/users/${id}`);
    if (r?.status >= 300) console.log(`could not remove user ${id}: ${r.status} ${r.body}`);
  }
  chrome.kill();
  await wait(1200);
  try { rmSync(profile, { recursive: true, force: true }); } catch { /* Chrome may still hold it */ }
}
console.log(`\n${total} findings`);
