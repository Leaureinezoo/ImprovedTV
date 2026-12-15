package app.improvedtv.feature.live.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.improvedtv.feature.live.ChannelRow
import app.improvedtv.feature.live.LiveViewModel
import app.improvedtv.player.PlayerController
import app.improvedtv.player.PlayerSettings
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Direct sur télé, version C (spec 1c) : catégories, chaînes, fiche de la chaîne avec aperçu. Un seul flux à la fois ;
 * OK sur une chaîne lance l'aperçu et place le focus sur la vidéo, OK sur la vidéo passe en plein écran sans rouvrir
 * le flux. OK appartient toujours à l'élément qui a le focus ; la racine ne gère que gauche / droite entre colonnes.
 *
 * [previewRow] : chaîne en aperçu, gardée par l'appelant pour survivre au passage en plein écran (et au zapping).
 */
@Composable
fun LiveTvScreen(
    vm: LiveViewModel,
    player: PlayerController,
    settings: PlayerSettings,
    previewRow: ChannelRow?,
    onPreviewRowChange: (ChannelRow) -> Unit,
    onOpenFullscreen: (ChannelRow) -> Unit,
    onOpenSettings: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val prefs by settings.prefs.collectAsStateWithLifecycle()
    val nowPlaying by player.nowPlaying.collectAsStateWithLifecycle()
    val previewing = previewRow?.takeIf { it.item.id == nowPlaying?.itemId }
    var state by remember { mutableStateOf(LiveTvState(TvFocus.CHANNELS, null, previewing?.item?.id)) }
    var highlightedRow by remember { mutableStateOf<ChannelRow?>(null) }
    var initialFocusPending by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val categoriesFocus = remember { FocusRequester() }
    val channelsFocus = remember { FocusRequester() }
    val videoFocus = remember { FocusRequester() }
    val buttonsFocus = remember { FocusRequester() }

    fun focus(target: TvFocus) {
        runCatching {
            when (target) {
                TvFocus.HEADER -> Unit
                TvFocus.CATEGORIES -> categoriesFocus.requestFocus()
                TvFocus.CHANNELS -> channelsFocus.requestFocus()
                TvFocus.SHEET_VIDEO -> Unit // voir plus bas : quand la vidéo est affichée
                TvFocus.SHEET_BUTTONS -> buttonsFocus.requestFocus()
            }
        }
    }

    fun perform(action: TvAction, row: ChannelRow?) {
        val target = row ?: return
        when (action) {
            is TvAction.StartPreview, is TvAction.OpenFullscreen -> scope.launch {
                val item = vm.nowPlaying(target) ?: return@launch onMessage("Mot de passe introuvable : ressaisis-le dans Réglages > Playlists.")
                player.play(item) // même chaîne que l'aperçu : rien n'est rouvert
                onPreviewRowChange(target)
                if (action is TvAction.OpenFullscreen) onOpenFullscreen(target)
            }
            TvAction.None -> Unit
        }
    }

    fun apply(transition: LiveTvTransition, row: ChannelRow?) {
        val focusChanged = transition.state.focus != state.focus
        state = transition.state
        perform(transition.action, row)
        if (focusChanged) focus(transition.state.focus)
    }

    // Une autre catégorie : l'ancienne surbrillance ne vaut plus.
    LaunchedEffect(selected) {
        highlightedRow = null
        state = state.copy(highlighted = null)
    }
    // Le focus va sur la vidéo seulement une fois qu'elle est affichée (l'aperçu démarre après la lecture du mot de passe).
    val videoVisible = state.previewing != null && nowPlaying != null
    LaunchedEffect(state.focus, videoVisible) {
        if (state.focus == TvFocus.SHEET_VIDEO && videoVisible) {
            withFrameNanos {}
            runCatching { videoFocus.requestFocus() }
        }
    }
    // Retour du plein écran : le focus revient sur la vidéo de l'aperçu.
    LaunchedEffect(Unit) {
        if (state.previewing != null) {
            state = state.copy(focus = TvFocus.SHEET_VIDEO)
            initialFocusPending = false
        }
    }
    // Catégorie sans chaîne : le focus initial va aux catégories.
    LaunchedEffect(categories.isNotEmpty()) {
        if (categories.isEmpty()) return@LaunchedEffect
        delay(1_500)
        if (initialFocusPending) {
            focus(TvFocus.CATEGORIES)
            initialFocusPending = false
        }
    }
    // Retour passe par le gestionnaire d'Android (retour prédictif) : depuis la fiche ou la liste ; sinon, quitter l'app.
    BackHandler(enabled = state.focus == TvFocus.CHANNELS || state.focus == TvFocus.SHEET_VIDEO || state.focus == TvFocus.SHEET_BUTTONS) {
        apply(LiveTvKeys.reduce(state, TvKey.BACK), null)
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 20.dp).onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val key = TvKey.of(event.key.nativeKeyCode) ?: return@onPreviewKeyEvent false
            if (key == TvKey.CENTER || key == TvKey.BACK) return@onPreviewKeyEvent false
            val transition = LiveTvKeys.reduce(state.copy(previewEnabled = prefs.previewEnabled), key)
            if (!transition.handled) return@onPreviewKeyEvent false
            apply(transition, null)
            true
        },
    ) {
        Row(
            Modifier.onFocusChanged { if (it.hasFocus) state = state.copy(focus = TvFocus.HEADER) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Direct", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("   Films · Séries : bientôt", color = NuitBleutee.TextSecondary, modifier = Modifier.weight(1f))
            // Rien au-dessus de la barre : « haut » ne doit pas faire disparaître le focus.
            IconButton(onClick = onOpenSettings, modifier = Modifier.focusProperties { up = FocusRequester.Cancel }) {
                Icon(AppIcons.Settings, contentDescription = "Réglages")
            }
        }
        Row(Modifier.fillMaxSize().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CategoryColumn(
                categories, selected, vm::select, categoriesFocus,
                Modifier.weight(0.24f).fillMaxHeight().onFocusChanged { if (it.hasFocus) state = state.copy(focus = TvFocus.CATEGORIES) },
            )
            ChannelColumn(
                vm = vm,
                previewing = state.previewing,
                focusRequester = channelsFocus,
                onHighlight = { row ->
                    highlightedRow = row
                    state = state.copy(highlighted = row.item.id)
                },
                onChannelClick = { row ->
                    highlightedRow = row
                    apply(LiveTvKeys.channelClicked(state.copy(previewEnabled = prefs.previewEnabled), row.item.id), row)
                },
                takeInitialFocus = initialFocusPending,
                onInitialFocusTaken = { initialFocusPending = false },
                modifier = Modifier.weight(0.38f).fillMaxHeight().onFocusChanged { if (it.hasFocus) state = state.copy(focus = TvFocus.CHANNELS) },
            )
            Box(Modifier.weight(0.38f).fillMaxHeight().background(NuitBleutee.Panel)) {
                ChannelSheet(
                    vm = vm,
                    player = player,
                    highlighted = highlightedRow,
                    previewing = state.previewing.takeIf { nowPlaying != null },
                    videoFocus = videoFocus,
                    buttonsFocus = buttonsFocus,
                    onOpenFullscreen = { apply(LiveTvKeys.videoClicked(state), previewRow) },
                    onToggleFavorite = { row ->
                        vm.toggleFavorite(row.item.id)
                        highlightedRow = row.copy(isFavorite = !row.isFavorite)
                    },
                    onVideoFocused = { state = state.copy(focus = TvFocus.SHEET_VIDEO) },
                    onButtonsFocused = { state = state.copy(focus = TvFocus.SHEET_BUTTONS) },
                )
            }
        }
    }
}
