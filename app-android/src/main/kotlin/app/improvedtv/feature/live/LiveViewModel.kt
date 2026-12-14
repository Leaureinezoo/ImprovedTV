package app.improvedtv.feature.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import app.improvedtv.AppContainer
import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CategoryView
import app.improvedtv.core.catalog.DisplayNames
import app.improvedtv.core.catalog.ItemRow
import app.improvedtv.core.catalog.Zapper
import app.improvedtv.core.xtream.StreamUrls
import app.improvedtv.player.NowPlaying
import app.improvedtv.core.epg.EpgIds
import app.improvedtv.core.epg.NowNext
import app.improvedtv.core.language.LanguageRules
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

/** Entrées de la colonne des catégories du direct. */
sealed interface LiveCategory {
    data object Favorites : LiveCategory
    data class Normal(val view: CategoryView) : LiveCategory

    /** « À trier (n) » : catégories dont la langue n'est pas reconnue, regardables avant toute décision. */
    data class ToSort(val count: Int) : LiveCategory
}

/**
 * Données du direct (téléphone et télé) : catégories (Favoris, montrées, « À trier »), chaînes paginées avec leur
 * programme en cours, favoris. La dernière catégorie choisie est retrouvée au lancement suivant.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveViewModel(private val c: AppContainer) : ViewModel() {

    private data class Snapshot(
        val playlistId: Long,
        val generation: Long?,
        val categories: List<LiveCategory>,
        val toSort: List<CategoryView>,
        val saved: String?,
        val rules: LanguageRules,
    )

    private val dataVersion = MutableStateFlow(0)
    private val chosen = MutableStateFlow<LiveCategory?>(null)

    private val snapshot: StateFlow<Snapshot?> = combine(
        c.playlistsState.map { list -> list?.firstOrNull { it.isActive }?.id }.distinctUntilChanged(),
        c.sync.state,
        dataVersion,
        c.catalogVersion,
    ) { id, _, _, _ -> id }
        .mapLatest { id -> id?.let { withContext(Dispatchers.IO) { load(it) } } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val categories: StateFlow<List<LiveCategory>> =
        snapshot.map { it?.categories.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val toSortCategories: StateFlow<List<CategoryView>> =
        snapshot.map { it?.toSort.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val selected: StateFlow<LiveCategory?> = combine(snapshot, chosen) { snap, choice -> snap?.let { resolveSelection(it, choice) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var currentSource: ChannelPagingSource? = null

    val channels: Flow<PagingData<ChannelRow>> = combine(snapshot.filterNotNull(), selected) { snap, sel -> snap to sel }
        .distinctUntilChanged { a, b -> a.first.playlistId == b.first.playlistId && a.first.generation == b.first.generation && key(a.second) == key(b.second) }
        .flatMapLatest { (snap, sel) ->
            val generation = snap.generation
            if (sel == null || sel is LiveCategory.ToSort || generation == null) {
                emptyFlow()
            } else {
                Pager(PagingConfig(pageSize = PAGE_SIZE, initialLoadSize = PAGE_SIZE * 2, enablePlaceholders = false)) {
                    ChannelPagingSource(generation, { c.catalogStore.state(snap.playlistId, CatalogKind.LIVE)?.generation }) { gen, offset, limit ->
                        rows(snap, fetchItems(snap.playlistId, sel, gen, offset, limit))
                    }.also { currentSource = it }
                }.flow
            }
        }
        .cachedIn(viewModelScope)

    init {
        // Fin d'une étape de rechargement (guide arrivé…) : les lignes « en ce moment » sont relues, sans perdre la position.
        viewModelScope.launch { c.sync.state.drop(1).collect { currentSource?.invalidate() } }
        // Dernière catégorie choisie, retrouvée au prochain lancement.
        viewModelScope.launch {
            chosen.filterNotNull().collect { choice ->
                val id = snapshot.value?.playlistId ?: return@collect
                withContext(Dispatchers.IO) { c.db.languageQueries.putSetting(settingKey(id), key(choice)!!) }
            }
        }
    }

    fun select(category: LiveCategory) {
        chosen.value = category
    }

    fun toggleFavorite(itemId: Long) {
        val id = snapshot.value?.playlistId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val isFavorite = itemId in c.userData.favorites(id, CatalogKind.LIVE)
                c.userData.setFavorite(id, CatalogKind.LIVE, itemId, !isFavorite)
            }
            dataVersion.value++
            currentSource?.invalidate()
        }
    }

    /** Montrer ou cacher une catégorie (entrée « À trier ») ; elle quitte « À trier » aussitôt. */
    fun decide(categoryId: String, visible: Boolean) {
        val id = snapshot.value?.playlistId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.filter.decide(id, CatalogKind.LIVE, categoryId, visible) }
            c.notifyCatalogChanged()
        }
    }

    /** Chaîne voisine dans la catégorie choisie (zapping), avec son nom nettoyé et son programme en cours. */
    suspend fun zap(fromItemId: Long, forward: Boolean): ChannelRow? = withContext(Dispatchers.IO) {
        val snap = snapshot.value ?: return@withContext null
        val category = selected.value ?: return@withContext null
        val generation = snap.generation ?: return@withContext null
        val ids = zapIds(snap, category, generation)
        val target = (if (forward) Zapper.next(ids, fromItemId) else Zapper.previous(ids, fromItemId)) ?: return@withContext null
        rows(snap, c.catalogStore.itemsByIds(snap.playlistId, CatalogKind.LIVE, listOf(target))).firstOrNull()
    }

    /** Programme en cours et suivant d'une chaîne (fiche télé, bandeau du lecteur). */
    suspend fun nowNext(row: ChannelRow): NowNext? = withContext(Dispatchers.IO) {
        val id = snapshot.value?.playlistId ?: return@withContext null
        val epgId = row.item.epgChannelId ?: return@withContext null
        c.epgStore.nowNext(id, listOf(epgId), c.nowEpochSeconds())[EpgIds.normalize(epgId)]
    }

    /** Ce qu'il faut ouvrir pour [row] : flux TS par défaut (réglable), titre nettoyé. Null si le mot de passe a disparu. */
    suspend fun nowPlaying(row: ChannelRow): NowPlaying? = withContext(Dispatchers.IO) {
        val id = snapshot.value?.playlistId ?: return@withContext null
        val credentials = c.playlists.credentials(id) ?: return@withContext null
        NowPlaying(row.item.id, row.name.title, StreamUrls.live(credentials, row.item.id, c.playerSettings.prefs.value.liveFormat))
    }

    private var zapCache: Pair<String, List<Long>>? = null

    private fun zapIds(snap: Snapshot, category: LiveCategory, generation: Long): List<Long> {
        val cacheKey = "${snap.playlistId}/$generation/${key(category)}"
        zapCache?.takeIf { it.first == cacheKey }?.let { return it.second }
        val ids = when (category) {
            LiveCategory.Favorites -> c.userData.favorites(snap.playlistId, CatalogKind.LIVE)
            is LiveCategory.Normal ->
                c.catalogStore.items(snap.playlistId, CatalogKind.LIVE, category.view.id, 0, Int.MAX_VALUE.toLong(), generation).map { it.id }
            is LiveCategory.ToSort -> emptyList()
        }
        if (category !is LiveCategory.Favorites) zapCache = cacheKey to ids
        return ids
    }

    private fun load(playlistId: Long): Snapshot {
        val shown = c.filter.shown(playlistId, CatalogKind.LIVE)
        val toSort = c.filter.toSort(playlistId, CatalogKind.LIVE)
        val hasFavorites = c.userData.favorites(playlistId, CatalogKind.LIVE).isNotEmpty()
        val categories = buildList {
            if (hasFavorites) add(LiveCategory.Favorites)
            shown.forEach { add(LiveCategory.Normal(it)) }
            if (toSort.isNotEmpty()) add(LiveCategory.ToSort(toSort.size))
        }
        return Snapshot(
            playlistId = playlistId,
            generation = c.catalogStore.state(playlistId, CatalogKind.LIVE)?.generation,
            categories = categories,
            toSort = toSort,
            saved = c.db.languageQueries.getSetting(settingKey(playlistId)).executeAsOneOrNull(),
            rules = c.languages.rules(),
        )
    }

    /** Choix explicite, sinon la catégorie enregistrée, sinon la première. Une catégorie « À trier » choisie reste valable. */
    private fun resolveSelection(snap: Snapshot, choice: LiveCategory?): LiveCategory? {
        val wanted = choice?.let(::key) ?: snap.saved
        snap.categories.firstOrNull { key(it) == wanted }?.let { return it }
        if (choice is LiveCategory.Normal && snap.toSort.any { it.id == choice.view.id }) return choice
        return snap.categories.firstOrNull()
    }

    private fun fetchItems(playlistId: Long, category: LiveCategory, generation: Long, offset: Int, limit: Int): List<ItemRow> =
        when (category) {
            LiveCategory.Favorites -> {
                val ids = c.userData.favorites(playlistId, CatalogKind.LIVE).drop(offset).take(limit)
                c.catalogStore.itemsByIds(playlistId, CatalogKind.LIVE, ids)
            }
            is LiveCategory.Normal ->
                c.catalogStore.items(playlistId, CatalogKind.LIVE, category.view.id, offset.toLong(), limit.toLong(), generation)
            is LiveCategory.ToSort -> emptyList()
        }

    private fun rows(snap: Snapshot, items: List<ItemRow>): List<ChannelRow> {
        if (items.isEmpty()) return emptyList()
        val nowNext = c.epgStore.nowNext(snap.playlistId, items.mapNotNull { it.epgChannelId }, c.nowEpochSeconds())
        val favorites = c.userData.favorites(snap.playlistId, CatalogKind.LIVE).toSet()
        return items.map { item ->
            ChannelRow(
                item = item,
                name = DisplayNames.clean(item.name, snap.rules),
                now = item.epgChannelId?.let { nowNext[EpgIds.normalize(it)]?.now },
                isFavorite = item.id in favorites,
            )
        }
    }

    private companion object {
        const val PAGE_SIZE = 50

        fun settingKey(playlistId: Long) = "live.lastCategory.$playlistId"

        fun key(category: LiveCategory?): String? = when (category) {
            null -> null
            LiveCategory.Favorites -> "favorites"
            is LiveCategory.Normal -> "category:${category.view.id}"
            is LiveCategory.ToSort -> "tosort"
        }
    }
}
