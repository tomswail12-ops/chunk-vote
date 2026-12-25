// Prepares a separate game folder and adds a "Chunk Vote" entry to the official Minecraft Launcher.
import fs from 'node:fs/promises';
import { existsSync } from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import crypto from 'node:crypto';
import { execFile, spawn } from 'node:child_process';

export const MC = '1.21.11';
const UA = { 'User-Agent': 'ChunkVoteLauncher/1.0' };
export class UserError extends Error {}
/** The app swaps in Electron's fetch, which follows the system's proxy and certificate settings. */
export const web = { fetch: globalThis.fetch };

export function minecraftDir(override) {
  if (override) return override;
  const home = os.homedir();
  if (process.platform === 'win32') return path.join(process.env.APPDATA ?? path.join(home, 'AppData', 'Roaming'), '.minecraft');
  if (process.platform === 'darwin') return path.join(home, 'Library', 'Application Support', 'minecraft');
  return path.join(home, '.minecraft');
}

async function writeAtomic(file, data) {
  await fs.mkdir(path.dirname(file), { recursive: true });
  await fs.writeFile(`${file}.tmp`, data);
  await fs.rename(`${file}.tmp`, file);
}

async function getJson(url) {
  const r = await web.fetch(url, { headers: UA, signal: AbortSignal.timeout(20_000) });
  if (!r.ok) throw new Error(`${new URL(url).host} answered ${r.status}`);
  return r.json();
}

/** Newest full release for this Minecraft version, or the newest build of any kind if there is no release. */
export const pickVersion = (list) => list.find((v) => v.version_type === 'release') ?? list[0];

async function modrinthMod(project, versionId, modsDir, done, log) {
  if (done.has(project)) return;
  done.add(project);
  const q = `loaders=${encodeURIComponent('["fabric"]')}&game_versions=${encodeURIComponent(`["${MC}"]`)}`;
  const v = versionId ? await getJson(`https://api.modrinth.com/v2/version/${versionId}`)
    : pickVersion(await getJson(`https://api.modrinth.com/v2/project/${project}/version?${q}`));
  if (!v) throw new Error(`No ${project} build for Minecraft ${MC}`);
  done.add(v.project_id);
  const file = v.files.find((f) => f.primary) ?? v.files[0];
  const name = path.basename(file.filename);
  const target = path.join(modsDir, name);
  const sha = (b) => crypto.createHash('sha512').update(b).digest('hex');
  if (!existsSync(target) || sha(await fs.readFile(target)) !== file.hashes.sha512) {
    log(`Downloading ${v.name}`);
    const r = await web.fetch(file.url, { headers: UA, signal: AbortSignal.timeout(120_000) });
    if (!r.ok) throw new Error(`Download of ${name} failed (${r.status})`);
    const data = Buffer.from(await r.arrayBuffer());
    if (sha(data) !== file.hashes.sha512) throw new Error(`${name} arrived damaged`);
    await writeAtomic(target, data);
  }
  done.files.push(name);
  for (const d of v.dependencies) {
    if (d.dependency_type === 'required' && d.project_id && d.project_id !== 'P7dR8mSH') await modrinthMod(d.project_id, d.version_id, modsDir, done, log); // P7dR8mSH = Fabric API, shipped with the launcher
  }
}

/** The files a set of mods left behind last time, so they can be replaced or removed without touching the player's own mods. */
async function installSet(gameDir, recordName, install) {
  const mods = path.join(gameDir, 'mods'), record = path.join(gameDir, recordName);
  const old = existsSync(record) ? JSON.parse(await fs.readFile(record, 'utf8')) : [];
  const files = await install(mods, old);
  for (const f of old) if (!files.includes(f)) await fs.rm(path.join(mods, path.basename(f)), { force: true });
  await writeAtomic(record, JSON.stringify(files));
}

/** Punchy's licence does not allow re-hosting it, so it comes straight from its official Modrinth page. */
export const installPunchy = (gameDir, log) => installSet(gameDir, 'punchy-files.json', async (mods, old) => {
  const done = Object.assign(new Set(), { files: [] });
  try {
    await modrinthMod('punchy-fpa', null, mods, done, log);
    return done.files;
  } catch (e) {
    if (old.length && old.every((f) => existsSync(path.join(mods, f)))) { log('Modrinth is unreachable, using the Punchy already installed'); return old; }
    throw new UserError(`Punchy could not be downloaded: ${e.message}. Check your internet connection and press Play again.`);
  }
});

export const SPEED_MODS = ['sodium', 'lithium', 'ferrite-core', 'immediatelyfast', 'entityculling', 'badoptimizations', 'scalablelux'];

/** Nice to have: the game also starts without them, so one that fails to download never stops the player. */
export const installSpeedMods = (gameDir, on, log) => installSet(gameDir, 'speed-files.json', async (mods, old) => {
  if (!on) return [];
  const sets = await Promise.all(SPEED_MODS.map(async (slug) => {
    const done = Object.assign(new Set(), { files: [] });
    try { await modrinthMod(slug, null, mods, done, log); return done.files; } catch (e) { console.error(slug, e.message); return null; }
  }));
  const files = sets.filter(Boolean).flat();
  return sets.includes(null) ? [...new Set([...files, ...old.filter((f) => !files.some((n) => modName(n) === modName(f)))])] : files;
});
const modName = (file) => file.toLowerCase().match(/^[a-z_]+/)?.[0] ?? file;

