package app.improvedtv.core.xtream

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.takeFrom
import kotlinx.coroutines.CancellationException

/**
 * Ouvre une lecture du direct chez le fournisseur et rend son adresse de session (celle de la redirection).
 *
 * Mesuré le 29/12 sur un abonnement à une connexion : chaque ouverture de l'adresse d'origine crée une session ; si deux
 * sessions servent, la première est refusée (HTTP 509) environ 15 s plus tard, et le reste. Un lecteur qui rouvre
 * lui-même l'adresse d'origine se coupe donc tout seul. Avec l'adresse de session, il reste sur la même.
 */
object LiveSession {
    private const val TIMEOUT_MS = 8_000L

    /** [origin] si le serveur ne redirige pas ou ne répond pas : le lecteur l'ouvre alors lui-même. */
    suspend fun open(http: HttpClient, origin: String): String = try {
        http.config { followRedirects = false }.prepareGet(origin) {
            timeout { requestTimeoutMillis = TIMEOUT_MS }
        }.execute { response ->
            val location = response.headers[HttpHeaders.Location]
            if (response.status.value in 300..399 && location != null) URLBuilder(origin).takeFrom(location).buildString() else origin
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        origin
    }
}
