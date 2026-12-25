// Everything voxel: textured cubes, the little chunk that the opening and the Play page share, and the pixel icons.
// All of it is drawn here from colours; there are no image files.

// ---- block looks ----
// pattern + colours (first colour is the main one). `side` differs for blocks with another side.
const M = (pattern, ...c) => ({ pattern, c });
const LOOKS = {
  grass: { top: M('noise', '#74c043', '#83cf50', '#64ad38'), side: M('grass', '#8a5e3c', '#7a5233', '#9a6c47') },
  dirt: M('noise', '#8a5e3c', '#7a5233', '#9a6c47'),
  stone: M('noise', '#8b9099', '#7d828c', '#989da6'),
  deepslate: M('bands', '#4d505c', '#434652', '#585c69'),
  coal_ore: M('ore', '#8b9099', '#7d828c', '#2b2d35'),
  gold_ore: M('ore', '#8b9099', '#7d828c', '#ffd23f'),
  diamond_ore: M('ore', '#8b9099', '#7d828c', '#5ce1da'),
  redstone_ore: M('ore', '#8b9099', '#7d828c', '#f0432f'),
  log: { top: M('rings', '#c79a5b', '#a87c44'), side: M('stripes', '#6b4a2c', '#5a3d24', '#7a5735') },
  leaves: M('noise', '#4d9a35', '#3f842b', '#5caf41'),
  planks: M('planks', '#c4965a', '#a87b45', '#d3a66a'),
  bricks: M('bricks', '#b0563f', '#d6c3b4', '#9c4833'),
  gold: M('metal', '#ffd23f', '#fff0a0', '#e0a91f'),
  diamond: M('metal', '#5ce1da', '#c4fbf5', '#35b5b5'),
  emerald: M('metal', '#38cf6d', '#a4f5bd', '#1f9f4c'),
  iron: M('metal', '#dcdcdc', '#ffffff', '#b8b8b8'),
  netherite: M('metal', '#4b4347', '#6a6065', '#352f33'),
  redstone: M('metal', '#d42a18', '#ff6b57', '#a11a0c'),
  lapis: M('metal', '#2b56c4', '#6d92ee', '#1d3d95'),
  copper: M('metal', '#cf7350', '#ee9f7e', '#ab5638'),
  obsidian: M('noise', '#241a38', '#33264e', '#170f26'),
  tnt: { top: M('noise', '#d43d2a', '#e4553f', '#b93020'), side: M('tnt', '#d43d2a', '#f3ead7', '#33241f') },
  ice: M('noise', '#9cc7f5', '#b6d8fb', '#86b5ea'),
  sand: M('noise', '#e2d3a0', '#d6c58e', '#ecdfb3'),
  crimson: M('noise', '#8a2f36', '#742329', '#a03c43'),
};
const DYES = { white: '#e9ecec', light_gray: '#9d9d97', gray: '#4a4f53', black: '#24242a', brown: '#7a4a2a', red: '#b8302a', orange: '#f28324', yellow: '#fbd03b', lime: '#7dc62a', green: '#5d7d1c', cyan: '#1a9a9b', light_blue: '#43b6dd', blue: '#3b46ab', purple: '#8a34b6', magenta: '#c855bd', pink: '#f19ab5' };
const WORDS = [
  [/diamond ore/, 'diamond_ore'], [/gold ore/, 'gold_ore'], [/redstone ore/, 'redstone_ore'], [/coal ore/, 'coal_ore'],
  [/diamond/, 'diamond'], [/emerald/, 'emerald'], [/gold|bell|honey|hay/, 'gold'], [/netherite|coal/, 'netherite'], [/iron|quartz|bone|snow|calcite|diorite/, 'iron'],
  [/lapis/, 'lapis'], [/copper/, 'copper'], [/redstone|nether wart|magma/, 'redstone'], [/obsidian/, 'obsidian'], [/tnt/, 'tnt'], [/ice|glass/, 'ice'],
  [/grass|moss/, 'grass'], [/leaves|cactus|melon/, 'leaves'], [/log|stem|wood/, 'log'], [/planks|crafting|bookshelf|barrel|bamboo/, 'planks'], [/brick/, 'bricks'],
  [/nether|crimson/, 'crimson'], [/deepslate|basalt|blackstone/, 'deepslate'], [/sand|end stone/, 'sand'], [/dirt|mud|podzol|farmland/, 'dirt'],
];
const shade = (hex, k) => `rgb(${[1, 3, 5].map((i) => Math.min(255, Math.round(parseInt(hex.slice(i, i + 2), 16) * k))).join(' ')})`;
const hash = (a, b = 0, c = 0) => { let x = (a * 374761393 + b * 668265263 + c * 2147483647) | 0; x = Math.imul(x ^ (x >>> 13), 1274126177); return ((x ^ (x >>> 16)) >>> 0) / 4294967296; };
const textHash = (s) => [...s].reduce((n, c) => (n * 31 + c.charCodeAt(0)) | 0, 7);

