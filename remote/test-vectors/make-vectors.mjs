// Vecteurs de référence de la gestion à distance, produits par WebCrypto (le même que dans la page web).
// Le cœur (JVM et tvOS) doit retrouver exactement ces valeurs : RemoteCryptoTest.
// Usage : node remote/test-vectors/make-vectors.mjs > core/src/commonTest/kotlin/app/improvedtv/core/remote/RemoteVectors.kt
const { subtle } = globalThis.crypto;
const enc = new TextEncoder();
const hex = (b) => Buffer.from(b).toString('hex');
const b64 = (b) => Buffer.from(b).toString('base64');

async function derive(code, deviceId) {
  const base = await subtle.importKey('raw', enc.encode(code), 'PBKDF2', false, ['deriveBits']);
  const master = await subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt: enc.encode(deviceId), iterations: 200000 }, base, 256);
  const hk = await subtle.importKey('raw', master, 'HKDF', false, ['deriveBits']);
  const encKey = await subtle.deriveBits({ name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(0), info: enc.encode('improvedtv-enc') }, hk, 256);
  const auth = await subtle.deriveBits({ name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(0), info: enc.encode('improvedtv-auth') }, hk, 256);
  const authHash = await subtle.digest('SHA-256', auth);
  return { encKey: new Uint8Array(encKey), auth: new Uint8Array(auth), authHash: new Uint8Array(authHash) };
}

const code = 'K7QPM3XW9T';
const deviceId = 'A1:B2:C3:D4:E5:F6';
const k = await derive(code, deviceId);
const iv = Uint8Array.from({ length: 12 }, (_, i) => i + 1);
const plaintext = '{"v":1,"playlists":[{"name":"Salon","password":"secret"}]}';
const key = await subtle.importKey('raw', k.encKey, 'AES-GCM', false, ['encrypt']);
const ct = new Uint8Array(await subtle.encrypt({ name: 'AES-GCM', iv }, key, enc.encode(plaintext)));
const sealed = new Uint8Array(iv.length + ct.length); sealed.set(iv); sealed.set(ct, iv.length);

// Playlist protégée : clé des protégées fixe, scellée par le code « 1234 » de la playlist « a » ; détails scellés.
const pinMaster = await subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt: enc.encode('pin:a'), iterations: 200000 },
  await subtle.importKey('raw', enc.encode('1234'), 'PBKDF2', false, ['deriveBits']), 256);
const pinKey = new Uint8Array(await subtle.deriveBits({ name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(0), info: enc.encode('improvedtv-pin') },
  await subtle.importKey('raw', pinMaster, 'HKDF', false, ['deriveBits']), 256));
const protectedKey = Uint8Array.from({ length: 32 }, (_, i) => 100 + i);
const sealWith = async (raw, text) => {
  const k = await subtle.importKey('raw', raw, 'AES-GCM', false, ['encrypt']);
  const c = new Uint8Array(await subtle.encrypt({ name: 'AES-GCM', iv }, k, enc.encode(text)));
  const out = new Uint8Array(12 + c.length); out.set(iv); out.set(c, 12); return b64(out);
};
const wrapped = await sealWith(pinKey, b64(protectedKey));
const details = await sealWith(protectedKey, JSON.stringify({ address: 'http://a.tld', username: 'moi', password: 'secret' }));

console.log(`package app.improvedtv.core.remote

/** Produit par remote/test-vectors/make-vectors.mjs (WebCrypto, Node ${process.version}) — ne pas modifier à la main. */
internal object RemoteVectors {
    const val CODE = "${code}"
    const val DEVICE_ID = "${deviceId}"
    const val ENCRYPTION_KEY_HEX = "${hex(k.encKey)}"
    const val AUTH_HEX = "${hex(k.auth)}"
    const val AUTH_HASH_HEX = "${hex(k.authHash)}"
    const val PLAINTEXT = ${JSON.stringify(plaintext)}
    const val SEALED_BASE64 = "${b64(sealed)}"
    const val PROTECTED_KEY_HEX = "${hex(protectedKey)}"
    const val PIN_WRAPPED = "${wrapped}"
    const val SEALED_DETAILS = "${details}"
}`);
