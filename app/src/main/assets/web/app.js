/* 8th — web de escritorio. Habla con el servidor del móvil (misma WiFi). */
'use strict';

const $ = (sel, root = document) => root.querySelector(sel);
const el = (tag, cls, text) => {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (text != null) e.textContent = text;
  return e;
};
const svg = (id, cls = 'icon') => {
  const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  s.setAttribute('class', cls);
  const u = document.createElementNS('http://www.w3.org/2000/svg', 'use');
  u.setAttribute('href', '#' + id);
  s.appendChild(u);
  return s;
};
const store = {
  get(k, d) { try { const v = localStorage.getItem('8th.' + k); return v == null ? d : JSON.parse(v); } catch { return d; } },
  set(k, v) { try { localStorage.setItem('8th.' + k, JSON.stringify(v)); } catch { /* sin almacenamiento */ } },
};

/* ------------------------------------------------------------------ API */

class Unauthorized extends Error {}

async function api(path, opts = {}) {
  const init = { method: opts.method || 'GET', headers: {} };
  if (init.method !== 'GET') init.headers['X-Requested-With'] = '8th';
  if (opts.body) {
    init.headers['Content-Type'] = 'application/json';
    init.body = JSON.stringify(opts.body);
  }
  let res;
  try {
    res = await fetch(path, init);
  } catch (e) {
    toast('Sin conexión con el móvil');
    throw e;
  }
  if (res.status === 401 && !opts.allow401) { showLogin(); throw new Unauthorized(); }
  const data = await res.json().catch(() => ({}));
  if (!res.ok && !opts.allow401) throw Object.assign(new Error(data.error || res.status), { status: res.status, data });
  return Object.assign(data, { _status: res.status });
}

/* Con tamaño, el móvil manda una miniatura (px físicos): la rejilla no
   decodifica portadas de varios megapíxeles al hacer scroll. */
const DPR = Math.min(3, Math.max(1, window.devicePixelRatio || 1));
const artUrl = (albumId, css = 0) => albumId ? `/api/art/${albumId}` + (css ? `?s=${Math.round(css * DPR / 50) * 50}` : '') : '';
const streamUrl = (songId) => `/api/stream/${songId}`;

/* ------------------------------------------------------- Normalización */
/* Misma regla que normSearch() de la app: minúsculas, sin tildes, sin
   puntuación y espacios colapsados. */
const FOLD = { 'ł': 'l', 'đ': 'd', 'ð': 'd', 'æ': 'a', 'œ': 'o', 'ß': 's', 'þ': 't', 'ø': 'o', 'ı': 'i', 'ħ': 'h', 'ŧ': 't' };
function norm(s) {
  if (!s) return '';
  let out = '';
  let pending = false;
  for (const ch of s.toLowerCase().normalize('NFD')) {
    if (/\s/.test(ch)) { if (out) pending = true; continue; }
    if (/\p{M}/u.test(ch)) continue;
    if (!/[\p{L}\p{N}]/u.test(ch)) continue;
    if (pending) { out += ' '; pending = false; }
    out += FOLD[ch] || ch;
  }
  return out;
}

/* ------------------------------------------------------------- Estado */

const lib = {
  songs: new Map(), // id -> song
  albums: new Map(), // id -> album
  albumOrder: [],
  artists: [],
  artistByKey: new Map(),
  playlists: [],
  version: 0,
};

function ingest(data) {
  lib.songs.clear();
  lib.albums.clear();
  for (const s of data.songs) lib.songs.set(s.id, s);
  lib.albumOrder = data.albums.map((a) => a.id);
  for (const a of data.albums) lib.albums.set(a.id, a);
  lib.artists = data.artists;
  lib.artistByKey = new Map(data.artists.map((a) => [a.key, a]));
  lib.playlists = data.playlists;
  lib.version = data.version;
  renderSidebar();
}

async function loadLibrary() {
  const data = await api('/api/library');
  ingest(data);
}

/* ------------------------------------------------------------- Colores */
/* Aura a partir de la portada (como AuraPalette) y acento legible (accent()). */

function rgbToHsv(r, g, b) {
  r /= 255; g /= 255; b /= 255;
  const max = Math.max(r, g, b), min = Math.min(r, g, b), d = max - min;
  let h = 0;
  if (d) {
    if (max === r) h = ((g - b) / d) % 6;
    else if (max === g) h = (b - r) / d + 2;
    else h = (r - g) / d + 4;
    h *= 60; if (h < 0) h += 360;
  }
  return [h, max ? d / max : 0, max];
}
function hsvToRgb(h, s, v) {
  const c = v * s, x = c * (1 - Math.abs(((h / 60) % 2) - 1)), m = v - c;
  const [r, g, b] = h < 60 ? [c, x, 0] : h < 120 ? [x, c, 0] : h < 180 ? [0, c, x] : h < 240 ? [0, x, c] : h < 300 ? [x, 0, c] : [c, 0, x];
  return [(r + m) * 255, (g + m) * 255, (b + m) * 255].map(Math.round);
}
const lerp = (a, b, t) => a.map((v, i) => Math.round(v + (b[i] - v) * t));
const rgbCss = ([r, g, b]) => `rgb(${r}, ${g}, ${b})`;
const FALLBACK_AURA = [255, 59, 48];
const PRIMARY_SOFT = [255, 107, 107];

function accentFor(aura) {
  let [h, s] = rgbToHsv(...aura);
  let base = aura;
  if (s < 0.28) base = lerp(aura, PRIMARY_SOFT, 0.7);
  let v;
  [h, s, v] = rgbToHsv(...base);
  s = Math.min(Math.max(s, 0.35), 0.75);
  v = Math.max(v, 0.85);
  return hsvToRgb(h, s, v);
}

const auraCache = new Map();
function auraFromImage(img) {
  const c = document.createElement('canvas');
  c.width = c.height = 32;
  const ctx = c.getContext('2d', { willReadFrequently: true });
  ctx.drawImage(img, 0, 0, 32, 32);
  const px = ctx.getImageData(0, 0, 32, 32).data;
  // "Vibrante": cubetas de tono ponderadas por saturación × brillo.
  const bins = Array.from({ length: 12 }, () => ({ w: 0, r: 0, g: 0, b: 0 }));
  let dom = { w: 0, r: 0, g: 0, b: 0 };
  for (let i = 0; i < px.length; i += 4) {
    const r = px[i], g = px[i + 1], b = px[i + 2];
    const [h, s, v] = rgbToHsv(r, g, b);
    dom.r += r; dom.g += g; dom.b += b; dom.w++;
    if (s < 0.3 || v < 0.3) continue;
    const w = s * v * s;
    const bin = bins[Math.floor(h / 30) % 12];
    bin.w += w; bin.r += r * w; bin.g += g * w; bin.b += b * w;
  }
  const best = bins.reduce((a, b) => (b.w > a.w ? b : a));
  if (best.w > 2) return [best.r / best.w, best.g / best.w, best.b / best.w].map(Math.round);
  // Portada apagada: dominante con algo más de saturación.
  const [h, s, v] = rgbToHsv(dom.r / dom.w, dom.g / dom.w, dom.b / dom.w);
  return hsvToRgb(h, Math.min(s * 1.25, 1), Math.min(v * 1.05, 1));
}

function setAura(rgb) {
  const root = document.documentElement.style;
  root.setProperty('--aura', rgbCss(rgb));
  root.setProperty('--accent', rgbCss(accentFor(rgb)));
}

function updateAuraFor(albumId) {
  const art = $('#backdrop-art');
  if (!albumId) { setAura(FALLBACK_AURA); art.classList.remove('on'); return; }
  if (auraCache.has(albumId)) {
    const c = auraCache.get(albumId);
    setAura(c || FALLBACK_AURA);
  }
  const img = new Image();
  img.onload = () => {
    art.style.backgroundImage = `url("${img.src}")`;
    art.classList.add('on');
    if (!auraCache.has(albumId)) {
      let c = null;
      try { c = auraFromImage(img); } catch { /* canvas no disponible */ }
      auraCache.set(albumId, c);
      if (player.current()?.al === albumId) setAura(c || FALLBACK_AURA);
    }
  };
  img.onerror = () => { auraCache.set(albumId, null); setAura(FALLBACK_AURA); art.classList.remove('on'); };
  img.src = artUrl(albumId, 160);
}

/* ------------------------------------------------------------ Utilidad */

function fmtTime(sec) {
  if (!isFinite(sec) || sec < 0) sec = 0;
  sec = Math.floor(sec);
  const h = Math.floor(sec / 3600), m = Math.floor((sec % 3600) / 60), s = sec % 60;
  return h ? `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}` : `${m}:${String(s).padStart(2, '0')}`;
}
function fmtTotal(ms) {
  const min = Math.round(ms / 60000);
  if (min < 60) return `${min} min`;
  return `${Math.floor(min / 60)} h ${min % 60} min`;
}
const plural = (n, one, many) => `${n} ${n === 1 ? one : many}`;
function artistCountLabel(albums, songs) {
  const parts = [];
  if (albums > 0) parts.push(plural(albums, 'álbum', 'álbumes'));
  if (songs > 0) parts.push(plural(songs, 'canción', 'canciones'));
  return parts.join(' + ');
}
function shuffled(arr) {
  const a = arr.slice();
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}
let toastTimer = 0;
function toast(msg) {
  const t = $('#toast');
  t.textContent = msg;
  t.classList.remove('hidden');
  t.style.animation = 'none'; void t.offsetWidth; t.style.animation = '';
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.add('hidden'), 2600);
}
function coverEl(albumId, label, extraCls = '', size = 260) {
  const c = el('div', 'cover ' + extraCls);
  const ph = el('div', 'ph', label || '');
  c.appendChild(ph);
  if (albumId) {
    const img = el('img');
    img.loading = 'lazy';
    img.decoding = 'async';
    img.alt = '';
    img.onload = () => { img.classList.add('ok'); ph.remove(); };
    img.onerror = () => img.remove();
    img.src = artUrl(albumId, size);
    c.appendChild(img);
  }
  return c;
}
function smallArt(albumId) {
  const d = el('div', 'tr-art');
  if (albumId) {
    const img = el('img');
    img.loading = 'lazy';
    img.alt = '';
    img.onerror = () => img.remove();
    img.src = artUrl(albumId, 48);
    d.appendChild(img);
  }
  return d;
}
const songArtistName = (s) => (s.ar && s.ar[0]) || s.a || 'Desconocido';
/* "A feat. B & C" -> trozos de texto con el artista de cada nombre, para que
   cada uno abra su propio perfil (misma regla que Artists.segments). */
function artistSegments(raw, names) {
  if (!raw) return [];
  if (!names || !names.length) return [[raw, null]];
  const low = raw.toLowerCase();
  const out = [];
  let cur = 0;
  for (const n of names) {
    const i = low.indexOf(n.toLowerCase(), cur);
    if (i < 0) return names.flatMap((x, k) => (k ? [[', ', null], [x, x]] : [[x, x]]));
    if (i > cur) out.push([raw.slice(cur, i), null]);
    out.push([raw.slice(i, i + n.length), n]);
    cur = i + n.length;
  }
  if (cur < raw.length) out.push([raw.slice(cur), null]);
  return out;
}
/** Nodo con un enlace por artista de la canción. */
function artistLinks(s, cls) {
  const box = el(cls === 'a' ? 'span' : 'div', cls === 'a' ? null : cls);
  if (!s.a) { box.textContent = 'Desconocido'; return box; }
  for (const [text, name] of artistSegments(s.a, s.ar)) {
    if (!name) { box.append(text); continue; }
    box.appendChild(artistLink(name)).textContent = text;
  }
  return box;
}
const artistHref = (name) => '#/artist/' + encodeURIComponent(name);
/* Foto del artista: la portada de su primer álbum (o de su primera canción suelta). */
const artistCover = (ar) => (ar.al && ar.al[0]) || lib.songs.get(ar.lo && ar.lo[0])?.al || null;
function artistLink(name, cls) {
  const a = el('a', cls, name);
  a.href = artistHref(name);
  a.onclick = (e) => e.stopPropagation();
  return a;
}

