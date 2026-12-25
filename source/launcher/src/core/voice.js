// "Brian", the voice of donation messages on many streams. StreamElements only lends it to people with an account, so it needs the user's own key.
/** The dashboard shows a long "JWT Token"; the speech service wants the short key inside it, so only that is kept. */
export function voiceKey(pasted) {
  const t = pasted.trim();
  try { return JSON.parse(Buffer.from(t.split('.')[1], 'base64url')).authToken || t; } catch { return t; }
}

export async function brian(fetch, key, text) {
  const q = new URLSearchParams({ voice: 'Brian', text: text.slice(0, 200), key });
  let r;
  try { r = await fetch(`https://api.streamelements.com/kappa/v2/speech?${q}`, { signal: AbortSignal.timeout(4000) }); } catch { throw new Error('StreamElements did not answer, so a Windows voice is used.'); }
  if (r.status === 401 || r.status === 403) throw new Error('StreamElements did not accept the key, so a Windows voice is used.');
  if (!r.ok || !/^audio\//.test(r.headers.get('content-type') ?? '')) throw new Error('StreamElements could not speak right now, so a Windows voice is used.');
  return Buffer.from(await r.arrayBuffer());
}
