package app.improvedtv.probe

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.core.model.LiveChannel
import app.improvedtv.core.model.VodItem
import app.improvedtv.core.xtream.AuthResult
import app.improvedtv.core.xtream.OutputFormat
import app.improvedtv.core.xtream.StreamUrls
import app.improvedtv.core.xtream.XtreamAddressParser
import app.improvedtv.core.xtream.XtreamClient
import app.improvedtv.core.xtream.XtreamCredentials
import app.improvedtv.core.xtream.XtreamException
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/** État de la sonde. Les identifiants restent en mémoire : rien n'est enregistré sur l'appareil. */
class ProbeViewModel : ViewModel() {
    var address by mutableStateOf("")
    var username by mutableStateOf("")
    var password by mutableStateOf("")
    var status by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var connected by mutableStateOf(false)
        private set

    var live by mutableStateOf<List<LiveChannel>>(emptyList())
        private set
    var vod by mutableStateOf<List<VodItem>>(emptyList())
        private set
    var catalogStats by mutableStateOf("")
        private set
    var liveFormat by mutableStateOf(OutputFormat.TS)

    private var credentials: XtreamCredentials? = null
    private var client: XtreamClient? = null

    /** Coller une adresse de playlist (get.php?username=…&password=…) remplit les trois champs. */
    fun onAddressChanged(value: String) {
        address = value
        val parsed = XtreamAddressParser.parse(value) ?: return
        parsed.username?.let { username = it }
        parsed.password?.let { password = it }
    }

    fun connect() {
        connectionProblem(address, username, password)?.let {
            status = it
            return
        }
        val parsed = XtreamAddressParser.parse(address) ?: return
        val creds = XtreamCredentials(parsed.server, username.trim(), password)
        val newClient = XtreamClient(creds)
        busy = true
        status = "Connexion à ${parsed.server.baseUrl}…"
        viewModelScope.launch {
            val result = newClient.authenticate()
            status = describe(result)
            if (result is AuthResult.Success) {
                credentials = creds
                client = newClient
                connected = true
                loadCatalog()
            }
            busy = false
        }
    }

    fun reloadCatalog() {
        if (!busy) viewModelScope.launch { loadCatalog() }
    }

    private suspend fun loadCatalog() {
        val c = client ?: return
        busy = true
        status = "Chargement du catalogue…"
        try {
            val liveMark = TimeSource.Monotonic.markNow()
            live = c.liveStreams()
            val liveMs = liveMark.elapsedNow().inWholeMilliseconds
            val vodMark = TimeSource.Monotonic.markNow()
            vod = c.vodStreams()
            val vodMs = vodMark.elapsedNow().inWholeMilliseconds
            catalogStats = "Direct : ${live.size} entrées en $liveMs ms · Films : ${vod.size} entrées en $vodMs ms"
            status = "Catalogue chargé."
        } catch (e: XtreamException) {
            status = "Échec du chargement : ${e.reason}"
        } finally {
            busy = false
        }
    }

    fun liveUrl(channel: LiveChannel): String? = credentials?.let { StreamUrls.live(it, channel.streamId, liveFormat) }

    fun vodUrl(item: VodItem): String? = credentials?.let { StreamUrls.vod(it, item.streamId, item.containerExtension) }

    private fun describe(result: AuthResult): String = when (result) {
        is AuthResult.Success -> buildString {
            append("Compte ${result.account.status.name.lowercase()}")
            result.account.maxConnections?.let { append(" · $it connexion(s) max") }
            append(" · formats : ")
            append(result.account.allowedOutputFormats.joinToString { it.name.lowercase() }.ifEmpty { "non précisés" })
        }
        AuthResult.InvalidCredentials -> "Identifiant ou mot de passe refusé."
        is AuthResult.AccountUnavailable -> "Compte indisponible : ${result.status.name.lowercase()}."
        is AuthResult.Unreachable -> "Serveur injoignable : ${result.reason}"
        is AuthResult.UnexpectedResponse -> "Réponse inattendue : ${result.reason}"
    }
}

/** Ce qui empêche la connexion, champ par champ, ou null si tout est renseigné. */
fun connectionProblem(address: String, username: String, password: String): String? {
    val problems = mutableListOf<String>()
    when {
        address.isBlank() -> problems += "Adresse manquante."
        XtreamAddressParser.parse(address) == null -> problems += "Adresse illisible : « ${redactSecrets(address.trim())} »."
    }
    if (username.isBlank()) problems += "Identifiant manquant."
    if (password.isEmpty()) problems += "Mot de passe manquant."
    return problems.joinToString(" ").ifEmpty { null }
}
