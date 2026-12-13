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

internal const val LIVE_MIXED = """
[{"num":1,"name":"🇫🇷 FR | TF1 FHD","stream_type":"live","stream_id":"12","stream_icon":"","epg_channel_id":"tf1.fr",
  "added":"1700000000","category_id":"5","tv_archive":"1","tv_archive_duration":"7"},
 {"num":2,"name":"FR | France 2","stream_type":"live","stream_id":13,"stream_icon":"http://img/f2.png",
  "epg_channel_id":null,"category_id":null,"tv_archive":0,"tv_archive_duration":null}]
"""

internal const val LIVE_ONE_BROKEN = """
[{"name":"Sans identifiant","stream_id":null,"category_id":"5"},
 {"name":"Identifiant illisible","stream_id":"abc","category_id":"5"},
 {"name":"OK","stream_id":"7","category_id":"5"}]
"""

internal const val VOD_TWO = """
[{"stream_id":100,"name":"Dune : Deuxième partie","category_id":"10","stream_icon":"http://img/dune.jpg",
  "container_extension":"mkv","tmdb":"693134","rating":"8.2"},
 {"stream_id":"101","name":"Film sans TMDB","category_id":10,"stream_icon":null,"container_extension":"mp4","tmdb":""}]
"""

internal const val CATEGORIES = """
[{"category_id":"5","category_name":"FR | Généraliste","parent_id":0},
 {"category_id":6,"category_name":"DE | Allgemein","parent_id":"0"}]
"""

internal const val SERIES_LIST = """
[{"num":1,"name":"FR | Série A","series_id":"7","cover":"http://img/a.jpg","category_id":"20","tmdb":""},
 {"num":2,"name":"FR | Série B","series_id":8,"cover":"","category_id":20,"tmdb":"1399"},
 {"num":3,"name":"Sans identifiant","series_id":null}]
"""

internal const val SERIES_INFO_OBJECT = """
{"seasons":[{"season_number":1},{"season_number":2}],"info":{"name":"Série A"},
 "episodes":{"2":[{"id":"2001","episode_num":"1","title":"Retour","container_extension":"mp4","season":2}],
             "1":[{"id":"1002","episode_num":2,"title":"Suite","container_extension":"mkv","season":"1"},
                  {"id":"1001","episode_num":1,"title":"Pilote","container_extension":"mkv","season":1}]}}
"""

internal const val SERIES_INFO_ARRAY = """
{"seasons":[],"info":{},
 "episodes":[[{"id":"1001","episode_num":1,"title":"Pilote","container_extension":"mkv","season":1}],
             [{"id":"2001","episode_num":1,"title":"Retour","container_extension":"mp4","season":2}]]}
"""

// « Le JT » = TGUgSlQ= ; « Infos » = SW5mb3M=
internal const val SHORT_EPG = """
{"epg_listings":[
 {"id":"1","epg_id":"TF1.fr","title":"TGUgSlQ=","lang":"fr","start":"2026-12-13 20:00:00","end":"2026-12-13 21:00:00",
  "description":"SW5mb3M=","channel_id":"TF1.fr","start_timestamp":"1797188400","stop_timestamp":1797192000},
 {"id":"2","epg_id":"TF1.fr","title":"pas du base64 !","description":"","start_timestamp":1797192000,"stop_timestamp":"1797195600"},
 {"id":"3","epg_id":"TF1.fr","title":"","start_timestamp":"x","stop_timestamp":"y"}]}
"""