/** The look for a block name as the game says it, for example "Light Blue Wool". Unknown names get a colour of their own. */
export function lookFor(name) {
  const n = name.toLowerCase().replace(/_/g, ' ');
  const dye = Object.keys(DYES).sort((a, b) => b.length - a.length).find((d) => n.startsWith(`${d.replace('_', ' ')} `));
  if (dye) { const id = `dye:${dye}`; LOOKS[id] ??= M('noise', DYES[dye], DYES[dye], mix(DYES[dye], 0.9)); return id; }
  const hit = WORDS.find(([re]) => re.test(n))?.[1];
  if (hit) return hit;
  const id = `dye:?${n}`, base = Object.values(DYES)[Math.abs(textHash(n)) % 16];
  LOOKS[id] ??= M('noise', base, base, mix(base, 0.88));
  return id;
}
const mix = (hex, k) => `#${[1, 3, 5].map((i) => Math.min(255, Math.round(parseInt(hex.slice(i, i + 2), 16) * k)).toString(16).padStart(2, '0')).join('')}`;

const N = 8; // texture pixels per face
function texel({ pattern, c }, x, y, seed) {
  const r = hash(x, y, seed);
  switch (pattern) {
    case 'ore': return [[2, 2], [3, 2], [2, 3], [5, 4], [6, 4], [5, 5], [2, 6], [6, 1]].some(([a, b]) => a === x && b === y) ? c[2] : r < 0.3 ? c[1] : c[0];
    case 'grass': return y < 1 + Math.floor(hash(x, 3) * 2.6) ? (r < 0.4 ? '#64ad38' : '#74c043') : r < 0.25 ? c[1] : r > 0.8 ? c[2] : c[0];
    case 'metal': return x === 0 || y === 0 ? c[1] : x === N - 1 || y === N - 1 ? c[2] : x + y === 6 || x + y === 7 ? c[1] : c[0];
    case 'planks': return y % 4 === 3 ? c[1] : x === (y < 4 ? 2 : 6) ? c[1] : r > 0.75 ? c[2] : c[0];
    case 'bricks': return y % 4 === 3 || (x + (y % 8 < 4 ? 0 : 4)) % 8 === 7 ? c[1] : r < 0.3 ? c[2] : c[0];
    case 'stripes': return [c[0], c[1], c[0], c[2], c[1], c[0], c[2], c[1]][(x + (r > 0.85 ? 1 : 0)) % 8];
    case 'bands': return hash(x >> 1, y, seed) < 0.35 ? c[1] : hash(x >> 1, y, seed) > 0.75 ? c[2] : c[0];
    case 'rings': { const d = Math.max(Math.abs(x - 3.5), Math.abs(y - 3.5)); return d > 3 ? '#6b4a2c' : Math.floor(d) % 2 ? c[1] : c[0]; }
    case 'tnt': return y > 2 && y < 6 ? (y === 4 && x % 3 !== 2 ? c[2] : c[1]) : x % 3 === 2 ? '#b93020' : c[0];
    default: return r < 0.24 ? c[1] : r > 0.78 ? c[2] : c[0];
  }
}

