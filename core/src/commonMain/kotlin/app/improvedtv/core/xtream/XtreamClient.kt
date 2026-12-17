package app.improvedtv.core.xtream

import app.improvedtv.core.epg.EpgIds
import app.improvedtv.core.epg.ProgrammeRow
import app.improvedtv.core.model.Category
import app.improvedtv.core.model.Episode
import app.improvedtv.core.model.LiveChannel
import app.improvedtv.core.model.SeriesInfo
import app.improvedtv.core.model.TitleDetails
import app.improvedtv.core.model.SeriesItem
import app.improvedtv.core.model.VodItem
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.pluginOrNull
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.exhausted
import io.ktor.utils.io.readBuffer
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.toList
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.io.decodeSourceToSequence
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

enum class OutputFormat { M3U8, TS, RTMP }

enum class AccountStatus { ACTIVE, EXPIRED, BANNED, DISABLED, UNKNOWN }

data class AccountInfo(
    val status: AccountStatus,
    val expiresAtEpochSeconds: Long?,
    val maxConnections: Int?,
    val activeConnections: Int?,
    val allowedOutputFormats: Set<OutputFormat>,
)

sealed interface AuthResult {
    data class Success(val account: AccountInfo) : AuthResult
    data object InvalidCredentials : AuthResult
    data class AccountUnavailable(val status: AccountStatus) : AuthResult

    /** [reason] est déjà débarrassée des identifiants. */
    data class Unreachable(val reason: String) : AuthResult
    data class UnexpectedResponse(val reason: String) : AuthResult
}

/** Échec d'un appel Xtream. [reason] est déjà débarrassée des identifiants. */
open class XtreamException(val reason: String) : Exception(reason)

/** Le fournisseur n'a pas de guide TV (xmltv.php en 404 ou 410) : ce n'est pas une panne. */
class GuideUnavailableException : XtreamException("Guide TV indisponible chez le fournisseur")

