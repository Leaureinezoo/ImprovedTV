package app.improvedtv.core.epg

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

internal const val H = 3_600L
internal const val T0 = 1_797_188_400L      // 13/12/2026 20:00 (Paris)
internal const val NOW = T0 + 30 * 60

private val xmltvFormat = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC)

internal fun xmltvTime(epochSeconds: Long) = xmltvFormat.format(Instant.ofEpochSecond(epochSeconds)) + " +0000"

internal fun xmlProgramme(channel: String, title: String, start: Long, stop: Long) =
    """<programme start="${xmltvTime(start)}" stop="${xmltvTime(stop)}" channel="$channel"><title lang="fr">$title</title></programme>"""

internal fun xmltv(vararg programmes: String) = "<tv>${programmes.joinToString("")}</tv>"

/** Catalogue : TF1 (catégorie FR, epg tf1.fr) et ZDF (catégorie DE, epg zdf.de). */
internal val EPG_CATALOG: Map<String, Any> = mapOf(
    "get_live_categories" to """[{"category_id":"1","category_name":"FR | Généraliste"},{"category_id":"2","category_name":"DE | Sport"}]""",
    "get_live_streams" to """[{"stream_id":10,"name":"FR| TF1","category_id":"1","epg_channel_id":"tf1.fr"},
        {"stream_id":11,"name":"DE| ZDF","category_id":"2","epg_channel_id":"zdf.de"}]""",
)

internal val EVENING = xmltv(
    xmlProgramme("tf1.fr", "20h", T0, T0 + H),
    xmlProgramme("tf1.fr", "21h", T0 + H, T0 + 2 * H),
    xmlProgramme("tf1.fr", "ancien", T0 - 8 * H, T0 - 7 * H),   // terminé avant la fenêtre (6 h)
    xmlProgramme("tf1.fr", "lointain", T0 + 72 * H, T0 + 73 * H), // après la fenêtre (48 h)
    xmlProgramme("zdf.de", "ZDF", T0, T0 + H),                     // chaîne cachée (allemand)
)