export async function installBundled(gameDir, bundledDir) {
  const mods = path.join(gameDir, 'mods');
  await fs.mkdir(mods, { recursive: true });
  const ours = (await fs.readdir(bundledDir)).filter((f) => f.endsWith('.jar'));
  for (const f of await fs.readdir(mods)) if (/^(fabric-api|tiktok-chaos|chunk-vote)-.*\.jar$/.test(f) && !ours.includes(f)) await fs.rm(path.join(mods, f), { force: true });
  for (const f of ours) await fs.copyFile(path.join(bundledDir, f), path.join(mods, f));
}

export async function writeOptions(gameDir, mcDir) {
  const own = path.join(gameDir, 'options.txt'), theirs = path.join(mcDir, 'options.txt');
  if (existsSync(own)) return;
  // Start from the player's usual keybinds. The game must keep running while they click in another window.
  const base = existsSync(theirs) ? await fs.readFile(theirs, 'utf8') : '';
  await writeAtomic(own, base.split(/\r?\n/).filter((l) => l && !l.startsWith('pauseOnLostFocus:')).concat('pauseOnLostFocus:false', '').join('\n'));
}

export async function addProfile(mcDir, gameDir, versionJson, memoryGb) {
  const files = ['launcher_profiles.json', 'launcher_profiles_microsoft_store.json'].map((f) => path.join(mcDir, f)).filter(existsSync);
  if (!files.length) throw new UserError('Open the official Minecraft Launcher once and sign in, close it, then press Play again.');
  const id = versionJson.id;
  await writeAtomic(path.join(mcDir, 'versions', id, `${id}.json`), JSON.stringify(versionJson, null, 2));
  for (const f of files) {
    const data = JSON.parse(await fs.readFile(f, 'utf8'));
    if (!existsSync(`${f}.tiktokchaos-backup`)) await fs.copyFile(f, `${f}.tiktokchaos-backup`);
    const now = new Date().toISOString();
    data.profiles ??= {};
    data.profiles.tiktokchaos = {
      name: 'Chunk Vote', type: 'custom', icon: 'TNT', created: data.profiles.tiktokchaos?.created ?? now, lastUsed: now,
      lastVersionId: id, gameDir, javaArgs: `-Xmx${memoryGb}G -XX:+UseG1GC`,
    };
    await writeAtomic(f, JSON.stringify(data, null, 2));
  }
}

const run = (cmd, args) => new Promise((ok) => execFile(cmd, args, { windowsHide: true, timeout: 15_000 }, (e, out) => ok(e ? '' : String(out))));

export async function launcherRunning() {
  if (process.platform !== 'win32') return false;
  return /^"?(MinecraftLauncher|Minecraft)\.exe/im.test(await run('tasklist', ['/fo', 'csv', '/nh']));
}

export async function openMinecraftLauncher() {
  const start = (cmd, args) => new Promise((ok, no) => {
    const c = spawn(cmd, args, { detached: true, stdio: 'ignore', cwd: os.homedir() });
    c.once('error', no);
    c.once('spawn', () => { c.unref(); ok(); });
  });
  if (process.platform === 'darwin') return start('open', ['-a', 'Minecraft']);
  if (process.platform !== 'win32') return start('minecraft-launcher', []);
  const store = 'Microsoft.4297127D64EC6';
  const pkg = await run('powershell.exe', ['-NoProfile', '-Command', `(Get-AppxPackage -Name ${store}).PackageFamilyName`]);
  if (pkg.trim()) return start('explorer.exe', [`shell:AppsFolder\\${pkg.trim().split(/\s/)[0]}!Minecraft`]);
  for (const dir of [process.env['ProgramFiles(x86)'], process.env.ProgramFiles]) {
    const exe = dir && path.join(dir, 'Minecraft Launcher', 'MinecraftLauncher.exe');
    if (exe && existsSync(exe)) return start(exe, []);
  }
  throw new UserError('Everything is installed, but the Minecraft Launcher was not found. Open it yourself and choose "Chunk Vote".');
}

export async function play({ mcDir, gameDir, bundledDir, versionJson, memoryGb, speedMods }, log) {
  if (await launcherRunning()) throw new UserError('Close the Minecraft Launcher (and Minecraft) first, then press Play again.');
  log('Copying the Chunk Vote mod');
  await installBundled(gameDir, bundledDir);
  log('Checking Punchy');
  await installPunchy(gameDir, log);
  log(speedMods ? 'Checking the mods that make Minecraft faster' : 'Preparing');
  await installSpeedMods(gameDir, speedMods, log);
  await writeOptions(gameDir, mcDir);
  log('Adding Chunk Vote to the Minecraft Launcher');
  await addProfile(mcDir, gameDir, versionJson, memoryGb);
  log('Opening the Minecraft Launcher');
  await openMinecraftLauncher();
  log('Ready. Press the green PLAY button in the Minecraft Launcher ("Chunk Vote" is already selected).');
}
