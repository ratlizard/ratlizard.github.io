// Checks of a real keyboard and of the saves store in headless Chrome, with the
// game running.
//
// On a Mac there is no key-up in a browser for a key released while Command is
// down, or for one released in another window. Until 28 December 2026 such a
// key was down in the game for good and went on repeating. Here the keys are
// pressed with those key-ups left out, and every press and release that
// reaches the module is counted. A store that fails and a lost graphics
// context, two faults of the same day, are checked after them.
//
// The control is the ordinary key at the start: one press and one release.
//
// Usage: node keys_probe.mjs [game.sit]
import { spawn } from 'node:child_process';
import { existsSync, rmSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { setTimeout as sleep } from 'node:timers/promises';

const here = dirname(fileURLToPath(import.meta.url));
// CW_WWW is another checkout's www folder, for a run on an older page.
const www = process.env.CW_WWW || here;
const CHROME = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const game = process.argv.find(a => a.endsWith('.sit')) || 'game.sit';

let failures = 0;
const fail = (what, why) => { failures++; console.error(`FAIL ${what}: ${why}`); };
const ok = (what, detail) => console.log(`  ok   ${what}${detail ? '  — ' + detail : ''}`);
const check = (cond, what, detail) => cond ? ok(what, detail) : fail(what, detail);

for (const [what, path] of [['Google Chrome', CHROME], ['the built module', join(here, 'cythera_web.wasm')],
                            ['the game archive', join(here, game)]]) {
  if (!existsSync(path)) { console.log(`skip: ${what} is not here (${path})`); process.exit(0); }
}

// ---- the plumbing, as layout_probe.mjs has it ------------------------------
const PORT = 8757, CDP = 9357;
const server = spawn('python3', ['-m', 'http.server', String(PORT), '--bind', '127.0.0.1'],
  { cwd: www, stdio: 'ignore' });
// A new profile each run. In an old one Chrome has the last run's page in its
// cache and its files in the store, so a run on another checkout's page was a
// run on the last one (28 December 2026).
const profile = join(process.env.TMPDIR || '/tmp', 'cw-keys-probe');
rmSync(profile, { recursive: true, force: true });
const browser = spawn(CHROME, ['--headless=new', `--remote-debugging-port=${CDP}`,
  '--user-data-dir=' + profile,
  '--no-first-run', '--no-default-browser-check', '--use-angle=swiftshader', '--enable-unsafe-swiftshader',
  '--autoplay-policy=no-user-gesture-required', 'about:blank'], { stdio: 'ignore' });
const stop = () => { browser.kill('SIGKILL'); server.kill('SIGKILL'); };
process.on('exit', stop);

const waitFor = async (fn, what, ms = 180000, every = 250) => {
  const t0 = Date.now();
  for (;;) {
    const v = await fn().catch(() => null); if (v) return v;
    if (Date.now() - t0 > ms) throw new Error(`timed out waiting for ${what}`);
    await sleep(every);
  }
};
const target = await waitFor(async () => (await (await fetch(`http://127.0.0.1:${CDP}/json/list`)).json())
  .find(t => t.type === 'page' && t.webSocketDebuggerUrl), 'chrome', 30000, 100);
await waitFor(async () => (await fetch(`http://127.0.0.1:${PORT}/index.html`)).ok, 'the server', 20000, 100);

const ws = new WebSocket(target.webSocketDebuggerUrl);
await new Promise((res, rej) => { ws.onopen = res; ws.onerror = e => rej(new Error('websocket: ' + e.message)); });
let seq = 0; const pending = new Map();
ws.onmessage = ev => {
  const m = JSON.parse(ev.data);
  if (!m.id || !pending.has(m.id)) return;
  const [res, rej] = pending.get(m.id); pending.delete(m.id);
  m.error ? rej(new Error(m.error.message)) : res(m.result);
};
const send = (method, params = {}) => new Promise((res, rej) => {
  const id = ++seq; pending.set(id, [res, rej]); ws.send(JSON.stringify({ id, method, params }));
});
const run = async expr => {
  const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true });
  if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description || r.exceptionDetails.text);
  return r.result.value;
};
// A point is [x, y] or [x, y, id]; the id defaults to its place in the list.
// Chrome's touchEnd releases the points it is given and leaves the rest down,
// so lifting one of two fingers names that finger's id.
const touch = (type, points) => send('Input.dispatchTouchEvent',
  { type, touchPoints: points.map(([x, y, id], i) => ({ x, y, id: id ?? i })) });
