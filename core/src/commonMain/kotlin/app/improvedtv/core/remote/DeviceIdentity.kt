package app.improvedtv.core.remote

import dev.whyoleg.cryptography.random.CryptographyRandom

/** Identité d'un appareil pour la gestion à distance : identifiant (non secret) et code d'accès (secret). */
data class DeviceIdentity(val id: String, val code: String) {
    override fun toString(): String = "DeviceIdentity(id=$id, code=***)"
}

/** Gardée de façon permanente : préférences chiffrées sur Android, trousseau sur Apple (survit au vidage du cache tvOS). */
interface DeviceIdentityStore {
    fun load(): DeviceIdentity?
    fun save(identity: DeviceIdentity?)
}

object DeviceIdentities {
    /** Sans caractères ambigus (0/O, 1/I/L). */
    const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    private const val CODE_LENGTH = 10

    /** Identifiant façon adresse MAC (6 octets au hasard, les vraies ne sont plus accessibles aux apps) et code. */
    fun new(): DeviceIdentity {
        val id = CryptographyRandom.nextBytes(6).joinToString(":") { (it.toInt() and 0xff).toString(16).padStart(2, '0').uppercase() }
        val code = (1..CODE_LENGTH).map { ALPHABET[CryptographyRandom.nextInt(ALPHABET.length)] }.joinToString("")
        return DeviceIdentity(id, code)
    }

    /** Code affiché en deux groupes de cinq : `K7QPM-3XW9T`. */
    fun format(code: String): String = code.chunked(5).joinToString("-")

    fun normalize(input: String): String = input.uppercase().filter { it != '-' && !it.isWhitespace() }

    fun isValidCode(input: String): Boolean = normalize(input).let { c -> c.length == CODE_LENGTH && c.all { it in ALPHABET } }
}
