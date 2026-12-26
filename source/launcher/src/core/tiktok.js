import { EventEmitter } from 'node:events';
import { TikTokLiveConnection, SignConfig } from 'tiktok-live-connector';
import { ComboCounter, readGift, readUser } from './gifts.js';
import { LikeTotal } from './likes.js';

export const cleanName = (s) => s.trim().replace(/^https?:\/\/(www\.)?tiktok\.com\//i, '').replace(/^@/, '').replace(/[/?].*$/, '');

export function explain(err) {
  const all = [err?.name, err?.message, ...(err?.errors ?? []).map((e) => e?.message)].join(' ');
  if (/offline|isn'?t online|not live/i.test(all)) return 'This account is not live right now. Start your LIVE first, then connect.';
  if (/rate.?limit|429/i.test(all)) return 'The free TikTok connection service is at its limit. Wait a few minutes, or add your own Euler Stream key in Settings.';
  if (/room id|SIGI_STATE|captcha|403/i.test(all)) return 'TikTok did not answer for this username. Check the spelling and that you are live, then try again.';
  if (/ENOTFOUND|ECONN|ETIMEDOUT|timeout/i.test(all)) return 'No answer from TikTok. Check your internet connection.';
  return `Could not connect: ${String(err?.message ?? err).split('\n')[0].slice(0, 160)}`;
}

export class TikTok extends EventEmitter {
  #conn = null; #want = false; #timer = null; #tries = 0; #worked = false; #combos = new ComboCounter(); #likes = new LikeTotal();
  state = { phase: 'off', message: '' };

  constructor(make = (name, opts) => new TikTokLiveConnection(name, opts)) { super(); this.make = make; }
  #set(phase, message = '') { this.state = { phase, message }; this.emit('state', this.state); }

  async connect(username, apiKey) {
    await this.disconnect();
    const name = cleanName(username);
    if (!/^[\w.]{2,30}$/.test(name)) return this.#set('error', 'Type your TikTok username first, for example @yourname.');
    this.#want = true;
    this.#tries = 0;
    this.#worked = false;
    this.#likes = new LikeTotal(); // kept while reconnecting, so likes given in between still count
    SignConfig.apiKey = apiKey || undefined;
    await this.#open(name, apiKey);
  }

  async #open(name, apiKey) {
    this.#set('connecting', this.#worked ? 'Connection dropped, reconnecting' : this.#tries ? 'TikTok did not answer, trying again' : `Looking for @${name}`);
    const c = this.#conn = this.make(name, { processInitialData: false, ...(apiKey ? { apiKey } : {}) });
    const mine = () => this.#conn === c && this.#want;
    c.on('error', () => {}); // single bad packets; a real loss arrives as "disconnected"
    c.on('chat', (e) => mine() && this.emit('chat', { user: readUser(e), text: e.content ?? e.comment ?? '' }));
    c.on('gift', (e) => {
      if (!mine()) return;
      const count = this.#combos.delta(e);
      if (count > 0) this.emit('gift', { user: readUser(e), ...readGift(e), count });
    });
    c.on('like', (e) => {
      if (!mine()) return;
      const count = this.#likes.delta(e, String(c.roomId ?? ''));
      if (count > 0) this.emit('like', { user: readUser(e), count });
    });
    c.on('streamEnd', () => { if (mine()) { this.#want = false; this.#set('off', 'The LIVE has ended.'); } });
    c.on('disconnected', () => { if (mine() && this.state.phase === 'on') this.#retry(name, apiKey); });
    try {
      await c.connect();
      if (!mine()) return void c.disconnect().catch(() => {});
      this.#tries = 0;
      this.#worked = true;
      this.#set('on', `Connected to @${name}`);
    } catch (err) {
      if (!mine()) return;
      // It worked before, so keep trying during the stream. Only a LIVE that stays offline has really ended.
      const message = explain(err);
      if (this.#worked && (this.#tries < 10 || !/not live/.test(message))) return this.#retry(name, apiKey);
      // TikTok sometimes does not answer the first time, although everything is right.
      if (!this.#worked && this.#tries < 2 && /did not answer|No answer/.test(message)) return this.#retry(name, apiKey);
      this.#want = false;
      this.#set('error', message);
    }
  }

  #retry(name, apiKey) {
    this.#set('connecting', this.#worked ? 'Connection dropped, reconnecting' : 'TikTok did not answer, trying again');
    this.#timer = setTimeout(() => this.#open(name, apiKey), Math.min(60, 5 * 2 ** this.#tries++) * 1000);
  }

  async disconnect() {
    this.#want = false;
    clearTimeout(this.#timer);
    const c = this.#conn;
    this.#conn = null;
    if (c) await Promise.resolve(c.disconnect()).catch(() => {});
    this.#set('off');
  }
}