const clickAt = async (x, y) => { for (const type of ['mousePressed', 'mouseReleased'])
  await send('Input.dispatchMouseEvent', { type, x, y, button: 'left', clickCount: 1 }); };

await send('Page.enable'); await send('Runtime.enable');
await send('Emulation.setDeviceMetricsOverride', { width: 1100, height: 760, deviceScaleFactor: 1, mobile: false });
await send('Page.navigate', { url: `http://127.0.0.1:${PORT}/index.html` });
await sleep(1200);
await waitFor(() => run(`!document.getElementById('play').disabled`), 'the module');

// ---- a character file before Play -------------------------------------------
await run(`(() => { const dt = new DataTransfer(); dt.items.add(new File([new Uint8Array(200)], 'a.bin'));
  const i = document.getElementById('importfile'); i.files = dt.files; i.dispatchEvent(new Event('change')); return true; })()`);
await sleep(300);
const early = await run(`document.getElementById('savesnote').textContent`);
check(/press Play first/.test(early), 'an import before Play has its answer in the panel', early);

// ---- a tune before Play, and one panel at a time --------------------------------
await run(`document.getElementById('patchbtn').click(); document.getElementById('musicbtn').click(); true`);
const shown = await run(`[...document.querySelectorAll('.panel')].filter(p => !p.hidden).map(p => p.id).join(', ')`);
check(shown === 'musicpanel', 'one panel is open at a time', shown);
await run(`(() => { const dt = new DataTransfer(); dt.items.add(new File([new Uint8Array([0x4D,0x54,0x68,0x64,0,0,0,6,0,0,0,1,0,96,
  0x4D,0x54,0x72,0x6B,0,0,0,12,0,0x90,60,100,96,0x80,60,0,0,0xFF,0x2F,0])], 'a.mid'));
  const i = document.getElementById('musicfile'); i.files = dt.files; i.dispatchEvent(new Event('change')); return true; })()`);
await waitFor(() => run(`/MIDI|playable/.test(document.getElementById('musicnews').textContent)`), 'the answer about a tune', 60000);
const tune = await run(`document.getElementById('musicnews').textContent + ', ' + document.getElementById('musicnote').textContent`);
check(/^1 MIDI, 1 of 11/.test(tune), 'a tune chosen before Play is in the game', tune);
await run(`document.getElementById('musicclose').click(); true`);

await run(`document.getElementById('play').click(); true`);
await waitFor(() => run(`document.body.classList.contains('playing') && screenLit > 0.5`), 'the start board');
await sleep(3000);
// ---- an older copy of a stored character ------------------------------------
// The question comes for a copy that is different, and Cancel leaves the stored one.
await run(`window.__asked = []; window.__yes = false; window.confirm = q => { __asked.push(q); return __yes; };
  const character = n => { const d = new Uint8Array(4224 + 16384).fill(0), v = new DataView(d.buffer); d[0] = n;
    v.setUint32(0x80, 0x80); v.setUint32(0x84, 2048); v.setUint32(0x88 + 0xEF * 8, 2176); v.setUint32(0x8C + 0xEF * 8, 2048);
    v.setUint32(2176 + 9 * 8, 4224); v.setUint32(2180 + 9 * 8, 16384); return d; };
  window.__bring = async n => { const rec = { path: 'x/Probe Twice', type: 0x44656C50, creator: 0x44656C76, flags: 0, created: 3000000000, modified: 3000000000 + n, data: character(n), rsrc: new Uint8Array(0) };
    const dt = new DataTransfer(); dt.items.add(new File([toMacBinary(rec)], 'twice.bin'));
    const i = document.getElementById('importfile'); i.files = dt.files; i.dispatchEvent(new Event('change'));
    await new Promise(r => setTimeout(r, 500));
    const s = (await listSaves()).find(r => /Probe Twice$/.test(r.path)); return (s ? s.data[0] : 'none') + ' after ' + __asked.length; }; true`);