/* ----------------------------------------------------------- Reproductor */

const audioMain = $('#audio');
const audioAlt = new Audio();
audioAlt.preload = 'auto';
/** Elemento que suena ahora; durante un crossfade se alterna con el otro. */
let audio = audioMain;
let baseVolume = 1;

/* Crossfade: la siguiente canción entra en el otro <audio> mientras esta se apaga. */
const xfade = {
  timer: 0,
  old: null,
  secs() { return settings.crossfade; },
  nextIndex() {
    if (player.loop === 'one') return -1;
    if (player.index < player.queue.length - 1) return player.index + 1;
    return player.loop === 'all' ? 0 : -1;
  },
  maybeStart() {
    const x = this.secs();
    if (!x || this.timer || audio.paused || sync.applying) return;
    const d = audio.duration;
    if (!d || !isFinite(d) || d < x * 2 + 2) return;
    const left = d - audio.currentTime;
    if (left > x || left < 0.4) return;
    const ni = this.nextIndex();
    if (ni >= 0) this.start(ni, left);
  },
  start(ni, secs) {
    const old = audio;
    const fresh = old === audioMain ? audioAlt : audioMain;
    // Vinculado: el móvil (en silencio) pasa a la siguiente a la vez.
    sync.send('next');
    this.old = old;
    audio = fresh;
    player.index = ni;
    const s = player.current();
    fresh.muted = old.muted;
    fresh.volume = 0;
    fresh.src = streamUrl(s.id);
    fresh.play().catch(() => {});
    ui.updateNow();
    lyrics.load(s);
    player.changed();
    const t0 = performance.now(), ms = secs * 1000;
    // setInterval y no rAF: sigue funcionando con la pestaña en segundo plano.
    this.timer = setInterval(() => {
      const t = Math.min(1, (performance.now() - t0) / ms);
      fresh.volume = baseVolume * Math.sin(t * Math.PI / 2);
      old.volume = baseVolume * Math.cos(t * Math.PI / 2);
      if (t >= 1) this.stop();
    }, 40);
  },
  /** Termina el fundido ya: calla la anterior y deja la nueva a volumen normal. */
  stop() {
    if (!this.timer) return;
    clearInterval(this.timer);
    this.timer = 0;
    const old = this.old;
    this.old = null;
    old.pause();
    old.removeAttribute('src');
    old.load();
    audio.volume = baseVolume;
  },
};

const player = {
  queue: [], // ids en orden de reproducción
  original: null, // orden previo al aleatorio
  index: -1,
  shuffle: false,
  loop: 'all', // off | all | one
  label: '',

  current() { return lib.songs.get(this.queue[this.index]); },

  play(ids, start = 0, { label = '', shuffle = false } = {}) {
    ids = ids.filter((id) => lib.songs.has(id));
    if (!ids.length) return;
    if (shuffle) {
      const first = ids[Math.floor(Math.random() * ids.length)];
      this.original = ids.slice();
      this.queue = [first, ...shuffled(ids.filter((x) => x !== first))];
      this.index = 0;
      this.shuffle = true;
    } else {
      this.original = null;
      this.shuffle = false;
      this.queue = ids.slice();
      this.index = Math.min(Math.max(start, 0), ids.length - 1);
    }
    this.label = label;
    sync.send('queue', { ids: this.original || this.queue, index: (this.original || this.queue).indexOf(this.queue[this.index]), label, shuffle: this.shuffle, autoPlay: true });
    this.load(true);
    this.changed();
  },

  load(autoplay, at = 0) {
    xfade.stop();
    const s = this.current();
    if (!s) { audio.removeAttribute('src'); audio.load(); ui.updateNow(); return; }
    audio.src = streamUrl(s.id);
    if (at > 0) {
      const a = audio;
      a.addEventListener('loadedmetadata', () => { a.currentTime = at; }, { once: true });
    }
    if (autoplay) audio.play().catch(() => { /* el navegador exige un gesto */ });
    ui.updateNow();
    lyrics.load(s);
  },

  toggle() {
    if (!this.current()) {
      const ids = lib.albumOrder.flatMap((a) => lib.albums.get(a).songs);
      this.play(ids, 0, { label: 'Aleatorio Todo', shuffle: true });
      return;
    }
    this.setPlaying(audio.paused);
  },

  setPlaying(on) {
    if (!on) xfade.stop();
    if (on) audio.play().catch(() => {}); else audio.pause();
    sync.send(on ? 'play' : 'pause');
  },

  seek(sec) {
    if (!this.current()) return;
    xfade.stop();
    sec = Math.max(0, Math.min(audio.duration || sec, sec));
    audio.currentTime = sec;
    sync.send('seek', { ms: Math.round(sec * 1000) });
  },

  next(auto = false) {
    if (!this.queue.length) return;
    // Vinculado: el móvil decide la siguiente; aquí solo se espera su estado.
    if (auto && sync.on) return;
    if (!auto) sync.send('next');
    if (auto && this.loop === 'one') { audio.currentTime = 0; audio.play(); return; }
    if (this.index < this.queue.length - 1) this.index++;
    else if (this.loop === 'all' || !auto) this.index = 0;
    else { audio.pause(); audio.currentTime = 0; this.save(); return; }
    this.load(true);
    this.changed();
  },

  prev() {
    if (!this.queue.length) return;
    sync.send('prev');
    if (audio.currentTime > 3) { audio.currentTime = 0; return; }
    this.index = this.index > 0 ? this.index - 1 : (this.loop === 'all' ? this.queue.length - 1 : 0);
    this.load(true);
    this.changed();
  },

  jump(i) {
    if (i < 0 || i >= this.queue.length) return;
    sync.send('jump', { index: i });
    this.index = i;
    this.load(true);
    this.changed();
  },

  /* Activar: baraja lo que queda tras la actual; desactivar: orden original. */
  toggleShuffle() {
    const cur = this.queue[this.index];
    if (!cur) { this.shuffle = !this.shuffle; this.changed(); return; }
    if (!this.shuffle) {
      this.original = this.queue.slice();
      const rest = this.queue.filter((_, i) => i !== this.index);
      this.queue = [cur, ...shuffled(rest)];
      this.index = 0;
      this.shuffle = true;
    } else {
      const base = this.original && this.original.length ? this.original.filter((id) => this.queue.includes(id)) : this.queue.slice();
      for (const id of this.queue) if (!base.includes(id)) base.push(id);
      this.queue = base;
      this.index = Math.max(0, base.indexOf(cur));
      this.original = null;
      this.shuffle = false;
    }
    sync.send('shuffle', { on: this.shuffle });
    toast(this.shuffle ? 'Aleatorio activado' : 'Orden original');
    this.changed();
  },

  cycleLoop() {
    this.loop = this.loop === 'all' ? 'one' : this.loop === 'one' ? 'off' : 'all';
    sync.send('loop', { mode: { off: 0, all: 1, one: 2 }[this.loop] });
    toast(this.loop === 'all' ? 'Repetir todo' : this.loop === 'one' ? 'Repetir canción' : 'Sin repetir');
    this.changed();
  },

  playNext(ids) {
    ids = ids.filter((id) => lib.songs.has(id));
    if (!ids.length) return;
    if (!this.current()) { this.play(ids); return; }
    sync.send('addNext', { ids });
    this.queue.splice(this.index + 1, 0, ...ids);
    if (this.original) this.original.push(...ids);
    toast(ids.length === 1 ? 'Sonará a continuación' : `${ids.length} canciones a continuación`);
    this.changed();
  },

  enqueue(ids) {
    ids = ids.filter((id) => lib.songs.has(id));
    if (!ids.length) return;
    if (!this.current()) { this.play(ids); return; }
    sync.send('addEnd', { ids });
    this.queue.push(...ids);
    if (this.original) this.original.push(...ids);
    toast(ids.length === 1 ? 'Añadida a la cola' : `${ids.length} canciones añadidas a la cola`);
    this.changed();
  },

  remove(i) {
    sync.send('remove', { index: i });
    if (i === this.index) {
      this.queue.splice(i, 1);
      if (this.index >= this.queue.length) this.index = this.queue.length - 1;
      this.load(!audio.paused);
    } else {
      this.queue.splice(i, 1);
      if (i < this.index) this.index--;
    }
    this.changed();
  },

  move(from, to) {
    if (from === to) return;
    sync.send('move', { from, to });
    const [id] = this.queue.splice(from, 1);
    this.queue.splice(to, 0, id);
    if (this.index === from) this.index = to;
    else if (from < this.index && to >= this.index) this.index--;
    else if (from > this.index && to <= this.index) this.index++;
    this.changed();
  },

  changed() {
    ui.updateControls();
    ui.renderQueue();
    ui.markPlaying();
    this.save();
  },

  save() {
    store.set('player', {
      queue: this.queue, original: this.original, index: this.index, shuffle: this.shuffle,
      loop: this.loop, label: this.label, time: audio.currentTime || 0,
    });
  },

  restore() {
    const p = store.get('player', null);
    if (!p || !Array.isArray(p.queue)) return;
    const curId = p.queue[p.index];
    this.queue = p.queue.filter((id) => lib.songs.has(id));
    this.original = Array.isArray(p.original) ? p.original.filter((id) => lib.songs.has(id)) : null;
    this.index = Math.max(0, this.queue.indexOf(curId));
    this.shuffle = !!p.shuffle;
    this.loop = ['off', 'all', 'one'].includes(p.loop) ? p.loop : 'all';
    this.label = p.label || '';
    if (this.queue.length) this.load(false, this.queue[this.index] === curId ? p.time : 0);
    this.changed();
  },
};

/** Eventos de ambos <audio>, pero solo del que suena ahora. */
function onAudio(type, fn) {
  for (const a of [audioMain, audioAlt]) a.addEventListener(type, (e) => { if (e.target === audio) fn(e); });
}
onAudio('ended', () => player.next(true));
onAudio('play', () => ui.updateControls());
onAudio('pause', () => { ui.updateControls(); player.save(); });
onAudio('timeupdate', () => { ui.updateProgress(); lyrics.tick(); xfade.maybeStart(); });
onAudio('durationchange', () => ui.updateProgress());
onAudio('error', () => {
  if (!audio.getAttribute('src')) return;
  const code = audio.error && audio.error.code;
  toast(code === 4 ? 'El navegador no puede reproducir este formato' : 'No se pudo reproducir la canción');
});
setInterval(() => { if (!audio.paused) player.save(); }, 5000);
window.addEventListener('beforeunload', () => player.save());
// Al cerrar la pestaña el móvil recupera el sonido sin esperar al plazo.
window.addEventListener('pagehide', () => {
  if (!sync.on) return;
  try {
    fetch('/api/playback', { method: 'POST', keepalive: true, headers: { 'X-Requested-With': '8th', 'Content-Type': 'application/json' }, body: '{"cmd":"unlink"}' });
  } catch { /* sin red */ }
});

