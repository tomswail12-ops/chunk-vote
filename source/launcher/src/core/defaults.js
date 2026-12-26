// The one list of actions. The UI builds its forms from it; ids match Actions.java in the mod.
const n = (key, label, def, min, max) => ({ key, label, type: 'number', def, min, max });
const b = (key, label, def) => ({ key, label, type: 'bool', def });

export const ACTIONS = [
  { id: 'nuke', label: 'Nuke the world', group: 'Big ones', params: [{ ...n('radius', 'Nuke size', 35, 8, 120), slider: true, unit: 'blocks' }, n('seconds', 'Seconds until it lands', 10, 5, 30), b('camera', 'Camera follows it', true), b('kill', 'Kills me, even with a totem', true)] },
  { id: 'blackhole', label: 'Black hole', group: 'Big ones', params: [n('radius', 'Size', 14, 4, 30), n('seconds', 'Seconds', 15, 5, 60), b('kill', 'Kills me, even with a totem', true)] },
  { id: 'wheel', label: 'Spin the lucky wheel', group: 'Big ones', params: [] },
  { id: 'air_chunk', label: 'Delete my chunk (air)', group: 'Big ones', params: [] },
  { id: 'set_block', label: 'Turn my chunk into a block', group: 'Big ones', params: [{ key: 'block', label: 'Block', type: 'text', def: 'tnt' }] },
  { id: 'mob', label: 'Spawn a mob', group: 'Punishments', params: [{ key: 'mob', label: 'Mob', type: 'mob', def: 'creeper' }, n('amount', 'How many', 1, 1, 50)] },
  { id: 'end', label: 'Teleport me to the End', group: 'Punishments', params: [] },
  { id: 'clear_inventory', label: 'Clear my inventory', group: 'Punishments', params: [] },
  { id: 'jail', label: 'Jail me', group: 'Punishments', params: [n('seconds', 'Seconds', 15, 3, 300)] },
  { id: 'flashbang', label: 'Flashbang (white screen)', group: 'Punishments', params: [n('seconds', 'Seconds', 3, 1, 30)] },
  { id: 'tnt_rain', label: 'TNT rain', group: 'Punishments', params: [n('amount', 'TNT', 15, 1, 100)] },
  { id: 'anvil_rain', label: 'Anvil rain', group: 'Punishments', params: [n('amount', 'Anvils', 20, 1, 100)] },
  { id: 'arrow_rain', label: 'Arrow rain', group: 'Punishments', params: [n('amount', 'Arrows', 60, 1, 300)] },
  { id: 'tiny', label: 'Make me tiny', group: 'Punishments', params: [n('seconds', 'Seconds', 60, 5, 600)] },
  { id: 'giant', label: 'Make me a giant', group: 'Punishments', params: [n('seconds', 'Seconds', 60, 5, 600)] },
  { id: 'lightning', label: 'Lightning storm', group: 'Punishments', params: [n('amount', 'Strikes', 5, 1, 50)] },
  { id: 'cobweb', label: 'Trap me in cobwebs', group: 'Punishments', params: [] },
  { id: 'half_heart', label: 'Half a heart', group: 'Punishments', params: [] },
  { id: 'bad_effect', label: 'Random bad potion', group: 'Punishments', params: [n('seconds', 'Seconds', 20, 2, 300)] },
  { id: 'shuffle_inventory', label: 'Shuffle my inventory', group: 'Punishments', params: [] },
  { id: 'drop_inventory', label: 'Drop everything I carry', group: 'Punishments', params: [] },
  { id: 'random_tp', label: 'Random teleport', group: 'Punishments', params: [n('radius', 'Max metres', 500, 10, 5000)] },
  { id: 'launch', label: 'Launch me into the sky', group: 'Punishments', params: [n('power', 'Power', 4, 1, 10)] },
  { id: 'night', label: 'Make it night', group: 'Punishments', params: [] },
  { id: 'godkit', label: 'God kit', group: 'Rewards', params: [] },
  { id: 'heal', label: 'Full heal and food', group: 'Rewards', params: [] },
  { id: 'extra_hearts', label: '10 extra hearts', group: 'Rewards', params: [n('seconds', 'Seconds', 300, 5, 3600)] },
  { id: 'diamond_rain', label: 'Diamond rain', group: 'Rewards', params: [n('amount', 'Diamonds', 20, 1, 200)] },
  { id: 'good_effect', label: 'Random good potion', group: 'Rewards', params: [n('seconds', 'Seconds', 60, 2, 600)] },
  { id: 'give', label: 'Give me an item', group: 'Rewards', params: [{ key: 'item', label: 'Item', type: 'text', def: 'golden_apple' }, n('amount', 'How many', 1, 1, 64)] },
  { id: 'xp', label: 'XP levels', group: 'Rewards', params: [n('amount', 'Levels', 10, 1, 500)] },
  { id: 'home', label: 'Send me back to spawn', group: 'Rewards', params: [] },
];

