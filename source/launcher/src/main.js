import { app, BrowserWindow, ipcMain, nativeTheme, net, screen, shell } from 'electron';
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { ACTIONS, ChatItems, DEFAULTS, EXTRA_SOUNDS, upgrade } from './core/defaults.js';
import { GIFT_SOURCE, matchTriggers, parseGiftPage } from './core/gifts.js';
import { LikeMeter } from './core/likes.js';
import { Hub } from './core/hub.js';
import { TikTok } from './core/tiktok.js';
import { brian, voiceKey } from './core/voice.js';
import { Updater } from './core/update.js';
import { minecraftDir, play, UserError, web } from './core/install.js';

web.fetch = (...a) => net.fetch(...a);

const here = path.dirname(fileURLToPath(import.meta.url));
const asset = (...p) => path.join(here, '..', 'assets', ...p);
// The app used to be called TikTok Chaos. Settings and Minecraft worlds stay where they are: moving them could lose something.
const oldHome = path.join(app.getPath('appData'), 'TikTok Chaos');
if (process.env.CHAOS_DATA) app.setPath('userData', process.env.CHAOS_DATA);
else if (fs.existsSync(oldHome)) app.setPath('userData', oldHome);
if (!app.requestSingleInstanceLock()) app.exit(0);

const data = app.getPath('userData');
const files = { settings: path.join(data, 'settings.json'), gifts: path.join(data, 'gifts.json'), game: path.join(data, 'minecraft'), sounds: path.join(data, 'sounds'), window: path.join(data, 'window.json') };
const readJson = (f, fallback) => { try { return JSON.parse(fs.readFileSync(f, 'utf8')); } catch { return fallback; } };
const writeJson = (f, v) => { fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(`${f}.tmp`, JSON.stringify(v, null, 2)); fs.renameSync(`${f}.tmp`, f); };

// A settings file that got damaged must never be replaced by the defaults: fall back to the last good copy.
const backup = `${files.settings}.bak`;
function loadSettings() {
  const good = readJson(files.settings, null);
  try {
    if (good) fs.copyFileSync(files.settings, backup);
    else if (fs.existsSync(files.settings)) fs.copyFileSync(files.settings, `${files.settings}.damaged`);
  } catch (e) { console.error('settings copy', e); }
  return good ?? readJson(backup, {});
}
let settings = upgrade(loadSettings());
settings.token ??= crypto.randomBytes(24).toString('hex');
let gifts = readJson(files.gifts, null) ?? readJson(asset('gifts.json'), { gifts: [] });

let win;
const hub = new Hub(), tiktok = new TikTok();
const send = (type, payload) => { if (win && !win.isDestroyed()) win.webContents.send('event', type, payload); };
const meter = new LikeMeter();
hub.on('status', (s) => { send('game', s); if (s.inWorld) for (const go of held.splice(0)) go(); });
hub.on('played', (p) => send('played', p));
const about = readJson(path.join(here, '..', 'package.json'), {});
const updater = new Updater({
  fetch: (...a) => web.fetch(...a), source: process.env.CHUNK_VOTE_UPDATES || about.updates, version: about.version, engine: process.versions.electron, exe: process.execPath,
  restart: (exe) => {
    process.chdir(path.dirname(exe)); // otherwise Windows keeps the old folder in use
    app.relaunch({ execPath: exe, args: process.argv.slice(1).filter((a) => a.startsWith('--')) });
    setTimeout(() => app.quit(), 1200);
  },
});
updater.on('state', (s) => send('update', s));
let wasOn = false;
tiktok.on('state', (s) => {
  send('tiktok', s);
  if (s.phase === 'on') { if (wasOn) hub.info('TikTok is connected again'); wasOn = true; }
  else if (s.phase === 'error' && wasOn) { hub.info('TikTok is disconnected. Look at the Chunk Vote app'); wasOn = false; }
  else if (s.phase === 'connecting' && wasOn) hub.info('TikTok connection lost, reconnecting');
  else if (s.phase === 'off') wasOn = false;
});