/* --------------------------------------------------------- Media Session */

function updateMediaSession(s) {
  if (!('mediaSession' in navigator)) return;
  if (!s) { navigator.mediaSession.metadata = null; return; }
  const album = lib.albums.get(s.al);
  try {
    navigator.mediaSession.metadata = new MediaMetadata({
      title: s.t, artist: s.a || '', album: album ? album.name : '',
      artwork: s.al ? [{ src: new URL(artUrl(s.al, 512 / DPR), location.href).href, sizes: '512x512' }] : [],
    });
  } catch { /* MediaMetadata no disponible */ }
}
if ('mediaSession' in navigator) {
  const ms = navigator.mediaSession;
  const set = (a, fn) => { try { ms.setActionHandler(a, fn); } catch { /* acción no soportada */ } };
  set('play', () => player.setPlaying(true));
  set('pause', () => player.setPlaying(false));
  set('previoustrack', () => player.prev());
  set('nexttrack', () => player.next());
  set('seekto', (d) => { if (d.seekTime != null) player.seek(d.seekTime); });
  set('seekbackward', (d) => player.seek(audio.currentTime - (d.seekOffset || 10)));
  set('seekforward', (d) => player.seek(audio.currentTime + (d.seekOffset || 10)));
}

/* --------------------------------------------------------------- Letras */

const lyrics = {
  songId: null,
  lines: null, // [{t, x}]
  synced: false,
  state: 'idle', // idle | loading | none | ready | fetching
  curIdx: -1,
  userScrollUntil: 0,

  async load(s, fetchIt = false) {
    this.songId = s.id;
    this.lines = null;
    this.curIdx = -1;
    this.state = fetchIt ? 'fetching' : 'loading';
    this.render();
    try {
      const r = await api(`/api/lyrics/${s.id}${fetchIt ? '?fetch=1' : ''}`);
      if (this.songId !== s.id) return;
      if (r.found) {
        this.lines = r.lines;
        this.synced = r.synced;
        this.state = 'ready';
      } else {
        this.state = 'none';
        if (fetchIt) toast('No se encontró la letra');
      }
    } catch {
      if (this.songId === s.id) this.state = 'none';
    }
    this.render();
  },

  container() { return $('#lyrics'); },

  render() {
    const box = this.container();
    if (!box) return;
    box.replaceChildren();
    box.classList.toggle('plain', this.state === 'ready' && !this.synced);
    const s = player.current();
    if (!s) {
      box.appendChild(el('div', 'lyrics-empty', 'Elige algo para escuchar.'));
      return;
    }
    if (this.state === 'loading' || this.state === 'fetching') {
      box.appendChild(el('div', 'lyrics-empty', this.state === 'fetching' ? 'Buscando letra…' : ''));
      return;
    }
    if (this.state === 'none' || !this.lines) {
      const d = el('div', 'lyrics-empty');
      d.appendChild(el('div', null, 'Esta canción no tiene letra guardada.'));
      const b = el('button', 'pill primary', 'Buscar letra');
      b.onclick = () => this.load(s, true);
      d.appendChild(b);
      box.appendChild(d);
      return;
    }
    const track = el('div', 'lyrics-track');
    this.lines.forEach((l) => {
      const p = el('div', 'lyric', l.x || '♪');
      if (this.synced) p.onclick = () => { player.seek(l.t / 1000 + 0.01); if (audio.paused) player.setPlaying(true); this.userScrollUntil = 0; };
      track.appendChild(p);
    });
    box.appendChild(track);
    box.classList.toggle('synced', this.synced);
    cancelAnimationFrame(this.anim);
    box.scrollTop = 0;
    this.curIdx = -1;
    this.tick(true);
  },

  /* La letra es un scroll normal (rueda, trackpad, barra): el paso de una
     frase a otra anima scrollTop con requestAnimationFrame. Si el usuario
     se mueve por ella, se respeta unos segundos y luego vuelve a la actual. */
  anim: 0,
  recenterTimer: 0,
  place(target, animate) {
    const box = this.container();
    if (!box) return;
    cancelAnimationFrame(this.anim);
    target = Math.max(0, Math.min(box.scrollHeight - box.clientHeight, target));
    const from = box.scrollTop;
    if (!animate || Math.abs(target - from) < 1) { box.scrollTop = target; return; }
    const dur = Math.min(900, 520 + Math.abs(target - from) * 0.5);
    const t0 = performance.now();
    const ease = (t) => 1 - Math.pow(1 - t, 4);
    const step = (now) => {
      const t = Math.min(1, (now - t0) / dur);
      box.scrollTop = from + (target - from) * ease(t);
      if (t < 1) this.anim = requestAnimationFrame(step);
    };
    this.anim = requestAnimationFrame(step);
  },
  centerOffset(idx) {
    const box = this.container();
    const line = this.track()?.children[Math.max(idx, 0)];
    if (!line) return 0;
    return line.offsetTop + line.offsetHeight / 2 - box.clientHeight * 0.42;
  },
  userScrolled() {
    cancelAnimationFrame(this.anim);
    this.userScrollUntil = Date.now() + 3500;
    clearTimeout(this.recenterTimer);
    this.recenterTimer = setTimeout(() => { this.userScrollUntil = 0; this.place(this.centerOffset(this.curIdx), true); }, 3600);
  },
  track() {
    const t = this.container()?.firstElementChild;
    return t && t.classList.contains('lyrics-track') ? t : null;
  },

  tick(force = false) {
    if (!this.synced || !this.lines) return;
    const track = this.track();
    if (!track) return;
    const ms = audio.currentTime * 1000 + 150;
    let idx = -1;
    let lo = 0, hi = this.lines.length - 1;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if (this.lines[mid].t <= ms) { idx = mid; lo = mid + 1; } else hi = mid - 1;
    }
    if (idx === this.curIdx && !force) return;
    const far = Math.abs(idx - this.curIdx) > 3;
    this.curIdx = idx;
    const nodes = track.children;
    for (let i = 0; i < nodes.length; i++) {
      nodes[i].classList.toggle('cur', i === idx);
      nodes[i].classList.toggle('past', i < idx);
    }
    if (Date.now() < this.userScrollUntil) return;
    this.place(this.centerOffset(idx), !force && !far);
  },
};

/* ----------------------------------------------------------------- UI */

const ui = {
  updateNow() {
    const s = player.current();
    $('#p-title').textContent = s ? s.t : 'Nada sonando';
    $('#p-artist').replaceChildren(...(s ? [artistLinks(s, 'a')] : []));
    const art = $('#p-art');
    art.replaceChildren();
    if (s && s.al) {
      const img = el('img');
      img.alt = '';
      img.onerror = () => img.remove();
      img.src = artUrl(s.al, 72);
      art.appendChild(img);
    }
    document.title = s ? `${s.t} · ${s.a || ''} — 8th` : '8th';
    updateAuraFor(s && s.al);
    updateMediaSession(s);
    if (router.current === 'now') views.now.refresh();
    this.markPlaying();
  },

  updateControls() {
    const playing = !audio.paused && !!player.current();
    $('#btn-play use').setAttribute('href', playing ? '#i-pause' : '#i-play');
    $('#btn-play').title = playing ? 'Pausa (espacio)' : 'Reproducir (espacio)';
    $('#btn-shuffle').classList.toggle('on', player.shuffle);
    const loop = $('#btn-loop');
    loop.classList.toggle('on', player.loop !== 'off');
    $('use', loop).setAttribute('href', player.loop === 'one' ? '#i-repeat-one' : '#i-repeat');
    loop.title = { all: 'Repetir todo (R)', one: 'Repetir canción (R)', off: 'Sin repetir (R)' }[player.loop];
    if ('mediaSession' in navigator) navigator.mediaSession.playbackState = playing ? 'playing' : 'paused';
  },

  seeking: false,
  updateProgress() {
    const d = audio.duration, t = audio.currentTime;
    $('#t-cur').textContent = fmtTime(t);
    $('#t-dur').textContent = fmtTime(d || (player.current()?.d || 0) / 1000);
    if (this.seeking) return;
    const seek = $('#seek');
    const v = d ? Math.round((t / d) * 1000) : 0;
    seek.value = v;
    seek.style.setProperty('--pct', v / 10 + '%');
  },

  markPlaying() {
    const cur = player.current();
    document.querySelectorAll('.tr[data-id]').forEach((r) => r.classList.toggle('playing', !!cur && r.dataset.id === cur.id));
    document.querySelectorAll('.cell[data-album]').forEach((c) => c.classList.toggle('playing', !!cur && c.dataset.album === cur.al));
    document.querySelectorAll('.cell[data-song]').forEach((c) => c.classList.toggle('playing', !!cur && c.dataset.song === cur.id));
  },

  renderQueue() {
    const panel = $('#queue-panel');
    if (panel.classList.contains('hidden')) return;
    const list = $('#queue-list');
    list.replaceChildren();
    if (!player.queue.length) {
      list.appendChild(el('div', 'empty-state', 'La cola está vacía'));
      return;
    }
    const addItem = (i) => {
      const s = lib.songs.get(player.queue[i]);
      if (!s) return;
      const row = el('div', 'q-item' + (i === player.index ? ' cur' : '') + (i < player.index ? ' past' : ''));
      row.draggable = true;
      row.dataset.i = i;
      row.appendChild(smallArt(s.al));
      const main = el('div', 'tr-main');
      main.appendChild(el('div', 'tr-title', s.t));
      main.appendChild(el('div', 'tr-sub', s.a || 'Desconocido'));
      row.appendChild(main);
      const x = el('button', 'icon-btn q-x');
      x.title = 'Quitar de la cola';
      x.appendChild(svg('i-close'));
      x.onclick = (e) => { e.stopPropagation(); player.remove(i); };
      row.appendChild(x);
      row.onclick = () => player.jump(i);
      row.oncontextmenu = (e) => songMenu(e, [s.id], { queueIndex: i });
      list.appendChild(row);
    };
    list.appendChild(el('div', 'q-label', player.label ? `Reproduciendo · ${player.label}` : 'Reproduciendo'));
    addItem(player.index);
    if (player.index < player.queue.length - 1) {
      list.appendChild(el('div', 'q-label', 'A continuación'));
      for (let i = player.index + 1; i < player.queue.length; i++) addItem(i);
    }
    if (player.index > 0) {
      list.appendChild(el('div', 'q-label', 'Ya escuchadas'));
      for (let i = 0; i < player.index; i++) addItem(i);
    }
    list.querySelector('.q-item.cur')?.scrollIntoView({ block: 'nearest' });
  },

  toggleQueue(force) {
    const panel = $('#queue-panel');
    const show = force ?? panel.classList.contains('hidden');
    panel.classList.toggle('hidden', !show);
    $('#btn-queue').classList.toggle('on', show);
    if (show) this.renderQueue();
  },
};

