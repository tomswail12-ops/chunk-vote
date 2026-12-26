import { normalise } from '../core/defaults.js';
import { cubePicture, lookFor, showChunk } from './blocks.js';
import { icon } from './icons.js';
import { setupUpdates } from './update.js';
const $ = (s, el = document) => el.querySelector(s);
/** Tiny element builder. Text always goes in as text, because names come from strangers on TikTok. */
const h = (tag, props = {}, ...kids) => {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) if (k === 'class') el.className = v; else if (k.startsWith('on')) el.addEventListener(k.slice(2), v); else if (k.includes('-')) el.setAttribute(k, v); else el[k] = v;
  el.append(...kids.filter((x) => x != null));
  return el;
};
const homeChunk = showChunk($('#chunk'));
for (const b of document.querySelectorAll('nav button')) b.replaceChildren(icon(b.dataset.page), h('span', {}, b.textContent));

const { settings, actions, mobs, ...boot } = await chaos.init();
let catalog = boot.gifts, sounds = boot.sounds, timer;
const saveNow = async () => { clearTimeout(timer); const r = await chaos.save(settings); if (r?.error) toast(`Your settings could not be saved: ${r.error}`); };
const save = () => { clearTimeout(timer); timer = setTimeout(saveNow, 150); };
const fill = (range) => range.style.setProperty('--fill', `${(range.value - range.min) / (range.max - range.min) * 100}%`); // the coloured part of a slider
addEventListener('input', (e) => { if (e.target.type === 'range') fill(e.target); });
let toastTimer;
/** A short message at the bottom, if wanted with one button. */
function toast(text, label, fn) {
  const t = $('#toast'), hide = () => t.classList.remove('on');
  t.replaceChildren(h('span', {}, text), ...(label ? [h('button', { onclick: () => { hide(); fn(); } }, label)] : []));
  t.classList.add('on');
  clearTimeout(toastTimer); toastTimer = setTimeout(hide, 6000);
}
const byId = Object.fromEntries(actions.map((a) => [a.id, a]));
const defaults = (id) => Object.fromEntries(byId[id].params.map((p) => [p.key, p.def]));
const title = (s) => s.replace(/_/g, ' ').replace(/^./, (c) => c.toUpperCase());

for (const b of document.querySelectorAll('nav button')) b.onclick = () => {
  if (b.dataset.page === 'gifts' && !galleryDrawn) drawGallery();
  document.querySelectorAll('nav button, section').forEach((e) => { e.classList.remove('on'); e.removeAttribute('aria-current'); });
  b.classList.add('on'); b.setAttribute('aria-current', 'page'); $('#' + b.dataset.page).classList.add('on');
  $('main').scrollTo(0, 0);
};

// ---- shared form pieces ----
function actionSelect(item, redraw, skip) {
  const groups = Object.groupBy(actions.filter((a) => a.id !== skip), (a) => a.group);
  const sel = h('select', { 'aria-label': 'Action', onchange: () => { item.action = sel.value; item.params = defaults(sel.value); if ('good' in item) { item.good = byId[sel.value].group === 'Rewards'; item.label = byId[sel.value].label; } save(); redraw(); } },
    ...Object.entries(groups).map(([label, list]) => { const g = h('optgroup', { label }); g.append(...list.map((a) => h('option', { value: a.id }, a.label))); return g; }));
  sel.value = item.action;
  return sel;
}
function paramFields(item) {
  return byId[item.action].params.map((p) => {
    let input;
    const set = (v) => { item.params[p.key] = v; save(); };
    if (p.type === 'mob') { input = h('select', { onchange: () => set(input.value) }, ...mobs.map((m) => h('option', { value: m }, title(m)))); input.value = item.params[p.key]; }
    else if (p.type === 'bool') input = h('input', { type: 'checkbox', checked: item.params[p.key], onchange: () => set(input.checked) });
    else if (p.slider) {
      const out = h('output', {}, `${item.params[p.key]} ${p.unit}`);
      input = h('input', { type: 'range', min: p.min, max: p.max, value: item.params[p.key], oninput: () => { out.value = `${input.value} ${p.unit}`; set(+input.value); } });
      fill(input);
      return h('label', {}, p.label, input, out);
    }
    else if (p.type === 'number') input = h('input', { type: 'number', min: p.min, max: p.max, value: item.params[p.key], onchange: () => { input.value = Math.min(p.max, Math.max(p.min, Math.round(+input.value) || p.min)); set(+input.value); } });
    else input = h('input', { type: 'text', value: item.params[p.key], onchange: () => set(input.value.trim()) });
    return h('label', {}, ...(p.type === 'bool' ? [input, p.label] : [p.label, input]));
  });
}
function onSwitch(item, row) {
  const i = h('input', { type: 'checkbox', checked: item.on, 'aria-label': 'On', onchange: () => { item.on = i.checked; row().classList.toggle('off', !item.on); save(); if ('chance' in item) balance(); } });
  return h('label', { class: 'switch' }, i, h('b'));
}
async function test(btn, action, params, sound) {
  const old = [...btn.childNodes], ok = await chaos.test(action, params, sound);
  btn.classList.toggle('sent', ok === true); btn.textContent = ok === true ? 'Sent' : ok === 'world' ? 'Open a world' : 'Game not running';
  btn.disabled = true;
  setTimeout(() => { btn.replaceChildren(...old); btn.classList.remove('sent'); btn.disabled = false; }, 1200);
}
/** The picture of an action, on a tile in the colour of its kind. */
const KIND = { 'Big ones': 'big', Punishments: 'bad', Rewards: 'good' };
const badge = (id) => h('span', { class: `badge ${KIND[byId[id].group]}` }, icon(id));
const testButton = (item) => { const b = h('button', { onclick: () => test(b, item.action, item.params, item.sound) }, 'Test'); return b; };

