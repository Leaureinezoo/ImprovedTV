package app.improvedtv.core.xtream

import io.ktor.http.DEFAULT_PORT
import io.ktor.http.Url

/** Adresse normalisée d'un serveur Xtream : `scheme://host[:port]`, en minuscules, sans slash final. */
data class XtreamServer(val baseUrl: String)

/** Identifiants d'un compte Xtream. Ne jamais les journaliser : [toString] les masque. */
data class XtreamCredentials(val server: XtreamServer, val username: String, val password: String) {
    override fun toString(): String = "XtreamCredentials(server=$server, username=***, password=***)"
}

/** Résultat de la lecture d'une adresse saisie ou collée par l'utilisateur. */
data class ParsedAddress(val server: XtreamServer, val username: String?, val password: String?) {
    override fun toString(): String =
        "ParsedAddress(server=$server, username=${username?.let { "***" }}, password=${password?.let { "***" }})"
}

object XtreamAddressParser {
    private val schemePrefix = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://")
    private val validHost = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*$")

    /**
     * Lit une adresse de serveur (« domaine.tld », « https://domaine.tld:8080/ ») ou une adresse
     * de playlist/API Xtream (`…/get.php?username=…&password=…`). Renvoie null si l'entrée est inexploitable.
     */
    fun parse(input: String): ParsedAddress? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val withScheme = schemePrefix.find(trimmed)
            ?.let { match -> match.groupValues[1].lowercase() + trimmed.substring(match.groupValues[1].length) }
            ?: "http://$trimmed"

        val url = try {
            Url(withScheme)
        } catch (_: Exception) {
            return null
        }

        val scheme = url.protocol.name
        if (scheme != "http" && scheme != "https") return null
        val host = url.host.lowercase()
        if (!validHost.matches(host)) return null

        val port = url.specifiedPort
        val portSuffix = if (port == DEFAULT_PORT || port == url.protocol.defaultPort) "" else ":$port"

        return ParsedAddress(
            server = XtreamServer("$scheme://$host$portSuffix"),
            username = url.parameters["username"]?.takeIf { it.isNotEmpty() },
            password = url.parameters["password"]?.takeIf { it.isNotEmpty() },
        )
    }
}
