package app.improvedtv.core.probe

import app.improvedtv.core.catalog.DisplayNames
import app.improvedtv.core.language.LanguageRules
import app.improvedtv.core.xtream.AuthResult
import app.improvedtv.core.xtream.OutputFormat
import app.improvedtv.core.xtream.Redactor
import app.improvedtv.core.xtream.StreamUrls
import app.improvedtv.core.xtream.XtreamAddressParser
import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.xtream.XtreamCredentials
import app.improvedtv.core.xtream.describeAuth
import kotlinx.coroutines.CancellationException

/** Résultat de l'app d'essai Apple TV ; [Playable.url] contient les identifiants : ne jamais l'afficher ni la journaliser. */
sealed interface ProbeResult {
    data class Playable(val url: String, val channelName: String) : ProbeResult
    data class Failed(val reason: String) : ProbeResult
}

/**
 * App d'essai Apple TV (étape 1, tâche 1) : à partir de l'adresse de la playlist, la première chaîne française du
 * fournisseur (sinon la première), en M3U8 — le seul format du direct qu'AVPlayer sait lire.
 */
object LiveProbe {
    suspend fun firstLiveUrl(address: String): ProbeResult = firstLiveUrl(address) { XtreamClient(it) }

    internal suspend fun firstLiveUrl(address: String, clientFor: (XtreamCredentials) -> XtreamClient): ProbeResult {
        val parsed = XtreamAddressParser.parse(address.trim()) ?: return ProbeResult.Failed("Adresse non reconnue.")
        val username = parsed.username
        val password = parsed.password
        if (username.isNullOrEmpty() || password.isNullOrEmpty()) {
            return ProbeResult.Failed("L'adresse doit contenir l'identifiant et le mot de passe (get.php?username=…&password=…).")
        }
        val credentials = XtreamCredentials(parsed.server, username, password)
        val client = clientFor(credentials)
        return try {
            val auth = client.authenticate()
            if (auth !is AuthResult.Success) return ProbeResult.Failed(Redactor.redact(describeAuth(auth), credentials))
            val allowed = auth.account.allowedOutputFormats
            if (allowed.isNotEmpty() && OutputFormat.M3U8 !in allowed) {
                return ProbeResult.Failed("Ce fournisseur ne propose pas de flux lisible par l'Apple TV pour l'instant.")
            }
            val channels = client.liveStreams()
            val pick = channels.firstOrNull { it.name.trim().startsWith("FR", ignoreCase = true) }
                ?: channels.firstOrNull()
                ?: return ProbeResult.Failed("Aucune chaîne dans la playlist.")
            ProbeResult.Playable(
                StreamUrls.live(credentials, pick.streamId, OutputFormat.M3U8),
                DisplayNames.clean(pick.name, LanguageRules.DEFAULT).title,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProbeResult.Failed(Redactor.redact(e.message ?: e::class.simpleName ?: "erreur", credentials))
        }
    }
}