// ---- gifts ----
const iconOf = (name, coins) => (catalog.gifts.find((g) => g.name === name && g.coins === coins) ?? catalog.gifts.find((g) => g.name === name))?.icon ?? '';
const picture = (src) => { const i = h('img', { loading: 'lazy', alt: '', onerror: () => i.replaceWith(icon('gifts')) }); i.src = src; return i; };
const removeButton = (list, item, redraw) => h('button', { class: 'x', title: 'Remove', 'aria-label': 'Remove', onclick: () => {
  const at = list.indexOf(item); list.splice(at, 1); save(); redraw();
  toast(`Removed ${item.gift ?? item.label ?? item.word}`, 'Undo', () => { list.splice(Math.min(at, list.length), 0, item); save(); redraw(); });
} }, icon('trash'));
function drawTriggers() {
  const used = new Set(settings.triggers.map((t) => `${t.gift}|${t.coins}`));
  for (const b of document.querySelectorAll('#gallery [data-gift]')) b.classList.toggle('used', used.has(b.dataset.gift));
  $('#triggers').replaceChildren(...settings.triggers.map((t) => {
    const row = h('div', { class: 'item' + (t.on ? '' : ' off') },
      h('div', { class: 'top' }, onSwitch(t, () => row), picture(iconOf(t.gift, t.coins)),
        h('div', { class: 'name' }, t.gift, h('span', {}, `${t.coins.toLocaleString()} ${t.coins === 1 ? 'coin' : 'coins'}`)), h('div', { class: 'does' }, badge(t.action), actionSelect(t, drawTriggers)),
        h('div', { class: 'end' }, testButton(t), removeButton(settings.triggers, t, drawTriggers))),
      h('div', { class: 'params' }, ...paramFields(t), h('label', {}, 'Sound', soundSelect(t.sound ?? '', (v) => { t.sound = v; save(); }, [['', 'From Sounds page'], ['none', 'No sound']]))));
    return row;
  }));
  if (!settings.triggers.length) $('#triggers').append(h('div', { class: 'none' }, icon('gifts'), h('b', {}, 'No gifts yet'), h('p', {}, 'Click a gift in the list on the right to add it.')));
}
let galleryDrawn = false;
function drawGallery() {
  galleryDrawn = true;
  const q = $('#search').value.trim().toLowerCase(), [lo, hi] = $('#price').value.split('-').map(Number);
  const list = catalog.gifts.filter((g) => g.coins >= lo && g.coins <= hi && g.name.toLowerCase().includes(q)).sort((a, b) => a.coins - b.coins || a.name.localeCompare(b.name));
  const used = new Set(settings.triggers.map((t) => `${t.gift}|${t.coins}`));
  $('#gallery').replaceChildren(...list.map((g) => {
    const b = h('button', { class: used.has(`${g.name}|${g.coins}`) ? 'used' : '', 'data-gift': `${g.name}|${g.coins}`, title: `Add ${g.name}`, onclick: () => {
      settings.triggers.unshift({ gift: g.name, coins: g.coins, action: 'mob', params: defaults('mob'), on: true });
      save(); drawTriggers(); $('#triggers .item').classList.add('new'); $('main').scrollTo({ top: 0, behavior: 'smooth' });
    } }, picture(g.icon ?? ''), g.name, h('span', {}, g.coins.toLocaleString()));
    return b;
  }));
  if (!list.length) $('#gallery').append(h('div', { class: 'none' }, icon('search'), h('b', {}, 'No gift matches'), h('p', {}, 'Try a shorter name or another price.')));
  $('#gallery').scrollTo(0, 0);
  $('#giftcount').textContent = `${list.length} of ${catalog.gifts.length}`;
  $('#source').textContent = `From liveflyer.app, updated ${catalog.fetched}. US prices.`;
}
$('#search').oninput = $('#price').onchange = drawGallery;
$('#refresh').onclick = async (e) => {
  const b = e.target; b.disabled = true; b.textContent = 'Updating';
  const r = await chaos.refreshGifts();
  b.disabled = false; b.textContent = 'Update list';
  if (r.gifts) { catalog = r; drawGallery(); drawTriggers(); } else $('#source').textContent = `Could not update: ${r.error}`;
};