/* Arrastrar para reordenar la cola. */
(() => {
  const list = $('#queue-list');
  let from = -1;
  const clear = () => list.querySelectorAll('.drop-before,.drop-after').forEach((n) => n.classList.remove('drop-before', 'drop-after'));
  list.addEventListener('dragstart', (e) => {
    const item = e.target.closest('.q-item');
    if (!item) return;
    from = +item.dataset.i;
    item.classList.add('dragging');
    e.dataTransfer.effectAllowed = 'move';
    e.dataTransfer.setData('text/plain', String(from));
  });
  list.addEventListener('dragover', (e) => {
    const item = e.target.closest('.q-item');
    if (!item || from < 0) return;
    e.preventDefault();
    clear();
    const r = item.getBoundingClientRect();
    item.classList.add(e.clientY < r.top + r.height / 2 ? 'drop-before' : 'drop-after');
  });
  list.addEventListener('drop', (e) => {
    const item = e.target.closest('.q-item');
    if (!item || from < 0) return;
    e.preventDefault();
    let to = +item.dataset.i;
    const after = item.classList.contains('drop-after');
    if (after) to++;
    if (from < to) to--;
    clear();
    player.move(from, to);
    from = -1;
  });
  list.addEventListener('dragend', () => { clear(); from = -1; list.querySelectorAll('.dragging').forEach((n) => n.classList.remove('dragging')); });
})();

/* ------------------------------------------------------- Menú contextual */

const menu = $('#menu');
function openMenu(e, items) {
  e.preventDefault();
  menu.replaceChildren();
  for (const it of items) {
    if (it === '-') { menu.appendChild(el('hr')); continue; }
    if (it.head) { menu.appendChild(el('div', 'menu-head', it.head)); continue; }
    const b = el('button', null, it.label);
    b.onclick = () => { closeMenu(); it.run(); };
    menu.appendChild(b);
  }
  menu.classList.remove('hidden');
  const w = menu.offsetWidth, h = menu.offsetHeight;
  menu.style.left = Math.min(e.clientX, innerWidth - w - 8) + 'px';
  menu.style.top = Math.min(e.clientY, innerHeight - h - 8) + 'px';
}
function closeMenu() { menu.classList.add('hidden'); }
document.addEventListener('click', (e) => { if (!menu.contains(e.target)) closeMenu(); });
document.addEventListener('scroll', closeMenu, true);
window.addEventListener('blur', closeMenu);

function songMenu(e, ids, { context = null, index = 0, queueIndex = null, playlist = null } = {}) {
  const s = lib.songs.get(ids[0]);
  const at = pointOf(e);
  const items = [];
  if (queueIndex != null) {
    items.push({ label: 'Reproducir', run: () => player.jump(queueIndex) });
    items.push({ label: 'Quitar de la cola', run: () => player.remove(queueIndex) });
  } else {
    items.push({ label: 'Reproducir', run: () => (context ? player.play(context.ids, index, { label: context.label }) : player.play(ids)) });
    items.push({ label: 'Reproducir a continuación', run: () => player.playNext(ids) });
    items.push({ label: 'Añadir a la cola', run: () => player.enqueue(ids) });
  }
  items.push('-');
  items.push({ label: 'Añadir a playlist…', run: () => addToPlaylistMenu(at, ids) });
  if (playlist) items.push({ label: 'Quitar de la playlist', run: () => playlists.removeSongs(playlist, ids) });
  if (s) {
    items.push('-');
    if (s.al) items.push({ label: 'Ir al álbum', run: () => router.go('#/album/' + s.al) });
    const names = s.ar && s.ar.length ? s.ar : [songArtistName(s)];
    for (const n of names) items.push({ label: names.length > 1 ? `Ir a ${n}` : 'Ir al artista', run: () => router.go(artistHref(n)) });
  }
  openMenu(e, items);
}

const pointOf = (e) => ({ clientX: e.clientX, clientY: e.clientY, preventDefault() {} });

/* Segundo menú en el mismo sitio: a qué playlist van [ids]. Se abre tras el
   clic que cerró el primero (si no, ese mismo clic lo cerraría). */
function addToPlaylistMenu(at, ids) {
  const items = [{ head: 'Añadir a playlist' }, { label: 'Nueva playlist…', run: () => playlists.create(ids) }];
  if (lib.playlists.length) items.push('-');
  for (const p of lib.playlists) items.push({ label: p.name, run: () => playlists.add(p.id, ids) });
  setTimeout(() => openMenu(at, items));
}

/* ------------------------------------------------------------- Diálogos */

/* Diálogo modal: con `value` pide un texto (devuelve el texto o null); sin
   él, confirma (true o null). Intro acepta, Esc cancela. */
const dialog = {
  open: false,
  show({ title, text = '', value = null, ok = 'Aceptar', danger = false, placeholder = '' }) {
    return new Promise((resolve) => {
      const wrap = el('div', 'modal');
      wrap.setAttribute('role', 'dialog');
      wrap.setAttribute('aria-modal', 'true');
      const card = el('div', 'modal-card glass-popup dialog-card');
      const head = el('header');
      head.appendChild(el('h2', null, title));
      card.appendChild(head);
      if (text) card.appendChild(el('p', null, text));
      let input = null;
      if (value != null) {
        input = el('input', 'text-input');
        input.type = 'text';
        input.value = value;
        input.placeholder = placeholder;
        input.maxLength = 120;
        input.spellcheck = false;
        input.autocomplete = 'off';
        card.appendChild(input);
      }
      const acts = el('div', 'dialog-actions');
      const cancel = el('button', 'pill', 'Cancelar');
      const okBtn = el('button', 'pill ' + (danger ? 'danger' : 'primary'), ok);
      acts.append(cancel, okBtn);
      card.appendChild(acts);
      wrap.appendChild(card);
      const prevFocus = document.activeElement;
      const done = (v) => {
        document.removeEventListener('keydown', onKey, true);
        wrap.remove();
        this.open = false;
        prevFocus?.focus?.({ preventScroll: true });
        resolve(v);
      };
      const submit = () => {
        if (!input) return done(true);
        const v = input.value.trim();
        if (v) done(v); else input.focus();
      };
      // En captura: los atajos globales (espacio, flechas…) no se disparan detrás.
      const onKey = (e) => {
        e.stopPropagation();
        if (e.key === 'Escape') { e.preventDefault(); done(null); }
        else if (e.key === 'Enter') { e.preventDefault(); if (e.target === cancel) done(null); else submit(); }
      };
      document.addEventListener('keydown', onKey, true);
      wrap.addEventListener('mousedown', (e) => { if (e.target === wrap) done(null); });
      cancel.onclick = () => done(null);
      okBtn.onclick = submit;
      closeMenu();
      document.body.appendChild(wrap);
      this.open = true;
      if (input) { input.focus(); input.select(); } else okBtn.focus();
    });
  },
};

/* ------------------------------------------------------------ Playlists */

/* Las playlists viven en el móvil: cada cambio va a la API y la respuesta
   trae la lista ya guardada, que se pinta tal cual. */
const playlists = {
  byId: (id) => lib.playlists.find((p) => p.id === id),

  async edit(body) {
    try {
      const r = await api('/api/playlists', { method: 'POST', body });
      lib.playlists = r.playlists;
      renderSidebar();
      if (router.current === 'playlist') router.render();
      return r;
    } catch (e) {
      if (e instanceof Unauthorized) return null;
      if (e.status === 404) {
        toast('Esa playlist ya no existe en el móvil');
        loadLibrary().then(() => router.render()).catch(() => {});
      } else if (e.status) {
        toast('No se pudo guardar la playlist');
      }
      return null;
    }
  },

  async create(ids = []) {
    const name = await dialog.show({ title: 'Nueva playlist', value: '', placeholder: 'Nombre', ok: 'Crear' });
    if (!name) return;
    const r = await this.edit({ op: 'create', name, ids });
    if (!r) return;
    if (ids.length) toast(`Añadida a la nueva playlist ${name}`);
    else router.go('#/playlist/' + r.id);
  },

  async add(id, ids) {
    const p = this.byId(id);
    if (!p) return;
    const fresh = [...new Set(ids)].filter((x) => !p.songs.includes(x));
    if (!fresh.length) { toast(`Ya estaba en ${p.name}`); return; }
    if (!(await this.edit({ op: 'add', id, ids: fresh }))) return;
    toast(ids.length === 1 ? `Añadida a ${p.name}` : `${plural(fresh.length, 'canción añadida', 'canciones añadidas')} a ${p.name}`);
  },

  removeSongs(id, ids) { return this.edit({ op: 'remove', id, ids }); },
  order(id, ids) { return this.edit({ op: 'order', id, ids }); },
  move(id, to) { return this.edit({ op: 'move', id, to }); },

  async rename(id) {
    const p = this.byId(id);
    if (!p) return;
    const name = await dialog.show({ title: 'Renombrar playlist', value: p.name, ok: 'Guardar' });
    if (!name || name === p.name) return;
    await this.edit({ op: 'rename', id, name });
  },

  async remove(id) {
    const p = this.byId(id);
    if (!p) return;
    const ok = await dialog.show({
      title: 'Eliminar playlist',
      text: `«${p.name}» se borra también en el móvil. Las canciones no se tocan.`,
      ok: 'Eliminar',
      danger: true,
    });
    if (!ok || !(await this.edit({ op: 'delete', id }))) return;
    toast(`Playlist eliminada: ${p.name}`);
    if (location.hash === '#/playlist/' + id) router.go('#/albums');
  },

  menu(e, id) {
    const p = this.byId(id);
    if (!p) return;
    openMenu(e, [
      { label: 'Reproducir', run: () => p.songs.length && player.play(p.songs, 0, { label: p.name }) },
      { label: 'Aleatorio', run: () => p.songs.length && player.play(p.songs, 0, { label: `${p.name} (Aleatorio)`, shuffle: true }) },
      { label: 'Añadir a la cola', run: () => player.enqueue(p.songs) },
      '-',
      { label: 'Renombrar…', run: () => this.rename(id) },
      { label: 'Eliminar…', run: () => this.remove(id) },
    ]);
  },
};

/* Arrastre en curso (canciones, una fila de playlist o una playlist de la
   barra lateral). Durante el dragover el navegador no deja leer los datos:
   se guardan aquí. */
const drag = {
  state: null,
  start(e, state, label = '') {
    this.state = state;
    e.dataTransfer.effectAllowed = 'copyMove';
    e.dataTransfer.setData('text/plain', label);
  },
  end() {
    this.state = null;
    document.querySelectorAll('.dragging, .drop-before, .drop-after, .drop-target')
      .forEach((n) => n.classList.remove('dragging', 'drop-before', 'drop-after', 'drop-target'));
  },
};
document.addEventListener('dragend', () => drag.end());

/* ------------------------------------------------------- Listas de canciones */

/**
 * Lista de canciones. Doble clic (o Intro) reproduce desde esa fila en el
 * contexto de la lista; clic derecho abre el menú. Se pinta por tandas para
 * que bibliotecas grandes no bloqueen.
 */
