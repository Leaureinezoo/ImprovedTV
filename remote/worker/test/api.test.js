import { describe, expect, it } from 'vitest';
import { handle, MemoryStore, MemoryLimiter } from '../src/api.js';

// Gestion à distance (tâche R3) : le service ne garde que du chiffré, une bonne clé passe toujours.
const enc = new TextEncoder();
const hex = (b) => Buffer.from(b).toString('hex');
const sha256 = async (b) => new Uint8Array(await crypto.subtle.digest('SHA-256', b));
const ID = 'A1:B2:C3:D4:E5:F6';

async function keyPair() {
  const auth = crypto.getRandomValues(new Uint8Array(32));
  return { auth: hex(auth), authHash: hex(await sha256(auth)) };
}

function client(store = new MemoryStore(), limiter = new MemoryLimiter(30)) {
  const call = (method, path, { body, token, ip = '1.1.1.1' } = {}) =>
    handle(new Request(`https://x.test${path}`, {
      method,
      headers: { 'content-type': 'application/json', 'cf-connecting-ip': ip, ...(token ? { authorization: `Bearer ${token}` } : {}) },
      body: body ? JSON.stringify(body) : undefined,
    }), { store, limiter, now: () => 1_800_000_000 });
  return { call, store };
}

describe('service de gestion à distance', () => {
  it('createThenReadWithRightKey', async () => {
    const { call } = client();
    const k = await keyPair();
    expect((await call('POST', `/api/devices/${ID}`, { body: { authHash: k.authHash } })).status).toBe(201);
    expect((await call('PUT', `/api/devices/${ID}`, { token: k.auth, body: { payload: 'CHIFFRE', baseVersion: 0 } })).status).toBe(200);
    const read = await call('GET', `/api/devices/${ID}`, { token: k.auth });
    expect(read.status).toBe(200);
    expect(await read.json()).toEqual({ version: 1, payload: 'CHIFFRE' });
  });

  it('wrongKeyIsRefused', async () => {
    const { call } = client();
    const k = await keyPair();
    await call('POST', `/api/devices/${ID}`, { body: { authHash: k.authHash } });
    const other = await keyPair();
    expect((await call('GET', `/api/devices/${ID}`, { token: other.auth })).status).toBe(401);
    expect((await call('PUT', `/api/devices/${ID}`, { token: other.auth, body: { payload: 'X', baseVersion: 0 } })).status).toBe(401);
    expect((await call('POST', `/api/devices/${ID}`, { body: { authHash: other.authHash } })).status).toBe(403);
  });

  it('wrongKeyNeverBlocksRightKey', async () => {
    const { call } = client();
    const k = await keyPair();
    await call('POST', `/api/devices/${ID}`, { body: { authHash: k.authHash }, ip: '2.2.2.2' });
    const bad = await keyPair();
    let limited = false;
    for (let i = 0; i < 40; i++) {
      const r = await call('GET', `/api/devices/${ID}`, { token: bad.auth, ip: '6.6.6.6' });
      if (r.status === 429) limited = true;
    }
    expect(limited).toBe(true); // l'attaquant est freiné
    expect((await call('GET', `/api/devices/${ID}`, { token: k.auth, ip: '2.2.2.2' })).status).toBe(200); // l'appareil non
  });

  it('conflictReturns409', async () => {
    const { call } = client();
    const k = await keyPair();
    await call('POST', `/api/devices/${ID}`, { body: { authHash: k.authHash } });
    await call('PUT', `/api/devices/${ID}`, { token: k.auth, body: { payload: 'A', baseVersion: 0 } });
    const r = await call('PUT', `/api/devices/${ID}`, { token: k.auth, body: { payload: 'B', baseVersion: 0 } });
    expect(r.status).toBe(409);
    expect(await r.json()).toEqual({ version: 1 });
  });

  it('deleteRemovesTheRecord', async () => {
    const { call, store } = client();
    const k = await keyPair();
    await call('POST', `/api/devices/${ID}`, { body: { authHash: k.authHash } });
    expect((await call('DELETE', `/api/devices/${ID}`, { token: k.auth })).status).toBe(204);
    expect(await store.get(ID)).toBeNull();
  });

  it('codeChangeNeedsTheOldKeyAndClearsContent', async () => {
    const { call } = client();
    const k = await keyPair();
    await call('POST', `/api/devices/${ID}`, { body: { authHash: k.authHash } });
    await call('PUT', `/api/devices/${ID}`, { token: k.auth, body: { payload: 'A', baseVersion: 0 } });
    const fresh = await keyPair();
    expect((await call('POST', `/api/devices/${ID}`, { token: k.auth, body: { authHash: fresh.authHash } })).status).toBe(200);
    expect((await call('GET', `/api/devices/${ID}`, { token: k.auth })).status).toBe(401);
    const read = await call('GET', `/api/devices/${ID}`, { token: fresh.auth });
    expect((await read.json()).payload).toBeNull(); // chiffré avec l'ancien code : l'appareil republie
  });

  it('serverNeverSeesClearText', async () => {
    const { call, store } = client();
    const k = await keyPair();
    await call('POST', `/api/devices/${ID}`, { body: { authHash: k.authHash } });
    const key = await crypto.subtle.importKey('raw', crypto.getRandomValues(new Uint8Array(32)), 'AES-GCM', false, ['encrypt']);
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const ct = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, enc.encode('{"password":"secret"}')));
    const sealed = Buffer.concat([iv, ct]).toString('base64');
    await call('PUT', `/api/devices/${ID}`, { token: k.auth, body: { payload: sealed, baseVersion: 0 } });
    expect(JSON.stringify(await store.get(ID))).not.toContain('secret');
  });

  it('rejectsBadInput', async () => {
    const { call } = client();
    expect((await call('POST', '/api/devices/nimporte', { body: { authHash: 'x' } })).status).toBe(400);
    const k = await keyPair();
    await call('POST', `/api/devices/${ID}`, { body: { authHash: k.authHash } });
    const big = 'A'.repeat(300_000);
    expect((await call('PUT', `/api/devices/${ID}`, { token: k.auth, body: { payload: big, baseVersion: 0 } })).status).toBe(413);
  });
});
