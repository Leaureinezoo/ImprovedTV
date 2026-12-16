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
}`);
