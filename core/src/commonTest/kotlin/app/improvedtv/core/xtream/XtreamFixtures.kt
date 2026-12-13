package app.improvedtv.core.xtream

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf

internal val CREDS = XtreamCredentials(XtreamServer("http://d.tld"), "moi", "secret")

internal fun clientReturning(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
    XtreamClient(CREDS, HttpClient(MockEngine { respond(body, status, headersOf(HttpHeaders.ContentType, "application/json")) }))

internal fun clientThrowing(error: Throwable) = XtreamClient(CREDS, HttpClient(MockEngine { throw error }))

internal const val ACTIVE_STRINGS = """
{"user_info":{"username":"moi","password":"secret","message":"","auth":"1","status":"Active",
 "exp_date":"1767225600","is_trial":"0","active_cons":0,"created_at":"1700000000","max_connections":"2",
 "allowed_output_formats":["m3u8","ts","rtmp"]},
 "server_info":{"url":"d.tld","port":"80","https_port":"443","server_protocol":"http","rtmp_port":"8880",
 "timezone":"Europe/Paris","timestamp_now":1765000000,"time_now":"2025-12-06 10:00:00"}}
"""

internal const val ACTIVE_INTS_NULL_EXP = """
{"user_info":{"username":"moi","auth":1,"status":"Active","exp_date":null,"is_trial":0,"active_cons":"1",
 "max_connections":1,"allowed_output_formats":["m3u8"]},"server_info":{}}
"""

internal const val AUTH_ZERO = """{"user_info":{"auth":0}}"""

internal const val EXPIRED = """
{"user_info":{"username":"moi","auth":1,"status":"Expired","exp_date":"1600000000","allowed_output_formats":[]},
 "server_info":{}}
"""