function trackList(ids, { kind = 'full', label = '', lyricLines = null, sortable = false, albumPlay = false, playlist = null } = {}) {
  const wrap = el('div', 'tracks ' + (kind === 'album' ? 'album' : 'with-art'));
  let order = ids.slice();
  let sortKey = null, sortDir = 1;
  /* Qué suena al reproducir la fila i: la lista desde ahí o, con albumPlay
     (búsqueda), el álbum entero de esa canción empezando por ella. */
  const contextAt = (i) => {
    if (albumPlay) {
      const s = lib.songs.get(order[i]);
      const a = s && lib.albums.get(s.al);
      if (a && a.songs.includes(s.id)) return { ids: a.songs, index: a.songs.indexOf(s.id), label: a.name };
    }
    return { ids: order, index: i, label };
  };
  const playAt = (i) => { const c = contextAt(i); player.play(c.ids, c.index, { label: c.label }); };

  const head = el('div', 'tr head');
  const cols = kind === 'album'
    ? [['#', null], ['Título', null], ['', null]]
    : [['#', null], ['', null], ['Título', 't'], ['Artista', 'a'], ['Álbum', 'al'], ['Duración', 'd']];
  for (const [name, key] of cols) {
    const span = el('span', name === 'Duración' ? 'tr-dur' : name === 'Álbum' ? 'tr-album' : name === '#' ? 'tr-num' : null, name === 'Duración' ? '' : name);
    if (sortable && key) {
      span.dataset.sort = key;
      span.onclick = () => {
        if (sortKey === key) sortDir = -sortDir; else { sortKey = key; sortDir = 1; }
        const val = (s) => key === 'al' ? (lib.albums.get(s.al)?.name || '') : key === 'd' ? (s.d || 0) : (s[key] || '');
        order = ids.slice().sort((x, y) => {
          const a = val(lib.songs.get(x)), b = val(lib.songs.get(y));
          return (typeof a === 'number' ? a - b : a.localeCompare(b, 'es', { sensitivity: 'base' })) * sortDir;
        });
        head.querySelectorAll('[data-sort]').forEach((n) => n.classList.toggle('sorted', n.dataset.sort === sortKey));
        draw();
      };
    }
    head.appendChild(span);
  }
  if (kind !== 'album') wrap.appendChild(head);

  const body = el('div');
  wrap.appendChild(body);
  let drawn = 0;
  let observer = null;

  const row = (id, i) => {
    const s = lib.songs.get(id);
    const r = el('div', 'tr');
    r.dataset.id = id;
    r.tabIndex = -1;
    const num = el('div', 'tr-num');
    num.appendChild(el('span', null, kind === 'album' ? (s.n || i + 1) : i + 1));
    num.appendChild(svg('i-play'));
    num.onclick = (e) => { e.stopPropagation(); playAt(i); };
    r.appendChild(num);
    if (kind !== 'album') r.appendChild(smallArt(s.al));
    const main = el('div', 'tr-main');
    main.appendChild(el('div', 'tr-title', s.t));
    if (kind === 'album') {
      const album = lib.albums.get(s.al);
      if (s.a && (!album || s.a !== album.artist)) main.appendChild(artistLinks(s, 'tr-sub'));
    } else if (lyricLines && lyricLines.get(id)) {
      main.appendChild(el('div', 'tr-line', '«' + lyricLines.get(id) + '»'));
    }
    r.appendChild(main);
    if (kind !== 'album') {
      r.appendChild(artistLinks(s, 'tr-col'));
      const al = el('div', 'tr-col tr-album');
      const album = lib.albums.get(s.al);
      const alink = el('a', null, album ? album.name : '');
      alink.href = '#/album/' + s.al;
      alink.onclick = (e) => e.stopPropagation();
      al.appendChild(alink);
      r.appendChild(al);
    }
    r.appendChild(el('div', 'tr-dur', s.d ? fmtTime(s.d / 1000) : ''));
    r.onclick = () => { wrap.querySelectorAll('.tr.sel').forEach((n) => n.classList.remove('sel')); r.classList.add('sel'); r.focus({ preventScroll: true }); };
    r.ondblclick = () => playAt(i);
    r.onkeydown = (e) => {
      if (e.key === 'Enter') playAt(i);
      else if (playlist && (e.key === 'Delete' || e.key === 'Backspace')) { e.preventDefault(); playlists.removeSongs(playlist, [id]); }
    };
    r.oncontextmenu = (e) => { const c = contextAt(i); songMenu(e, [id], { context: c, index: c.index, playlist }); };
    r.draggable = true;
    r.ondragstart = (e) => { drag.start(e, { ids: [id], from: i, list: wrap }, s.t); r.classList.add('dragging'); };
    return r;
  };

  const more = () => {
    const end = Math.min(order.length, drawn + 250);
    const frag = document.createDocumentFragment();
    for (let i = drawn; i < end; i++) frag.appendChild(row(order[i], i));
    body.appendChild(frag);
    drawn = end;
    if (drawn < order.length) {
      const sentinel = el('div');
      sentinel.style.height = '1px';
      body.appendChild(sentinel);
      observer = new IntersectionObserver((entries) => {
        if (entries.some((x) => x.isIntersecting)) { observer.disconnect(); sentinel.remove(); more(); }
      }, { root: $('#main'), rootMargin: '800px' });
      observer.observe(sentinel);
    }
    ui.markPlaying();
  };
  const draw = () => { observer?.disconnect(); body.replaceChildren(); drawn = 0; more(); };
  draw();

  /* En una playlist, arrastrar una fila dentro de la lista la reordena. */
  if (playlist) {
    const ours = () => drag.state && drag.state.list === wrap && sortKey === null;
    const clear = () => body.querySelectorAll('.drop-before,.drop-after').forEach((n) => n.classList.remove('drop-before', 'drop-after'));
    body.addEventListener('dragover', (e) => {
      const r = e.target.closest('.tr');
      if (!r || !ours()) return;
      e.preventDefault();
      e.dataTransfer.dropEffect = 'move';
      clear();
      const b = r.getBoundingClientRect();
      r.classList.add(e.clientY < b.top + b.height / 2 ? 'drop-before' : 'drop-after');
    });
    body.addEventListener('drop', (e) => {
      const r = e.target.closest('.tr');
      if (!r || !ours()) return;
      e.preventDefault();
      const from = drag.state.from;
      let to = order.indexOf(r.dataset.id) + (r.classList.contains('drop-after') ? 1 : 0);
      if (from < to) to--;
      drag.end();
      if (to === from || to < 0) return;
      const next = order.slice();
      next.splice(to, 0, next.splice(from, 1)[0]);
      playlists.order(playlist, next);
    });
  }
  return wrap;
}

function albumCell(a) {
  const c = el('div', 'cell');
  c.dataset.album = a.id;
  const cover = coverEl(a.id, a.name);
  const play = el('button', 'cell-play');
  play.title = 'Reproducir';
  play.appendChild(svg('i-play'));
  play.onclick = (e) => { e.stopPropagation(); player.play(a.songs, 0, { label: a.name }); };
  cover.appendChild(play);
  c.appendChild(cover);
  c.appendChild(el('div', 'cell-title', a.name));
  const sub = el('div', 'cell-sub');
  if (a.artist) sub.appendChild(artistLink(a.artist));
  c.appendChild(sub);
  c.onclick = () => router.go('#/album/' + a.id);
  c.oncontextmenu = (e) => openMenu(e, [
    { label: 'Reproducir', run: () => player.play(a.songs, 0, { label: a.name }) },
    { label: 'Aleatorio', run: () => player.play(a.songs, 0, { label: `${a.name} (Aleatorio)`, shuffle: true }) },
    '-',
    { label: 'Reproducir a continuación', run: () => player.playNext(a.songs) },
    { label: 'Añadir a la cola', run: () => player.enqueue(a.songs) },
    { label: 'Añadir a playlist…', run: () => addToPlaylistMenu(pointOf(e), a.songs) },
    ...(a.artist ? ['-', { label: 'Ir al artista', run: () => router.go(artistHref(a.artist)) }] : []),
  ]);
  c.draggable = true;
  c.ondragstart = (e) => { drag.start(e, { ids: a.songs }, a.name); c.classList.add('dragging'); };
  return c;
}

// Celda de la vista Canciones: carátula como un álbum. Un single abre la
// página de su álbum; una canción sin etiqueta no tiene página y suena.
function songCell(sid, ids, index) {
  const s = lib.songs.get(sid);
  const album = lib.albums.get(s.al);
  const context = { ids, label: 'Canciones' };
  const play = () => player.play(ids, index, { label: 'Canciones' });
  const c = el('div', 'cell');
  c.dataset.song = sid;
  const cover = coverEl(s.al, s.t);
  const btn = el('button', 'cell-play');
  btn.title = 'Reproducir';
  btn.appendChild(svg('i-play'));
  btn.onclick = (e) => { e.stopPropagation(); play(); };
  cover.appendChild(btn);
  c.appendChild(cover);
  c.appendChild(el('div', 'cell-title', s.t));
  const sub = el('div', 'cell-sub');
  sub.appendChild(artistLink(songArtistName(s)));
  c.appendChild(sub);
  c.onclick = () => (album && album.songs.length === 1 ? router.go('#/album/' + album.id) : play());
  c.oncontextmenu = (e) => songMenu(e, [sid], { context, index });
  c.draggable = true;
  c.ondragstart = (e) => { drag.start(e, { ids: [sid] }, s.t); c.classList.add('dragging'); };
  return c;
}

function albumGrid(albums) {
  const grid = el('div', 'grid');
  for (const a of albums) grid.appendChild(albumCell(a));
  return grid;
}

function playButtons(ids, label) {
  const box = el('div', 'actions');
  const p = el('button', 'pill primary');
  p.append(svg('i-play'), 'Reproducir');
  p.onclick = () => player.play(ids, 0, { label });
  const s = el('button', 'pill');
  s.append(svg('i-shuffle'), 'Aleatorio');
  s.onclick = () => player.play(ids, 0, { label: `${label} (Aleatorio)`, shuffle: true });
  p.disabled = s.disabled = !ids.length;
  box.append(p, s);
  return box;
}

function backButton() {
  const b = el('button', 'back-btn');
  b.append(svg('i-back'), 'Atrás');
  b.onclick = () => history.back();
  return b;
}

function emptyState(title, text) {
  const d = el('div', 'empty-state');
  d.appendChild(el('h2', null, title));
  if (text) d.appendChild(el('div', null, text));
  return d;
}

/* -------------------------------------------------------------- Vistas */