export const RISE = 1.12; // height of a cube, measured in half widths
const cache = new Map();
/** A cube as a canvas: 2*hw wide, hw + RISE*hw high (plus one pixel of margin). */
export function cube(look, hw, seed = 0) {
  const dpr = window.devicePixelRatio || 1, key = `${look}|${hw.toFixed(1)}|${seed}|${dpr}`;
  if (cache.has(key)) return cache.get(key);
  if (cache.size > 900) cache.clear();
  const c = document.createElement('canvas'), g = c.getContext('2d'), rise = hw * RISE, def = LOOKS[look] ?? LOOKS.stone;
  c.width = Math.ceil((hw * 2 + 2) * dpr); c.height = Math.ceil((hw + rise + 2) * dpr);
  const face = (m, a, b, cc, d, e, f, light) => {
    g.setTransform(a * dpr, b * dpr, cc * dpr, d * dpr, (e + 1) * dpr, (f + 1) * dpr);
    g.fillStyle = shade(m.c[0], light); g.fillRect(0, 0, 1.012, 1.012);
    for (let y = 0; y < N; y++) for (let x = 0; x < N; x++) {
      const t = texel(m, x, y, seed); if (t === m.c[0]) continue;
      g.fillStyle = shade(t, light); g.fillRect(x / N, y / N, 1 / N + 0.012, 1 / N + 0.012);
    }
  };
  const top = def.top ?? def, side = def.side ?? def;
  face(side, hw, hw / 2, 0, rise, 0, hw / 2, 0.8);
  face(side, hw, -hw / 2, 0, rise, hw, hw, 0.6);
  face(top, hw, hw / 2, -hw, hw / 2, hw, 0, 1);
  cache.set(key, c);
  return c;
}
/** A cube as a picture address, for lists. */
const pictures = new Map();
export function cubePicture(look, size = 28) {
  const k = `${look}|${size}`;
  if (!pictures.has(k)) pictures.set(k, cube(look, (size - 2) / 2).toDataURL());
  return pictures.get(k);
}

// ---- the chunk ----
export const SIZE = 7, DEPTH = 4;
const ease = { out: (t) => 1 - (1 - t) ** 3, back: (t) => 1 + 2.6 * (t - 1) ** 3 + 1.6 * (t - 1) ** 2, clamp: (t) => Math.min(1, Math.max(0, t)) };
export { ease };
function natural(i, j, z) {
  if (z === DEPTH - 1) return 'grass';
  if (z === DEPTH - 2) return 'dirt';
  const r = hash(i, j, z + 5);
  if (z === 0) return r > 0.86 ? 'diamond_ore' : r > 0.72 ? 'redstone_ore' : 'deepslate';
  return r > 0.84 ? 'gold_ore' : r > 0.68 ? 'coal_ore' : 'stone';
}
const TREE = [];
for (let z = 0; z < 2; z++) TREE.push([2, 2, DEPTH + z, 'log']);
for (const z of [2, 3]) for (let i = 1; i < 4; i++) for (let j = 1; j < 4; j++) if (z === 2 || i === 2 || j === 2) TREE.push([i, j, DEPTH + z, 'leaves']);
TREE.push([2, 2, DEPTH + 4, 'leaves']);

/**
 * A small floating chunk. Votes run over it as a wave: every cube changes when the wave reaches it.
 * `build` is the time at which cubes start to fall in, or null for a chunk that is simply there.
 */