// ---- wheel ----
const chanceInputs = new Map();
/** The chances you typed stay; the rest share what is left. */
function balance() {
  normalise(settings.wheel, true);
  for (const [s, input] of chanceInputs) input.value = s.chance;
  save(); drawTotal();
}
function drawTotal() {
  const on = settings.wheel.filter((s) => s.on), sum = Math.round(on.reduce((t, s) => t + s.chance, 0) * 10) / 10, right = sum === 100;
  drawDisc(); $('#segcount').textContent = `${on.length} of ${settings.wheel.length} results switched on`;
  $('#total').textContent = !on.length ? 'Everything is switched off. Switch on at least one result.' : right ? 'The chances add up to 100%.' : `The chances add up to ${sum}%, not 100%. Lower or raise one, or press Make it 100%.`;
  $('#total').className = right ? 'fine' : 'warn';
  $('#fix').hidden = right || !on.length;
}
$('#fix').onclick = () => { normalise(settings.wheel); save(); drawWheel(); };
$('#equal').onclick = () => { settings.wheel.forEach((s) => { s.chance = 1; delete s.fixed; }); normalise(settings.wheel); save(); drawWheel(); };
function drawWheel() {
  chanceInputs.clear(); rowOf.clear();
  drawTotal();
  $('#segments').replaceChildren(...settings.wheel.map((s) => {
    const label = h('input', { class: 'label', type: 'text', maxLength: 24, value: s.label, 'aria-label': 'Name on the wheel', onchange: () => { s.label = label.value; save(); drawDisc(); } });
    const chance = h('input', { type: 'number', min: 0, max: 100, step: 0.1, value: s.chance, 'aria-label': 'Chance in percent', onchange: () => { s.chance = Math.min(100, Math.max(0, Math.round(chance.value * 10) / 10 || 0)); s.fixed = true; balance(); } });
    chanceInputs.set(s, chance);
    const good = h('select', { 'aria-label': 'Kind', onchange: () => { s.good = good.value === 'good'; save(); drawDisc(); } }, h('option', { value: 'good' }, 'Good'), h('option', { value: 'bad' }, 'Bad'));
    good.value = s.good ? 'good' : 'bad';
    const row = h('div', { class: 'item' + (s.on ? '' : ' off') },
      h('div', { class: 'top' }, onSwitch(s, () => row), badge(s.action), label, h('label', { class: 'chance' }, chance, '%'), h('div', { class: 'end' }, testButton(s), removeButton(settings.wheel, s, () => { drawWheel(); balance(); }))),
      h('div', { class: 'params' }, actionSelect(s, drawWheel, 'wheel'), good, ...paramFields(s)));
    rowOf.set(s, row);
    return row;
  }));
}
$('#addseg').onclick = () => { settings.wheel.push({ label: 'Diamond rain', action: 'diamond_rain', params: defaults('diamond_rain'), good: true, chance: 100 / (settings.wheel.length || 1), on: true }); normalise(settings.wheel, true); save(); drawWheel(); $('#segments').lastChild.scrollIntoView({ block: 'center' }); };
// The picture of the wheel. It is drawn pixel by pixel on a small canvas, so it stays blocky.
const rowOf = new Map(), GOOD = ['#58b83a', '#7ed04f', '#3f9a5a'], BAD = ['#e2533c', '#f28324', '#b9364a'];
let angle = 0, picked = null, spinning = 0;
function drawDisc() {
  const c = $('#disc'), n = c.width, g = c.getContext('2d'), img = g.createImageData(n, n), px = new Uint32Array(img.data.buffer);
  const on = settings.wheel.filter((s) => s.on && s.chance > 0), sum = on.reduce((t, s) => t + s.chance, 0);
  const abgr = (hex, k = 1) => { const [r, gr, b] = [1, 3, 5].map((i) => Math.round(parseInt(hex.slice(i, i + 2), 16) * k)); return (255 << 24 | b << 16 | gr << 8 | r) >>> 0; };
  let at = 0, good = 0, bad = 0;
  const parts = on.map((s, i) => { const list = s.good ? GOOD : BAD, col = list[(s.good ? good++ : bad++) % 3]; at += s.chance / sum; return { end: at, col: abgr(col), rim: abgr(col, 0.72), hot: s === picked, s }; });
  const cream = abgr('#f6efdc'), dark = abgr('#141930'), grey = abgr('#3a4568'), R = n / 2;
  for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) {
    const dx = x + 0.5 - R, dy = y + 0.5 - R, d = Math.hypot(dx, dy); if (d > R - 1) continue;
    let col = grey;
    if (d > R - 4) col = cream; else if (d < 9) col = d < 6 ? cream : dark;
    else if (parts.length) {
      const a = ((Math.atan2(dx, -dy) / (2 * Math.PI) - angle) % 1 + 1) % 1, p = parts.find((q) => a < q.end) ?? parts.at(-1);
      const edge = parts.length > 1 && Math.min(p.end - a, 1) * 2 * Math.PI * d < 0.9;
      col = p.hot && d > R - 15 ? cream : edge ? dark : d > R - 10 ? p.rim : p.col;
    }
    px[y * n + x] = col;
  }
  g.putImageData(img, 0, 0);
  return parts;
}
function pick(s, prefix = '') {
  picked = s; drawDisc();
  $('#disclabel').replaceChildren(...(s ? [badge(s.action), h('span', {}, prefix, h('b', {}, s.label), ` ${s.chance}%`)] : ['Click a part of the wheel to see it']));
}
$('#disc').onclick = (e) => {
  if (spinning) return;
  const r = e.target.getBoundingClientRect(), dx = e.clientX - r.left - r.width / 2, dy = e.clientY - r.top - r.height / 2; if (Math.hypot(dx, dy) > r.width / 2) return;
  const a = ((Math.atan2(dx, -dy) / (2 * Math.PI) - angle) % 1 + 1) % 1, hit = drawDisc().find((p) => a < p.end)?.s; if (!hit) return;
  pick(hit);
  const row = rowOf.get(hit); row.scrollIntoView({ block: 'center', behavior: 'smooth' }); row.classList.remove('new'); void row.offsetWidth; row.classList.add('new');
};
$('#practice').onclick = () => {
  const parts = drawDisc(); if (spinning || !parts.length) return;
  const roll = Math.random(), i = Math.max(0, parts.findIndex((p) => roll < p.end)), hit = parts[i].s, begin = parts[i - 1]?.end ?? 0;
  const from = angle % 1, stop = 5 - (begin + (parts[i].end - begin) * (0.2 + Math.random() * 0.6)), t0 = performance.now(), time = matchMedia('(prefers-reduced-motion: reduce)').matches ? 1 : 3200;
  $('#practice').disabled = true; picked = null; $('#disclabel').textContent = 'Spinning';
  const step = (now) => {
    const p = Math.min(1, Math.max(0, (now - t0) / time)); angle = from + (stop - from) * (1 - (1 - p) ** 4);
    if (p < 1) { drawDisc(); spinning = requestAnimationFrame(step); } else { spinning = 0; $('#practice').disabled = false; pick(hit, 'It lands on '); }
  };
  spinning = requestAnimationFrame(step);
};
$('#spin').onclick = (e) => test(e.currentTarget, 'wheel', {});

