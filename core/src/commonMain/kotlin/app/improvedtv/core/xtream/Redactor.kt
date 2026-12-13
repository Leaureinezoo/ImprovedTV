package app.improvedtv.core.xtream

import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart

/** Retire les identifiants Xtream d'un texte (message d'erreur, URL) avant de l'afficher ou de le journaliser. */
object Redactor {
    private const val MASK = "***"
    private val credentialParams = Regex("((?:username|password)=)[^&\\s]*", RegexOption.IGNORE_CASE)

    fun redact(text: String, credentials: XtreamCredentials): String {
        val secrets = listOf(credentials.password, credentials.username)
            .filter { it.isNotEmpty() }
            .flatMap { listOf(it, it.encodeURLParameter(), it.encodeURLPathPart()) }
            .distinct()
            .sortedByDescending { it.length }

        var out = credentialParams.replace(text) { it.groupValues[1] + MASK }
        for (secret in secrets) out = out.replace(secret, MASK)
        return out
    }
}