class XtreamClient(
    private val credentials: XtreamCredentials,
    private val http: HttpClient = createHttpClient(),
) {
    suspend fun authenticate(): AuthResult {
        val response = try {
            http.get("${credentials.server.baseUrl}/player_api.php") {
                parameter("username", credentials.username)
                parameter("password", credentials.password)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return AuthResult.Unreachable(NetworkReasons.describe(redact(e.message ?: e::class.simpleName ?: "erreur réseau")))
        }

        if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
            return AuthResult.InvalidCredentials
        }
        if (!response.status.isSuccess()) {
            return AuthResult.UnexpectedResponse("HTTP ${response.status.value}")
        }

        val element = parseJson(response.bodyAsText())
            ?: return AuthResult.UnexpectedResponse("Réponse illisible (pas du JSON)")
        if (element is JsonArray) return AuthResult.InvalidCredentials
        if (element !is JsonObject) return AuthResult.UnexpectedResponse("Réponse JSON inattendue")

        val user = try {
            xtreamJson.decodeFromJsonElement(AuthResponseDto.serializer(), element).userInfo
        } catch (e: Exception) {
            return AuthResult.UnexpectedResponse("Réponse JSON inattendue")
        } ?: return AuthResult.UnexpectedResponse("Réponse sans user_info")

        if (user.auth != 1) return AuthResult.InvalidCredentials

        val status = accountStatus(user.status)
        if (status == AccountStatus.EXPIRED || status == AccountStatus.BANNED || status == AccountStatus.DISABLED) {
            return AuthResult.AccountUnavailable(status)
        }

        return AuthResult.Success(
            AccountInfo(
                status = status,
                expiresAtEpochSeconds = user.expDate,
                maxConnections = user.maxConnections,
                activeConnections = user.activeConnections,
                allowedOutputFormats = user.allowedOutputFormats.mapNotNull(::outputFormat).toSet(),
            ),
        )
    }

    suspend fun liveCategories(): List<Category> = categories("get_live_categories")

    suspend fun vodCategories(): List<Category> = categories("get_vod_categories")

    suspend fun seriesCategories(): List<Category> = categories("get_series_categories")

    /** Chaînes du direct, émises une à une : la liste complète n'est jamais gardée en mémoire. */
    fun liveStreamsFlow(): Flow<LiveChannel> = fetchFlow("get_live_streams", LiveStreamDto.serializer()) { dto ->
        val id = dto.streamId ?: return@fetchFlow null
        LiveChannel(
            streamId = id,
            name = dto.name ?: "",
            categoryId = dto.categoryId,
            logoUrl = dto.icon,
            epgChannelId = dto.epgChannelId,
            hasArchive = dto.tvArchive == 1,
            archiveDays = dto.tvArchiveDuration,
        )
    }

    fun vodStreamsFlow(): Flow<VodItem> = fetchFlow("get_vod_streams", VodStreamDto.serializer()) { dto ->
        val id = dto.streamId ?: return@fetchFlow null
        VodItem(
            streamId = id,
            name = dto.name ?: "",
            categoryId = dto.categoryId,
            posterUrl = dto.icon,
            containerExtension = dto.containerExtension,
            tmdbId = dto.tmdb?.takeIf { it > 0 },
            addedAtEpochSeconds = dto.added?.takeIf { it > 0 },
        )
    }

    fun seriesFlow(): Flow<SeriesItem> = fetchFlow("get_series", SeriesDto.serializer()) { dto ->
        val id = dto.seriesId ?: return@fetchFlow null
        SeriesItem(id, dto.name ?: "", dto.categoryId, dto.cover, dto.tmdb?.takeIf { it > 0 }, dto.lastModified?.takeIf { it > 0 })
    }

    /** Versions « liste », pour les petits usages (sonde). Pour le catalogue complet, utiliser les flux. */
    suspend fun liveStreams(): List<LiveChannel> = liveStreamsFlow().toList()

    suspend fun vodStreams(): List<VodItem> = vodStreamsFlow().toList()

    /** Saisons et épisodes d'une série. La réponse est petite : un arbre JSON est acceptable ici. */
    suspend fun seriesInfo(seriesId: Long): SeriesInfo {
        val action = "get_series_info"
        val body = download(action, mapOf("series_id" to seriesId.toString())).readString()
        val root = parseJson(body) as? JsonObject ?: throw XtreamException("Réponse inattendue pour $action")
        val episodes = mutableListOf<Episode>()
        fun addEpisode(element: JsonElement, seasonHint: Int?) {
            val dto = try {
                xtreamJson.decodeFromJsonElement(EpisodeDto.serializer(), element)
            } catch (e: Exception) {
                return
            }
            val id = dto.id ?: return
            val (image, minutes) = TitleDetailsParser.episodeExtras(element)
            episodes += Episode(id, dto.season ?: seasonHint ?: 0, dto.episodeNum ?: 0, dto.title ?: "", dto.containerExtension, image, minutes)
        }
        when (val raw = root["episodes"]) {
            is JsonObject -> raw.forEach { (season, list) ->
                (list as? JsonArray)?.forEach { addEpisode(it, season.toIntOrNull()) }
            }
            is JsonArray -> raw.forEach { entry ->
                if (entry is JsonArray) entry.forEach { addEpisode(it, null) } else addEpisode(entry, null)
            }
            else -> Unit
        }
        val sorted = episodes.sortedWith(compareBy({ it.season }, { it.number }))
        return SeriesInfo(sorted.map { it.season }.distinct(), sorted, TitleDetailsParser.parse(root["info"]))
    }

    /** Fiche d'un film (`get_vod_info`) : résumé, genre, acteurs, année, durée, note, images. */
    suspend fun vodInfo(vodId: Long): TitleDetails {
        val action = "get_vod_info"
        val body = download(action, mapOf("vod_id" to vodId.toString())).readString()
        val root = parseJson(body) as? JsonObject ?: throw XtreamException("Réponse inattendue pour $action")
        return TitleDetailsParser.parse(root["info"])
    }

    /**
     * Télécharge le guide XMLTV (`xmltv.php`) en flux vers [target], par blocs de 64 Kio : le corps n'est jamais
     * entier en mémoire (souvent plus de 100 Mo). Renvoie le nombre d'octets écrits. En cas d'échec, le fichier
     * partiel est supprimé et une XtreamException (sans identifiants) est levée.
     */
    suspend fun downloadXmltv(target: Path, fileSystem: FileSystem = SystemFileSystem): Long = withContext(Dispatchers.IO) {
        val statement = http.prepareGet("${credentials.server.baseUrl}/xmltv.php") {
            parameter("username", credentials.username)
            parameter("password", credentials.password)
            longTransfer()
        }
        try {
            statement.execute { response ->
                if (response.status.value == 404 || response.status.value == 410) throw GuideUnavailableException()
                if (!response.status.isSuccess()) throw XtreamException("HTTP ${response.status.value} (xmltv.php)")
                val channel = response.bodyAsChannel()
                var written = 0L
                fileSystem.sink(target).buffered().use { sink ->
                    while (!channel.exhausted()) {
                        val chunk = channel.readBuffer(DOWNLOAD_CHUNK)
                        written += chunk.size
                        sink.write(chunk, chunk.size)
                    }
                }
                written
            }
        } catch (e: Throwable) {
            fileSystem.delete(target, mustExist = false)
            when (e) {
                is CancellationException, is XtreamException, is Error -> throw e
                else -> throw XtreamException(NetworkReasons.describe(redact(e.message ?: e::class.simpleName ?: "erreur réseau")))
            }
        }
    }

    /**
     * EPG court d'une chaîne (`get_short_epg`) : quelques programmes à venir, titres et descriptions en base64
     * (laissés tels quels s'ils ne le sont pas). Les entrées sans titre ou sans horaires valides sont ignorées.
     */
    suspend fun shortEpg(streamId: Long, limit: Int = 4): List<ProgrammeRow> {
        val action = "get_short_epg"
        val body = download(action, mapOf("stream_id" to streamId.toString(), "limit" to limit.toString())).readString()
        val root = parseJson(body) as? JsonObject ?: throw XtreamException("Réponse inattendue pour $action")
        val listings = root["epg_listings"] as? JsonArray ?: return emptyList()
        return listings.mapNotNull { element ->
            val dto = try {
                xtreamJson.decodeFromJsonElement(ShortEpgEntryDto.serializer(), element)
            } catch (e: Exception) {
                return@mapNotNull null
            }
            val title = dto.title?.let(::decodeBase64OrRaw)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val start = dto.startTimestamp ?: return@mapNotNull null
            val stop = dto.stopTimestamp?.takeIf { it > start } ?: return@mapNotNull null
            ProgrammeRow(
                channelId = EpgIds.normalize(dto.epgId ?: dto.channelId ?: ""),
                startEpochSeconds = start,
                stopEpochSeconds = stop,
                title = title,
                subTitle = null,
                description = dto.description?.let(::decodeBase64OrRaw)?.trim()?.takeIf { it.isNotEmpty() },
                category = null,
            )
        }
    }

    /** Base64 strict puis UTF-8 strict ; sinon le texte d'origine (certains panneaux n'encodent pas). */
    @OptIn(ExperimentalEncodingApi::class)
    private fun decodeBase64OrRaw(text: String): String =
        try {
            Base64.Default.decode(text).decodeToString(throwOnInvalidSequence = true)
        } catch (e: IllegalArgumentException) {
            text
        } catch (e: CharacterCodingException) {
            text
        }

    private suspend fun categories(action: String): List<Category> =
        fetchFlow(action, CategoryDto.serializer(), ::toCategory).toList()

    private fun toCategory(dto: CategoryDto): Category? = dto.id?.let { Category(it, dto.name ?: "") }

    /** Télécharge la réponse brute (octets). Les erreurs réseau deviennent des XtreamException masquées. */
    private suspend fun download(action: String, extra: Map<String, String> = emptyMap()): Buffer {
        val statement = http.prepareGet("${credentials.server.baseUrl}/player_api.php") {
            parameter("username", credentials.username)
            parameter("password", credentials.password)
            parameter("action", action)
            extra.forEach { (key, value) -> parameter(key, value) }
            longTransfer()
        }
        return try {
            statement.execute { response ->
                if (!response.status.isSuccess()) throw XtreamException("HTTP ${response.status.value} ($action)")
                response.bodyAsChannel().readBuffer()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: XtreamException) {
            throw e
        } catch (e: Error) {
            throw e // mémoire épuisée… : pas une erreur réseau, on ne la maquille pas
        } catch (e: Throwable) {
            throw XtreamException(NetworkReasons.describe(redact(e.message ?: e::class.simpleName ?: "erreur réseau")))
        }
    }

    /**
     * Liste Xtream décodée en flux, entrée par entrée, sur Dispatchers.Default : ni le texte complet
     * ni l'arbre JSON ne sont construits (le catalogue de films dépasse 40 Mo). Une entrée inexploitable
     * (sans identifiant…) est ignorée ; une réponse qui n'est pas une liste JSON lève une XtreamException.
     */
    @OptIn(ExperimentalSerializationApi::class)
    private fun <D, T : Any> fetchFlow(action: String, serializer: KSerializer<D>, map: (D) -> T?): Flow<T> = flow {
        val body = download(action)
        // La création de la séquence lit déjà le « [ » d'ouverture : elle est donc dans le bloc protégé.
        fun <R> decoding(block: () -> R): R = try {
            block()
        } catch (e: SerializationException) {
            throw XtreamException("Réponse inattendue pour $action (pas une liste JSON)")
        } catch (e: IllegalArgumentException) {
            throw XtreamException("Réponse inattendue pour $action (pas une liste JSON)")
        }
        val entries = decoding { xtreamJson.decodeSourceToSequence(body, serializer, DecodeSequenceMode.ARRAY_WRAPPED).iterator() }
        while (decoding { entries.hasNext() }) {
            map(decoding { entries.next() })?.let { emit(it) }
        }
    }.flowOn(Dispatchers.Default)

    /**
     * Longs transferts (guide de plus de 100 Mo, listes de plusieurs dizaines de Mo) : pas de limite sur la durée
     * totale, mais au plus [STALL_TIMEOUT_MS] sans recevoir de données (premier octet compris : certains panneaux
     * préparent le fichier avant d'envoyer quoi que ce soit). Sans effet si le client n'a pas le plugin HttpTimeout.
     */
    private fun HttpRequestBuilder.longTransfer() {
        if (http.pluginOrNull(HttpTimeout) == null) return
        timeout {
            requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
            socketTimeoutMillis = STALL_TIMEOUT_MS
        }
    }

    private companion object {
        const val DOWNLOAD_CHUNK = 64 * 1024L
        const val STALL_TIMEOUT_MS = 60_000L
    }

    private fun redact(text: String) = Redactor.redact(text, credentials)

    private fun parseJson(body: String): JsonElement? =
        try {
            xtreamJson.parseToJsonElement(body)
        } catch (e: Exception) {
            null
        }

    private fun accountStatus(raw: String?): AccountStatus = when (raw?.trim()?.lowercase()) {
        "active" -> AccountStatus.ACTIVE
        "expired" -> AccountStatus.EXPIRED
        "banned" -> AccountStatus.BANNED
        "disabled" -> AccountStatus.DISABLED
        else -> AccountStatus.UNKNOWN
    }

    private fun outputFormat(raw: String): OutputFormat? = when (raw.trim().lowercase()) {
        "m3u8" -> OutputFormat.M3U8
        "ts" -> OutputFormat.TS
        "rtmp" -> OutputFormat.RTMP
        else -> null
    }
}