// ---- chat words ----
function drawWords() {
  const list = settings.chatItems.list;
  $('#words').replaceChildren(...list.map((w) => {
    const text = (key, label) => { const i = h('input', { type: 'text', value: w[key], 'aria-label': label, onchange: () => { w[key] = i.value = i.value.trim().toLowerCase(); save(); } }); return i; };
    const amount = h('input', { type: 'number', min: 1, max: 64, value: w.amount, 'aria-label': 'How many', onchange: () => { w.amount = amount.value = Math.min(64, Math.max(1, Math.round(+amount.value) || 1)); save(); } });
    return h('div', { class: 'row' }, text('word', 'Word'), h('span', {}, 'gives'), amount, text('item', 'Minecraft item'), removeButton(list, w, drawWords));
  }));
  if (!list.length) $('#words').append(h('p', { class: 'hint' }, 'No words yet.'));
}
$('#addword').onclick = () => { settings.chatItems.list.push({ word: 'steak', item: 'cooked_beef', amount: 1 }); save(); drawWords(); };

// ---- sounds ----
const urls = new Map(), playing = new Set();
async function playSound(id) {
  if (!id || id === 'none' || !sounds.some((s) => s.id === id)) return;
  if (!urls.has(id)) {
    const bytes = await chaos.readSound(id);
    if (bytes.error) return;
    urls.set(id, URL.createObjectURL(new Blob([bytes])));
  }
  if (playing.size >= 8) { const first = playing.values().next().value; first.pause(); playing.delete(first); }
  const a = new Audio(urls.get(id)), done = () => playing.delete(a);
  a.volume = (settings.sounds.volume / 100) ** 2; // squared, so the slider feels even to the ear
  a.onended = a.onerror = done;
  playing.add(a);
  await a.play().catch(done);
}
const ADD = '+', SOUND_TYPES = $('#soundfile').accept;
let picker; // kept here, or the browser may throw it away while the window to choose a file is open
/** Lets the user choose a file right where the sound is needed. */
function pickSound(then) {
  picker = h('input', { type: 'file', accept: SOUND_TYPES, onchange: async () => { const [id] = await addSounds([...picker.files], true); if (id) then(id); else toast($('#soundmsg').textContent); } });
  picker.click();
}
const playable = (url) => new Promise((ok) => { const a = new Audio(); a.onloadedmetadata = () => ok(a.duration > 0); a.onerror = () => ok(false); setTimeout(ok, 5000, true); a.src = url; });
function soundSelect(value, set, first) {
  let now;
  const group = (label, list) => { const g = h('optgroup', { label }); g.append(...list.map((s) => h('option', { value: s.id }, s.name))); return list.length ? g : null; };
  const sel = h('select', { 'aria-label': 'Sound', onchange: () => {
    if (sel.value === ADD) { sel.value = now; return pickSound((id) => { set(id); newSounds({}); playSound(id); }); }
    set(now = sel.value); playSound(now);
  } }, h('option', { value: ADD }, '+ Add my own sound'), ...first.map(([v, t]) => h('option', { value: v }, t)), group('Your sounds', sounds.filter((s) => s.own)), group('Included', sounds.filter((s) => !s.own)));
  sel.value = value;
  if (sel.selectedIndex < 0) sel.selectedIndex = 1; // the file was removed
  now = sel.value;
  return sel;
}
function drawSounds() {
  $('#library').replaceChildren(...sounds.map((s) => h('div', {}, h('span', {}, s.name), h('button', { class: 'mini', 'aria-label': `Play ${s.name}`, title: 'Play', onclick: () => playSound(s.id) }, icon('play')),
    s.own ? h('button', { class: 'x', title: 'Remove', 'aria-label': `Remove ${s.name}`, onclick: async () => { const r = await chaos.removeSound(s.id); URL.revokeObjectURL(urls.get(s.id)); urls.delete(s.id); newSounds(r); } }, icon('trash')) : null)));
  const map = settings.sounds.actions;
  const rows = (list) => list.map((a) => h('div', {}, h('label', {}, h('span', {}, a.label), soundSelect(map[a.id] || 'none', (v) => { map[a.id] = v; save(); }, [['none', 'No sound']])),
    h('button', { class: 'mini', title: 'Play', 'aria-label': `Play the sound for ${a.label}`, onclick: () => playSound(map[a.id]) }, icon('play'))));
  const groups = { ...Object.groupBy(actions, (a) => a.group), 'Other moments': boot.extraSounds };
  $('#soundmap').replaceChildren(...Object.entries(groups).flatMap(([label, list]) => [h('h4', {}, label), ...rows(list)]));
}
function newSounds(r) { if (r.sounds) sounds = r.sounds; $('#soundmsg').textContent = r.error ?? ''; drawSounds(); drawTriggers(); }
async function addSounds(list, quiet) {
  const errors = [], ids = [];
  for (const f of list) {
    try {
      let r = await chaos.addSound(f.name, f.size > 50 * 1024 * 1024 ? { byteLength: f.size } : new Uint8Array(await f.arrayBuffer()));
      if (r.error) { errors.push(r.error); continue; }
      URL.revokeObjectURL(urls.get(r.id)); urls.delete(r.id);
      const url = URL.createObjectURL(f), good = await playable(url); URL.revokeObjectURL(url);
      if (good) ids.push(r.id); else { errors.push(`${f.name} has no sound that can be played. Try an mp3.`); r = await chaos.removeSound(r.id); }
      sounds = r.sounds;
    } catch (e) { errors.push(`${f.name} could not be read: ${e.message}`); }
  }
  newSounds({ error: errors.join(' ') });
  if (ids.length && !quiet) toast(`Added ${ids.length === 1 ? sounds.find((s) => s.id === ids[0]).name : `${ids.length} sounds`}. Now choose when to play it: under "Which sound plays when", or at a gift.`);
  return ids;
}
$('#soundfile').onchange = async (e) => { await addSounds([...e.target.files]); e.target.value = ''; };
const page = $('#sounds');
addEventListener('dragover', (e) => { e.preventDefault(); page.classList.add('drop'); });
addEventListener('dragleave', (e) => { if (!e.relatedTarget) page.classList.remove('drop'); });
addEventListener('drop', (e) => { e.preventDefault(); page.classList.remove('drop'); if (page.classList.contains('on')) addSounds([...e.dataTransfer.files]); });
const vol = $('#volume'), showVol = () => { vol.nextElementSibling.value = `${vol.value}%`; };
vol.value = settings.sounds.volume; showVol(); fill(vol);
vol.oninput = () => { settings.sounds.volume = +vol.value; showVol(); for (const a of playing) a.volume = (vol.value / 100) ** 2; save(); };
vol.onchange = () => { if (!playing.size) playSound('coin'); };

