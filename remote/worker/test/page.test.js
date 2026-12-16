import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';
import { deriveKeys, open, parseAddress, protect, unprotect, unwrapProtectedKey, rebase, isValidCode, isValidId } from '../src/page-app.js';

// La page doit chiffrer exactement comme le cœur : mêmes vecteurs que RemoteCryptoTest (Kotlin).
const vectors = Object.fromEntries(
  [...readFileSync(new URL('../../../core/src/commonTest/kotlin/app/improvedtv/core/remote/RemoteVectors.kt', import.meta.url), 'utf8')
    .matchAll(/const val (\w+) = ("(?:[^"\\]|\\.)*")/g)].map(([, k, v]) => [k, JSON.parse(v)]),
);
const hex = (b) => Buffer.from(b).toString('hex');

describe('page de gestion', () => {
  it('derivesTheSameKeysAsTheCore', async () => {
    const k = await deriveKeys(vectors.CODE, vectors.DEVICE_ID);
    expect(hex(k.encryption)).toBe(vectors.ENCRYPTION_KEY_HEX);
    expect(k.auth).toBe(vectors.AUTH_HEX);
    expect(k.authHash).toBe(vectors.AUTH_HASH_HEX);
    expect(await open(k.encryption, vectors.SEALED_BASE64)).toBe(vectors.PLAINTEXT);
  });

  it('acceptsCodeTypedWithDashOrLowercase', async () => {
    const k = await deriveKeys('k7qpm-3xw9t', 'a1:b2:c3:d4:e5:f6');
    expect(k.authHash).toBe(vectors.AUTH_HASH_HEX);
    expect(isValidCode('k7qpm-3xw9t')).toBe(true);
    expect(isValidCode('K7QPM-3XW91')).toBe(false);
    expect(isValidId('a1:b2:c3:d4:e5:f6')).toBe(true);
  });

  it('unlocksAProtectedPlaylistWithItsPin', async () => {
    expect(await unwrapProtectedKey(vectors.PIN_WRAPPED, '0000', 'a')).toBeNull();
    const key = await unwrapProtectedKey(vectors.PIN_WRAPPED, '1234', 'a');
    expect(hex(key)).toBe(vectors.PROTECTED_KEY_HEX);
    const clear = await unprotect({ uid: 'a', name: 'A', protected: true, sealedDetails: vectors.SEALED_DETAILS }, key);
    expect(clear.password).toBe('secret');
    const again = await protect(clear, key);
    expect(JSON.stringify(again)).not.toContain('secret');
  });

  it('parsesAFullPlaylistAddress', () => {
    expect(parseAddress('http://Srv.tld:8080/get.php?username=moi&password=secret&type=m3u_plus'))
      .toEqual({ server: 'http://srv.tld:8080', username: 'moi', password: 'secret' });
    expect(parseAddress('srv.tld')).toEqual({ server: 'http://srv.tld', username: null, password: null });
  });

  it('rebaseKeepsLocalEditsAboveTheService', () => {
    const remote = { v: 1, playlists: [{ uid: 'a', name: 'service', rev: 5 }, { uid: 'b', name: 'B', rev: 1 }], protectedKeys: {} };
    const out = rebase(remote, [{ uid: 'a', name: 'ici', rev: 3 }]);
    expect(out.playlists.find((p) => p.uid === 'a')).toEqual({ uid: 'a', name: 'ici', rev: 6 });
    expect(out.playlists).toHaveLength(2);
  });
});
