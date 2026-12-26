import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { EventEmitter } from 'node:events';
import WebSocket from 'ws';
import { ACTIONS, ChatItems, DEFAULTS, EXTRA_SOUNDS, normalise, upgrade } from '../src/core/defaults.js';
import { ComboCounter, matchTriggers, parseGiftPage } from '../src/core/gifts.js';
import { brian, voiceKey } from '../src/core/voice.js';
import { LikeMeter, LikeTotal } from '../src/core/likes.js';
import { Hub } from '../src/core/hub.js';
import { TikTok, cleanName } from '../src/core/tiktok.js';
import { addProfile, pickVersion, UserError, writeOptions } from '../src/core/install.js';

const gifts = JSON.parse(fs.readFileSync(new URL('../assets/gifts.json', import.meta.url))).gifts;

test('default triggers use real gifts and real actions', () => {
  for (const t of DEFAULTS.triggers) {
    assert.ok(gifts.some((g) => g.name === t.gift && g.coins === t.coins), `${t.gift} ${t.coins}`);
    assert.ok(ACTIONS.some((a) => a.id === t.action));
  }
});
test('every launcher action exists in the mod', () => {
  const java = fs.readFileSync(new URL('../../mod/src/main/java/live/chaos/Actions.java', import.meta.url), 'utf8');
  for (const a of ACTIONS) assert.ok(java.includes(`case "${a.id}"`), a.id);
});
test('gift page parser', () => {
  const row = (n, c) => `<tr><td><img src="https://x/a.webp" alt=""></td><td>${n}</td><td class="coins">${c}</td></tr>`;
  assert.deepEqual(parseGiftPage(row('Rose &amp; Co', '1,000') + row('Rose &amp; Co', '1,000')), [{ name: 'Rose & Co', coins: 1000, icon: 'https://x/a.webp' }]);
});
test('matching: exact price, then nearest price, never a disabled one', () => {
  const t = [{ gift: 'Rose', coins: 1, on: true }, { gift: 'Heart', coins: 5, on: true }, { gift: 'Heart', coins: 90, on: true }, { gift: 'Lion', coins: 9, on: false }];
  assert.deepEqual(matchTriggers(t, { name: 'rose', coins: 1 }), [t[0]]);
  assert.deepEqual(matchTriggers(t, { name: 'Heart', coins: 99 }), [t[2]]);
  assert.deepEqual(matchTriggers(t, { name: 'Lion', coins: 9 }), []);
});
test('combos fire once per gift', () => {
  const c = new ComboCounter(), ev = (n, repeatEnd = 0) => ({ giftId: '5655', groupId: 'g', user: { id: '1' }, gift: { type: 1 }, repeatCount: n, repeatEnd });
  assert.deepEqual([c.delta(ev(1)), c.delta(ev(2)), c.delta(ev(5)), c.delta(ev(5, 1))], [1, 1, 3, 0]);
  assert.equal(c.delta({ giftId: '9', gift: { type: 2 }, repeatCount: 1 }), 1);
});
test('combos without an id: the next combo counts again', () => {
  const c = new ComboCounter(), ev = (n, repeatEnd = 0) => ({ giftId: '5655', groupId: '0', user: { id: '1' }, gift: { type: 1 }, repeatCount: n, repeatEnd });
  assert.deepEqual([ev(1), ev(2), ev(2, 1), ev(1), ev(1, 1), ev(3), ev(1)].map((e) => c.delta(e)), [1, 1, 0, 1, 0, 3, 1]);
});
test('real TikTok packets: written in TikTok\'s own format and read by the real library', async () => {
  const { WebcastGiftMessage, WebcastChatMessage, Gift, User } = await import('tiktok-live-proto/v3');
  const { TikTokLiveConnection } = await import('tiktok-live-connector');
  const real = new TikTokLiveConnection('someone', { processInitialData: false });
  real.connect = async () => ({}); real.disconnect = async () => {};
  const t = new TikTok(() => real), got = [];
  t.on('gift', (g) => got.push(`${g.user} ${g.name} ${g.coins} x${g.count}`)); t.on('chat', (c) => got.push(`${c.user}: ${c.text}`));
  await t.connect('someone');
  const make = (codec, o) => ({ ...codec.decode(new Uint8Array()), ...o }), bo = make(User, { id: '7', nickname: 'Bo' });
  const send = (type, codec, o) => real.processProtoMessageFetchResult({ messages: [{ method: type, decodedData: { type, data: codec.decode(codec.encode(o).finish()) } }] });
  const gift = (name, type, coins, n, end, group) => send('WebcastGiftMessage', WebcastGiftMessage, make(WebcastGiftMessage, { giftId: '5655', groupId: group, repeatCount: n, repeatEnd: end, user: bo, gift: make(Gift, { id: '5655', name, type, diamondCount: coins }) }));
  await gift('Rose', 1, 1, 1, 0, '99'); await gift('Rose', 1, 1, 4, 0, '99'); await gift('Rose', 1, 1, 4, 1, '99');
  await gift('Galaxy', 2, 1000, 1, 1, '0'); await gift('Galaxy', 2, 1000, 1, 1, '0');
  await send('WebcastChatMessage', WebcastChatMessage, make(WebcastChatMessage, { user: bo, content: 'diamond block' }));
  assert.deepEqual(got, ['Bo Rose 1 x1', 'Bo Rose 1 x3', 'Bo Galaxy 1000 x1', 'Bo Galaxy 1000 x1', 'Bo: diamond block']);
});
test('tiktok events become gifts and chat', async () => {
  const fake = Object.assign(new EventEmitter(), { connect: async () => ({}), disconnect: async () => {} });
  const t = new TikTok(() => fake), got = [];
  t.on('gift', (g) => got.push(g)); t.on('chat', (c) => got.push(c));
  await t.connect('https://www.tiktok.com/@some.one/live');
  assert.equal(t.state.phase, 'on');
  fake.emit('chat', { user: { nickname: 'Ann' }, content: 'diamond block' });
  fake.emit('gift', { user: { id: '1', nickname: 'Bo' }, giftId: '5655', groupId: 'a', repeatCount: 2, repeatEnd: 0, gift: { name: 'Rose', type: 1, diamondCount: 1, image: { urlList: ['u'] } } });
  assert.deepEqual(got, [{ user: 'Ann', text: 'diamond block' }, { user: 'Bo', name: 'Rose', coins: 1, icon: 'u', count: 2 }]);
  assert.equal(cleanName(' @abc '), 'abc');
  await t.disconnect();
});
test('tiktok keeps trying after a drop, but not on a first failure', async (t) => {
  t.mock.timers.enable({ apis: ['setTimeout'] });
  let fail = false, tries = 0, last;
  const tt = new TikTok(() => (last = Object.assign(new EventEmitter(), { connect: async () => { tries++; if (fail) throw new Error(fail); }, disconnect: async () => {} })));
  const step = async () => { t.mock.timers.tick(60_000); for (let i = 0; i < 5; i++) await null; };
  await tt.connect('someone'); fail = 'ETIMEDOUT'; last.emit('disconnected');
  for (let i = 0; i < 30; i++) await step();
  assert.ok(tries > 25); assert.equal(tt.state.phase, 'connecting');
  fail = false; await step(); assert.equal(tt.state.phase, 'on');
  fail = 'user offline'; last.emit('disconnected');
  for (let i = 0; i < 30; i++) await step();
  assert.equal(tt.state.phase, 'error');
  tries = 0; fail = 'ETIMEDOUT'; await tt.connect('someone'); await step();
  assert.equal(tries, 2); assert.equal(tt.state.phase, 'connecting');
  await step(); await step();
  assert.equal(tries, 3); assert.equal(tt.state.phase, 'error');
});
test('hub: token needed, browsers refused, config arrives first', async () => {
  const hub = new Hub(), port = await hub.start('secret', 0);
  hub.configure(DEFAULTS);
  const attempt = (q, headers) => new Promise((ok) => { const w = new WebSocket(`ws://127.0.0.1:${port}/${q}`, { headers }); w.on('error', () => ok(null)); w.on('message', (m) => ok([w, JSON.parse(m)])); });
  assert.equal(await attempt('?token=wrong'), null);
  assert.equal(await attempt('?token=secret', { Origin: 'https://evil.example' }), null);
  const [ws, first] = await attempt('?token=secret');
  assert.equal(first.type, 'config');
  assert.equal(first.wheel.length, DEFAULTS.wheel.length);
  const next = new Promise((ok) => ws.once('message', (m) => ok(JSON.parse(m))));
  assert.equal(hub.action('nuke', { radius: 9 }, 'Bo', 'Galaxy', 1), true);
  assert.equal((await next).params.radius, 9);
  hub.stop();
});
test('profile is added without touching the others', async () => {
  const mc = fs.mkdtempSync(path.join(os.tmpdir(), 'mc-')), version = { id: 'fabric-x' };
  await assert.rejects(addProfile(mc, 'g', version, 4), UserError);
  fs.writeFileSync(path.join(mc, 'launcher_profiles.json'), JSON.stringify({ profiles: { old: { name: 'Mine' } }, settings: { a: 1 }, version: 3 }));
  await addProfile(mc, 'g', version, 6);
  const d = JSON.parse(fs.readFileSync(path.join(mc, 'launcher_profiles.json')));
  assert.equal(d.profiles.old.name, 'Mine');
  assert.equal(d.settings.a, 1);
  assert.equal(d.profiles.tiktokchaos.lastVersionId, 'fabric-x');
  assert.match(d.profiles.tiktokchaos.javaArgs, /-Xmx6G/);
  assert.ok(fs.existsSync(path.join(mc, 'versions/fabric-x/fabric-x.json')));
  fs.writeFileSync(path.join(mc, 'options.txt'), 'version:4671\npauseOnLostFocus:true\nfov:0.5\n');
  await writeOptions(path.join(mc, 'game'), mc);
  assert.equal(fs.readFileSync(path.join(mc, 'game/options.txt'), 'utf8'), 'version:4671\nfov:0.5\npauseOnLostFocus:false\n');
});
test('prefers a release build', () => assert.equal(pickVersion([{ id: 1, version_type: 'beta' }, { id: 2, version_type: 'release' }]).id, 2));
test('old settings keep the choices and gain the new parts', () => {
  const s = upgrade({ username: 'me', triggers: [{ gift: 'Rose', coins: 1, action: 'nuke', params: { radius: 60, kill: false }, on: true }], wheel: [], hud: { timer: false } });
  assert.deepEqual(s.triggers[0].params, { radius: 60, seconds: 10, camera: true, kill: true });
  assert.equal(s.username, 'me');
  assert.equal(s.hud.timer, false);
  assert.equal(s.hud.pos.stronghold.x, 50);
  s.triggers[0].params.kill = false; s.sounds.actions.nuke = 'none';
  const again = upgrade(s);
  assert.equal(again.triggers[0].params.kill, false);
  assert.equal(again.sounds.actions.nuke, 'none');
});
test('lava is gone, also from saved gifts and the wheel', () => {
  const lava = { action: 'lava', params: {}, on: true, chance: 40, label: 'Lava' }, heal = { action: 'heal', params: {}, on: true, chance: 60, label: 'Heal' };
  const s = upgrade({ version: 4, triggers: [{ gift: 'Rose', coins: 1, ...lava }, { gift: 'Rose', coins: 1, ...heal }], wheel: [lava, heal] });
  assert.deepEqual([s.triggers.length, s.wheel.length, s.wheel[0].chance], [1, 1, 100]);
});
test('brian: own key only, clear errors', async () => {
  const jwt = `x.${Buffer.from(JSON.stringify({ authToken: 'abc' })).toString('base64url')}.y`;
  assert.deepEqual([voiceKey(` ${jwt} `), voiceKey('plain')], ['abc', 'plain']);
  const answer = (status, type) => async (url) => { answer.url = new URL(url); return new Response('mp3', { status, headers: { 'content-type': type } }); };
  assert.equal(String(await brian(answer(200, 'audio/mp3'), 'abc', 'oak log')), 'mp3');
  assert.deepEqual([answer.url.host, answer.url.searchParams.get('voice'), answer.url.searchParams.get('text'), answer.url.searchParams.get('key')], ['api.streamelements.com', 'Brian', 'oak log', 'abc']);
  await assert.rejects(brian(answer(401, 'application/json'), 'abc', 'x'), /did not accept/);
  await assert.rejects(brian(answer(200, 'text/html'), 'abc', 'x'), /could not speak/);
  await assert.rejects(brian(async () => { throw new Error(); }, 'abc', 'x'), /did not answer/);
});
test('chat words work every time, also inside a message', () => {
  const c = new ChatItems(), cfg = DEFAULTS.chatItems, got = (...a) => c.match(cfg, ...a).items.map((i) => i.item);
  for (let n = 0; n < 50; n++) assert.deepEqual(got(' Food ', 'a', n), ['golden_apple']);
  assert.deepEqual(got('PEARLS!!', 'a', 0), ['ender_pearl']);
  assert.deepEqual(got('food, pearl and eye pls', 'a', 0), ['golden_apple', 'ender_pearl', 'ender_eye']);
  assert.deepEqual(got('goodeye seafood', 'a', 0), []);
  assert.equal(c.match(cfg, 'eye', 'a').only, true);
  assert.equal(c.match(cfg, 'eye tnt', 'a').only, false);
  const slow = { ...cfg, cooldown: 10 };
  assert.deepEqual([0, 5000, 10000].map((t) => c.match(slow, 'eye', 'b', t).items.length), [1, 0, 1]);
  assert.equal(upgrade({ version: 3, chatItems: { ...cfg, cooldown: 10 } }).chatItems.cooldown, 0);
  assert.equal(upgrade({ version: 4, chatItems: { ...cfg, cooldown: 10 } }).chatItems.cooldown, 10);
});
test('every default sound exists and belongs to something', () => {
  const dir = new URL('../assets/sounds/', import.meta.url), ids = JSON.parse(fs.readFileSync(new URL('index.json', dir))).map((s) => s.id);
  for (const id of ids) assert.ok(fs.existsSync(new URL(`${id}.mp3`, dir)), id);
  for (const [what, id] of Object.entries(DEFAULTS.sounds.actions)) {
    assert.ok(id === 'none' || ids.includes(id), id);
    assert.ok([...ACTIONS, ...EXTRA_SOUNDS].some((a) => a.id === what), what);
  }
});
test('sounds: nothing plays until it is chosen, and what was chosen stays', () => {
  assert.ok(Object.values(upgrade().sounds.actions).every((v) => v === 'none')); assert.equal(upgrade().sounds.game, false);
  const old = upgrade({ version: 6, sounds: { volume: 40, actions: { nuke: 'nuke_siren', mob: 'my:laugh.mp3', heal: 'coin', chat_item: 'coin' } } }).sounds;
  assert.deepEqual([old.actions.nuke, old.actions.mob, old.actions.heal, old.actions.chat_item, old.volume], ['none', 'my:laugh.mp3', 'coin', 'none', 40]);
  assert.equal(upgrade({ version: 7, sounds: { actions: { nuke: 'nuke_siren' } } }).sounds.actions.nuke, 'nuke_siren'); // chosen after that
});
const total = (list) => Math.round(list.filter((s) => s.on).reduce((t, s) => t + s.chance, 0) * 10) / 10;
test('wheel chances add up to 100 and keep their proportions', () => {
  assert.equal(total(DEFAULTS.wheel), 100);
  const l = normalise([{ on: true, chance: 60 }, { on: true, chance: 30 }, { on: false, chance: 5 }, { on: true, chance: 30 }]);
  assert.deepEqual(l.map((s) => s.chance), [50, 25, 5, 25]);
  assert.equal(total(normalise([{ on: true, chance: 1e6 }, ...Array.from({ length: 40 }, () => ({ on: true, chance: 0.1 }))])), 100);
  assert.equal(total(normalise([{ on: true, chance: 0 }, { on: true, chance: 0 }, { on: true, chance: 0 }])), 100);
});
test('an old wheel keeps its odds and gains the new results once', () => {
  const s = upgrade({ version: 2, wheel: [{ label: 'NUKE', action: 'nuke', weight: 3, params: {}, on: true }, { label: 'Heal', action: 'heal', weight: 1, params: {}, on: true }] });
  assert.equal(total(s.wheel), 100);
  assert.ok(Math.abs(s.wheel[0].chance / s.wheel[1].chance - 3) < 0.2);
  assert.ok(!('weight' in s.wheel[0]) && s.wheel.length > 10);
  assert.deepEqual(upgrade(s).wheel, s.wheel);
});
test('a typed chance stays and the others share the rest', () => {
  const l = [{ on: true, chance: 50, fixed: true }, ...Array.from({ length: 31 }, () => ({ on: true, chance: 3.1 }))];
  normalise(l, true);
  assert.equal(l[0].chance, 50); assert.equal(total(l), 100); assert.equal(l[1].chance, 1.7);
  const over = [{ on: true, chance: 80, fixed: true }, { on: true, chance: 40, fixed: true }, { on: true, chance: 5 }];
  assert.deepEqual(normalise(structuredClone(over), true), over);
  assert.equal(total(normalise(over)), 100);
});
test('updating from inside the app: new folder, checked download, old version removed, nothing lost on failure', async () => {
  const { Updater, newer, unzip } = await import('../src/core/update.js');
  const { execFileSync } = await import('node:child_process'), crypto = await import('node:crypto');
  assert.deepEqual([newer('2.0.10', '2.0.9'), newer('2.0.0', '2.0.0'), newer('1.9.9', '2.0.0')], [true, false, false]);
  const base = fs.mkdtempSync(path.join(os.tmpdir(), 'cv-')), put = (f, t) => { fs.mkdirSync(path.dirname(path.join(base, f)), { recursive: true }); fs.writeFileSync(path.join(base, f), t); };
  put('app-old/engine.exe', 'engine'); put('app-old/locales/en.pak', 'en'); put('app-old/resources/app.asar', 'old');
  put('src/app.asar', 'new'.repeat(5000)); put('src/app.asar.unpacked/mods/m.jar', 'jar');
  execFileSync('zip', ['-qr', '../p.zip', '.'], { cwd: path.join(base, 'src') });
  const zip = fs.readFileSync(path.join(base, 'p.zip')), sha256 = crypto.createHash('sha256').update(zip).digest('hex');
  let info = { version: '2.1.0', engine: '1', file: 'p.zip', size: zip.length, sha256: '0'.repeat(64), notes: ['Hi'] }, started;
  const make = (exe, version) => new Updater({ source: 'https://x/', version, engine: '1', exe: path.join(base, exe), restart: (e) => { started = e; },
    fetch: async (u) => (u.endsWith('json') ? Response.json(info) : new Response(zip)) });
  const u = make('app-old/engine.exe', '2.0.0');
  assert.equal((await u.check()).phase, 'available');
  assert.match((await u.install()).error, /try again.*damaged/);
  assert.deepEqual([started, fs.readdirSync(base).filter((f) => f.startsWith('app-'))], [undefined, ['app-old']]);
  info = { ...info, sha256 }; await u.check();
  assert.equal((await u.install()).phase, 'ready');
  assert.equal(started, path.join(base, 'app-2.1.0', 'engine.exe'));
  assert.equal(fs.readFileSync(path.join(base, 'app-2.1.0/resources/app.asar'), 'utf8').length, 15000);
  assert.ok(fs.existsSync(path.join(base, 'app-2.1.0/locales/en.pak')) && fs.existsSync(path.join(base, 'app-2.1.0/resources/app.asar.unpacked/mods/m.jar')));
  const after = make('app-2.1.0/engine.exe', '2.1.0');
  assert.equal((await after.check()).phase, 'none');
  await after.confirm(3, 1);
  assert.deepEqual(fs.readdirSync(base).filter((f) => f.startsWith('app-')), ['app-2.1.0']);
  assert.equal(fs.readFileSync(path.join(base, 'current.txt'), 'utf8'), '2.1.0\napp-2.1.0\n');
  info = { ...info, version: '3.0.0', engine: '2' };
  assert.equal((await after.check()).phase, 'manual');
  const evil = Buffer.from(zip); let i; while ((i = evil.indexOf('app.asar.unpacked/mods/m.jar')) >= 0) evil.write('../../', i);
  assert.throws(() => [...unzip(evil)], /bad file name/);
  fs.rmSync(base, { recursive: true });
});