// ---- voice ----
// Brian comes from StreamElements. The others are the voices of Windows itself, and step in whenever Brian cannot.
const voices = () => speechSynthesis.getVoices().filter((v) => v.localService);
const spare = () => { const l = voices(); return l.find((v) => /George|Ryan/.test(v.name)) ?? l.find((v) => /David|Guy|Mark/.test(v.name)) ?? l.find((v) => v.lang.startsWith('en')) ?? l[0]; };
const wantsBrian = () => !voices().some((v) => v.name === settings.sounds.voiceName);
let speaking, turn = 0;
function windowsVoice(text) {
  if (speechSynthesis.pending) speechSynthesis.cancel(); // never lag behind the game
  const u = new SpeechSynthesisUtterance(text), v = voices().find((x) => x.name === settings.sounds.voiceName) ?? spare();
  if (v) { u.voice = v; u.lang = v.lang; }
  u.volume = settings.sounds.volume / 100;
  speechSynthesis.speak(u);
}
async function say(text) {
  if (!wantsBrian() || !settings.sounds.brianKey) return windowsVoice(text);
  const mine = ++turn, bytes = await chaos.speak(text);
  if (mine !== turn) return; // a newer block came in meanwhile
  voiceNote(bytes.error);
  if (bytes.error) return windowsVoice(text);
  speaking?.pause();
  const url = URL.createObjectURL(new Blob([bytes])), a = speaking = new Audio(url);
  a.volume = settings.sounds.volume / 100;
  a.onended = a.onerror = () => URL.revokeObjectURL(url);
  a.play().catch(() => windowsVoice(text));
}
function voiceNote(error) {
  $('#voicemsg').textContent = error || (wantsBrian() && !settings.sounds.brianKey ? 'Brian needs a key (see below). Until then a Windows voice speaks.' : '');
}
function drawVoices() {
  const sel = $('#voice');
  sel.replaceChildren(h('option', { value: '' }, 'Brian (streamer voice)'), ...voices().map((v) => h('option', { value: v.name }, v.name.replace(/^Microsoft /, ''))));
  sel.value = wantsBrian() ? '' : settings.sounds.voiceName;
  voiceNote();
}
$('#voice').onchange = (e) => { settings.sounds.voiceName = e.target.value; save(); voiceNote(); say('Diamond Block'); };
$('#voicetest').onclick = () => say('Diamond Block');
$('#briankey').value = settings.sounds.brianKey;
$('#briankey').onchange = async (e) => { settings.sounds.brianKey = e.target.value = await chaos.setVoiceKey(e.target.value); save(); voiceNote(); if (e.target.value) say('Diamond Block'); };
speechSynthesis.onvoiceschanged = drawVoices;