export const defaultParams = (id) => Object.fromEntries((ACTIONS.find((a) => a.id === id)?.params ?? []).map((p) => [p.key, p.def]));

/**
 * Makes the chances of everything switched on add up to exactly 100. With keepFixed, the ones the user typed stay as they are
 * and the others share what is left; if that is impossible nothing changes.
 */
export function normalise(list, keepFixed = false) {
  const active = list.filter((s) => s.on), on = active.filter((s) => !(keepFixed && s.fixed));
  const room = 1000 - Math.round(active.filter((s) => !on.includes(s)).reduce((t, s) => t + s.chance * 10, 0));
  if (room < on.length) return list;
  const sum = on.reduce((t, s) => t + s.chance, 0);
  if (!on.length) return list;
  const want = on.map((s) => (sum > 0 ? s.chance / sum : 1 / on.length) * room), tenths = want.map((w) => Math.max(1, Math.floor(w))); // steps of 0.1%
  let left = room - tenths.reduce((a, b) => a + b, 0);
  for (const i of want.map((w, k) => k).sort((a, b) => want[b] % 1 - want[a] % 1)) if (left > 0) { tenths[i]++; left--; }
  if (left < 0) tenths[tenths.indexOf(Math.max(...tenths))] += left; // tiny ones were rounded up
  on.forEach((s, i) => { s.chance = tenths[i] / 10; });
  return list;
}

const seg = (label, action, good, params = {}, chance = 1) => ({ label, action, good, chance, params: { ...defaultParams(action), ...params }, on: true });

const NEW_IN_3 = [
  seg('TNT rain', 'tnt_rain', false), seg('Arrow rain', 'arrow_rain', false), seg('Lightning', 'lightning', false), seg('Tiny me', 'tiny', false), seg('Giant me', 'giant', false),
  seg('Wither', 'mob', false, { mob: 'wither' }), seg('5 creepers', 'mob', false, { mob: 'creeper', amount: 5 }), seg('Sky launch', 'launch', false), seg('Flashbang', 'flashbang', false),
  seg('Random teleport', 'random_tp', false), seg('Bad potion', 'bad_effect', false), seg('Shuffle items', 'shuffle_inventory', false),
  seg('10 extra hearts', 'extra_hearts', true), seg('Totem', 'give', true, { item: 'totem_of_undying' }), seg('Netherite x4', 'give', true, { item: 'netherite_ingot', amount: 4 }),
  seg('Eyes of ender x4', 'give', true, { item: 'ender_eye', amount: 4 }), seg('Pearls x16', 'give', true, { item: 'ender_pearl', amount: 16 }), seg('Golden apples x8', 'give', true, { item: 'golden_apple', amount: 8 }),
];

/** Moments that make a sound but are not actions a gift can trigger. */
export const EXTRA_SOUNDS = [{ id: 'nuke_hit', label: 'Nuke lands' }, { id: 'like_mob', label: 'Likes spawn a zombie' }, { id: 'chunk_change', label: 'Chunk changes' }, { id: 'chat_item', label: 'Chat gives me an item' }];