/** Gifts that arrive while the game is on its title screen. They go off once a world is open. */
const held = [];
function onGift(g) {
  const hits = settings.active ? matchTriggers(settings.triggers, g) : [];
  const count = Math.min(g.count, settings.maxRepeat);
  const fire = () => hits.map((t) => hub.action(t.action, t.params, g.user, g.name, count, { sound: t.sound ?? '' })).some(Boolean);
  const waits = hub.status.connected && !hub.status.inWorld && held.length < 1000;
  if (waits && hits.length) held.push(fire);
  const delivered = !waits && fire();
  const did = hits.map((t) => ACTIONS.find((a) => a.id === t.action)?.label).join(', ');
  send('feed', { ...g, did, note: !settings.active ? 'gifts are paused' : !hits.length ? 'no action set' : waits ? 'waits until you open a world' : !delivered ? 'game not running' : '' });
}
/** Likes only count while the streamer is in a world: nobody should start with a crowd of zombies. */
function onLike({ user, count }) {
  if (settings.mode !== 'likes' || !settings.active || !hub.status.inWorld || hub.status.multiplayer) return false;
  const { need, mob } = settings.likes, add = meter.add(count, need);
  if (add) hub.likes(add, user);
  send('likes', { user, have: meter.have, need, mob, add });
  return true;
}
const chatItems = new ChatItems();
function onChat(c) {
  if (!settings.active) return send('chat', c);
  const { items, only } = chatItems.match(settings.chatItems, c.text, c.user);
  for (const hit of items) hub.action('give', { item: hit.item, amount: hit.amount }, c.user, '', 1, { chatItem: true, sound: settings.sounds.actions.chat_item || 'none' });
  if (!only) hub.chat(c.text, c.user); // a longer message can name a block as well
  send('chat', c);
}

// Sounds the user added are called "my:<file name>"; the ones that came with the app go by their plain id.
const SOUND_FILE = /\.(mp3|wav|ogg|oga|opus|m4a|aac|webm|weba|flac|mp4|mov)$/i;
const builtIn = readJson(asset('sounds', 'index.json'), []);
function listSounds() {
  const own = fs.existsSync(files.sounds) ? fs.readdirSync(files.sounds).filter((f) => SOUND_FILE.test(f)) : [];
  return [...own.map((f) => ({ id: `my:${f}`, name: f.replace(SOUND_FILE, ''), own: true })), ...builtIn];
}
function soundPath(id) {
  if (id.startsWith('my:')) return path.join(files.sounds, path.basename(id.slice(3)));
  if (!builtIn.some((s) => s.id === id)) throw new Error('unknown sound');
  return asset('sounds', `${id}.mp3`);
}
tiktok.on('gift', onGift);
tiktok.on('chat', onChat);
tiktok.on('like', onLike);