// ---- screen layout ----
// Sizes are in Minecraft's own units: a full HD screen is 480 x 270 of them at the usual GUI size.
const BOXES = [
  { id: 'stronghold', label: 'Stronghold', w: 98, h: 30, size: 11, text: '➤  822 m' }, { id: 'timer', label: 'Next chunk', w: 100, h: 23, size: 8, text: 'Diamond Block in 42s' },
  { id: 'feed', label: 'Gifts sent', w: 300, h: 56, size: 9, text: 'mia (Rose): 1x Zombie' },
];
const STAGE = { w: 480, h: 270 };
/** The little landscape behind the boxes, on a small canvas so that it looks blocky. */
function drawScenery() {
  const c = $('#scenery'), g = c.getContext('2d'); c.width = 192; c.height = 108;
  const box = (col, x, y, w, k) => { g.fillStyle = col; g.fillRect(x, y, w, k); };
  box('#7fb2ea', 0, 0, 192, 108); box('#94c1f0', 0, 34, 192, 40); box('#abd0f4', 0, 48, 192, 30);
  box('#fff3b0', 150, 10, 12, 12);
  for (const [x, y, w] of [[14, 14, 30], [22, 10, 14], [84, 22, 34], [94, 18, 12], [160, 32, 26]]) box('#e9f3fd', x, y, w, 4);
  for (let x = 0; x < 192; x += 4) { const y = 56 + Math.round((Math.sin(x / 21) * 7 + Math.sin(x / 9 + 2) * 3) / 4) * 4; box('#6b9a84', x, y, 4, 60); }
  for (let x = 0; x < 192; x += 6) {
    const y = 72 + Math.round((Math.sin(x / 30 + 1) * 8) / 6) * 6;
    for (let k = y; k < 108; k += 6) box((x / 6 + k / 6) % 2 ? '#8a5e3c' : '#805637', x, k, 6, 6);
    box('#74c043', x, y, 6, 4); box(x % 12 ? '#64ad38' : '#74c043', x, y + 4, 3, 2);
    if (x === 24 || x === 150) { box('#6b4a2c', x + 1, y - 14, 4, 14); box('#4d9a35', x - 6, y - 26, 18, 12); box('#5caf41', x - 3, y - 31, 12, 5); }
  }
}
function drawLayout() {
  const stage = $('#stage'); stage.querySelectorAll('button').forEach((b) => b.remove());
  $('#boxes').replaceChildren(...BOXES.map((b) => {
    const pos = settings.hud.pos[b.id];
    const el = h('button', { 'aria-label': `${b.label} box, use the arrow keys to move it` }, b.text);
    const place = () => {
      const k = pos.size / 100, half = { x: b.w * k / 2 / STAGE.w * 100, y: b.h * k / 2 / STAGE.h * 100 };
      for (const a of ['x', 'y']) pos[a] = Math.round(Math.min(100 - half[a], Math.max(half[a], pos[a])));
      Object.assign(el.style, { left: `${pos.x - half.x}%`, top: `${pos.y - half.y}%`, width: `${half.x * 2}%`, height: `${half.y * 2}%`, fontSize: `${b.size * k / STAGE.w * 100}cqw` });
      el.classList.toggle('hide', !settings.hud[b.id]);
    };
    el.onpointerdown = (e) => {
      const r = stage.getBoundingClientRect(), dx = pos.x - (e.clientX - r.left) / r.width * 100, dy = pos.y - (e.clientY - r.top) / r.height * 100;
      el.setPointerCapture(e.pointerId);
      el.onpointermove = (m) => {
        pos.x = (m.clientX - r.left) / r.width * 100 + dx; pos.y = (m.clientY - r.top) / r.height * 100 + dy;
        if (Math.abs(pos.x - 50) < 1.5) pos.x = 50; // snaps to the middle
        place(); save();
      };
      el.onpointerup = el.onpointercancel = () => { el.onpointermove = null; };
    };
    el.onkeydown = (e) => {
      const d = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key];
      if (d) { e.preventDefault(); pos.x += d[0]; pos.y += d[1]; place(); save(); }
    };
    stage.append(el); place();
    const show = h('input', { type: 'checkbox', checked: settings.hud[b.id], onchange: () => { settings.hud[b.id] = show.checked; place(); save(); } });
    const out = h('output', {}, `${pos.size}%`), size = h('input', { type: 'range', min: 50, max: 200, step: 5, value: pos.size, oninput: () => { pos.size = +size.value; out.value = `${pos.size}%`; place(); save(); } });
    fill(size);
    return h('div', { class: 'row' }, h('label', { class: 'switch' }, show, h('b'), b.label), h('label', {}, 'Size', size, out));
  }));
}
$('#resetlayout').onclick = () => { settings.hud.pos = structuredClone(boot.defaultPos); save(); drawLayout(); };

