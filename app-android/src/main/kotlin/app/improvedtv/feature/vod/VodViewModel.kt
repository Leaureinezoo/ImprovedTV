package app.improvedtv.feature.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import app.improvedtv.AppContainer
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CategoryView
import app.improvedtv.core.catalog.DisplayName
import app.improvedtv.core.catalog.DisplayNames
import app.improvedtv.core.catalog.ItemRow
import app.improvedtv.core.language.LanguageRules
import app.improvedtv.core.userdata.ResumeKind
import app.improvedtv.core.userdata.ResumePoint
import app.improvedtv.core.xtream.StreamUrls
import app.improvedtv.player.NowPlaying
import app.improvedtv.player.PlayKind
import app.improvedtv.ui.PinnedPagingSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Entrées de la colonne des catégories des films ou des séries (spec 1c, version A). */
sealed interface VodCategory {
    data object Favorites : VodCategory
    data object Resume : VodCategory
    data object Recent : VodCategory
    data class Normal(val view: CategoryView) : VodCategory

    /** « À trier (n) » : catégories dont la langue n'est pas reconnue, regardables avant toute décision. */
    data class ToSort(val count: Int) : VodCategory
}

/** Affiche de la grille : film ou série, nom nettoyé + badge, reprise (pour une série : son dernier épisode entamé). */
data class PosterRow(val item: ItemRow, val name: DisplayName, val resume: ResumePoint?)

