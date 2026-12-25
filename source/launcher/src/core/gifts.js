// Gift catalogue parsing, plus turning TikTok's gift events into "how many new ones just arrived".
const unescape = (s) => s.replace(/&#(\d+);/g, (_, d) => String.fromCodePoint(+d)).replace(/&#x([0-9a-f]+);/gi, (_, h) => String.fromCodePoint(parseInt(h, 16)))
  .replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&');

export const GIFT_SOURCE = 'https://liveflyer.app/gifts';

export function parseGiftPage(html) {
  const seen = new Set(), out = [];
  for (const [, row] of html.matchAll(/<tr>(.*?)<\/tr>/gs)) {
    const icon = row.match(/<img src="([^"]+)"/)?.[1];
    const cells = [...row.matchAll(/<td[^>]*>(.*?)<\/td>/gs)].map((m) => unescape(m[1].replace(/<[^>]+>/g, '')).trim());
    if (cells.length < 3 || !cells[1]) continue;
    const g = { name: cells[1], coins: +cells[2].replace(/\D/g, '') || 0, icon: icon ? unescape(icon) : null };
    const key = giftKey(g.name, g.coins);
    if (!seen.has(key)) { seen.add(key); out.push(g); }
  }
  return out;
}

const norm = (s) => String(s ?? '').trim().replace(/\s+/g, ' ').toLowerCase();
export const giftKey = (name, coins) => `${norm(name)}|${coins}`;

/** Exact name and price first. If TikTok charges a different price in this region, the name alone decides. */
export function matchTriggers(triggers, gift) {
  const on = triggers.filter((t) => t.on);
  const exact = on.filter((t) => giftKey(t.gift, t.coins) === giftKey(gift.name, gift.coins));
  if (exact.length) return exact;
  const byName = on.filter((t) => norm(t.gift) === norm(gift.name));
  // Two gifts can share a name; then only the closest price fires.
  if (!byName.length) return [];
  const best = Math.min(...byName.map((t) => Math.abs(t.coins - gift.coins)));
  return byName.filter((t) => Math.abs(t.coins - gift.coins) === best);
}

/** A combo arrives as x1, x2, x3 ... then a repeat of the last total. Fires each new gift once, straight away. */
export class ComboCounter {
  #seen = new Map();
  delta(ev, now = Date.now()) {
    const g = ev.gift ?? ev.giftDetails ?? {};
    const total = Math.max(1, Number(ev.repeatCount) || 1);
    if ((g.type ?? g.giftType) !== 1) return total;
    for (const [k, v] of this.#seen) if (now - v.at > 600_000) this.#seen.delete(k);
    const key = `${ev.user?.id ?? ev.user?.displayId}|${ev.giftId}|${ev.groupId}`;
    let before = this.#seen.get(key)?.total ?? 0;
    // Without an id for the combo, a lower number or the end of the combo means that a new one starts.
    const noId = !Number(ev.groupId ?? 0) && !/[^0]/.test(String(ev.groupId ?? ''));
    if (noId && total < before) before = 0;
    if (noId && ev.repeatEnd) { this.#seen.delete(key); return Math.max(0, total - before); }
    this.#seen.set(key, { total: Math.max(total, before), at: now });
    return Math.max(0, total - before);
  }
}

export function readGift(ev) {
  const g = ev.gift ?? ev.giftDetails ?? {}, x = ev.extendedGiftInfo ?? {};
  return {
    name: g.name || g.giftName || x.name || `Gift ${ev.giftId}`,
    coins: Number(g.diamondCount ?? x.diamond_count ?? 0),
    icon: g.image?.urlList?.[0] ?? g.giftImage?.url?.[0] ?? null,
  };
}

export const readUser = (ev) => ev.user?.nickname || ev.user?.displayId || ev.user?.uniqueId || 'someone';