// ---- simple settings ----
for (const el of document.querySelectorAll('[data-bind]')) {
  const path = el.dataset.bind.split('.'), key = path.pop(), obj = path.reduce((o, k) => o[k], settings), list = Array.isArray(obj[key]);
  if (el.type === 'checkbox') el.checked = obj[key]; else el.value = list ? obj[key].join(', ') : obj[key];
  el.addEventListener('change', () => {
    if (el.type === 'number') el.value = Math.min(+el.max, Math.max(+el.min, Math.round(+el.value) || +el.min));
    obj[key] = el.type === 'checkbox' ? el.checked : el.type === 'number' ? +el.value : list ? el.value.toLowerCase().split(/[,\n]/).map((s) => s.trim()).filter(Boolean) : el.value.trim();
    save();
  });
}
// ---- game mode ----
let likes = boot.likes;
function showMode() {
  const on = settings.mode === 'likes', { need, mob } = settings.likes;
  for (const b of document.querySelectorAll('#modes button')) b.setAttribute('aria-pressed', b.dataset.mode === settings.mode);
  $('#likes').hidden = $('#chunkoff').hidden = !on;
  $('.meter i').style.width = `${Math.min(100, likes / need * 100)}%`;
  $('.meter span').textContent = `${likes} of ${need} likes for the next ${title(mob)}`;
}
for (const b of document.querySelectorAll('#modes button')) b.onclick = () => { settings.mode = b.dataset.mode; save(); showMode(); told = ''; showSteps(); };
$('#likemob').append(...mobs.map((m) => h('option', { value: m }, title(m)))); $('#likemob').value = settings.likes.mob;
$('#likemob').onchange = (e) => { settings.likes.mob = e.target.value; save(); showMode(); };
$('#likes').addEventListener('change', showMode);
for (const b of document.querySelectorAll('[data-likes]')) b.onclick = async () => { await saveNow(); if (await chaos.fakeLikes(+b.dataset.likes) !== true) toast(settings.active ? 'Open a singleplayer world first.' : 'Switch on "Gifts and chat active" first.'); };
$('#active').checked = settings.active;
$('#active').onchange = (e) => { settings.active = e.target.checked; save(); };
$('#folder').onclick = () => chaos.openFolder();
$('#chattest').onsubmit = (e) => { e.preventDefault(); const i = $('input', e.target); if (i.value) chaos.fakeChat(i.value); i.value = ''; };