/**
 * Films ([kind] = MOVIE) ou séries ([kind] = SERIES) : catégories (Reprendre, Ajoutés récemment, montrées, À trier),
 * grille d'affiches paginée, reprises. La dernière catégorie choisie est retrouvée au lancement suivant.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VodViewModel(private val c: AppContainer, val kind: CatalogKind) : ViewModel() {

    private data class Snapshot(
        val playlistId: Long,
        val generation: Long?,
        val categories: List<VodCategory>,
        val toSort: List<CategoryView>,
        val saved: String?,
        val rules: LanguageRules,
    )

    private val resumeKind = if (kind == CatalogKind.SERIES) ResumeKind.EPISODE else ResumeKind.MOVIE
    private val chosen = MutableStateFlow<VodCategory?>(null)

    private val snapshot: StateFlow<Snapshot?> = combine(
        c.playlistsState.map { list -> list?.firstOrNull { it.isActive }?.id }.distinctUntilChanged(),
        c.sync.state,
        c.catalogVersion,
        c.resumeVersion,
        c.favoritesVersion,
    ) { id, _, _, _, _ -> id }
        .mapLatest { id -> id?.let { withContext(Dispatchers.IO) { load(it) } } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val categories: StateFlow<List<VodCategory>> =
        snapshot.map { it?.categories.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val toSortCategories: StateFlow<List<CategoryView>> =
        snapshot.map { it?.toSort.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val selected: StateFlow<VodCategory?> = combine(snapshot, chosen) { snap, choice -> snap?.let { resolveSelection(it, choice) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var currentSource: PinnedPagingSource<PosterRow>? = null

    /** Pager recréé quand la playlist ou la catégorie change ; une reprise ou une bascule invalide la source. */
    val posters: Flow<PagingData<PosterRow>> = combine(snapshot.filterNotNull(), selected) { snap, sel -> snap.playlistId to sel }
        .distinctUntilChanged { a, b -> a.first == b.first && key(a.second) == key(b.second) }
        .flatMapLatest { (playlistId, sel) ->
            if (sel == null || sel is VodCategory.ToSort) {
                emptyFlow()
            } else {
                Pager(PagingConfig(pageSize = PAGE_SIZE, initialLoadSize = PAGE_SIZE * 2, enablePlaceholders = false)) {
                    PinnedPagingSource<PosterRow>({ c.catalogStore.state(playlistId, kind)?.generation }, { it.item.id }) { gen, offset, limit ->
                        val snap = snapshot.value ?: return@PinnedPagingSource emptyList()
                        rows(snap, fetchItems(playlistId, sel, gen, offset, limit))
                    }.also { currentSource = it }
                }.flow
            }
        }
        .cachedIn(viewModelScope)

    init {
        // Reprise enregistrée ou nouvelle génération : barres de reprise et listes relues, sans perdre la position.
        viewModelScope.launch { c.resumeVersion.drop(1).collect { currentSource?.invalidate() } }
        viewModelScope.launch { c.favoritesVersion.drop(1).collect { currentSource?.invalidate() } }
        viewModelScope.launch { snapshot.filterNotNull().map { it.playlistId to it.generation }.distinctUntilChanged().drop(1).collect { currentSource?.invalidate() } }
        viewModelScope.launch {
            chosen.filterNotNull().collect { choice ->
                val id = snapshot.value?.playlistId ?: return@collect
                withContext(Dispatchers.IO) { c.db.languageQueries.putSetting(settingKey(id), key(choice)!!) }
            }
        }
    }

    fun select(category: VodCategory) {
        chosen.value = category
    }

    /** Montrer ou cacher une catégorie « À trier ». */
    fun decide(categoryId: String, visible: Boolean) {
        val id = snapshot.value?.playlistId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.filter.decide(id, kind, categoryId, visible) }
            c.notifyCatalogChanged()
        }
    }

    /** Film à ouvrir : reprise à la position enregistrée, sauf [fromStart] ou film terminé. Null si le mot de passe a disparu. */
    suspend fun nowPlayingMovie(row: PosterRow, fromStart: Boolean): NowPlaying? = movieNowPlaying(c, row, fromStart)

    private fun load(playlistId: Long): Snapshot {
        val shown = c.filter.shown(playlistId, kind)
        val toSort = c.filter.toSort(playlistId, kind)
        val hasResume = c.userData.continueWatching(playlistId, resumeKind, limit = 1).isNotEmpty()
        val hasFavorites = c.userData.favorites(playlistId, kind).isNotEmpty()
        val categories = buildList {
            if (hasFavorites) add(VodCategory.Favorites) // en tête, comme pour le direct
            if (hasResume) add(VodCategory.Resume)
            add(VodCategory.Recent)
            shown.forEach { add(VodCategory.Normal(it)) }
            if (toSort.isNotEmpty()) add(VodCategory.ToSort(toSort.size))
        }
        return Snapshot(
            playlistId = playlistId,
            generation = c.catalogStore.state(playlistId, kind)?.generation,
            categories = categories,
            toSort = toSort,
            saved = c.db.languageQueries.getSetting(settingKey(playlistId)).executeAsOneOrNull(),
            rules = c.languages.rules(),
        )
    }

    /** Choix explicite, sinon la catégorie enregistrée, sinon Reprendre ou Ajoutés récemment (les premières). */
    private fun resolveSelection(snap: Snapshot, choice: VodCategory?): VodCategory? {
        val wanted = choice?.let(::key) ?: snap.saved
        snap.categories.firstOrNull { key(it) == wanted }?.let { return it }
        if (choice is VodCategory.Normal && snap.toSort.any { it.id == choice.view.id }) return choice
        return snap.categories.firstOrNull()
    }

    private fun fetchItems(playlistId: Long, category: VodCategory, generation: Long, offset: Int, limit: Int): List<ItemRow> =
        when (category) {
            VodCategory.Favorites ->
                c.catalogStore.itemsByIds(playlistId, kind, c.userData.favorites(playlistId, kind).drop(offset).take(limit))
            VodCategory.Resume -> {
                val resume = c.userData.continueWatching(playlistId, resumeKind, limit = RESUME_LIMIT)
                val ids = (if (kind == CatalogKind.SERIES) resume.mapNotNull { it.episode?.seriesId } else resume.map { it.itemId })
                    .distinct().drop(offset).take(limit)
                c.catalogStore.itemsByIds(playlistId, kind, ids)
            }
            VodCategory.Recent ->
                c.catalogStore.recentlyAdded(playlistId, kind, c.languages.keptLanguages(), offset.toLong(), limit.toLong(), generation)
            is VodCategory.Normal ->
                c.catalogStore.items(playlistId, kind, category.view.id, offset.toLong(), limit.toLong(), generation)
            is VodCategory.ToSort -> emptyList()
        }

    private fun rows(snap: Snapshot, items: List<ItemRow>): List<PosterRow> {
        if (items.isEmpty()) return emptyList()
        val seriesResume = if (kind == CatalogKind.SERIES) {
            c.userData.continueWatching(snap.playlistId, ResumeKind.EPISODE, limit = RESUME_LIMIT).associateBy { it.episode?.seriesId }
        } else {
            emptyMap()
        }
        return items.map { item ->
            val resume = if (kind == CatalogKind.SERIES) seriesResume[item.id] else c.userData.resumePoint(snap.playlistId, ResumeKind.MOVIE, item.id)
            PosterRow(item, DisplayNames.clean(item.name, snap.rules), resume)
        }
    }

    private fun settingKey(playlistId: Long) = "vod.lastCategory.${kind.name}.$playlistId"

    private companion object {
        const val PAGE_SIZE = 60
        const val RESUME_LIMIT = 200

        fun key(category: VodCategory?): String? = when (category) {
            null -> null
            VodCategory.Favorites -> "favorites"
            VodCategory.Resume -> "resume"
            VodCategory.Recent -> "recent"
            is VodCategory.Normal -> "category:${category.view.id}"
            is VodCategory.ToSort -> "tosort"
        }
    }
}

/** Film à lancer : reprise à la position enregistrée, sauf [fromStart] ou film terminé. Null si le mot de passe a disparu. */
internal suspend fun movieNowPlaying(c: AppContainer, row: PosterRow, fromStart: Boolean): NowPlaying? = withContext(Dispatchers.IO) {
    val id = c.playlistsState.value?.firstOrNull { it.isActive }?.id ?: return@withContext null
    val credentials = c.credentials(id) ?: return@withContext null
    val resume = c.userData.resumePoint(id, ResumeKind.MOVIE, row.item.id)
    NowPlaying(
        itemId = row.item.id,
        title = row.name.title,
        url = StreamUrls.vod(credentials, row.item.id, row.item.containerExtension),
        kind = PlayKind.MOVIE,
        startPositionMs = if (fromStart || resume == null || resume.finished) 0 else resume.positionMs,
    )
}
