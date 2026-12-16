// Gestion des playlists à distance d'ImprovedTV : l'API du service (conception du 16/12).
// Le service ne garde que du chiffré : l'appareil et la page chiffrent avec une clé tirée du code d'accès.
// Il ne connaît que l'empreinte SHA-256 de la clé d'authentification ; une bonne clé n'est jamais refusée à cause d'un
// autre (la limite d'essais est comptée par adresse IP).

const ID_PATTERN = /^([0-9A-F]{2}:){5}[0-9A-F]{2}$/;
const HEX_64 = /^[0-9a-f]{64}$/;
const MAX_PAYLOAD = 256 * 1024;

const json = (status, body) =>
  new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' },
  });

const hexToBytes = (h) => new Uint8Array(h.match(/../g).map((b) => parseInt(b, 16)));
const toHex = (b) => Array.from(new Uint8Array(b), (x) => x.toString(16).padStart(2, '0')).join('');

function equalTimingSafe(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

async function authHashOf(request) {
  const header = request.headers.get('authorization') || '';
  const token = header.startsWith('Bearer ') ? header.slice(7).trim().toLowerCase() : '';
  if (!HEX_64.test(token)) return null;
  return toHex(await crypto.subtle.digest('SHA-256', hexToBytes(token)));
}

/** Stockage : D1 en production, mémoire dans les tests. */
export class MemoryStore {
  constructor() { this.rows = new Map(); }
  async get(id) { return this.rows.get(id) ?? null; }
  async insert(row) { this.rows.set(row.id, { ...row }); }
  async update(id, fields) { this.rows.set(id, { ...this.rows.get(id), ...fields }); }
  async remove(id) { this.rows.delete(id); }
}

export class D1Store {
  constructor(db) { this.db = db; }
  async get(id) {
    return await this.db.prepare('SELECT id, auth_hash AS authHash, payload, version, last_seen AS lastSeen FROM devices WHERE id = ?').bind(id).first() ?? null;
  }
  async insert(row) {
    await this.db.prepare('INSERT INTO devices (id, auth_hash, payload, version, last_seen) VALUES (?, ?, ?, ?, ?)')
      .bind(row.id, row.authHash, row.payload, row.version, row.lastSeen).run();
  }
  async update(id, f) {
    const row = { ...(await this.get(id)), ...f };
    await this.db.prepare('UPDATE devices SET auth_hash = ?, payload = ?, version = ?, last_seen = ? WHERE id = ?')
      .bind(row.authHash, row.payload, row.version, row.lastSeen, id).run();
  }
  async remove(id) { await this.db.prepare('DELETE FROM devices WHERE id = ?').bind(id).run(); }
  async removeInactiveSince(epochSeconds) { await this.db.prepare('DELETE FROM devices WHERE last_seen < ?').bind(epochSeconds).run(); }
}

/** Limite d'essais par adresse IP : limiteur de débit Cloudflare en production, compteur en mémoire dans les tests. */
export class MemoryLimiter {
  constructor(limit) { this.limit = limit; this.counts = new Map(); }
  async allow(key) {
    const n = (this.counts.get(key) ?? 0) + 1;
    this.counts.set(key, n);
    return n <= this.limit;
  }
}

export class CloudflareLimiter {
  constructor(binding) { this.binding = binding; }
  async allow(key) { return this.binding ? (await this.binding.limit({ key })).success : true; }
}

/**
 * POST   /api/devices/{id}  {authHash}      création (201) ; même empreinte (200) ; nouveau code avec l'ancienne clé (200)
 * GET    /api/devices/{id}  Bearer clé      {version, payload}
 * PUT    /api/devices/{id}  {payload, baseVersion}   écriture conditionnelle (409 + version courante)
 * DELETE /api/devices/{id}  Bearer clé      désactivation (204)
 */
export async function handle(request, { store, limiter, now }) {
  const url = new URL(request.url);
  const match = url.pathname.match(/^\/api\/devices\/([^/]+)$/);
  if (!match) return json(404, { error: 'introuvable' });
  const id = decodeURIComponent(match[1]).toUpperCase();
  if (!ID_PATTERN.test(id)) return json(400, { error: 'identifiant invalide' });
  const ip = request.headers.get('cf-connecting-ip') || 'inconnue';
  if (!(await limiter.allow(`ip:${ip}`))) return json(429, { error: 'trop d’essais, réessaie dans une minute' });

  const row = await store.get(id);
  const given = await authHashOf(request);
  const authorized = row && given && equalTimingSafe(given, row.authHash);
  const t = now();

  if (request.method === 'POST') {
    const body = await request.json().catch(() => null);
    const authHash = body?.authHash?.toLowerCase();
    if (!HEX_64.test(authHash || '')) return json(400, { error: 'empreinte invalide' });
    if (!row) {
      await store.insert({ id, authHash, payload: null, version: 0, lastSeen: t });
      return json(201, { version: 0 });
    }
    if (equalTimingSafe(authHash, row.authHash)) return json(200, { version: row.version });
    if (!authorized) return json(403, { error: 'appareil déjà enregistré avec un autre code' });
    await store.update(id, { authHash, payload: null, version: row.version + 1, lastSeen: t });
    return json(200, { version: row.version + 1 });
  }

  if (!row) return json(404, { error: 'appareil inconnu' });
  if (!authorized) return json(401, { error: 'identifiant ou code incorrect' });

  if (request.method === 'GET') {
    await store.update(id, { lastSeen: t });
    return json(200, { version: row.version, payload: row.payload ?? null });
  }
  if (request.method === 'PUT') {
    const text = await request.text();
    if (text.length > MAX_PAYLOAD) return json(413, { error: 'contenu trop gros' });
    const body = (() => { try { return JSON.parse(text); } catch { return null; } })();
    if (typeof body?.payload !== 'string' || !Number.isInteger(body?.baseVersion)) return json(400, { error: 'requête invalide' });
    if (body.baseVersion !== row.version) return json(409, { version: row.version });
    await store.update(id, { payload: body.payload, version: row.version + 1, lastSeen: t });
    return json(200, { version: row.version + 1 });
  }
  if (request.method === 'DELETE') {
    await store.remove(id);
    return json(204);
  }
  return json(405, { error: 'méthode non permise' });
}