// ---- play page ----
$('#playbtn').onclick = async (e) => {
  const b = e.currentTarget, m = $('#playmsg'), label = b.textContent; b.disabled = true; b.textContent = 'Getting ready'; m.className = '';
  await saveNow();
  const r = await chaos.play();
  b.disabled = false; b.textContent = label;
  if (!r.ok) { m.textContent = r.error; m.className = 'err'; }
};
$('#username').value = settings.username;
$('#connect').onsubmit = async (e) => {
  e.preventDefault();
  if (phase === 'on' || phase === 'connecting') return chaos.disconnect();
  settings.username = $('#username').value.trim();
  await chaos.save(settings);
  chaos.connect();
};
for (const id of ['nuke', 'blackhole', 'wheel', 'mob', 'end', 'jail', 'flashbang', 'godkit', 'clear_inventory', 'air_chunk']) {
  // Uses your own settings for the action, for example the nuke size, if a gift has it.
  const b = h('button', { class: KIND[byId[id].group], onclick: () => { const t = settings.triggers.find((x) => x.action === id); test(b, id, t?.params ?? defaults(id), t?.sound); } }, icon(id), h('span', {}, byId[id].label));
  $('#quick').append(b);
}
// The three things that have to be right before gifts can do something.
let phase = 'off', game = boot.game, told = '';
const playText = $('#playmsg').textContent;
function showSteps() {
  const set = (id, state, text) => { const li = $(`#steps [data-step=${id}]`); li.className = state; $('i', li).replaceChildren(...(state === 'ok' ? [icon('check')] : state === 'bad' ? [icon('warn')] : [])); $('span span', li).textContent = text; };
  const on = phase === 'on', world = game.inWorld && !game.multiplayer;
  set('tiktok', { on: 'ok', connecting: 'busy', error: 'bad' }[phase] ?? '', { on: 'Connected', connecting: 'Connecting', error: 'Needs a look' }[phase] ?? 'Not connected');
  set('game', game.connected ? 'ok' : '', game.connected ? 'Running' : 'Not running');
  set('world', world ? 'ok' : game.connected ? 'busy' : '', game.multiplayer ? 'Singleplayer only' : game.inWorld ? (game.paused ? 'Game paused' : 'You are in') : game.connected ? 'Open one now' : 'Not open');
  $('#headline').textContent = on && world ? 'You are live. Good luck!' : game.connected && !game.inWorld ? 'Now open a world' : world ? 'Minecraft is ready. Connect TikTok' : on ? 'TikTok is on. Now hit play' : 'Go live, then hit play';
  // While Minecraft runs, the line below says what is going on now instead of what the button does.
  const m = $('#playmsg'), now = !game.connected ? '' : world ? (on ? settings.mode === 'likes' ? 'Viewers can like and send gifts now.' : 'Viewers can vote for blocks and send gifts now.' : 'Fill in your TikTok name below and press Connect.') : 'Open or make a singleplayer world. Gifts that arrive before that wait for you.';
  if (now !== told) { m.className = ''; m.textContent = now || playText; told = now; }
  $('#playbtn').classList.toggle('quiet', !!game.connected);
  updates.refresh();
}
const updates = setupUpdates({ h, icon, saveNow, isLive: () => phase === 'on' || !!game?.connected });
function showTikTok(s) {
  phase = s.phase;
  const st = $('#st-tiktok'), busy = phase === 'connecting';
  st.className = { on: 'ok', connecting: 'busy', error: 'bad' }[phase] ?? '';
  $('span', st).textContent = { on: 'TikTok connected', connecting: 'Connecting', error: 'TikTok problem' }[phase] ?? 'TikTok off';
  $('#connectbtn').textContent = phase === 'on' ? 'Disconnect' : busy ? 'Cancel' : 'Connect';
  $('#ttmsg').textContent = s.message || 'Start your LIVE first. No password is needed.';
  $('#ttmsg').classList.toggle('err', phase === 'error');
  $('#connectbtn').classList.toggle('main', phase !== 'on' && !busy);
  showSteps();
}
function showGame(s) {
  if (game.connected && !s.connected && changed) { homeChunk.vote(null); changed = false; }
  game = s; showSteps();
  const st = $('#st-game');
  st.className = s.inWorld ? 'ok' : s.connected ? 'busy' : '';
  $('span', st).textContent = !s.connected ? 'Game not running' : s.multiplayer ? 'Singleplayer only' : !s.inWorld ? 'Open a world' : s.paused ? 'Game paused' : 'In your world';
}
let changed = false; // the chunk on this page shows the last block that won
function feed(kind, ...kids) {
  const ul = $('#feed'); $('.empty', ul)?.remove();
  ul.prepend(h('li', { class: kind }, ...kids));
  while (ul.children.length > 80) ul.lastChild.remove();
}
for (const b of document.querySelectorAll('#feedtabs button')) b.onclick = () => {
  document.querySelectorAll('#feedtabs button').forEach((o) => o.setAttribute('aria-pressed', o === b));
  $('#feed').classList.toggle('giftsonly', b.dataset.show === 'gifts');
};
chaos.on((type, d) => {
  if (type === 'played') { playSound(d.sound || settings.sounds.actions[d.action]); if (d.say && settings.sounds.voice) say(d.say);
    if (d.say) { const look = lookFor(d.say); homeChunk.vote(look === 'grass' ? null : look); changed = true; feed('change', h('img', { src: cubePicture(look), alt: '' }), h('span', {}, 'Your chunk is now ', h('b', {}, d.say))); }
  }
  else if (type === 'tiktok') showTikTok(d);
  else if (type === 'game') showGame(d);
  else if (type === 'play') { $('#playmsg').className = ''; $('#playmsg').textContent = d.message; }
  else if (type === 'update') updates.show(d);
  else if (type === 'likes') { likes = d.have; showMode(); if (d.add) feed('change', icon('mob'), h('span', {}, `${d.need * d.add} likes: `, h('b', {}, `${d.add > 1 ? `${d.add}x ` : ''}${title(d.mob)}`), `, last like by ${d.user}`)); }
  else if (type === 'chat') feed('chat', icon('chat'), h('span', {}, h('b', {}, d.user), ': ' + d.text));
  else if (type === 'feed') feed('gift', picture(iconOf(d.name, d.coins) || d.icon || ''), h('span', {}, h('b', {}, d.user), ` sent ${d.name}${d.count > 1 ? ` x${d.count}` : ''}`), h('em', { class: d.note ? '' : 'did' }, d.note || d.did));
});
showMode(); drawTriggers(); drawWheel(); drawWords(); drawSounds(); drawVoices(); drawScenery(); drawLayout(); showTikTok(boot.tiktok); showGame(boot.game);
setTimeout(() => requestIdleCallback(() => { if (!galleryDrawn) drawGallery(); }), 3500); // after the opening, so that stays smooth
