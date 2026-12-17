package app.improvedtv.core.update

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.utils.io.readAvailable
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Version plus récente que celle installée, publiée sur GitHub. */
data class AppUpdate(val version: String, val downloadUrl: String, val sizeBytes: Long, val notes: String)

class UpdateException(message: String) : Exception(message)

/** Comparaison de versions « 0.10.2 » chiffre par chiffre (un chiffre absent vaut 0). */
object Versions {
    fun compare(a: String, b: String): Int {
        val x = a.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val diff = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }
}

/**
 * Mises à jour de l'app Android : versions publiées sur GitHub sous le tag « android-v<version> », avec le fichier
 * .apk signé par la clé de l'utilisateur. Aucune donnée personnelle n'est envoyée (simple lecture publique).
 */
class UpdateChecker(
    private val http: HttpClient,
    private val repository: String = "Leaureinezoo/ImprovedTV",
    private val tagPrefix: String = "android-v",
) {
    @Serializable
    private data class Release(
        @SerialName("tag_name") val tag: String,
        val draft: Boolean = false,
        val body: String? = null,
        val assets: List<Asset> = emptyList(),
    )

    @Serializable
    private data class Asset(val name: String, @SerialName("browser_download_url") val url: String, val size: Long = 0)

    private val json = Json { ignoreUnknownKeys = true }

    /** Null si l'app est à jour. Lève [UpdateException] si GitHub ne répond pas correctement. */
    suspend fun latest(currentVersion: String): AppUpdate? {
        val response = try {
            http.get("https://api.github.com/repos/$repository/releases?per_page=30") {
                header("Accept", "application/vnd.github+json")
                header("User-Agent", "ImprovedTV")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw UpdateException("Pas de connexion à GitHub. Réessaie plus tard.")
        }
        if (!response.status.isSuccess()) throw UpdateException("GitHub ne répond pas (${response.status.value}). Réessaie plus tard.")
        val releases = runCatching { json.decodeFromString<List<Release>>(response.bodyAsText()) }
            .getOrElse { throw UpdateException("Réponse de GitHub illisible.") }
        return releases.asSequence()
            .filter { !it.draft && it.tag.startsWith(tagPrefix) }
            .mapNotNull { release ->
                val apk = release.assets.firstOrNull { it.name.endsWith(".apk") } ?: return@mapNotNull null
                AppUpdate(release.tag.removePrefix(tagPrefix), apk.url, apk.size, release.body.orEmpty().trim())
            }
            .maxWithOrNull { a, b -> Versions.compare(a.version, b.version) }
            ?.takeIf { Versions.compare(it.version, currentVersion) > 0 }
    }

    /** Télécharge le fichier de [update] dans [path] ; [onProgress] reçoit l'avancement entre 0 et 1. */
    suspend fun download(update: AppUpdate, path: Path, onProgress: (Float) -> Unit) {
        http.prepareGet(update.downloadUrl) { header("User-Agent", "ImprovedTV") }.execute { response ->
            if (!response.status.isSuccess()) throw UpdateException("Téléchargement impossible (${response.status.value}).")
            val total = (response.contentLength() ?: update.sizeBytes).coerceAtLeast(1)
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(64 * 1024)
            var done = 0L
            SystemFileSystem.sink(path).buffered().use { out ->
                while (true) {
                    val read = channel.readAvailable(buffer, 0, buffer.size)
                    if (read == -1) break
                    if (read == 0) continue
                    out.write(buffer, 0, read)
                    done += read
                    onProgress((done.toFloat() / total).coerceAtMost(1f))
                }
            }
            onProgress(1f)
        }
    }
}