await run(`window.__twice = ''; (async () => { const t = [await __bring(9), await __bring(9), await __bring(5)]; __yes = true; __twice = [...t, await __bring(5)].join(' | ');
  for (const r of await listSaves()) if (/Probe Twice$/.test(r.path)) await deleteSave(r); })(); true`);
await waitFor(() => run(`!!__twice`), 'the four imports');
const twice = await run(`__twice`);
check(twice === '9 after 0 | 9 after 0 | 9 after 1 | 5 after 2', 'a different copy of a stored character is a question first', twice);
await run(`window.__io = []; { const real = wasm; wasm = { ...real,
  cw_key_down: (k, c) => { __io.push('down ' + k); return real.cw_key_down(k, c); },
  cw_key_up: (k, c) => { __io.push('up ' + k); return real.cw_key_up(k, c); } }; } true`);
const io = () => run(`__io.splice(0).join(', ')`);
const key = (type, code, k, modifiers = 0, autoRepeat = false) =>
  send('Input.dispatchKeyEvent', { type, code, key: k, modifiers, autoRepeat });

// ---- the control ------------------------------------------------------------
await key('rawKeyDown', 'KeyZ', 'z'); await sleep(300);
await key('keyUp', 'KeyZ', 'z');
let got = await io();
check(got === 'down 6, up 6', 'a key pressed and released', got);

// ---- Command-Z with no key-up for the letter -----------------------------------
await key('rawKeyDown', 'MetaLeft', 'Meta', 4);
await key('rawKeyDown', 'KeyZ', 'z', 4);
await sleep(600);
await key('rawKeyDown', 'KeyZ', 'z', 4, true);
await key('keyUp', 'MetaLeft', 'Meta');
await sleep(200);
got = await io();
check(got === 'down 55, down 6, up 6, up 55', 'a letter pressed with Command goes up again, once', got);

// ---- an arrow held while the window changes --------------------------------------
await key('rawKeyDown', 'ArrowUp', 'ArrowUp'); await sleep(100);
await run(`window.dispatchEvent(new Event('blur')); true`);
got = await io();
check(got === 'down 126, up 126', 'an arrow goes up when the window loses the keyboard', got);

// ---- a connection to the store that is lost, and a full disk -------------------
await run(`window.__lost = ''; (async () => { const rec = n => ({ path: 'x/Lost ' + n, type: 0x44656C50, creator: 0x44656C76, flags: 0, created: 1, modified: 2, data: new Uint8Array(9), rsrc: new Uint8Array(0) });
  const put = n => Promise.race([putSave(rec(n)).then(() => 'stored', () => 'failed'), new Promise(r => setTimeout(r, 3000, 'no end'))]);
  (await db()).close(); const lost = await put(1);
  const real = IDBObjectStore.prototype.put;
  IDBObjectStore.prototype.put = function (v) { const r = real.call(this, v); this.transaction.abort(); return r; };
  const full = await put(2); IDBObjectStore.prototype.put = real;
  const after = await put(3);
  for (const r of await listSaves()) if (/Lost/.test(r.path)) await deleteSave(r);
  __lost = [lost, full, after].join(', '); })(); true`);
