package app.improvedtv.core.apple

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.FilteredCategory
import app.improvedtv.core.language.CategoryVisibility
import app.improvedtv.core.language.Language
import app.improvedtv.core.language.Visibility
import app.improvedtv.core.language.VisibilitySource
import app.improvedtv.core.sync.SyncStep
import app.improvedtv.core.text.TextNormalizer
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleCountryCode

/** Langue proposée à cocher. */
data class LanguageItem(val code: String, val label: String, val kept: Boolean)

/** Une catégorie d'une des quatre listes. [wouldBe] : pour une liste manuelle, ce que donneraient les langues seules. */
data class LanguageCategoryItem(val kind: Int, val id: String, val name: String, val language: String?, val shown: Boolean, val wouldBe: String?)

/** Écran principal : langues gardées, réglage « sans langue », nombre de catégories des quatre listes. */
data class LanguagesSummaryItem(val keptLabels: String, val noLanguageShown: Boolean, val counts: List<Int>)

/**
 * Réglages > Langues pour l'Apple TV, mêmes règles qu'Android (révision du 15/12) : les langues décident
 * automatiquement, chaque catégorie peut être corrigée à la main. Listes : 0 montrées automatiquement, 1 cachées
 * automatiquement, 2 montrées manuellement, 3 cachées manuellement. Sortes : 0 direct, 1 films, 2 séries.
 */
class AppleLanguages internal constructor(private val core: AppleCore) {
    private class Snapshot(val kept: Set<String>, val noLanguageShown: Boolean, val liveShown: Set<String>)

    private var opened: Snapshot? = null

    private val lists = listOf(
        Visibility.SHOWN to VisibilitySource.AUTO,
        Visibility.HIDDEN to VisibilitySource.AUTO,
        Visibility.SHOWN to VisibilitySource.MANUAL,
        Visibility.HIDDEN to VisibilitySource.MANUAL,
    )

    /** À l'ouverture de l'écran : état de départ, pour savoir en le quittant si le guide doit être rechargé. */
    fun open(playlistId: Long) {
        opened = snapshot(playlistId)
    }

    fun summary(playlistId: Long): LanguagesSummaryItem {
        val kept = core.languages.keptLanguages()
        val labels = core.languages.rules().languages.filter { it.code in kept }.map { it.label }.sortedBy { TextNormalizer.normalize(it) }
        val all = CatalogKind.entries.flatMap { core.filter.all(playlistId, it) }
        val counts = lists.map { (visibility, source) -> all.count { it.visibility == visibility && it.source == source } }
        return LanguagesSummaryItem(labels.joinToString(", ").ifEmpty { "Aucune" }, core.languages.noLanguageShown(), counts)
    }

    /** Langues proposées : les gardées d'abord, puis par ordre alphabétique. */
    fun languages(): List<LanguageItem> {
        val kept = core.languages.keptLanguages()
        return core.languages.rules().languages
            .map { LanguageItem(it.code, it.label, it.code in kept) }
            .sortedWith(compareBy<LanguageItem> { !it.kept }.thenBy { TextNormalizer.normalize(it.label) })
    }

    fun setKept(code: String, kept: Boolean) = change {
        val current = core.languages.keptLanguages()
        core.languages.setKeptLanguages(if (kept) current + code else current - code)
    }

    fun setAllKept(all: Boolean) = change { core.languages.setAllKept(all) }

    fun setNoLanguageShown(shown: Boolean) = change { core.languages.setNoLanguageShown(shown) }

    fun categories(playlistId: Long, list: Int, kind: Int, query: String): List<LanguageCategoryItem> {
        val (visibility, source) = lists.getOrNull(list) ?: return emptyList()
        val catalogKind = CatalogKind.entries.getOrNull(kind) ?: return emptyList()
        val needle = TextNormalizer.normalize(query)
        val kept = core.languages.keptLanguages()
        val noLanguageShown = core.languages.noLanguageShown()
        val available = core.languages.rules().languages
        return core.filter.all(playlistId, catalogKind)
            .filter { it.visibility == visibility && it.source == source }
            .filter { needle.isEmpty() || needle in TextNormalizer.normalize(it.category.name) }
            .map { f: FilteredCategory ->
                val automatic = CategoryVisibility.resolve(f.category.language, kept, noLanguageShown, null)
                val wouldBe = if (source == VisibilitySource.MANUAL) {
                    if (automatic == Visibility.SHOWN) "serait montrée" else "serait cachée"
                } else {
                    null
                }
                LanguageCategoryItem(kind, f.category.id, f.category.name, f.category.language?.let { label(it, available) } ?: "sans langue", f.visibility == Visibility.SHOWN, wouldBe)
            }
    }

    /** Liste automatique : la catégorie prend la visibilité contraire et passe dans une liste manuelle. */
    fun toggle(playlistId: Long, item: LanguageCategoryItem) = decide(playlistId, item, !item.shown)

    /** Liste manuelle : la catégorie revient à l'automatique. */
    fun cancel(playlistId: Long, item: LanguageCategoryItem) = decide(playlistId, item, null)

    fun clearManualChoices(playlistId: Long) = change { core.filter.resetDecisions(playlistId) }

    fun resetToDefaults() = change { core.languages.resetToDefaults() }

    /**
     * En quittant l'écran : chaînes montrées du direct changées → rechargement bloquant du guide (il ne garde que les
     * chaînes montrées) ; langues changées → guide des autres playlists périmé. Vrai si un rechargement démarre.
     */
    fun leave(playlistId: Long): Boolean {
        val before = opened ?: return false
        val now = snapshot(playlistId)
        opened = null
        val liveChanged = now.liveShown != before.liveShown
        val languagesChanged = now.kept != before.kept || now.noLanguageShown != before.noLanguageShown
        if (languagesChanged) core.playlistRepo.all().filter { it.id != playlistId }.forEach { core.epgStore.markStale(it.id) }
        if (liveChanged) core.session.startManualLoad(playlistId, setOf(SyncStep.GUIDE))
        return liveChanged
    }

    private fun decide(playlistId: Long, item: LanguageCategoryItem, visible: Boolean?) {
        val kind = CatalogKind.entries.getOrNull(item.kind) ?: return
        change { core.filter.decide(playlistId, kind, item.id, visible) }
    }

    private fun change(block: () -> Unit) {
        block()
        core.notifyCatalogChanged()
    }

    private fun snapshot(playlistId: Long) = Snapshot(
        core.languages.keptLanguages(),
        core.languages.noLanguageShown(),
        core.filter.all(playlistId, CatalogKind.LIVE).filter { it.visibility == Visibility.SHOWN }.map { it.category.id }.toSet(),
    )

    /** Libellé d'une langue (« Français ») ou d'un pays reconnu (« pays:pk » → « Pakistan ») ; code en majuscules sinon. */
    private fun label(code: String, available: List<Language>): String {
        available.firstOrNull { it.code == code }?.let { return it.label }
        if (!code.startsWith(COUNTRY)) return code
        val country = code.removePrefix(COUNTRY)
        SPECIAL[country]?.let { return it }
        if (country.length != 2) return country.uppercase()
        return NSLocale(localeIdentifier = "fr_FR").displayNameForKey(NSLocaleCountryCode, country.uppercase()) ?: country.uppercase()
    }

    private companion object {
        const val COUNTRY = "pays:"
        val SPECIAL = mapOf("af" to "Afrique", "uk" to "Royaume-Uni", "ir" to "Iran")
    }
}
