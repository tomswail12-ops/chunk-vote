// Updates the app from inside the app. The new version is built in a folder next to the running one, because Windows
// does not let a program replace its own files. The old folder is deleted once the new version has really started.
import { EventEmitter } from 'node:events';
import { createRequire } from 'node:module';
import crypto from 'node:crypto';
import path from 'node:path';
import zlib from 'node:zlib';

// Electron's normal fs treats app.asar as a folder; here it is just a file.
const require = createRequire(import.meta.url);
const fs = process.versions.electron ? require('original-fs') : require('node:fs');

export const newer = (a, b) => {
  const [x, y] = [a, b].map((v) => String(v).split('.').map(Number));
  for (let i = 0; i < 3; i++) if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) > (y[i] || 0);
  return false;
};

/** Windows refuses to move a new folder for a moment while its virus scanner looks through it. */
async function move(from, to, tries = 20, wait = 500) {
  for (let i = 1; ; i++) {
    try { return await fs.promises.rename(from, to); } catch (e) {
      if (i >= tries || !['EPERM', 'EACCES', 'EBUSY'].includes(e.code)) throw e;
      await new Promise((r) => setTimeout(r, wait));
    }
  }
}

/** A small zip reader, enough for the files that the build script makes. */
export function* unzip(buf) {
  let end = buf.length - 22;
  while (end >= 0 && buf.readUInt32LE(end) !== 0x06054b50) end--;
  if (end < 0) throw new Error('not a zip file');
  for (let n = buf.readUInt16LE(end + 10), p = buf.readUInt32LE(end + 16); n > 0; n--) {
    const method = buf.readUInt16LE(p + 10), size = buf.readUInt32LE(p + 20), nameLen = buf.readUInt16LE(p + 28), at = buf.readUInt32LE(p + 42);
    const name = buf.toString('utf8', p + 46, p + 46 + nameLen);
    p += 46 + nameLen + buf.readUInt16LE(p + 30) + buf.readUInt16LE(p + 32);
    if (name.endsWith('/')) continue;
    if (/^[/\\]|[:\\]|(^|\/)\.\.(\/|$)/.test(name)) throw new Error('bad file name in the update');
    const from = at + 30 + buf.readUInt16LE(at + 26) + buf.readUInt16LE(at + 28), raw = buf.subarray(from, from + size);
    if (method !== 0 && method !== 8) throw new Error('unknown compression in the update');
    yield [name, method === 8 ? zlib.inflateRawSync(raw) : raw];
  }
}

export class Updater extends EventEmitter {
  #o; #info; #busy = false;
  /** @param o {fetch, source (web folder with latest.json), version, engine, exe (the running program), restart(newExe)} */
  constructor(o) { super(); this.#o = o; this.state = { version: o.version, phase: 'idle', latest: '', notes: [], percent: 0, error: '', url: '' }; }
  get #app() { return path.dirname(this.#o.exe); }
  #set(change) { this.state = { ...this.state, error: '', ...change }; this.emit('state', this.state); }

  async check() {
    if (this.#busy) return this.state;
    this.#busy = true;
    this.#set({ phase: 'checking' });
    try {
      const r = await this.#o.fetch(`${this.#o.source}latest.json`, { cache: 'no-store', signal: AbortSignal.timeout(15_000) });
      if (!r.ok) throw new Error(`answer ${r.status}`);
      const i = await r.json();
      if (!/^\d+\.\d+\.\d+$/.test(i.version) || !/^[\w.-]+\.zip$/.test(i.file) || !/^[0-9a-f]{64}$/.test(i.sha256)) throw new Error('unreadable latest.json');
      this.#info = i;
      const about = { latest: i.version, notes: (i.notes ?? []).map(String), url: `${this.#o.source}Chunk-Vote.exe` };
      if (!newer(i.version, this.#o.version)) this.#set({ phase: 'none', ...about });
      else this.#set({ phase: i.engine !== this.#o.engine || !path.basename(this.#app).startsWith('app-') ? 'manual' : 'available', ...about });
    } catch (e) {
      console.error('update check', e);
      this.#set({ phase: 'error', error: 'Check your internet connection and try again.' });
    } finally { this.#busy = false; }
    return this.state;
  }

  async install() {
    if (!this.#info || this.state.phase === 'manual') await this.check(); // after a failed check
    if (this.#busy || !this.#info || !newer(this.#info.version, this.#o.version) || this.state.phase === 'manual') return this.state;
    this.#busy = true;
    const dir = path.join(path.dirname(this.#app), `app-${this.#info.version}`), tmp = `${dir}.tmp`;
    try {
      this.#set({ phase: 'downloading', percent: 0 });
      const zip = await this.#download();
      await fs.promises.rm(tmp, { recursive: true, force: true });
      await fs.promises.cp(this.#app, tmp, { recursive: true, filter: (f) => f !== path.join(this.#app, 'resources') });
      for (const [name, bytes] of unzip(zip)) {
        const to = path.join(tmp, 'resources', name);
        await fs.promises.mkdir(path.dirname(to), { recursive: true });
        await fs.promises.writeFile(to, bytes);
      }
      await fs.promises.rm(dir, { recursive: true, force: true, maxRetries: 5 });
      await move(tmp, dir);
      this.#set({ phase: 'ready', percent: 100 });
      this.#o.restart(path.join(dir, path.basename(this.#o.exe)));
    } catch (e) {
      console.error('update', e);
      this.#info = null; // the next try looks again: there may be a newer version by now, and this file may be gone
      await fs.promises.rm(tmp, { recursive: true, force: true }).catch(() => {});
      const full = e.code === 'ENOSPC';
      this.#set({ phase: 'error', error: full ? 'Your disk is full. Make some space and try again.' : `Check your internet connection and try again. (${e.message})` });
    } finally { this.#busy = false; }
    return this.state;
  }

  async #download() {
    const r = await this.#o.fetch(this.#o.source + this.#info.file, { signal: AbortSignal.timeout(300_000) });
    if (!r.ok) throw new Error(`the download answered ${r.status}`);
    const parts = [], total = this.#info.size || 1;
    let got = 0;
    for await (const part of r.body) {
      parts.push(part); got += part.length;
      if (got > 200e6) throw new Error('the download is too large');
      const percent = Math.min(99, Math.floor((got / total) * 100));
      if (percent !== this.state.percent) this.#set({ percent });
    }
    const zip = Buffer.concat(parts);
    if (crypto.createHash('sha256').update(zip).digest('hex') !== this.#info.sha256) throw new Error('the download arrived damaged');
    return zip;
  }

  /** Call this once the app works. The starter opens this version from now on, and older ones are deleted. */
  async confirm(tries = 20, wait = 3000) {
    const own = path.basename(this.#app), base = path.dirname(this.#app);
    if (!own.startsWith('app-')) return;
    const file = path.join(base, 'current.txt');
    await fs.promises.writeFile(`${file}.tmp`, `${this.#o.version}\n${own}\n`);
    await move(`${file}.tmp`, file, 5);
    // Looked up once: an update that is installed while this still waits must not be deleted.
    let old = (await fs.promises.readdir(base)).filter((d) => d.startsWith('app-') && d !== own && !d.endsWith('.tmp'));
    for (let i = 0; i < tries; i++) { // the old one may need a moment to close
      old = old.filter((d) => fs.existsSync(path.join(base, d)));
      if (!old.length) return;
      if (i) await new Promise((r) => setTimeout(r, wait));
      for (const d of old) await fs.promises.rm(path.join(base, d), { recursive: true, force: true }).catch(() => {});
    }
  }
}
