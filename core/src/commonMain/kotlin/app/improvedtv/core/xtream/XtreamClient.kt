package app.improvedtv.core.xtream

import app.improvedtv.core.model.Category
import app.improvedtv.core.model.LiveChannel
import app.improvedtv.core.model.VodItem
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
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
     * Télécharge une liste et décode chaque entrée séparément : une entrée illisible est ignorée,
     * elle ne fait pas échouer toute la liste.
     */
    private suspend fun <D, T : Any> fetchList(action: String, serializer: KSerializer<D>, map: (D) -> T?): List<T> {
        val response = try {
            http.get("${credentials.server.baseUrl}/player_api.php") {
                parameter("username", credentials.username)
                parameter("password", credentials.password)
                parameter("action", action)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw XtreamException(redact(e.message ?: e::class.simpleName ?: "erreur réseau"))
        }
        if (!response.status.isSuccess()) throw XtreamException("HTTP ${response.status.value} ($action)")

        val array = parseJson(response.bodyAsText()) as? JsonArray
            ?: throw XtreamException("Réponse inattendue pour $action (pas une liste JSON)")
        return array.mapNotNull { element ->
            try {
                map(xtreamJson.decodeFromJsonElement(serializer, element))
            } catch (e: Exception) {
                null
            }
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