export class Chunk {
  waves = []; // { look, at, from: [i, j] }  look null = the natural landscape
  constructor({ build = null, tree = true } = {}) { this.build = build; this.first = null; this.tree = { up: tree, at: -Infinity }; }
  vote(look, at, from = [SIZE - 1, SIZE - 1]) {
    this.waves.push({ look, at, from });
    if (this.waves.length > 3) this.first = this.waves.shift().look;
    if (this.tree.up !== (look === null)) this.tree = { up: look === null, at };
  }
  /** The tree grows cube by cube, and shrinks when a vote covers it. */
  #treeScale(t, k) {
    const { up, at } = this.tree;
    if (at === -Infinity) return up ? 1 : 0;
    return up ? ease.back(ease.clamp((t - at - 260 - k * 14) / 240)) : 1 - ease.clamp((t - at) / 180);
  }
  busy(t) { return this.waves.some((w) => t < w.at + 1300); }
  draw(g, t, cx, cy, hw) { // cx, cy: middle of the top face
    const rise = hw * RISE;
    const put = (look, i, j, z, dy, scale, seed) => {
      const s = cube(look, hw, seed), w = hw * 2 + 2, h = hw + rise + 2;
      const x = cx + (i - j) * hw, y = cy + (i + j - SIZE) * hw / 2 + (DEPTH - 1 - z) * rise + dy;
      g.drawImage(s, x - 1 - hw + w * (1 - scale) / 2, y - 1 + h * (1 - scale) / 2, w * scale, h * scale);
    };
    const speed = 62; // ms per block the wave moves
    for (let z = 0; z < DEPTH; z++) for (let i = 0; i < SIZE; i++) for (let j = 0; j < SIZE; j++) {
      let dy = 0, scale = 1;
      if (this.build !== null) {
        const p = (t - this.build - z * 170 - (i + j) * 17 - hash(i, j, z) * 130) / 330;
        if (p <= 0) continue;
        if (p < 1) { dy = -(1 - ease.out(p)) * hw * 7; g.globalAlpha = Math.min(1, p * 2.5); }
      }
      let look = this.first;
      for (const w of this.waves) {
        const d = Math.abs(i - w.from[0]) + Math.abs(j - w.from[1]) + (DEPTH - 1 - z) * 0.9 + hash(i, j, z + 9) * 0.8, p = (t - w.at - d * speed) / 260;
        if (p > 0) look = w.look;
        if (p > 0 && p < 1 && z === DEPTH - 1) dy -= Math.sin(p * Math.PI) * hw * 0.55;
      }
      if (this.build === null && !this.busy(t) && z < DEPTH - 1 && i < SIZE - 1 && j < SIZE - 1) continue; // nobody can see it
      put(look ?? natural(i, j, z), i, j, z, dy, scale, Math.floor(hash(i, j, z + 2) * 4));
      g.globalAlpha = 1;
    }
    TREE.forEach(([i, j, z, look], k) => { const s = this.#treeScale(t, k); if (s > 0.02) put(look, i, j, z, 0, s, k % 3); });
  }
}
/** Room the chunk needs around the middle of its top face, in half widths. */
export const ROOM = { side: SIZE + 0.2, up: SIZE / 2 + 5 * RISE + 0.3, down: SIZE / 2 + DEPTH * RISE + 0.3 };

/** Keeps the chunk on the Play page up to date. It only draws while something moves, so it costs nothing while you stream. */
export function showChunk(canvas) {
  const chunk = new Chunk(); let frame = 0;
  const place = () => {
    const w = canvas.clientWidth, h = canvas.clientHeight, hw = Math.min(w / 2 / ROOM.side, h / (ROOM.up + ROOM.down));
    return { hw, x: w / 2, y: (h - (ROOM.up + ROOM.down) * hw) / 2 + ROOM.up * hw };
  };
  const draw = () => {
    frame = 0;
    const w = canvas.clientWidth, h = canvas.clientHeight, dpr = window.devicePixelRatio || 1, now = performance.now();
    if (!w || !h) return;
    if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) { canvas.width = Math.round(w * dpr); canvas.height = Math.round(h * dpr); }
    const g = canvas.getContext('2d'), p = place();
    g.setTransform(dpr, 0, 0, dpr, 0, 0); g.clearRect(0, 0, w, h);
    chunk.draw(g, now, p.x, p.y, p.hw);
    if (chunk.busy(now)) again();
  };
  const again = () => { frame ||= requestAnimationFrame(draw); };
  new ResizeObserver(again).observe(canvas);
  again();
  return { place, vote(look) { chunk.vote(look, performance.now() - (matchMedia('(prefers-reduced-motion: reduce)').matches ? 5000 : 0)); again(); } };
}