const views = {
  albums() {
    const v = document.createDocumentFragment();
    const head = el('div', 'view-head');
    const h = el('div');
    h.appendChild(el('h1', null, 'Álbumes'));
    // Singles y sin etiqueta no son álbumes: están en Canciones.
    const albumIds = lib.albumOrder.filter((id) => !lib.albums.get(id).single);
    h.appendChild(el('div', 'sub', plural(albumIds.length, 'álbum', 'álbumes')));
    head.appendChild(h);
    const all = lib.albumOrder.flatMap((id) => lib.albums.get(id).songs);
    const sh = el('button', 'pill primary');
    sh.append(svg('i-shuffle'), 'Aleatorio todo');
    sh.onclick = () => player.play(all, 0, { label: 'Aleatorio Todo', shuffle: true });
    head.appendChild(sh);
    v.appendChild(head);
    if (!lib.albumOrder.length) {
      v.appendChild(emptyState('Biblioteca vacía', 'Elige la carpeta de música en la app del móvil.'));
      return v;
    }
    v.appendChild(albumGrid(albumIds.map((id) => lib.albums.get(id))));
    return v;
  },

  album(id) {
    const a = lib.albums.get(id);
    if (!a) return emptyState('Álbum no encontrado');
    const v = document.createDocumentFragment();
    v.appendChild(backButton());
    const hero = el('div', 'hero');
    hero.appendChild(coverEl(a.id, a.name));
    const info = el('div', 'hero-info');
    info.appendChild(el('div', 'hero-kind', 'Álbum'));
    info.appendChild(el('h1', null, a.name));
    const sub = el('div', 'hero-sub');
    if (a.artist) {
      const link = el('a', null, a.artist);
      link.href = artistHref(a.artist);
      sub.append(link, ' · ');
    }
    const total = a.songs.reduce((n, sid) => n + (lib.songs.get(sid)?.d || 0), 0);
    sub.append(plural(a.songs.length, 'canción', 'canciones') + (total ? ' · ' + fmtTotal(total) : ''));
    info.appendChild(sub);
    info.appendChild(playButtons(a.songs, a.name));
    hero.appendChild(info);
    v.appendChild(hero);
    v.appendChild(trackList(a.songs, { kind: 'album', label: a.name }));
    return v;
  },

  artists() {
    const v = document.createDocumentFragment();
    const head = el('div', 'view-head');
    const h = el('div');
    h.appendChild(el('h1', null, 'Artistas'));
    h.appendChild(el('div', 'sub', plural(lib.artists.length, 'artista', 'artistas')));
    head.appendChild(h);
    v.appendChild(head);
    const list = el('div', 'artist-list');
    const sorted = lib.artists.slice().sort((x, y) => x.name.localeCompare(y.name, 'es', { sensitivity: 'base' }));
    let letter = '';
    for (const ar of sorted) {
      const l = (norm(ar.name)[0] || '#').toUpperCase();
      const L = /[A-Z]/.test(l) ? l : '#';
      if (L !== letter) { letter = L; list.appendChild(el('div', 'letter', L)); }
      list.appendChild(artistRow(ar));
    }
    v.appendChild(list);
    return v;
  },

  artist(name) {
    const ar = lib.artistByKey.get(norm(name));
    if (!ar) return emptyState('Artista no encontrado');
    const v = document.createDocumentFragment();
    v.appendChild(backButton());
    const albums = ar.al.map((id) => lib.albums.get(id)).filter(Boolean);
    const loose = ar.lo.filter((id) => lib.songs.has(id));
    const all = [...albums.flatMap((a) => a.songs), ...loose];
    const hero = el('div', 'hero');
    hero.appendChild(coverEl(artistCover(ar), '', 'round'));
    const info = el('div', 'hero-info');
    info.appendChild(el('div', 'hero-kind', 'Artista'));
    info.appendChild(el('h1', null, ar.name));
    info.appendChild(el('div', 'hero-sub', artistCountLabel(albums.length, loose.length)));
    info.appendChild(playButtons(all, ar.name));
    hero.appendChild(info);
    v.appendChild(hero);
    if (albums.length) {
      v.appendChild(el('div', 'section-title', 'Álbumes'));
      v.appendChild(albumGrid(albums));
    }
    if (loose.length) {
      v.appendChild(el('div', 'section-title', albums.length ? 'Otras canciones' : 'Canciones'));
      v.appendChild(trackList(loose, { label: ar.name }));
    }
    return v;
  },

  songs() {
    const v = document.createDocumentFragment();
    // Solo singles y canciones sin álbum; las de un álbum con más temas están en Álbumes.
    const title = (id) => (lib.songs.get(id)?.s || '').split('\u0001')[0];
    const ids = lib.albumOrder
      .filter((id) => lib.albums.get(id).single)
      .flatMap((id) => lib.albums.get(id).songs)
      .sort((a, b) => title(a).localeCompare(title(b)));
    if (!ids.length) return emptyState('No hay canciones sueltas', 'Aquí salen los singles y las canciones sin álbum. Las de tus álbumes están en Álbumes.');
    const head = el('div', 'view-head');
    const h = el('div');
    h.appendChild(el('h1', null, 'Canciones'));
    h.appendChild(el('div', 'sub', plural(ids.length, 'canción', 'canciones')));
    head.appendChild(h);
    head.appendChild(playButtons(ids, 'Canciones'));
    v.appendChild(head);
    const grid = el('div', 'grid');
    ids.forEach((sid, i) => grid.appendChild(songCell(sid, ids, i)));
    v.appendChild(grid);
    return v;
  },

  playlist(id) {
    const p = lib.playlists.find((x) => x.id === id);
    if (!p) return emptyState('Playlist no encontrada');
    const v = document.createDocumentFragment();
    const hero = el('div', 'hero');
    const firstAlbum = lib.songs.get(p.songs[0])?.al;
    hero.appendChild(coverEl(firstAlbum, p.name));
    const info = el('div', 'hero-info');
    info.appendChild(el('div', 'hero-kind', 'Playlist'));
    info.appendChild(el('h1', null, p.name));
    const total = p.songs.reduce((n, sid) => n + (lib.songs.get(sid)?.d || 0), 0);
    info.appendChild(el('div', 'hero-sub', plural(p.songs.length, 'canción', 'canciones') + (total ? ' · ' + fmtTotal(total) : '')));
    const acts = playButtons(p.songs, p.name);
    const ren = el('button', 'icon-btn');
    ren.title = 'Renombrar';
    ren.appendChild(svg('i-edit'));
    ren.onclick = () => playlists.rename(p.id);
    const del = el('button', 'icon-btn');
    del.title = 'Eliminar playlist';
    del.appendChild(svg('i-delete'));
    del.onclick = () => playlists.remove(p.id);
    acts.append(ren, del);
    info.appendChild(acts);
    info.querySelector('h1').ondblclick = () => playlists.rename(p.id);
    hero.appendChild(info);
    v.appendChild(hero);
    if (p.songs.length) v.appendChild(trackList(p.songs, { label: p.name, playlist: p.id }));
    else v.appendChild(emptyState('Playlist vacía', 'Arrastra canciones o álbumes a esta playlist en la barra lateral, o usa clic derecho → Añadir a playlist.'));
    return v;
  },

  async search(q) {
    const v = document.createDocumentFragment();
    const nq = norm(q);
    const head = el('div', 'view-head');
    head.appendChild(el('h1', null, q ? `«${q}»` : 'Buscar'));
    v.appendChild(head);
    if (!nq) return v;
    const artists = lib.artists
      .filter((a) => a.key.includes(nq))
      .sort((a, b) => (b.key.startsWith(nq) - a.key.startsWith(nq)) || b.songs - a.songs)
      .slice(0, 8);
    const albums = lib.albumOrder.map((id) => lib.albums.get(id)).filter((a) => !a.single && a.s.includes(nq)).slice(0, 12);
    const songs = [];
    for (const id of lib.albumOrder) {
      for (const sid of lib.albums.get(id).songs) {
        const s = lib.songs.get(sid);
        if (s && s.s.includes(nq)) songs.push(sid);
      }
    }
    if (artists.length) {
      v.appendChild(el('div', 'section-title', 'Artistas'));
      const list = el('div', 'artist-list');
      for (const a of artists) list.appendChild(artistRow(a));
      v.appendChild(list);
    }
    if (albums.length) {
      v.appendChild(el('div', 'section-title', 'Álbumes'));
      v.appendChild(albumGrid(albums));
    }
    if (songs.length) {
      v.appendChild(el('div', 'section-title', 'Canciones'));
      v.appendChild(trackList(songs.slice(0, 200), { label: `Búsqueda: ${q}`, albumPlay: true }));
    }
    const lyricsBox = el('div');
    v.appendChild(lyricsBox);
    if (nq.length >= 3) {
      api('/api/search-lyrics?q=' + encodeURIComponent(q)).then((r) => {
        if (router.searchQuery !== q) return;
        const hits = r.hits.filter((h) => lib.songs.has(h.id));
        if (!hits.length) {
          if (!artists.length && !albums.length && !songs.length) lyricsBox.appendChild(emptyState('Sin resultados', 'Prueba con otro título, artista, álbum o una frase de la letra.'));
          return;
        }
        lyricsBox.appendChild(el('div', 'section-title', 'En las letras'));
        const lines = new Map(hits.map((h) => [h.id, h.line]));
        lyricsBox.appendChild(trackList(hits.map((h) => h.id), { label: `Letras: ${q}`, lyricLines: lines, albumPlay: true }));
      }).catch(() => {});
    } else if (!artists.length && !albums.length && !songs.length) {
      v.appendChild(emptyState('Sin resultados'));
    }
    return v;
  },

  now: {
    render() {
      const v = el('div', 'now');
      const left = el('div', 'now-left');
      left.id = 'now-left';
      v.appendChild(left);
      const box = el('div', 'lyrics');
      box.id = 'lyrics';
      for (const ev of ['wheel', 'touchstart', 'pointerdown', 'keydown']) {
        box.addEventListener(ev, (e) => { if (ev !== 'pointerdown' || e.target === box) lyrics.userScrolled(); }, { passive: true });
      }
      smoothWheel(box);
      v.appendChild(box);
      queueMicrotask(() => { this.refresh(); lyrics.render(); });
      return v;
    },
    refresh() {
      const left = $('#now-left');
      if (!left) return;
      left.replaceChildren();
      const s = player.current();
      if (!s) {
        left.appendChild(emptyState('Nada sonando', 'Elige un álbum o pulsa espacio para el aleatorio.'));
        return;
      }
      const album = lib.albums.get(s.al);
      left.appendChild(coverEl(s.al, album ? album.name : '', '', 480));
      left.appendChild(el('div', 'now-title', s.t));
      left.appendChild(artistLinks(s, 'now-artist'));
      if (album) {
        const al = el('a', 'now-album', album.name);
        al.href = '#/album/' + album.id;
        left.appendChild(al);
      }
    },
  },
};

function artistRow(ar) {
  const row = el('div', 'artist-row');
  const av = el('div', 'avatar');
  av.appendChild(el('span', null, (ar.name[0] || '?').toUpperCase()));
  const cover = artistCover(ar);
  if (cover) {
    const img = el('img');
    img.loading = 'lazy';
    img.alt = '';
    img.onload = () => img.classList.add('ok');
    img.onerror = () => img.remove();
    img.src = artUrl(cover, 56);
    av.appendChild(img);
  }
  row.appendChild(av);
  const t = el('div');
  t.style.minWidth = '0';
  t.appendChild(el('div', 'name', ar.name));
  t.appendChild(el('div', 'meta', artistCountLabel(ar.albums, ar.loose) || plural(ar.songs, 'canción', 'canciones')));
  row.appendChild(t);
  row.onclick = () => router.go(artistHref(ar.name));
  return row;
}

/* -------------------------------------------------------------- Router */

const router = {
  current: '',
  searchQuery: '',
  token: 0,
  scrolls: new Map(),

  go(hash) { if (location.hash === hash) this.render(); else location.hash = hash; },

  async render() {
    const main = $('#main');
    this.scrolls.set(this.lastHash, main.scrollTop);
    const hash = location.hash || '#/albums';
    this.lastHash = hash;
    const [, name = 'albums', ...rest] = hash.slice(1).split('/');
    const arg = decodeURIComponent(rest.join('/'));
    this.current = name;
    document.querySelectorAll('[data-nav]').forEach((a) => a.classList.toggle('active', a.dataset.nav === name));
    document.querySelectorAll('#playlist-nav a').forEach((a) => a.classList.toggle('active', a.getAttribute('href') === hash));
    if (name !== 'search') { this.searchQuery = ''; if (document.activeElement !== $('#search')) $('#search').value = ''; }
    const token = ++this.token;
    const view = $('#view');
    let content;
    try {
      switch (name) {
        case 'album': content = views.album(arg); break;
        case 'artists': content = views.artists(); break;
        case 'artist': content = views.artist(arg); break;
        case 'songs': content = views.songs(); break;
        case 'playlist': content = views.playlist(arg); break;
        case 'search': this.searchQuery = arg; content = await views.search(arg); break;
        case 'now': content = views.now.render(); break;
        default: content = views.albums();
      }
    } catch (e) {
      if (e instanceof Unauthorized) return;
      content = emptyState('No se pudo cargar', 'Comprueba que el móvil sigue conectado a la WiFi.');
    }
    if (token !== this.token) return;
    view.replaceChildren(content);
    ui.markPlaying();
    applyGrid();
    main.stopSmooth?.();
    main.scrollTop = this.scrolls.get(hash) || 0;
  },
};
window.addEventListener('hashchange', () => router.render());

