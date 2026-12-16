package app.improvedtv.core.remote

import app.improvedtv.core.secret.SecretStore
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** Adresse du service de gestion à distance (remote/worker), complétée une fois le service mis en ligne. */
object RemoteConfig {
    /** Vide tant que le service n'est pas déployé : la gestion à distance affiche alors « service pas encore en ligne ». */
    const val DEFAULT_BASE_URL = "https://improvedtv-remote.lorenzo-p2525.workers.dev"
}

/** Erreur du service ; [status] HTTP (0 : réseau). Le message ne contient jamais de clé. */
class RemoteException(val status: Int, message: String) : Exception(message)

data class RemoteRecord(val version: Long, val sealedPayload: String?)

/** Client de l'API du service (voir remote/worker/src/api.js). */
class RemoteApi(private val baseUrl: String, private val http: HttpClient) {
    private fun url(deviceId: String) = "${baseUrl.trimEnd('/')}/api/devices/${deviceId.encodeURLPathPart()}"

    /** Enregistre l'appareil (ou confirme qu'il l'est avec cette empreinte). */
    suspend fun register(deviceId: String, authHash: String, oldAuth: String? = null) {
        val response = call {
            http.post(url(deviceId)) {
                contentType(ContentType.Application.Json)
                oldAuth?.let { header(HttpHeaders.Authorization, "Bearer $it") }
                setBody(JsonObject(mapOf("authHash" to JsonPrimitive(authHash))).toString())
            }
        }
        if (response.status.value !in setOf(200, 201)) throw failure(response)
    }

    suspend fun read(deviceId: String, auth: String): RemoteRecord {
        val response = call { http.get(url(deviceId)) { header(HttpHeaders.Authorization, "Bearer $auth") } }
        if (response.status.value != 200) throw failure(response)
        val json = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        return RemoteRecord(json["version"]!!.jsonPrimitive.long, json["payload"]?.jsonPrimitive?.contentOrNull)
    }

    /** Nouvelle version, ou [RemoteException] 409 si quelqu'un a écrit entre-temps. */
    suspend fun write(deviceId: String, auth: String, sealedPayload: String, baseVersion: Long): Long {
        val response = call {
            http.put(url(deviceId)) {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $auth")
                setBody(JsonObject(mapOf("payload" to JsonPrimitive(sealedPayload), "baseVersion" to JsonPrimitive(baseVersion))).toString())
            }
        }
        if (response.status.value != 200) throw failure(response)
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject["version"]!!.jsonPrimitive.long
    }

    suspend fun delete(deviceId: String, auth: String) {
        val response = call { http.delete(url(deviceId)) { header(HttpHeaders.Authorization, "Bearer $auth") } }
        if (response.status.value !in setOf(204, 404)) throw failure(response)
    }

    private suspend fun call(block: suspend () -> HttpResponse): HttpResponse = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        throw RemoteException(0, "Service de gestion à distance injoignable.")
    }

    private fun failure(response: HttpResponse) = RemoteException(
        response.status.value,
        when (response.status.value) {
            401, 403 -> "Identifiant ou code refusé par le service."
            404 -> "Appareil inconnu du service."
            409 -> "Modifié ailleurs entre-temps."
            429 -> "Trop d'essais : réessaie dans une minute."
            else -> "Service de gestion à distance indisponible (HTTP ${response.status.value})."
        },
    )
}

/** Identité et clé tirée, gardées dans le trousseau (Keystore sur Android, Keychain sur Apple). */
class SecretIdentityStore(private val secrets: SecretStore) : DeviceIdentityStore {
    override fun load(): DeviceIdentity? {
        val id = secrets.get(ID) ?: return null
        val code = secrets.get(CODE) ?: return null
        return DeviceIdentity(id, code)
    }

    override fun save(identity: DeviceIdentity?) {
        if (identity == null) {
            listOf(ID, CODE).forEach(secrets::remove)
        } else {
            secrets.put(ID, identity.id)
            secrets.put(CODE, identity.code)
        }
    }

    private companion object {
        const val ID = "remote.deviceId"
        const val CODE = "remote.code"
    }
}