/** What used to be set from the start, up to version 2.1.0. */
const OLD_SOUNDS = {
  nuke: 'nuke_siren', nuke_hit: 'deep_boom', blackhole: 'black_hole', wheel: 'suspense', air_chunk: 'glass_smash', set_block: 'record_scratch', mob: 'creeper_hiss',
  end: 'teleport', random_tp: 'teleport', home: 'teleport', clear_inventory: 'sad_trombone', drop_inventory: 'sad_trombone', jail: 'cell_door', flashbang: 'flash_ring',
  tnt_rain: 'bass_drop', anvil_rain: 'air_horn', arrow_rain: 'whoosh', tiny: 'teleport', giant: 'bass_drop', extra_hearts: 'victory', lightning: 'thunder', cobweb: 'buzzer', half_heart: 'buzzer', bad_effect: 'buzzer',
  shuffle_inventory: 'record_scratch', launch: 'whoosh', night: 'buzzer', godkit: 'victory', heal: 'victory', good_effect: 'victory', diamond_rain: 'coin', give: 'coin', xp: 'coin',
  chunk_change: 'none', chat_item: 'coin',
};

export const DEFAULTS = {
  version: 3,
  username: '',
  apiKey: '',
  active: true,
  maxRepeat: 10,
  memoryGb: 4,
  speedMods: true,
  fullbright: true,
  minecraftDir: '',
  // name/coins pairs that exist in assets/gifts.json; a test checks that
  triggers: [
    ['Rose', 1, 'mob', { mob: 'zombie' }],
    ['Finger Heart', 5, 'mob', { mob: 'creeper' }],
    ['Rosa', 10, 'flashbang'],
    ['Perfume', 20, 'jail'],
    ['Doughnut', 30, 'wheel'],
    ['Paper Crane', 99, 'end'],
    ['Confetti', 100, 'clear_inventory'],
    ['Hand Heart', 100, 'godkit'],
    ['Corgi', 299, 'air_chunk'],
    ['Money Gun', 500, 'blackhole'],
    ['Galaxy', 1000, 'nuke'],
  ].map(([gift, coins, action, params]) => ({ gift, coins, action, params: { ...defaultParams(action), ...params }, on: true })),
  mode: 'blocks', // or 'likes': likes spawn mobs, and typed blocks do nothing
  likes: { need: 10, mob: 'zombie', max: 30 },
  chunk: {
    enabled: true, interval: 60, mode: 'latest', keepLast: true, anywhere: false,
    blocked: ['air', 'cave_air', 'void_air', 'barrier', 'light', 'structure_void', 'command_block', 'chain_command_block', 'repeating_command_block', 'bedrock', 'end_portal', 'end_gateway', 'nether_portal'],
  },
  // Centre of each box in percent of the screen, and its size in percent.
  hud: {
    stronghold: true, timer: true, feed: true,
    pos: { stronghold: { x: 50, y: 7, size: 100 }, timer: { x: 50, y: 18, size: 80 }, feed: { x: 50, y: 62, size: 100 } },
  },
  chatItems: { enabled: true, cooldown: 0, list: [{ word: 'food', item: 'golden_apple', amount: 1 }, { word: 'pearl', item: 'ender_pearl', amount: 1 }, { word: 'eye', item: 'ender_eye', amount: 1 }] },
  sounds: {
    volume: 70, voice: true, voiceName: '', brianKey: '', // '' = Brian, or a Windows voice while there is no key
    game: false, // Minecraft's own sounds for effects
    actions: Object.fromEntries([...ACTIONS, ...EXTRA_SOUNDS].map((a) => [a.id, 'none'])), // silent until the user picks something
  },
  wheel: normalise([
    seg('NUKE', 'nuke', false), seg('God kit', 'godkit', true), seg('The End', 'end', false), seg('Diamond rain', 'diamond_rain', true),
    seg('Clear inventory', 'clear_inventory', false), seg('Full heal', 'heal', true), seg('Chunk gone', 'air_chunk', false),
    seg('Jail', 'jail', false), seg('Good potion', 'good_effect', true), seg('Warden', 'mob', false, { mob: 'warden' }),
    seg('Black hole', 'blackhole', false), seg('30 levels', 'xp', true, { amount: 30 }), seg('Half a heart', 'half_heart', false), seg('Anvil rain', 'anvil_rain', false),
    ...NEW_IN_3,
  ]),
};

