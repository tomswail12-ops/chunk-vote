/**
 * How many new likes a message from TikTok stands for. TikTok does not announce every like, but each message carries the total
 * of the whole LIVE, so the total decides. Messages can arrive out of order: an older, lower total adds nothing.
 */
export class LikeTotal {
  #last = null; #room;
  /** @param room the id of the LIVE; a new LIVE starts its total from zero again */
  delta(e, room) {
    if (room !== this.#room) { this.#room = room; this.#last = null; }
    const whole = (v) => Math.max(0, Math.floor(Number(v)) || 0), count = whole(e.count), total = whole(e.total);
    if (!total) { if (this.#last !== null) this.#last += count; return count; } // no total sent: the next one must not count these again
    const before = this.#last ?? Math.max(0, total - count); // likes from before we connected do not count
    this.#last = Math.max(before, total);
    return this.#last - before;
  }
}

/** Turns likes into mobs: exactly one for every full `need`, and the rest is kept for the next one. */
export class LikeMeter {
  have = 0;
  /** @returns how many mobs these likes are worth */
  add(count, need) {
    const all = this.have + count, mobs = Math.floor(all / need);
    this.have = all - mobs * need;
    return mobs;
  }
}
