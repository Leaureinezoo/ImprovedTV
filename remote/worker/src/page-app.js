// Page de gestion à distance d'ImprovedTV : logique (exportée pour les tests) et interface (dans le navigateur).
// Même chiffrement que le cœur de l'app (RemoteCrypto.kt) : PBKDF2-SHA256 200 000 → HKDF-SHA256 → AES-256-GCM.

const enc = new TextEncoder();
const dec = new TextDecoder();
const ITERATIONS = 200000;
export const ALPHABET = '23456789ABCDEFGHJKMNPQRSTUVWXYZ';

const toB64 = (bytes) => btoa(String.fromCharCode(...bytes));
const fromB64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
const toHex = (b) => Array.from(new Uint8Array(b), (x) => x.toString(16).padStart(2, '0')).join('');

async function pbkdf2(secret, salt) {
  const base = await crypto.subtle.importKey('raw', enc.encode(secret), 'PBKDF2', false, ['deriveBits']);
  return crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt: enc.encode(salt), iterations: ITERATIONS }, base, 256);
}

async function hkdf(master, info) {
  const k = await crypto.subtle.importKey('raw', master, 'HKDF', false, ['deriveBits']);
  return new Uint8Array(await crypto.subtle.deriveBits({ name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(0), info: enc.encode(info) }, k, 256));
}

export const normalizeCode = (code) => code.toUpperCase().replace(/[-\s]/g, '');
export const normalizeId = (id) => id.trim().toUpperCase();
export const isValidCode = (code) => normalizeCode(code).length === 10 && [...normalizeCode(code)].every((c) => ALPHABET.includes(c));
export const isValidId = (id) => /^([0-9A-F]{2}:){5}[0-9A-F]{2}$/.test(normalizeId(id));

export async function deriveKeys(code, deviceId) {
  const master = await pbkdf2(normalizeCode(code), normalizeId(deviceId));
  const encryption = await hkdf(master, 'improvedtv-enc');
  const auth = await hkdf(master, 'improvedtv-auth');
  return { encryption, auth: toHex(auth), authHash: toHex(await crypto.subtle.digest('SHA-256', auth)) };
}

export async function derivePinKey(pin, uid) {
  return hkdf(await pbkdf2(pin, `pin:${uid}`), 'improvedtv-pin');
}

export async function seal(keyBytes, text) {
  const key = await crypto.subtle.importKey('raw', keyBytes, 'AES-GCM', false, ['encrypt']);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, enc.encode(text)));
  const out = new Uint8Array(12 + ct.length);
  out.set(iv);
  out.set(ct, 12);
  return toB64(out);
}

export async function open(keyBytes, sealed) {
  const bytes = fromB64(sealed);
  const key = await crypto.subtle.importKey('raw', keyBytes, 'AES-GCM', false, ['decrypt']);
  return dec.decode(await crypto.subtle.decrypt({ name: 'AES-GCM', iv: bytes.slice(0, 12) }, key, bytes.slice(12)));
}