/** A number that can be used as it is, even if the settings file was damaged. */
const whole = (v, max, usual) => (Number.isFinite(v) && v >= 1 ? Math.min(max, Math.round(v)) : usual);

/** Fills in whatever an older settings file does not have yet. The user's own choices stay. */
export function upgrade(saved = {}) {
  const d = structuredClone(DEFAULTS), from = saved.version ?? 1;
  const s = {
    ...d, ...structuredClone(saved), version: 7,
    chunk: { ...d.chunk, ...saved.chunk },
    mode: saved.mode === 'likes' ? 'likes' : 'blocks',
    likes: { need: whole(saved.likes?.need, 100_000, d.likes.need), max: whole(saved.likes?.max, 200, d.likes.max), mob: (typeof saved.likes?.mob === 'string' && saved.likes.mob) || d.likes.mob },
    hud: { ...d.hud, ...saved.hud, pos: { ...d.hud.pos, ...saved.hud?.pos } },
    chatItems: { ...d.chatItems, ...saved.chatItems },
    sounds: { ...d.sounds, ...saved.sounds, actions: { ...d.sounds.actions, ...saved.sounds?.actions } },
  };
  // Actions that no longer exist (lava) go away; the chances on the wheel still add up.
  const known = (t) => ACTIONS.some((a) => a.id === t.action), before = s.wheel.length;
  s.triggers = s.triggers.filter(known);
  s.wheel = s.wheel.filter(known);
  if (from >= 3 && s.wheel.length < before) normalise(s.wheel, true);
  for (const t of [...s.triggers, ...s.wheel]) {
    t.params = { ...defaultParams(t.action), ...t.params };
    if (from < 2 && (t.action === 'nuke' || t.action === 'blackhole')) t.params.kill = true; // these used to spare the player
  }
  if (from < 3 && saved.wheel) { // chances were plain numbers before
    for (const w of s.wheel) { w.chance = w.weight ?? 1; delete w.weight; }
    const usual = s.wheel.length ? s.wheel.reduce((t, w) => t + w.chance, 0) / s.wheel.length : 1;
    s.wheel.push(...structuredClone(NEW_IN_3).map((w) => ({ ...w, chance: usual })));
    normalise(s.wheel);
  }
  if (from < 6) { // no more wind when the chunk changes
    if (s.sounds.actions.chunk_change === 'whoosh') s.sounds.actions.chunk_change = 'none';
    if (s.sounds.actions.air_chunk === 'whoosh') s.sounds.actions.air_chunk = 'glass_smash';
  }
  if (from < 7) for (const [id, sound] of Object.entries(OLD_SOUNDS)) if (s.sounds.actions[id] === sound) s.sounds.actions[id] = 'none'; // nobody chose these
  if (from < 5) s.sounds.voiceName = ''; // Brian became the usual voice
  if (from < 4) s.chatItems.cooldown = 0; // every word gives its item now
  return s;
}

/** Turns "food" in chat into an item, also inside a longer message ("FOOD!!", "2 pearls pls"). Waiting between items is optional. */
export class ChatItems {
  #last = new Map();
  /** @returns the items to give, and whether the message was nothing but one of the words */
  match(cfg, text, user, now = Date.now()) {
    const clean = (t) => t.toLowerCase().replace(/[^\p{L}\p{N}]+/gu, ' ').trim(), said = clean(text);
    const hits = !cfg.enabled || !said ? [] : cfg.list.filter((i) => { const w = clean(i.word); return w && (` ${said} `.includes(` ${w} `) || ` ${said} `.includes(` ${w}s `)); });
    const only = hits.some((i) => said === clean(i.word) || said === `${clean(i.word)}s`);
    if (!hits.length || !(cfg.cooldown > 0)) return { items: hits, only };
    if (now - (this.#last.get(user) ?? -Infinity) < cfg.cooldown * 1000) return { items: [], only };
    if (this.#last.size > 5000) this.#last.clear();
    this.#last.set(user, now);
    return { items: hits, only };
  }
}
