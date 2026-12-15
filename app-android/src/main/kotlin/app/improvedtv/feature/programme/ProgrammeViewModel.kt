package app.improvedtv.feature.programme

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.AppContainer
import app.improvedtv.core.epg.ProgrammeRow
import app.improvedtv.feature.live.ChannelRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Un jour du programme : « Aujourd'hui », « Demain », « Hier » ou « mardi 16 décembre ». */
data class ProgrammeDay(val label: String, val programmes: List<ProgrammeRow>)

enum class ProgrammeSource { GUIDE, SHORT_EPG }

sealed interface ProgrammeUi {
    data object Loading : ProgrammeUi

    /** [nowId] : (chaîne, début) du programme en cours, pour le mettre en évidence et placer la liste sur lui. */
    data class Loaded(val days: List<ProgrammeDay>, val nowId: Pair<String, Long>?, val source: ProgrammeSource) : ProgrammeUi
    data class Empty(val message: String) : ProgrammeUi
}

/**
 * Programme TV d'une chaîne (spec 1c) : de 2 h avant maintenant à 24 h après, découpé par jour en heure locale [zone].
 * Le guide (XMLTV) d'abord ; s'il n'a rien pour cette chaîne, le guide court du fournisseur (`get_short_epg`).
 */
class ProgrammeViewModel(private val c: AppContainer, private val channel: ChannelRow, private val zone: ZoneId = ZoneId.systemDefault()) : ViewModel() {
    private val _ui = MutableStateFlow<ProgrammeUi>(ProgrammeUi.Loading)
    val ui: StateFlow<ProgrammeUi> = _ui.asStateFlow()

    init {
        viewModelScope.launch { _ui.value = withContext(Dispatchers.IO) { load() } }
    }

    private suspend fun load(): ProgrammeUi {
        val playlistId = c.playlistsState.value?.firstOrNull { it.isActive }?.id ?: return ProgrammeUi.Empty(NOTHING)
        val now = c.nowEpochSeconds()
        val from = now - BEFORE_SECONDS
        val to = now + AFTER_SECONDS
        val guide = channel.item.epgChannelId?.let { c.epgStore.programmes(playlistId, it, from, to) }.orEmpty()
        val (programmes, source) = if (guide.isNotEmpty()) {
            guide to ProgrammeSource.GUIDE
        } else {
            shortEpg(playlistId).filter { it.stopEpochSeconds > from && it.startEpochSeconds < to } to ProgrammeSource.SHORT_EPG
        }
        if (programmes.isEmpty()) return ProgrammeUi.Empty(NOTHING)
        val today = dateOf(now)
        // Un même horaire en double (guide court, guide importé avant la déduplication) : gardé une fois.
        val days = programmes.sortedBy { it.startEpochSeconds }
            .distinctBy { it.startEpochSeconds }
            .groupBy { dateOf(it.startEpochSeconds) }
            .map { (date, list) -> ProgrammeDay(label(date, today), list) }
        val current = programmes.firstOrNull { it.startEpochSeconds <= now && now < it.stopEpochSeconds }
        return ProgrammeUi.Loaded(days, current?.let { it.channelId to it.startEpochSeconds }, source)
    }

    /** Guide court du fournisseur ; une erreur (réseau, réponse inattendue) vaut « rien ». */
    private suspend fun shortEpg(playlistId: Long): List<ProgrammeRow> = try {
        c.shortEpg(playlistId, channel.item.id, SHORT_EPG_LIMIT)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    private fun dateOf(epochSeconds: Long): LocalDate = Instant.ofEpochSecond(epochSeconds).atZone(zone).toLocalDate()

    private fun label(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Aujourd'hui"
        today.plusDays(1) -> "Demain"
        today.minusDays(1) -> "Hier"
        else -> DAY_FORMAT.format(date)
    }

    private companion object {
        const val NOTHING = "Pas de programme disponible pour cette chaîne."
        const val BEFORE_SECONDS = 2 * 3600L
        const val AFTER_SECONDS = 24 * 3600L
        const val SHORT_EPG_LIMIT = 10
        val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)
    }
}
