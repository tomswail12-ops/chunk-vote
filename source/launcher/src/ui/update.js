// The in-app updater as the streamer sees it: a banner on top of every page, and a card on Settings.
// The work itself happens in the main process; this only shows { version, phase, latest, notes, percent, error, url }.
const CAN = () => typeof chaos.updateState === 'function' && typeof chaos.checkUpdate === 'function' && typeof chaos.installUpdate === 'function';

export function setupUpdates({ h, icon, saveNow, isLive }) {
  const bar = document.getElementById('updatebar'), text = document.getElementById('updatetext'), area = document.getElementById('updateaction'), nav = document.querySelector('nav [data-page=settings]');
  let state = { phase: 'idle' }, shown = '', installing = false, later = null, checked = false;

  const run = async (name) => {
    let r;
    try { r = await chaos[name](); } catch (e) { r = { error: e.message }; }
    if (r?.error && !r.phase) return show({ ...state, phase: 'error', error: r.error });
    const now = r?.phase ? r : await chaos.updateState().catch(() => null);
    if (now?.phase) show(now);
  };
  const check = () => { installing = false; checked = true; show({ ...state, phase: 'checking', error: '' }); return run('checkUpdate'); };
  const install = async () => {
    installing = true; later = null;
    show({ ...state, phase: 'downloading', percent: 0, error: '' });
    await saveNow(); // the app restarts, so nothing may be left unsaved
    return run('installUpdate');
  };

  const button = (label, onclick, main) => h('button', { class: main ? 'main' : '', onclick }, label);
  const link = (label) => (/^https:\/\//.test(state.url ?? '') ? h('a', { class: 'button main', href: state.url, target: '_blank' }, label) : null);
  const progress = () => h('div', { class: 'progress' }, h('div', { class: 'blocks', role: 'progressbar', 'aria-label': 'Update download', 'aria-valuemin': 0, 'aria-valuemax': 100 }, h('i')), h('output', {}));
  function setProgress(root) {
    const p = Math.min(100, Math.max(0, Math.round(+state.percent || 0)));
    for (const b of root.querySelectorAll('.blocks')) { b.setAttribute('aria-valuenow', p); b.firstChild.style.width = `${p}%`; b.nextSibling.value = `${p}%`; }
  }
  const notes = () => {
    const lines = (Array.isArray(state.notes) ? state.notes : String(state.notes ?? '').split('\n')).map((l) => String(l).replace(/^[\s\-*•#]+/, '').replace(/\*\*|`/g, '').trim()).filter(Boolean);
    return lines.length ? h('ul', { class: 'notes', tabIndex: lines.length > 4 ? 0 : -1, 'aria-label': 'What is new' }, ...lines.map((l) => h('li', {}, l))) : null;
  };
  const problem = () => {
    const e = String(state.error || '').trim();
    return installing ? `The update did not work, so you still have your old version and everything in it. ${e}` : `Could not look for updates. ${e || 'Check your internet and try again.'}`;
  };
  const name = () => (state.latest ? `Chunk Vote ${state.latest}` : 'A new version');

  function banner() {
    const body = (title, ...kids) => h('div', { class: 'text' }, h('b', {}, title), ...kids);
    const buttons = (...kids) => h('div', { class: 'buttons' }, ...kids);
    const notNow = () => button('Later', () => { later = state.latest ?? 'any'; show(state); });
    switch (state.phase) {
      case 'available': return [icon('update'), body(`${name()} is ready for you`, notes(), h('p', {}, isLive() ? 'You are connected right now. The app closes for a moment to update, so maybe do this after your LIVE.' : 'It installs by itself and the app opens again. Your settings and worlds stay.')), buttons(button('Update now', install, true), notNow())];
      case 'manual': return [icon('update'), body(`${name()} needs a new download`, notes(), h('p', {}, 'This one cannot install itself. Download it, close this app and open the new one. Your settings and worlds stay.')), buttons(link('Open the download page'), notNow())];
      case 'downloading': return [icon('update'), body('Downloading the update', progress(), h('p', {}, 'Keep the app open. It restarts by itself when it is done.'))];
      case 'ready': return [icon('check'), body('The update is in', h('p', {}, 'The app closes now and opens again by itself.'))];
      case 'error': return [icon('warn'), body('The update did not work', h('p', {}, problem().replace(/^The update did not work, so y/, 'Y'))), buttons(button('Try again', install, true), button('Close', () => { installing = false; show({ ...state, phase: 'idle' }); }))];
      default: return [];
    }
  }
  function card() {
    switch (state.phase) {
      case 'checking': return ['Looking for updates'];
      case 'none': return ['You have the newest version.', button('Check for updates', check)];
      case 'available': return [`${name()} is ready.`, button('Update now', install, true)];
      case 'manual': return [`${name()} is out. It needs a new download.`, link('Open the download page')];
      case 'downloading': return ['Downloading the update. The app restarts by itself.', progress()];
      case 'ready': return ['The update is in. The app restarts now.'];
      case 'error': return [problem(), button('Try again', installing ? install : check)];
      default: return [checked ? 'Nothing new found.' : 'The app looks for updates when it starts.', button('Check for updates', check)];
    }
  }

  function show(next) {
    state = { ...state, ...next };
    if (state.phase === 'downloading' || state.phase === 'ready') installing = true;
    else if (state.phase !== 'error') installing = false;
    const { phase } = state, hidden = later !== null && later === (state.latest ?? 'any');
    const wants = phase === 'downloading' || phase === 'ready' || (phase === 'error' && installing) || ((phase === 'available' || phase === 'manual') && !hidden);
    const key = [phase, wants, installing, state.latest, state.error, state.url, isLive()].join('|');
    if (key !== shown) {
      const focused = [bar, area].find((e) => e.contains(document.activeElement));
      shown = key;
      bar.hidden = !wants; bar.className = `card ${phase}`; bar.replaceChildren(...(wants ? banner().filter(Boolean) : []));
      const [line, action] = card();
      text.textContent = line; text.className = phase === 'error' ? 'err' : '';
      area.replaceChildren(...(action ? [action] : []));
      nav.classList.toggle('dot', phase === 'available' || phase === 'manual');
      focused?.querySelector('button, a')?.focus();
    }
    if (state.version) document.getElementById('version').textContent = `Chunk Vote ${state.version}`;
    setProgress(bar); setProgress(area);
  }

  if (!CAN()) { text.textContent = 'This copy cannot look for updates by itself.'; return { show() {}, refresh() {} }; }
  show(state);
  chaos.updateState().then((s) => { if (s?.phase && state.phase === 'idle') show(s); }).catch((e) => console.warn('updates', e));
  return { show, refresh: () => show(state) };
}