test('likes: the total decides, whatever TikTok leaves out or sends late', () => {
  const t = new LikeTotal(), d = (count, total, room = 'a') => t.delta({ count, total: String(total) }, room);
  assert.equal(d(3, 1000), 3); // what was there before does not count
  assert.equal(d(2, 1010), 10); // 8 likes were never announced
  assert.equal(d(5, 1006), 0); // late message
  assert.equal(d(5, 1010), 0); // same one again
  assert.equal(d(4, 0), 4); assert.equal(d(1, 1015), 1); // one without a total
  assert.equal(d(2, 2, 'b'), 2); // a new LIVE starts from zero
  assert.equal(new LikeTotal().delta({}, ''), 0);
});
test('likes: exactly one zombie for every 10', () => {
  const m = new LikeMeter();
  for (let i = 1; i <= 9; i++) assert.equal(m.add(1, 10), 0);
  assert.equal(m.add(1, 10), 1); assert.equal(m.have, 0);
  assert.equal(m.add(35, 10), 3); assert.equal(m.have, 5); assert.equal(m.add(5, 10), 1);
  let total = 0, mobs = 0; const n = new LikeMeter(), t = new LikeTotal(); // messages lost, shuffled and repeated
  for (let i = 0; i < 5000; i++) {
    const c = 1 + i * 7 % 15; total += c;
    if (i % 3 && i !== 4999) continue;
    mobs += n.add(t.delta({ count: c, total: i ? total : c }, ''), 10);
    if (i % 5 === 0) mobs += n.add(t.delta({ count: 3, total: total - 4 }, ''), 10);
  }
  assert.equal(mobs, Math.floor(total / 10)); assert.equal(n.have, total % 10);
});
test('likes: tiktok events, also over a reconnect', async (t) => {
  t.mock.timers.enable({ apis: ['setTimeout'] });
  let last; const got = [], tt = new TikTok(() => (last = Object.assign(new EventEmitter(), { roomId: '7', connect: async () => ({}), disconnect: async () => {} })));
  tt.on('like', (l) => got.push(l.count));
  await tt.connect('someone'); last.emit('like', { user: { nickname: 'Ann' }, count: 4, total: '104' });
  const old = last; last.emit('disconnected'); t.mock.timers.tick(60_000); for (let i = 0; i < 5; i++) await null;
  old.emit('like', { count: 5, total: '109' }); last.emit('like', { count: 1, total: '115' });
  assert.deepEqual(got, [4, 11]);
});
test('likes: a damaged settings file cannot stop the zombies', () => {
  for (const bad of [0, -3, null, 'abc', '', NaN]) assert.deepEqual(upgrade({ mode: 'x', likes: { need: bad, max: bad, mob: null } }).likes, { need: 10, max: 30, mob: 'zombie' });
  assert.equal(upgrade({ mode: 'x' }).mode, 'blocks');
  const s = upgrade({ mode: 'likes', likes: { need: 25, mob: 'husk' } }); assert.equal(s.mode, 'likes'); assert.deepEqual(s.likes, { need: 25, max: 30, mob: 'husk' });
  const m = new LikeMeter(); m.add(9, 10); assert.equal(m.add(0, 5), 1); assert.equal(m.have, 4); // fewer likes needed from now on
});
