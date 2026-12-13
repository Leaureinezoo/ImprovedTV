package app.improvedtv.core.xtream

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout

/** Client HTTP de la plateforme (OkHttp sur Android et JVM, NSURLSession sur Apple). */
expect fun createHttpClient(): HttpClient

internal fun HttpClientConfig<*>.commonConfig() {
    install(HttpTimeout) {
        connectTimeoutMillis = 15_000
        // Les listes complètes (dizaines de milliers d'entrées) peuvent être longues à télécharger.
        requestTimeoutMillis = 120_000
    }
}
