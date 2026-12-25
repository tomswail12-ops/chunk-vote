// The opening: a chunk falls together, votes change it, the name lands, and it flies to its place on the Play page.
// It lies on top of the finished app and is on its own: if anything here fails, the style sheet hides it after a few seconds.
import { Chunk, DEPTH, RISE, ROOM, SIZE, cube, ease } from './blocks.js';

const NAME = 'Chunk Vote', LEAVE = 2300, GONE = 600, TILE = 56, FONT = '"Jersey 10"';
const VOTES = [
  { look: 'gold', at: 980, from: [SIZE - 1, 0], fly: [15, -9] },
  { look: 'diamond', at: 1290, from: [0, SIZE - 1], fly: [-15, -7] },
  { look: null, cube: 'grass', at: 1610, from: [SIZE - 1, SIZE - 1], fly: [11, 9] },
];
const box = document.getElementById('splash'), canvas = box.querySelector('canvas'), g = canvas.getContext('2d');
let leaveAt = LEAVE, start = null, over = false;

function end() {
  if (over) return;
  over = true;
  document.body.classList.remove('opening');
  removeEventListener('keydown', skip, true);
  box.remove();
}
function skip(e) {
  if (['Control', 'Alt', 'Meta', 'Shift'].includes(e.key)) return;
  e.preventDefault(); e.stopPropagation();
  box.classList.add('skip'); setTimeout(end, 160);
}
box.addEventListener('pointerdown', skip);
addEventListener('keydown', skip, true);

const sky = getComputedStyle(document.documentElement).getPropertyValue('--sky').trim() || '#1b2340';
const chunk = new Chunk({ build: 60, tree: false });
for (const v of VOTES) chunk.vote(v.look, v.at, v.from);
const rnd = (n) => { const x = Math.sin(n * 127.1) * 43758.5453; return x - Math.floor(x); };

function frame(now) {
  if (over) return;
  if (document.visibilityState === 'hidden' && start === null) return requestAnimationFrame(frame);
  start ??= now;
  try { draw(now - start); } catch (e) { console.error('opening', e); return end(); }
  if (now - start >= leaveAt + GONE) end(); else requestAnimationFrame(frame);
}
function draw(t) {
  const w = innerWidth, h = innerHeight, dpr = window.devicePixelRatio || 1;
  if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) { canvas.width = Math.round(w * dpr); canvas.height = Math.round(h * dpr); }
  g.setTransform(dpr, 0, 0, dpr, 0, 0); g.clearRect(0, 0, w, h);
  box.classList.add('drawing'); // from here on the canvas is the background

  const hw = Math.min(h * 0.8 / 22.4, w / 26), size = Math.round(hw * 4.4);
  const cx = w / 2, cy = (h - 22.4 * hw) / 2 + ROOM.up * hw, away = ease.clamp((t - leaveAt) / GONE);

  // The background goes away in squares, from the chunk outwards.
  const reach = Math.hypot(w, h) * 0.62;
  g.fillStyle = sky;
  if (!away) g.fillRect(0, 0, w, h);
  else for (let y = 0; y < h; y += TILE) for (let x = 0; x < w; x += TILE) {
    const d = Math.hypot(x + TILE / 2 - cx, y + TILE / 2 - cy) / reach, k = 1 - ease.clamp((away - d * 0.55 - rnd(x * 3 + y) * 0.18) / 0.27);
    if (k > 0) { const s = Math.ceil(TILE * k); g.fillRect(x + (TILE - s) / 2, y + (TILE - s) / 2, s, s); }
  }
  g.globalAlpha = 1 - ease.clamp(away * 5);
  for (let i = 0; i < 46; i++) { // stars
    const s = 2 + Math.floor(rnd(i + 0.5) * 3); g.fillStyle = i % 5 ? '#4a5688' : '#8f9bd0';
    g.fillRect(Math.round(rnd(i * 7.31 + 1) * w), Math.round(rnd(i * 3.77 + 70) * h), s, s);
  }
  g.globalAlpha = 1;

  // The chunk, on its way to the Play page when that is what lies below.
  const home = document.getElementById('chunk'), r = home?.getBoundingClientRect(), move = away * away * (3 - 2 * away);
  let to = { x: cx, y: cy, hw };
  if (r?.width) { const u = Math.min(r.width / 2 / ROOM.side, r.height / (ROOM.up + ROOM.down)); to = { hw: u, x: r.left + r.width / 2, y: r.top + (r.height - (ROOM.up + ROOM.down) * u) / 2 + ROOM.up * u }; }
  else g.globalAlpha = 1 - away;
  const at = { x: cx + (to.x - cx) * move, y: cy + (to.y - cy) * move, hw: hw + (to.hw - hw) * move };
  chunk.draw(g, t, at.x, at.y, at.hw);
  g.globalAlpha = 1;

  // Votes fly in as little blocks.
  for (const v of VOTES) {
    const p = (t - v.at + 420) / 420; if (p <= 0 || p >= 1) continue;
    const [i, j] = v.from, ex = cx + (i - j) * hw, ey = cy + (i + j + 1 - SIZE) * hw / 2, q = p * p * (3 - 2 * p);
    const x = ex + v.fly[0] * hw * (1 - q), y = ey + v.fly[1] * hw * (1 - q) - Math.sin(q * Math.PI) * hw * 5, s = hw * 0.9;
    g.globalAlpha = Math.min(1, p * 4);
    g.drawImage(cube(v.cube ?? v.look, s), x - s - 1, y - s * (0.5 + RISE), s * 2 + 2, s * (1 + RISE) + 2);
    g.globalAlpha = 1;
  }

  // The name lands letter by letter.
  g.font = `400 ${size}px ${FONT}, "Segoe UI", sans-serif`; g.textBaseline = 'alphabetic';
  const letters = [...NAME], widths = letters.map((l) => g.measureText(l).width), step = Math.max(2, Math.round(size / 22));
  let x = cx - widths.reduce((a, b) => a + b, 0) / 2;
  const base = cy + (SIZE / 2 + DEPTH * RISE) * hw + size * 0.98;
  letters.forEach((l, i) => {
    const p = ease.clamp((t - 1180 - i * 48) / 300), y = base - (1 - ease.back(p)) * size * 1.1;
    g.globalAlpha = Math.min(1, p * 2.5) * (1 - ease.clamp(away * 3));
    if (g.globalAlpha > 0) {
      g.fillStyle = i < 5 ? '#3f842b' : '#a97a10';
      for (let d = 2; d > 0; d--) g.fillText(l, x, y + d * step);
      g.fillStyle = i < 5 ? '#8fe05c' : '#ffd23f';
      g.fillText(l, x, y);
    }
    x += widths[i];
  });
  g.globalAlpha = 1;
}

if (matchMedia('(prefers-reduced-motion: reduce)').matches) {
  // No movement: the finished picture for a moment, then the app.
  document.fonts.load(`400 40px ${FONT}`).catch(() => {}).then(() => { try { leaveAt = 1e9; if (!over) draw(6000); } catch (e) { console.error('opening', e); } setTimeout(() => box.classList.add('skip'), 700); setTimeout(end, 900); });
} else {
  document.body.classList.add('opening');
  Promise.race([document.fonts.load(`400 40px ${FONT}`), new Promise((r) => setTimeout(r, 250))]).catch(() => {}).finally(() => requestAnimationFrame(frame));
}