const handlers = {
  init: () => ({ settings, gifts, actions: ACTIONS, extraSounds: EXTRA_SOUNDS, defaultPos: DEFAULTS.hud.pos, sounds: listSounds(), mobs: readJson(asset('mobs.json'), []), tiktok: tiktok.state, game: hub.status, likes: meter.have, source: GIFT_SOURCE }),
  save: (next) => { settings = { ...settings, ...next, token: settings.token }; hub.configure(settings); onLike({ user: 'Everyone', count: 0 }); writeJson(files.settings, settings); },
  connect: () => tiktok.connect(settings.username, settings.apiKey),
  disconnect: () => tiktok.disconnect(),
  test: (action, params, sound = '') => (hub.status.connected && !hub.status.inWorld ? 'world' : hub.action(action, params, 'Test', '', 1, { sound })),
  readSound: (id) => fs.readFileSync(soundPath(id)),
  setVoiceKey: (pasted) => { const key = voiceKey(pasted); handlers.save({ sounds: { ...settings.sounds, brianKey: key } }); return key; },
  // Every block name is kept after the first time, so it is instant and works without internet.
  speak: async (text) => {
    const file = path.join(data, 'voice', `${text.toLowerCase().replace(/[^a-z0-9]+/g, '_').slice(0, 80)}.mp3`);
    if (fs.existsSync(file)) return fs.readFileSync(file);
    const audio = await brian(web.fetch, settings.sounds.brianKey, text);
    try { fs.mkdirSync(path.dirname(file), { recursive: true }); fs.writeFileSync(`${file}.tmp`, audio); fs.renameSync(`${file}.tmp`, file); } catch (e) { console.error('voice', e); }
    return audio;
  },
  addSound: (name, bytes) => {
    const { name: base, ext } = path.parse(path.basename(name)), clean = [...base.replace(/[<>:"/\\|?*\x00-\x1f]/g, '_')].slice(0, 70).join('').trim() || 'sound';
    const file = (/^(con|prn|aux|nul|com\d|lpt\d)$/i.test(clean) ? `${clean}_` : clean) + ext; // names Windows keeps for itself
    if (!SOUND_FILE.test(file)) return { error: `${name} is not a sound file. Use an mp3, wav, ogg or mp4.` };
    if (bytes.byteLength > 50 * 1024 * 1024) return { error: `${name} is larger than 50 MB.` };
    fs.mkdirSync(files.sounds, { recursive: true });
    fs.writeFileSync(path.join(files.sounds, file), Buffer.from(bytes));
    return { sounds: listSounds(), id: `my:${file}` };
  },
  removeSound: (id) => { if (id.startsWith('my:')) fs.rmSync(soundPath(id), { force: true }); return { sounds: listSounds() }; },
  fakeGift: (g) => onGift({ user: 'Test viewer', count: 1, ...g }),
  fakeChat: (text) => onChat({ user: 'Test viewer', text }),
  fakeLikes: (count) => onLike({ user: 'Test viewer', count }),
  openFolder: () => { fs.mkdirSync(files.game, { recursive: true }); return shell.openPath(files.game); },
  refreshGifts: async () => {
    const r = await web.fetch(GIFT_SOURCE, { signal: AbortSignal.timeout(20_000) });
    const list = r.ok ? parseGiftPage(await r.text()) : [];
    if (list.length < 100) return { error: 'The gift website did not return a list. Your current gifts are unchanged.' };
    gifts = { source: GIFT_SOURCE, fetched: new Date().toISOString().slice(0, 10), gifts: list };
    writeJson(files.gifts, gifts);
    return gifts;
  },
  updateState: () => updater.state,
  checkUpdate: () => updater.check(),
  installUpdate: () => updater.install(),
  play: async () => {
    try {
      if (hub.status.connected) throw new UserError('Minecraft is still open. Close it first, then press Play again.');
      await play({
        mcDir: minecraftDir(settings.minecraftDir), gameDir: files.game, versionJson: readJson(asset('fabric-version.json'), null),
        bundledDir: asset('mods').replace('app.asar', 'app.asar.unpacked'), memoryGb: settings.memoryGb, speedMods: settings.speedMods,
      }, (m) => send('play', { message: m }));
      return { ok: true };
    } catch (e) {
      if (!(e instanceof UserError)) console.error(e);
      return { ok: false, error: e instanceof UserError ? e.message : `Something went wrong: ${e.message}` };
    }
  },
};
for (const [name, fn] of Object.entries(handlers)) {
  ipcMain.handle(name, async (_e, ...args) => { try { return await fn(...args); } catch (e) { console.error(name, e); return { error: e.message }; } });
}

app.on('second-instance', () => { win?.restore(); win?.focus(); });
app.on('window-all-closed', () => { hub.stop(); tiktok.disconnect().finally(() => app.quit()); });

// Not a top-level await: Electron only becomes ready once this module has finished loading.
app.whenReady().then(async () => {
const port = await hub.start(settings.token);
// The window has to open even if a file is locked for a moment.
for (const write of [() => writeJson(path.join(files.game, 'config', 'tiktokchaos.json'), { port, token: settings.token }), () => handlers.save({})]) {
  try { write(); } catch (e) { console.error('startup', e); }
}
// The window opens as large as it was last time, but never larger than the screen it opens on.
const SKY = '#1b2340', room = screen.getPrimaryDisplay().workAreaSize, last = readJson(files.window, {});
const fit = (v, usual, min, max) => Math.max(min, Math.min(Number.isFinite(v) ? v : usual, max));
nativeTheme.themeSource = 'dark'; // else the system may paint an empty window white for a moment
win = new BrowserWindow({
  width: fit(last.width, 1180, 860, room.width), height: fit(last.height, 800, 600, room.height), minWidth: 860, minHeight: 600, backgroundColor: SKY, title: 'Chunk Vote', icon: asset('icon.png'),
  show: false, titleBarStyle: 'hidden', titleBarOverlay: { color: SKY, symbolColor: '#f6efdc', height: 36 },
  autoHideMenuBar: true, webPreferences: { preload: path.join(here, 'preload.cjs'), contextIsolation: true, sandbox: true, backgroundThrottling: false, autoplayPolicy: 'no-user-gesture-required' },
});
// Shown once the first picture is painted, so there is no white flash. It also opens if that never happens.
const reveal = () => { clearTimeout(late); if (win.isDestroyed() || win.isVisible()) return; if (last.maximized) win.maximize(); win.show(); };
const late = setTimeout(reveal, 4000);
win.once('ready-to-show', reveal);
win.on('close', () => { try { const { width, height } = win.getNormalBounds(); writeJson(files.window, { width, height, maximized: win.isMaximized() }); } catch (e) { console.error('window size', e); } });
win.webContents.setWindowOpenHandler(({ url }) => { if (url.startsWith('https://')) shell.openExternal(url); return { action: 'deny' }; });
win.webContents.on('will-navigate', (e) => e.preventDefault());
win.loadFile(path.join(here, 'ui', 'index.html')).then(() => {
  updater.check();
  setInterval(() => { if (['none', 'error', 'available'].includes(updater.state.phase)) updater.check(); }, 6 * 3600_000);
  return updater.confirm();
}).catch((e) => console.error('update', e));
});
