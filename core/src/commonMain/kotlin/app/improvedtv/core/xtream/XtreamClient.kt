package app.improvedtv.core.xtream

import app.improvedtv.core.model.Category
import app.improvedtv.core.model.LiveChannel
import app.improvedtv.core.model.VodItem
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readBuffer
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.io.decodeSourceToSequence
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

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
class XtreamException(val reason: String) : Exception(reason)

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
            return AuthResult.Unreachable(redact(e.message ?: e::class.simpleName ?: "erreur réseau"))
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

    suspend fun liveCategories(): List<Category> = fetchList("get_live_categories", CategoryDto.serializer(), ::toCategory)

    suspend fun liveStreams(): List<LiveChannel> = fetchList("get_live_streams", LiveStreamDto.serializer()) { dto ->
        val id = dto.streamId ?: return@fetchList null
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

    suspend fun vodCategories(): List<Category> = fetchList("get_vod_categories", CategoryDto.serializer(), ::toCategory)

    suspend fun vodStreams(): List<VodItem> = fetchList("get_vod_streams", VodStreamDto.serializer()) { dto ->
        val id = dto.streamId ?: return@fetchList null
        VodItem(
            streamId = id,
            name = dto.name ?: "",
            categoryId = dto.categoryId,
            posterUrl = dto.icon,
            containerExtension = dto.containerExtension,
            tmdbId = dto.tmdb?.takeIf { it > 0 },
        )
    }

    private fun toCategory(dto: CategoryDto): Category? = dto.id?.let { Category(it, dto.name ?: "") }

    /**
     * Télécharge une liste Xtream et la décode en flux, entrée par entrée : ni le texte complet
     * ni l'arbre JSON ne sont construits (un catalogue de films dépasse souvent 40 Mo, au-delà
     * de la mémoire accordée à l'app sur Android). Le décodage se fait hors du fil principal.
     * Une entrée inexploitable (sans identifiant…) est ignorée.
     */
    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun <D, T : Any> fetchList(action: String, serializer: KSerializer<D>, map: (D) -> T?): List<T> {
        val statement = http.prepareGet("${credentials.server.baseUrl}/player_api.php") {
            parameter("username", credentials.username)
            parameter("password", credentials.password)
            parameter("action", action)
        }
        return try {
            statement.execute { response ->
                if (!response.status.isSuccess()) throw XtreamException("HTTP ${response.status.value} ($action)")
                val body = response.bodyAsChannel().readBuffer()
                withContext(Dispatchers.Default) {
                    val result = ArrayList<T>()
                    try {
                        for (dto in xtreamJson.decodeSourceToSequence(body, serializer, DecodeSequenceMode.ARRAY_WRAPPED)) {
                            map(dto)?.let(result::add)
                        }
                    } catch (e: SerializationException) {
                        throw XtreamException("Réponse inattendue pour $action (pas une liste JSON)")
                    } catch (e: IllegalArgumentException) {
                        throw XtreamException("Réponse inattendue pour $action (pas une liste JSON)")
                    }
                    result
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: XtreamException) {
            throw e
        } catch (e: Throwable) {
            throw XtreamException(redact(e.message ?: e::class.simpleName ?: "erreur réseau"))
        }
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
