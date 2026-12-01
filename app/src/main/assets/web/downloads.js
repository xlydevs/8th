/* 8th — descargas de YouTube desde el ordenador. La cola vive en el móvil y
   los MP3 se guardan en su carpeta de música; esta ventana solo la muestra y
   la controla. Usa las utilidades de app.js ($, el, svg, api, toast…). */
'use strict';

const downloads = (() => {
  const ICONS = {
    'i-dl': '<path d="M12 3a1 1 0 0 1 1 1v9.59l3.3-3.3a1 1 0 1 1 1.4 1.42l-5 5a1 1 0 0 1-1.4 0l-5-5a1 1 0 1 1 1.4-1.42l3.3 3.3V4a1 1 0 0 1 1-1zM5 19h14a1 1 0 1 1 0 2H5a1 1 0 1 1 0-2z"/>',
    'i-retry': '<path d="M12 5a7 7 0 0 1 6.3 4H16a1 1 0 1 0 0 2h5a1 1 0 0 0 1-1V5a1 1 0 1 0-2 0v2.4A9 9 0 1 0 21 13a1 1 0 1 0-2 0 7 7 0 1 1-7-8z"/>',
    'i-check-c': '<path d="M12 2a10 10 0 1 1 0 20 10 10 0 0 1 0-20zm4.3 6.3a1 1 0 0 0-1.4 0L10.5 12.7l-1.4-1.4a1 1 0 1 0-1.4 1.4l2.1 2.1a1 1 0 0 0 1.4 0l5.1-5.1a1 1 0 0 0 0-1.4z"/>',
    'i-err': '<path d="M12 2a10 10 0 1 1 0 20 10 10 0 0 1 0-20zm0 5a1 1 0 0 0-1 1v5a1 1 0 1 0 2 0V8a1 1 0 0 0-1-1zm0 8.5a1.25 1.25 0 1 0 0 2.5 1.25 1.25 0 0 0 0-2.5z"/>',
    'i-chev': '<path d="M8.3 9.3a1 1 0 0 1 1.4 0L12 11.6l2.3-2.3a1 1 0 1 1 1.4 1.4l-3 3a1 1 0 0 1-1.4 0l-3-3a1 1 0 0 1 0-1.4z"/>',
  };
  const sprite = document.querySelector('svg[width="0"][aria-hidden="true"]');
  if (sprite) {
    for (const [id, d] of Object.entries(ICONS)) {
      if (document.getElementById(id)) continue;
      const s = document.createElementNS('http://www.w3.org/2000/svg', 'symbol');
      s.id = id;
      s.setAttribute('viewBox', '0 0 24 24');
      s.innerHTML = d;
      sprite.appendChild(s);
    }
  }

  /* ---- Botón en la barra lateral (con anillo de progreso) ---- */
  const btn = el('button', 'nav-btn dl-nav');
  btn.id = 'downloads-btn';
  btn.title = 'Descargas (D)';
  btn.appendChild(svg('i-dl'));
  btn.appendChild(document.createTextNode('Descargas'));
  const badge = el('span', 'dl-badge hidden');
  btn.appendChild(badge);
  const foot = $('.sidebar-foot');
  foot.insertBefore(btn, foot.firstChild);

  /* ---- Ventana ---- */
  const modal = el('div', 'modal hidden');
  modal.id = 'downloads';
  modal.setAttribute('role', 'dialog');
  modal.setAttribute('aria-modal', 'true');
  modal.innerHTML = `
    <div class="modal-card glass-popup dl-card">
      <header>
        <h2>Descargas</h2>
        <button class="icon-btn" id="dl-close" title="Cerrar (Esc)"><svg class="icon"><use href="#i-close"/></svg></button>
      </header>
      <form class="dl-form" id="dl-form" autocomplete="off">
        <input id="dl-url" type="url" placeholder="Pega un enlace de YouTube: canción, álbum o lista" spellcheck="false">
        <button class="pill primary" id="dl-go" type="submit"><svg class="icon"><use href="#i-dl"/></svg>Descargar</button>
      </form>
      <div class="dl-hint muted" id="dl-hint">Se guarda en el móvil, en MP3 con metadatos y portada. Se bajan 3 canciones a la vez.</div>
      <div class="dl-head hidden" id="dl-head">
        <h3>Cola</h3>
        <span class="dl-actions">
          <button class="dl-link" id="dl-clear">Limpiar terminadas</button>
          <button class="dl-link danger" id="dl-cancel-all">Cancelar todo</button>
        </span>
      </div>
      <div class="dl-list" id="dl-list"></div>
    </div>`;
  document.body.appendChild(modal);

  const input = $('#dl-url', modal);
  const list = $('#dl-list', modal);
  const expanded = new Set();
  let state = { jobs: [], running: false, folderReady: true };
  let timer = 0;
  let wasRunning = false;
  let savedSeen = null; // canciones guardadas ya vistas (para releer la biblioteca)

  const isOpen = () => !modal.classList.contains('hidden');
  const YT = /https?:\/\/(?:www\.|m\.|music\.)?(?:youtube\.com|youtu\.be)\/\S+/i;

  function open() {
    modal.classList.remove('hidden');
    render();
    refresh();
    // Si hay un enlace de YouTube en el portapapeles, se ofrece puesto.
    if (!input.value && navigator.clipboard && navigator.clipboard.readText) {
      navigator.clipboard.readText().then((t) => { const m = YT.exec(t || ''); if (m && !input.value) { input.value = m[0]; input.select(); } }).catch(() => {});
    }
    setTimeout(() => input.focus(), 50);
  }
  function close() { modal.classList.add('hidden'); schedule(); }

  async function call(path, body) {
    try {
      const r = await api(path, body === undefined ? {} : { method: 'POST', body });
      apply(r);
      return r;
    } catch (e) {
      if (e && e.data && e.data.error) toast(e.data.error);
      return null;
    }
  }

  async function refresh() {
    // Sin sesión todavía (pantalla del PIN): no molesta, reintenta luego.
    const r = await api('/api/downloads', { allow401: true }).catch(() => null);
    if (r && r._status === 404) { btn.remove(); modal.remove(); clearTimeout(timer); return; }
    if (r && r._status === 200) apply(r); else schedule();
  }

  /* Consulta seguida mientras hay algo en marcha o la ventana está abierta. */
  function schedule() {
    clearTimeout(timer);
    // En reposo, una consulta lenta: así se ven también las descargas
    // empezadas en el móvil.
    timer = setTimeout(refresh, state.running ? 800 : isOpen() ? 2500 : 15000);
  }

  function apply(r) {
    if (!r || !Array.isArray(r.jobs)) return;
    state = r;
    // Canciones nuevas en el móvil: la web relee la biblioteca (agrupado).
    const saved = r.jobs.reduce((n, j) => n + j.done, 0);
    if (savedSeen !== null && saved > savedSeen) reloadLibrarySoon();
    savedSeen = saved;
    if (wasRunning && !r.running) {
      const done = r.jobs.reduce((n, j) => n + j.done, 0);
      if (done) toast('Descargas terminadas');
    }
    wasRunning = r.running;
    renderBadge();
    if (isOpen()) render();
    schedule();
  }

  let reloadTimer = 0;
  function reloadLibrarySoon() {
    clearTimeout(reloadTimer);
    reloadTimer = setTimeout(async () => {
      try {
        ingest(await api('/api/reload', { method: 'POST' }));
        router.render();
        settings.renderStats();
      } catch { /* sin conexión: ya avisó api() */ }
    }, state.running ? 4000 : 800);
  }

  function renderBadge() {
    const active = state.jobs.flatMap((j) => j.items).filter((i) => ['queued', 'downloading', 'converting'].includes(i.st)).length;
    const resolving = state.jobs.some((j) => j.resolving);
    badge.classList.toggle('hidden', !active && !resolving);
    badge.textContent = active ? String(active) : '…';
    btn.classList.toggle('busy', state.running);
  }

  const itemLabel = (i) => ({
    queued: 'En cola',
    downloading: i.p != null ? Math.round(i.p * 100) + '%' : 'Conectando…',
    converting: 'Convirtiendo…',
    done: 'Guardada',
    failed: 'Falló',
    canceled: 'Cancelada',
  })[i.st] || '';

  function subtitle(j) {
    if (j.resolving) return 'Leyendo la lista…';
    if (j.error) return j.error;
    const live = j.items.filter((i) => i.st !== 'canceled').length;
    if (j.single) {
      const i = j.items[0];
      if (!i) return '';
      if (i.st === 'failed') return i.err || 'Falló';
      return [i.a, itemLabel(i)].filter(Boolean).join(' · ');
    }
    if (j.active) {
      const running = j.items.filter((i) => i.st === 'downloading' || i.st === 'converting').length;
      return `${j.done} de ${live}` + (running ? ` · bajando ${running}` : ' · en cola');
    }
    let s = j.done === 0 && j.failed === 0 ? 'Cancelada' : plural(j.done, 'canción guardada', 'canciones guardadas');
    if (j.failed) s += ` · ${j.failed} ${j.failed === 1 ? 'falló' : 'fallaron'}`;
    return s;
  }

  function bar(p) {
    const b = el('div', 'dl-bar' + (p == null ? ' indeterminate' : ''));
    const f = el('div', 'dl-fill');
    if (p != null) f.style.width = Math.round(p * 100) + '%';
    b.appendChild(f);
    return b;
  }

  function action(icon, title, fn) {
    const b = el('button', 'icon-btn dl-act');
    b.title = title;
    b.appendChild(svg(icon));
    b.onclick = (e) => { e.stopPropagation(); fn(); };
    return b;
  }

  function jobIcon(j) {
    if (j.active) return j.single ? 'i-note' : 'i-album';
    if (j.error || (j.done === 0 && j.failed > 0)) return 'i-err';
    if (j.done > 0) return 'i-check-c';
    return 'i-close';
  }

  function render() {
    $('#dl-head', modal).classList.toggle('hidden', !state.jobs.length);
    $('#dl-clear', modal).classList.toggle('hidden', !state.jobs.some((j) => !j.active));
    $('#dl-cancel-all', modal).classList.toggle('hidden', !state.running);
    const hint = $('#dl-hint', modal);
    hint.textContent = state.folderReady
      ? 'Se guarda en el móvil, en MP3 con metadatos y portada. Se bajan 3 canciones a la vez.'
      : 'En el móvil, vuelve a elegir la carpeta de música y dale permiso para guardar.';
    hint.classList.toggle('danger', !state.folderReady);
    list.replaceChildren();
    if (!state.jobs.length) {
      list.appendChild(el('div', 'dl-empty muted', 'No hay descargas. Pega un enlace para empezar.'));
      return;
    }
    for (const j of state.jobs.slice().reverse()) {
      const card = el('div', 'dl-job' + (j.active ? ' active' : ''));
      const top = el('div', 'dl-top');
      const ic = el('div', 'dl-ic ' + jobIcon(j));
      ic.appendChild(svg(jobIcon(j)));
      top.appendChild(ic);
      const txt = el('div', 'dl-txt');
      txt.appendChild(el('div', 'dl-title', j.title));
      const sub = el('div', 'dl-sub', subtitle(j));
      if (j.error || (!j.active && j.failed)) sub.classList.add('danger');
      txt.appendChild(sub);
      top.appendChild(txt);
      const retryable = !j.active && (j.error || j.items.some((i) => i.st === 'failed' || i.st === 'canceled'));
      if (j.active) top.appendChild(action('i-close', 'Cancelar', () => call('/api/downloads/cancel', { job: j.id })));
      else if (retryable) top.appendChild(action('i-retry', 'Reintentar', () => call('/api/downloads/retry', { job: j.id })));
      const canExpand = !j.single && j.items.length > 0;
      if (canExpand) {
        const chev = el('div', 'dl-chev' + (expanded.has(j.id) ? ' open' : ''));
        chev.appendChild(svg('i-chev'));
        top.appendChild(chev);
        card.classList.add('expandable');
        card.onclick = () => { if (expanded.has(j.id)) expanded.delete(j.id); else expanded.add(j.id); render(); };
      }
      card.appendChild(top);
      if (j.active) {
        const single = j.single && j.items[0];
        card.appendChild(bar(j.resolving || (single && (single.p == null || single.st === 'converting')) ? null : j.progress));
      }
      if (canExpand && expanded.has(j.id)) {
        const items = el('div', 'dl-items');
        for (const i of j.items) {
          const row = el('div', 'dl-item st-' + i.st);
          row.appendChild(el('span', 'dl-n', String(i.i)));
          const mid = el('div', 'dl-mid');
          const t = el('div', 'dl-it', i.t);
          if (i.a) t.title = `${i.t} · ${i.a}`;
          mid.appendChild(t);
          if (i.st === 'downloading' || i.st === 'converting') mid.appendChild(bar(i.st === 'converting' ? null : i.p));
          else if (i.st === 'failed' && i.err) mid.appendChild(el('div', 'dl-err', i.err));
          row.appendChild(mid);
          row.appendChild(el('span', 'dl-st', itemLabel(i)));
          if (['queued', 'downloading', 'converting'].includes(i.st)) row.appendChild(action('i-close', 'Cancelar canción', () => call('/api/downloads/cancel', { item: i.id })));
          else if (i.st === 'failed' || i.st === 'canceled') row.appendChild(action('i-retry', 'Reintentar canción', () => call('/api/downloads/retry', { item: i.id })));
          else row.appendChild(el('span', 'dl-act-ph'));
          row.onclick = (e) => e.stopPropagation();
          items.appendChild(row);
        }
        card.appendChild(items);
      }
      list.appendChild(card);
    }
  }

  $('#dl-form', modal).addEventListener('submit', async (e) => {
    e.preventDefault();
    const m = YT.exec(input.value.trim());
    if (!m) { toast('Solo enlaces de YouTube o YouTube Music'); input.focus(); return; }
    const go = $('#dl-go', modal);
    go.disabled = true;
    const r = await call('/api/downloads', { url: m[0] });
    go.disabled = false;
    if (r) { input.value = ''; toast('Añadido a la cola'); }
    input.focus();
  });
  btn.onclick = open;
  $('#dl-close', modal).onclick = close;
  $('#dl-clear', modal).onclick = () => call('/api/downloads/clear', {});
  $('#dl-cancel-all', modal).onclick = () => call('/api/downloads/cancel', { all: true });
  modal.addEventListener('click', (e) => { if (e.target === modal) close(); });
  modal.addEventListener('keydown', (e) => { e.stopPropagation(); if (e.key === 'Escape') close(); });
  document.addEventListener('keydown', (e) => {
    if (e.key !== 'd' || e.metaKey || e.ctrlKey || e.altKey || isOpen()) return;
    const t = e.target;
    if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.isContentEditable)) return;
    if (!$('#settings').classList.contains('hidden')) return;
    e.preventDefault();
    open();
  });

  // Estado inicial: si el móvil ya está descargando, se ve en el botón.
  // (Sin la ruta —versión sin descargador— el botón no aparece.)
  refresh();

  return { open, refresh };
})();