/** Comme XtreamAddressParser : adresse du serveur, et identifiant et mot de passe s'ils sont dans l'adresse. */
export function parseAddress(input) {
  let text = input.trim();
  if (!text) return null;
  if (!/^https?:\/\//i.test(text)) text = `http://${text}`;
  let url;
  try { url = new URL(text); } catch { return null; }
  if (url.protocol !== 'http:' && url.protocol !== 'https:') return null;
  const port = url.port && url.port !== '80' && url.port !== '443' ? `:${url.port}` : '';
  return {
    server: `${url.protocol}//${url.hostname.toLowerCase()}${port}`,
    username: url.searchParams.get('username') || null,
    password: url.searchParams.get('password') || null,
  };
}

/** Clé des playlists protégées, retrouvée avec le code à 4 chiffres d'une playlist ; null si le code est faux. */
export async function unwrapProtectedKey(wrapped, pin, uid) {
  try { return fromB64(await open(await derivePinKey(pin, uid), wrapped)); } catch { return null; }
}

export async function unprotect(playlist, protectedKey) {
  if (!playlist.sealedDetails) return playlist;
  const d = JSON.parse(await open(protectedKey, playlist.sealedDetails));
  const { sealedDetails, ...rest } = playlist;
  return { ...rest, address: d.address ?? null, username: d.username ?? null, password: d.password ?? null };
}

export async function protect(playlist, protectedKey) {
  const details = JSON.stringify({ address: playlist.address ?? null, username: playlist.username ?? null, password: playlist.password ?? null });
  const { address, username, password, ...rest } = playlist;
  return { ...rest, protected: true, sealedDetails: await seal(protectedKey, details) };
}

/**
 * Après un conflit (409) : le contenu le plus récent du service, avec par-dessus les playlists modifiées ici
 * (leur révision passe au-dessus de celle du service).
 */
export function rebase(remote, edited) {
  const byUid = new Map(remote.playlists.map((p) => [p.uid, p]));
  for (const p of edited) {
    const r = byUid.get(p.uid);
    byUid.set(p.uid, { ...p, rev: Math.max(p.rev, (r?.rev ?? 0) + 1) });
  }
  return { ...remote, playlists: [...byUid.values()] };
}

// ---------------------------------------------------------------- interface (navigateur seulement)

if (typeof document !== 'undefined') {
  const $ = (sel) => document.querySelector(sel);
  const state = { id: null, keys: null, version: 0, payload: { v: 1, playlists: [], protectedKeys: {} }, edited: new Map(), unlocked: new Map() };

  const show = (name) => document.querySelectorAll('[data-view]').forEach((el) => { el.hidden = el.dataset.view !== name; });
  const message = (text, error = false) => { const m = $('#message'); m.textContent = text || ''; m.className = error ? 'error' : ''; };

  async function api(method, body) {
    const res = await fetch(`/api/devices/${encodeURIComponent(state.id)}`, {
      method,
      headers: { 'content-type': 'application/json', authorization: `Bearer ${state.keys.auth}` },
      body: body ? JSON.stringify(body) : undefined,
    });
    const data = res.status === 204 ? null : await res.json().catch(() => null);
    return { status: res.status, data };
  }

  async function load() {
    const { status, data } = await api('GET');
    if (status === 401 || status === 404) throw new Error('Identifiant ou code incorrect, ou gestion à distance désactivée sur l’appareil.');
    if (status === 429) throw new Error(data?.error || 'Trop d’essais : réessaie dans une minute.');
    if (status !== 200) throw new Error('Service indisponible, réessaie plus tard.');
    state.version = data.version;
    state.payload = data.payload ? JSON.parse(await open(state.keys.encryption, data.payload)) : { v: 1, playlists: [], protectedKeys: {} };
    state.payload.protectedKeys ??= {};
  }

  async function save() {
    for (let attempt = 0; attempt < 3; attempt++) {
      const sealed = await seal(state.keys.encryption, JSON.stringify(state.payload));
      const { status, data } = await api('PUT', { payload: sealed, baseVersion: state.version });
      if (status === 200) { state.version = data.version; state.edited.clear(); return; }
      if (status !== 409) throw new Error('Enregistrement impossible, réessaie plus tard.');
      await load(); // quelqu'un d'autre a enregistré entre-temps : on repart de sa version
      state.payload = rebase(state.payload, [...state.edited.values()]);
    }
    throw new Error('Trop de modifications en même temps : recharge la page.');
  }

  function render() {
    const list = $('#playlists');
    list.innerHTML = '';
    const visible = state.payload.playlists.filter((p) => !p.deleted);
    $('#empty').hidden = visible.length > 0;
    for (const p of visible) {
      const li = document.createElement('li');
      const name = document.createElement('span');
      name.textContent = p.name;
      if (p.protected) {
        const badge = document.createElement('small');
        badge.className = 'badge';
        badge.textContent = 'protégée';
        name.append(' ', badge);
      }
      const edit = document.createElement('button');
      edit.textContent = p.protected && !state.unlocked.has(p.uid) ? 'Déverrouiller' : 'Modifier';
      edit.onclick = () => (p.protected && !state.unlocked.has(p.uid) ? unlock(p) : openForm(p));
      const del = document.createElement('button');
      del.textContent = 'Supprimer';
      del.className = 'danger';
      del.onclick = () => remove(p);
      li.append(name, edit, del);
      list.append(li);
    }
  }

  async function unlock(p) {
    const pin = prompt(`Code à 4 chiffres de « ${p.name} »`);
    if (!pin) return;
    const wrapped = state.payload.protectedKeys[p.uid];
    const key = wrapped ? await unwrapProtectedKey(wrapped, pin, p.uid) : null;
    if (!key) { message('Code faux.', true); return; }
    state.unlocked.set(p.uid, key);
    openForm(p);
  }

  async function openForm(p) {
    const key = p?.protected ? state.unlocked.get(p.uid) : null;
    const full = p ? (key ? await unprotect(p, key) : p) : null;
    $('#form-title').textContent = p ? `Modifier « ${p.name} »` : 'Ajouter une playlist';
    $('#f-name').value = full?.name ?? '';
    $('#f-address').value = full?.address ?? '';
    $('#f-username').value = full?.username ?? '';
    $('#f-password').value = '';
    $('#f-password').placeholder = p ? 'Laisser vide pour le garder' : '';
    $('#form').dataset.uid = p?.uid ?? '';
    show('form');
  }

  $('#f-address').addEventListener('change', () => {
    const parsed = parseAddress($('#f-address').value);
    if (!parsed) return;
    if (parsed.username) $('#f-username').value = parsed.username;
    if (parsed.password) $('#f-password').value = parsed.password;
    if (parsed.username || parsed.password) $('#f-address').value = parsed.server;
  });

  $('#form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const uid = $('#form').dataset.uid;
    const existing = state.payload.playlists.find((p) => p.uid === uid);
    const parsed = parseAddress($('#f-address').value);
    const name = $('#f-name').value.trim();
    if (!name) return message('Donne un nom à la playlist.', true);
    if (!parsed) return message('Adresse du serveur invalide.', true);
    const key = existing?.protected ? state.unlocked.get(uid) : null;
    const before = existing ? (key ? await unprotect(existing, key) : existing) : null;
    let entry = {
      uid: existing?.uid ?? crypto.randomUUID(),
      name,
      address: parsed.server,
      username: $('#f-username').value.trim() || parsed.username,
      password: $('#f-password').value || before?.password || parsed.password,
      protected: existing?.protected ?? false,
      rev: (existing?.rev ?? 0) + 1,
      deleted: false,
    };
    if (!entry.username || !entry.password) return message('Identifiant et mot de passe nécessaires.', true);
    if (key) entry = await protect(entry, key);
    state.payload.playlists = [...state.payload.playlists.filter((p) => p.uid !== entry.uid), entry];
    state.edited.set(entry.uid, entry);
    try {
      await save();
      message('Enregistré. L’appareil le prendra au prochain lancement de l’app, ou dans les 10 minutes.');
      show('list');
      render();
    } catch (err) { message(err.message, true); }
  });

  async function remove(p) {
    if (!confirm(`Supprimer « ${p.name} » de l’appareil ?`)) return;
    const tomb = { uid: p.uid, name: p.name, protected: p.protected, rev: p.rev + 1, deleted: true, deletedAt: Math.floor(Date.now() / 1000) };
    state.payload.playlists = state.payload.playlists.map((x) => (x.uid === p.uid ? tomb : x));
    state.edited.set(p.uid, tomb);
    try { await save(); message('Supprimée.'); render(); } catch (err) { message(err.message, true); }
  }

  $('#cancel').onclick = () => { show('list'); message(''); };
  $('#add').onclick = () => openForm(null);

  $('#login').addEventListener('submit', async (e) => {
    e.preventDefault();
    const id = normalizeId($('#l-id').value);
    const code = $('#l-code').value;
    if (!isValidId(id) || !isValidCode(code)) return message('Identifiant ou code mal saisi (voir l’écran de l’appareil).', true);
    message('Ouverture… (quelques secondes)');
    try {
      state.id = id;
      state.keys = await deriveKeys(code, id);
      await load();
      $('#device').textContent = id;
      message('');
      show('list');
      render();
    } catch (err) { message(err.message, true); }
  });

  // Code QR de l'appareil : #id=…&code=… (la partie après # n'est jamais envoyée au service).
  const params = new URLSearchParams(location.hash.slice(1));
  if (params.get('id')) $('#l-id').value = params.get('id');
  if (params.get('code')) $('#l-code').value = params.get('code');
  history.replaceState(null, '', location.pathname);
  show('login');
  if (params.get('id') && params.get('code')) $('#login').requestSubmit();
}