await waitFor(() => run(`__lost`), 'the three stores');
const lost = await run(`__lost`);
const year = await run(`(() => { document.getElementById('showall').checked = true; renderSaves(); return ''; })()`) || (await sleep(600), await run(`document.getElementById('savestable').innerText`));
check(year.includes(new Date().getFullYear()) && !/18\d\d,/.test(year), 'the date of a stored file is the day it was stored', year.split('\n').slice(1).join(' | '));
// The question on the way out is for play with no save only.
const leave = await run(`(() => {
  const question = () => { const e = new Event('beforeunload', { cancelable: true }); window.dispatchEvent(e); return e.defaultPrevented; };
  const out = [question()], was = [gameOpen, savedPlayAt, playedAt];
  notePlay([{ path: 'x/Delver Temp', type: 0 }]); savedPlayAt = 1; playedAt = 0; out.push(question());
  playedAt = 2; out.push(question());
  notePlay([{ path: 'x/Probe', type: 0x44656C50 }]); out.push(question());
  [gameOpen, savedPlayAt, playedAt] = was; return out.join(', '); })()`);
check(leave === 'false, false, true, false', 'the question on the way out is for play with no save only', leave);
check(lost === 'stored, failed, stored', 'a save is stored after a lost connection and after a full disk', lost);

// ---- a store that fails -----------------------------------------------------------
// One changed file is in the scan, and the first two stores of it fail.
await run(`{ const real = wasm, bytes = new Uint8Array(4); let scans = 0, acks = 0; window.__acks = () => acks;
  const path = new TextEncoder().encode('x/Probe'), p = real.cw_alloc(path.length); new Uint8Array(mem.buffer, p, path.length).set(path);
  wasm = { ...real, cw_save_scan: () => acks ? 0 : 1, cw_save_ack: () => { acks++; }, cw_save_path_ptr: () => p, cw_save_path_len: () => path.length,
    cw_save_type: () => 0x44656C50, cw_save_creator: () => 0x44656C76, cw_save_flags: () => 0, cw_save_created: () => 1, cw_save_modified: () => 1,
    cw_save_data_ptr: () => p, cw_save_data_len: () => 4, cw_save_rsrc_ptr: () => p, cw_save_rsrc_len: () => 0 };
  window.__put = putSave; window.__fails = 2; putSave = r => window.__fails-- > 0 ? Promise.reject(new Error('full')) : window.__put(r); } true`);
await sleep(9000);
await run(`listSaves().then(r => { window.__stored = r.map(x => x.path).join(); }); true`);
await sleep(500);
const stored = await run(`({ acks: __acks(), stored: window.__stored, waiting: typeof unsaved === 'undefined' ? 'none' : unsaved.length })`);
check(/x\/Probe/.test(stored.stored) && stored.waiting === 0 && stored.acks === 1, 'a file is stored after the store fails twice', JSON.stringify(stored));

// ---- the graphics context taken away ----------------------------------------------
const gl = await run(`setUndither(true); unditherOn`);
if (!gl) console.log('  skip WebGL is not in this Chrome, so the lost context is untested');
else {
  await run(`window.__old = unditherGL; unditherGL.canvas.getContext('webgl').getExtension('WEBGL_lose_context').loseContext(); true`);
  await sleep(1500);
  check(await run(`!!unditherGL && unditherGL !== window.__old && unditherOn`), 'a lost graphics context is replaced');
}
// ---- a quit is named as one, on the picture -------------------------------------
await run(`gameEnded('You quit the game. Reload the page to play again.', true); true`);
const end = await run(`(() => { const e = document.getElementById('endedtext'), r = e.getBoundingClientRect(); return [!!r.width && r.left >= 0 && r.right <= innerWidth && r.bottom <= innerHeight, e.textContent]; })()`);
check(end[0], 'the message at the end of a game is on the screen', end[1]);

console.log(failures ? `${failures} failure(s)` : 'all passed');
stop(); process.exit(failures ? 1 : 0);
