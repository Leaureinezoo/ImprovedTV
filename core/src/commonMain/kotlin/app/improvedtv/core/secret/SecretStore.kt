package app.improvedtv.core.secret

/** Stockage des secrets (mots de passe des playlists) dans le trousseau sécurisé du système. */
interface SecretStore {
    fun put(key: String, value: String)
    fun get(key: String): String?
    fun remove(key: String)
}

/** Pour les tests et la JVM : rien n'est écrit sur disque. */
class InMemorySecretStore : SecretStore {
    private val values = mutableMapOf<String, String>()
    override fun put(key: String, value: String) { values[key] = value }
    override fun get(key: String): String? = values[key]
    override fun remove(key: String) { values.remove(key) }
}