/* ------------------------------------------------------------- Sidebar */

function renderSidebar() {
  const nav = $('#playlist-nav');
  nav.replaceChildren();
  if (!lib.playlists.length) nav.appendChild(el('div', 'empty', 'Sin playlists. Crea una con +'));
  for (const p of lib.playlists) {
    const a = el('a');
    a.href = '#/playlist/' + p.id;
    a.dataset.id = p.id;
    a.draggable = true;
    a.classList.toggle('active', location.hash === a.getAttribute('href'));
    a.append(svg('i-playlist'), p.name);
    a.oncontextmenu = (e) => playlists.menu(e, p.id);
    nav.appendChild(a);
  }
  settings.renderStats();
}

/* ------------------------------------------------------------ Ajustes */

const GRID_OPTIONS = [6, 7, 8, 9, 10, 'fill'];
const GRID_GAP = 18, GRID_ROW_GAP = 22, CELL_TEXT_H = 40;

/* "Rellenar": como fitAllColumns() del móvil, las columnas justas para que
   quepan todos los álbumes en pantalla (o lo más cerca posible). */
function fitAllColumns(count, width, height) {
  if (!count || width <= 0) return 6;
  let best = 6, bestOver = Infinity;
  for (let c = 3; c <= 16; c++) {
    const cell = (width - (c - 1) * GRID_GAP) / c;
    if (cell <= 1) break;
    const rows = Math.ceil(count / c);
    const total = rows * (cell + CELL_TEXT_H) + (rows - 1) * GRID_ROW_GAP;
    if (total <= height) return c;
    if (total - height < bestOver) { bestOver = total - height; best = c; }
  }
  return best;
}

const settings = {
  grid: GRID_OPTIONS.includes(store.get('grid', 'fill')) ? store.get('grid', 'fill') : 'fill',
  crossfade: Math.min(12, Math.max(0, Math.round(+store.get('crossfade', 0)) || 0)),

  open() {
    this.render();
    $('#settings').classList.remove('hidden');
    $('#settings-close').focus();
  },
  close() { $('#settings').classList.add('hidden'); },
  isOpen() { return !$('#settings').classList.contains('hidden'); },

  render() {
    const box = $('#grid-options');
    box.replaceChildren();
    for (const v of GRID_OPTIONS) {
      const b = el('button', v === this.grid ? 'on' : null, v === 'fill' ? 'Rellenar' : String(v));
      b.onclick = () => this.setGrid(v);
      box.appendChild(b);
    }
    $('#sync-toggle').checked = sync.on;
    this.renderCrossfade();
    this.renderStats();
  },
  renderStats() {
    $('#lib-stats').textContent = `${plural(lib.songs.size, 'canción', 'canciones')} · ${plural(lib.albums.size, 'álbum', 'álbumes')}`;
  },
  renderCrossfade() {
    const r = $('#xfade');
    r.value = this.crossfade;
    r.style.setProperty('--pct', (this.crossfade / 12) * 100 + '%');
    $('#xfade-val').textContent = this.crossfade ? this.crossfade + ' s' : 'No';
  },
  setCrossfade(v) {
    this.crossfade = v;
    store.set('crossfade', v);
    this.renderCrossfade();
  },
  setGrid(v) {
    this.grid = v;
    store.set('grid', v);
    this.render();
    applyGrid();
  },
};

function applyGrid() {
  const main = $('#main');
  let cols = settings.grid;
  if (cols === 'fill') {
    const view = $('#view');
    const cs = getComputedStyle(view);
    const width = view.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
    const head = view.querySelector('.view-head');
    const headH = head ? head.offsetHeight + 22 : 70;
    const height = main.clientHeight - parseFloat(cs.paddingTop) - parseFloat(cs.paddingBottom) - headH;
    cols = fitAllColumns(lib.albumOrder.length, width, height);
  }
  main.style.setProperty('--cols', cols);
}
let gridTimer = 0;
window.addEventListener('resize', () => { clearTimeout(gridTimer); gridTimer = setTimeout(applyGrid, 120); });

$('#settings-btn').onclick = () => settings.open();
$('#xfade').addEventListener('input', (e) => settings.setCrossfade(+e.target.value));
$('#settings-close').onclick = () => settings.close();
$('#settings').addEventListener('click', (e) => { if (e.target === $('#settings')) settings.close(); });
$('#sync-toggle').addEventListener('change', (e) => sync.enable(e.target.checked));
$('#btn-sync').onclick = () => settings.open();

/* ---------------------------------------------------- Vincular con el móvil */
/* El móvil manda: la web sigue su estado (long-poll) y le envía lo que hace
   el usuario aquí. Tras una orden propia se ignoran unos instantes los
   estados que llegan, que aún pueden ser de antes de aplicarla. */

const sync = {
  on: false,
  v: -1,
  suppressUntil: 0,
  pending: null,
  pendingTimer: 0,
  gen: 0,
  applying: false,

  enable(on, { silent = false } = {}) {
    this.on = on;
    store.set('sync', on);
    $('#btn-sync').classList.toggle('hidden', !on);
    $('#btn-sync').classList.toggle('on', on);
    if ($('#sync-toggle').checked !== on) $('#sync-toggle').checked = on;
    this.gen++;
    this.v = -1;
    if (on) {
      if (!silent) toast('Vinculado con el móvil');
      this.loop(this.gen, true);
    } else {
      api('/api/playback', { method: 'POST', body: { cmd: 'unlink' } }).catch(() => {});
      if (!silent) toast('Desvinculado: el móvil vuelve a sonar');
    }
  },

  async loop(gen, first) {
    let failures = 0;
    while (this.on && gen === this.gen) {
      try {
        const res = await fetch('/api/playback?since=' + this.v, { cache: 'no-store' });
        if (res.status === 401) { showLogin(); return; }
        const st = await res.json();
        if (gen !== this.gen) return;
        if (!st.available) { toast('Esta versión de la app no permite vincular'); this.enable(false, { silent: true }); return; }
        failures = 0;
        this.v = st.v;
        if (first) { first = false; this.initial(st); } else this.receive(st);
      } catch {
        if (++failures === 3) toast('Sin conexión con el móvil');
        await new Promise((r) => setTimeout(r, Math.min(8000, 1000 * failures)));
      }
    }
  },

  /* Al vincular: si el móvil tiene cola, manda; si no, se le pasa la nuestra. */
  initial(st) {
    if (st.queue && st.queue.length && st.index >= 0) { this.apply(st); return; }
    if (player.queue.length) {
      const ids = player.original || player.queue;
      this.send('queue', { ids, index: ids.indexOf(player.queue[player.index]), label: player.label, shuffle: player.shuffle, autoPlay: !audio.paused });
      if (audio.currentTime > 1) setTimeout(() => this.send('seek', { ms: Math.round(audio.currentTime * 1000) }), 600);
    }
  },

  receive(st) {
    const wait = this.suppressUntil - Date.now();
    if (wait > 0) {
      this.pending = st;
      clearTimeout(this.pendingTimer);
      this.pendingTimer = setTimeout(() => { const p = this.pending; this.pending = null; if (p) this.apply(p); }, wait);
      return;
    }
    this.apply(st);
  },

  apply(st) {
    if (!this.on || !st.queue) return;
    const ids = st.queue.filter((id) => lib.songs.has(id));
    if (!ids.length || st.index < 0) return;
    const before = player.queue[player.index];
    player.queue = ids;
    player.index = Math.min(Math.max(st.index, 0), ids.length - 1);
    player.original = null;
    player.shuffle = !!st.shuffle;
    player.loop = ['off', 'all', 'one'][st.loop] || 'all';
    player.label = st.label || '';
    const at = (st.pos || 0) / 1000;
    this.applying = true;
    if (ids[player.index] !== before) {
      player.load(st.playing, at);
    } else {
      if (Math.abs(audio.currentTime - at) > 1.5) audio.currentTime = at;
      if (st.playing && audio.paused) audio.play().catch(() => toast('Pulsa reproducir para seguir al móvil'));
      else if (!st.playing && !audio.paused) audio.pause();
    }
    this.applying = false;
    player.changed();
  },

  send(cmd, extra = {}) {
    if (!this.on || this.applying) return;
    this.suppressUntil = Date.now() + 1500;
    api('/api/playback', { method: 'POST', body: { cmd, ...extra } }).catch(() => {});
  },
};

/* ------------------------------------------------------ Scroll suavizado */
/* Rueda del ratón: los saltos de cada muesca se interpolan con una posición
   propia en coma flotante (scrollTop redondea a píxeles y daba tirones).
   El trackpad ya es fluido: se distingue por gesto y se deja nativo. */
function smoothWheel(node) {
  let pos = 0, target = 0, raf = 0, last = 0, lastEvent = 0, mouse = false;
  // Solo el scroll principal quita el hover de la vista (#view); en la letra,
  // que está dentro, dejaría la rueda sin destino.
  const marks = node.id === 'main';
  const stop = () => { cancelAnimationFrame(raf); raf = 0; if (marks) document.body.classList.remove('scrolling'); };
  const step = (now) => {
    const dt = Math.min(48, now - last);
    last = now;
    pos += (target - pos) * (1 - Math.exp(-dt / 85));
    if (Math.abs(target - pos) < 0.4) pos = target;
    node.scrollTop = pos;
    if (pos === target) { stop(); return; }
    raf = requestAnimationFrame(step);
  };
  // Una caja con scroll propio dentro (la letra) se desplaza ella, no el contenedor.
  const innerScroller = (t) => {
    for (let n = t; n && n !== node; n = n.parentElement) {
      if (n.scrollHeight > n.clientHeight + 1 && /auto|scroll/.test(getComputedStyle(n).overflowY)) return true;
    }
    return false;
  };
  node.addEventListener('wheel', (e) => {
    if (e.ctrlKey || e.defaultPrevented || Math.abs(e.deltaX) > Math.abs(e.deltaY)) return;
    if (innerScroller(e.target)) return;
    const now = performance.now();
    if (now - lastEvent > 180) {
      // Nuevo gesto: ratón si va por líneas o en múltiplos de muesca (120).
      mouse = e.deltaMode !== 0 || (e.wheelDeltaY !== undefined && e.wheelDeltaY !== 0 && e.wheelDeltaY % 120 === 0 && Math.abs(e.deltaY) >= 40);
    }
    lastEvent = now;
    if (!mouse) { if (raf) stop(); return; }
    e.preventDefault();
    const dy = e.deltaY * (e.deltaMode === 1 ? 40 : e.deltaMode === 2 ? node.clientHeight : 1);
    const max = node.scrollHeight - node.clientHeight;
    if (!raf) { pos = target = node.scrollTop; last = now; if (marks) document.body.classList.add('scrolling'); raf = requestAnimationFrame(step); }
    target = Math.min(max, Math.max(0, target + dy));
  }, { passive: false });
  node.addEventListener('pointerdown', () => { if (raf) stop(); });
  node.stopSmooth = stop;
}
smoothWheel($('#main'));
// Mientras se desplaza (también con trackpad) no hay hover que repintar.
(() => {
  let t = 0;
  $('#main').addEventListener('scroll', () => {
    document.body.classList.add('scrolling');
    clearTimeout(t);
    t = setTimeout(() => document.body.classList.remove('scrolling'), 140);
  }, { passive: true });
})();
smoothWheel($('#queue-list'));
smoothWheel($('#playlist-nav'));
$('#new-playlist').onclick = () => playlists.create();

