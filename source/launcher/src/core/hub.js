// Local link to the mod. Only this computer can reach it, and only with the token written next to the game.
import { WebSocketServer } from 'ws';
import { EventEmitter } from 'node:events';

export class Hub extends EventEmitter {
  #wss; #game = null; #config = null;
  status = { connected: false, inWorld: false };

  async start(token, preferredPort = 47813) {
    const open = (port) => new Promise((ok, no) => {
      const wss = new WebSocketServer({
        host: '127.0.0.1', port, maxPayload: 64 * 1024,
        // Browsers always send Origin; the mod never does. That keeps web pages out.
        verifyClient: ({ req }) => !req.headers.origin && new URL(req.url, 'http://x').searchParams.get('token') === token,
      });
      wss.once('listening', () => ok(wss));
      wss.once('error', no);
    });
    this.#wss = await open(preferredPort).catch(() => open(0));
    this.#wss.on('connection', (ws) => {
      this.#game?.close();
      this.#game = ws;
      this.#set({ connected: true, inWorld: false });
      if (this.#config) this.#send(this.#config);
      ws.on('message', (m) => { try { const d = JSON.parse(m); if (d.type === 'status') this.#set({ connected: true, ...d }); else if (d.type === 'played') this.emit('played', d); } catch { /* ignore */ } });
      ws.on('error', () => {});
      ws.on('close', () => { if (this.#game === ws) { this.#game = null; this.#set({ connected: false, inWorld: false }); } });
    });
    return this.#wss.address().port;
  }

  #set(s) { if (JSON.stringify(s) !== JSON.stringify(this.status)) { this.status = s; this.emit('status', s); } }
  #send(o) { if (this.#game?.readyState !== 1) return false; this.#game.send(JSON.stringify(o)); return true; }

  configure(s) {
    this.#config = { type: 'config', chunk: { ...s.chunk, enabled: s.mode !== 'likes' && s.chunk.enabled && s.active !== false }, likes: { ...s.likes, enabled: s.mode === 'likes', paused: s.active === false }, hud: s.hud, wheel: s.wheel.filter((w) => w.on) };
    this.#send(this.#config);
  }
  action(action, params, user, gift = '', count = 1, extra = {}) { return this.#send({ type: 'action', action, params, user, gift, count, ...extra }); }
  chat(text, user) { return this.#send({ type: 'chat', text: text.slice(0, 200), user }); }
  /** @param have likes towards the next mob; @param add mobs to spawn now */
  likes(have, add = 0, user = '') { return this.#send({ type: 'likes', have, add, user }); }
  /** A line in the game itself, because the streamer does not see this app while playing. */
  info(text) { return this.#send({ type: 'info', text }); }
  stop() { this.#game?.terminate(); this.#wss?.close(); }
}