/* Barra lateral: soltar canciones o álbumes en una playlist los añade;
   arrastrar una playlist sobre otra cambia el orden. */
(() => {
  const nav = $('#playlist-nav');
  const clear = () => nav.querySelectorAll('.drop-target,.drop-before,.drop-after').forEach((n) => n.classList.remove('drop-target', 'drop-before', 'drop-after'));
  nav.addEventListener('dragstart', (e) => {
    const a = e.target.closest('a[data-id]');
    if (!a) return;
    drag.start(e, { playlist: a.dataset.id }, a.textContent);
    a.classList.add('dragging');
  });
  nav.addEventListener('dragover', (e) => {
    const a = e.target.closest('a[data-id]');
    const st = drag.state;
    if (!a || !st) return;
    if (st.ids) {
      e.preventDefault();
      e.dataTransfer.dropEffect = 'copy';
      clear();
      a.classList.add('drop-target');
    } else if (st.playlist && st.playlist !== a.dataset.id) {
      e.preventDefault();
      e.dataTransfer.dropEffect = 'move';
      clear();
      const b = a.getBoundingClientRect();
      a.classList.add(e.clientY < b.top + b.height / 2 ? 'drop-before' : 'drop-after');
    }
  });
  nav.addEventListener('dragleave', (e) => { if (!nav.contains(e.relatedTarget)) clear(); });
  nav.addEventListener('drop', (e) => {
    const a = e.target.closest('a[data-id]');
    const st = drag.state;
    if (!a || !st) return;
    e.preventDefault();
    const after = a.classList.contains('drop-after');
    drag.end();
    if (st.ids) { playlists.add(a.dataset.id, st.ids); return; }
    const ids = lib.playlists.map((p) => p.id);
    const from = ids.indexOf(st.playlist);
    let to = ids.indexOf(a.dataset.id) + (after ? 1 : 0);
    if (from < to) to--;
    if (from >= 0 && to !== from) playlists.move(st.playlist, to);
  });
})();

/* --------------------------------------------------------------- Login */

/* QR de emparejamiento: el móvil lo escanea y aprueba este navegador; aquí
   se espera la aprobación (long-poll) y se pide otro código al caducar. */
const qrLogin = {
  run: 0,
  async start() {
    const run = ++this.run;
    const box = $('#login-qr');
    const alive = () => run === this.run && !$('#login').classList.contains('hidden');
    const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
    while (alive()) {
      let r;
      try {
        r = await api('/api/pair/qr', { method: 'POST', body: {}, allow401: true });
      } catch {
        await sleep(5000);
        continue;
      }
      if (!alive()) return;
      if (!r.code) { box.classList.add('off'); return; } // móvil sin QR: solo PIN
      $('#login-qr-img').src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(r.svg);
      box.classList.remove('off');
      const until = Date.now() + Math.max(10, (r.ttl || 120) - 5) * 1000;
      while (alive() && Date.now() < until) {
        let w;
        try {
          w = await api('/api/pair/qr/wait', { method: 'POST', body: { code: r.code }, allow401: true });
        } catch {
          await sleep(3000);
          continue;
        }
        if (!alive()) return;
        if (w.ok) { $('#pin-error').textContent = ''; await start(); return; }
        if (w.state === 'expired') break;
      }
    }
  },
  stop() { this.run++; },
};

function showLogin() {
  $('#app').classList.add('hidden');
  $('#login').classList.remove('hidden');
  qrLogin.start();
  audio.pause();
  const boxes = $('#pin-boxes');
  if (!boxes.children.length) {
    for (let i = 0; i < 6; i++) {
      const inp = el('input');
      inp.inputMode = 'numeric';
      inp.setAttribute('aria-label', `Dígito ${i + 1}`);
      inp.addEventListener('input', () => {
        // Varias cifras de golpe (autocompletar, tecleo muy rápido): se reparten.
        const digits = inp.value.replace(/\D/g, '');
        const all = [...boxes.children];
        let j = all.indexOf(inp);
        inp.value = '';
        for (const d of digits) {
          if (j >= all.length) break;
          all[j++].value = d;
        }
        (all[Math.min(j, all.length - 1)]).focus();
        if (all.every((b) => b.value)) $('#pin-form').requestSubmit();
      });
      inp.addEventListener('keydown', (e) => {
        if (e.key === 'Backspace' && !inp.value && inp.previousElementSibling) inp.previousElementSibling.focus();
      });
      inp.addEventListener('paste', (e) => {
        const digits = (e.clipboardData.getData('text') || '').replace(/\D/g, '').slice(0, 6);
        if (!digits) return;
        e.preventDefault();
        [...boxes.children].forEach((b, j) => { b.value = digits[j] || ''; });
        if (digits.length === 6) $('#pin-form').requestSubmit();
      });
      boxes.appendChild(inp);
    }
  }
  boxes.children[0].focus();
}

$('#pin-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const boxes = [...$('#pin-boxes').children];
  const pin = boxes.map((b) => b.value).join('');
  const err = $('#pin-error');
  if (pin.length !== 6) { err.textContent = 'El PIN tiene 6 cifras'; return; }
  $('#pin-submit').disabled = true;
  try {
    const r = await api('/api/pair', { method: 'POST', body: { pin }, allow401: true });
    if (r.ok) { err.textContent = ''; await start(); return; }
    err.textContent = r.error === 'locked'
      ? `Demasiados intentos. Espera ${Math.ceil((r.retryAfter || 60) / 60)} min.`
      : 'PIN incorrecto';
    const card = $('.login-card');
    card.classList.remove('shake'); void card.offsetWidth; card.classList.add('shake');
    boxes.forEach((b) => { b.value = ''; });
    boxes[0].focus();
  } catch {
    err.textContent = 'No se pudo conectar con el móvil';
  } finally {
    $('#pin-submit').disabled = false;
  }
});

/* ------------------------------------------------------------ Controles */

$('#btn-play').onclick = () => player.toggle();
$('#btn-next').onclick = () => player.next();
$('#btn-prev').onclick = () => player.prev();
$('#btn-shuffle').onclick = () => player.toggleShuffle();
$('#btn-loop').onclick = () => player.cycleLoop();
$('#btn-queue').onclick = () => ui.toggleQueue();
$('#queue-close').onclick = () => ui.toggleQueue(false);
$('#btn-lyrics').onclick = () => router.go(router.current === 'now' ? '#/albums' : '#/now');
$('#p-art').onclick = () => router.go('#/now');

const seek = $('#seek');
seek.addEventListener('input', () => {
  ui.seeking = true;
  seek.style.setProperty('--pct', seek.value / 10 + '%');
  $('#t-cur').textContent = fmtTime((seek.value / 1000) * (audio.duration || 0));
});
seek.addEventListener('change', () => {
  if (audio.duration) player.seek((seek.value / 1000) * audio.duration);
  ui.seeking = false;
});

const vol = $('#volume');
function applyVolume(v, save = true) {
  v = Math.min(100, Math.max(0, Math.round(v)));
  vol.value = v;
  vol.style.setProperty('--pct', v + '%');
  baseVolume = (v / 100) ** 2; // curva perceptual
  if (!xfade.timer) audio.volume = baseVolume;
  audio.muted = false;
  $('#btn-mute use').setAttribute('href', v === 0 ? '#i-vol-off' : '#i-vol');
  if (save) store.set('volume', v);
}
vol.addEventListener('input', () => applyVolume(+vol.value));
let lastVolume = 100;
$('#btn-mute').onclick = () => {
  if (+vol.value > 0) { lastVolume = +vol.value; applyVolume(0); } else applyVolume(lastVolume || 80);
};
applyVolume(store.get('volume', 100), false);

$('#reload-btn').onclick = async () => {
  const b = $('#reload-btn');
  b.classList.add('spin');
  try {
    ingest(await api('/api/reload', { method: 'POST' }));
    router.render();
    settings.renderStats();
    toast('Biblioteca actualizada');
  } catch { /* toast ya mostrado */ }
  b.classList.remove('spin');
};

let searchTimer = 0;
$('#search').addEventListener('input', (e) => {
  clearTimeout(searchTimer);
  const q = e.target.value.trim();
  searchTimer = setTimeout(() => {
    if (q) {
      const hash = '#/search/' + encodeURIComponent(q);
      if (router.current === 'search') history.replaceState(null, '', hash); else history.pushState(null, '', hash);
      router.render();
    } else if (router.current === 'search') history.back();
  }, 140);
});
$('#search').addEventListener('keydown', (e) => {
  if (e.key === 'Escape') { e.target.value = ''; e.target.blur(); if (router.current === 'search') history.back(); }
});

/* Atajos de teclado. */
document.addEventListener('keydown', (e) => {
  if ($('#app').classList.contains('hidden')) return;
  const t = e.target;
  const typing = t instanceof HTMLInputElement && t.type !== 'range';
  if (settings.isOpen()) { if (e.key === 'Escape') settings.close(); return; }
  if ((e.metaKey || e.ctrlKey) && (e.key === 'k' || e.key === 'f')) { e.preventDefault(); $('#search').focus(); $('#search').select(); return; }
  if (typing || e.metaKey || e.ctrlKey || e.altKey) return;
  switch (e.key) {
    case ' ': e.preventDefault(); player.toggle(); break;
    case '/': e.preventDefault(); $('#search').focus(); break;
    case 'ArrowRight':
      e.preventDefault();
      if (e.shiftKey) player.next(); else player.seek(audio.currentTime + 5);
      break;
    case 'ArrowLeft':
      e.preventDefault();
      if (e.shiftKey) player.prev(); else player.seek(audio.currentTime - 5);
      break;
    case 'ArrowUp': e.preventDefault(); applyVolume(+vol.value + 5); break;
    case 'ArrowDown': e.preventDefault(); applyVolume(+vol.value - 5); break;
    case 'm': case 'M': $('#btn-mute').click(); break;
    case 's': case 'S': player.toggleShuffle(); break;
    case 'r': case 'R': player.cycleLoop(); break;
    case 'q': case 'Q': ui.toggleQueue(); break;
    case 'l': case 'L': $('#btn-lyrics').click(); break;
    case ',': settings.open(); break;
    case 'Escape': closeMenu(); if (!$('#queue-panel').classList.contains('hidden')) ui.toggleQueue(false); break;
    default:
  }
});

/* ---------------------------------------------------------------- Inicio */

async function start() {
  qrLogin.stop();
  $('#login').classList.add('hidden');
  $('#app').classList.remove('hidden');
  $('#view').replaceChildren(el('div', 'loading', 'Cargando biblioteca…'));
  try {
    await loadLibrary();
  } catch (e) {
    if (!(e instanceof Unauthorized)) $('#view').replaceChildren(emptyState('No se pudo cargar la biblioteca', 'Comprueba que el móvil sigue conectado a la WiFi.'));
    return;
  }
  player.restore();
  ui.updateControls();
  router.render();
  if (store.get('sync', false)) sync.enable(true, { silent: true });
}

(async () => {
  try {
    const s = await api('/api/session', { allow401: true });
    if (s.paired) start(); else showLogin();
  } catch {
    document.body.appendChild(emptyState('No se pudo conectar con el móvil', 'Abre 8th en el móvil y activa «Usar desde el ordenador».'));
  }
})();
