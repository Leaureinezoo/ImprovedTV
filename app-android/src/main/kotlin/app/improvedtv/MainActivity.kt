package app.improvedtv

import android.os.Build
import android.os.Bundle
import android.view.Display
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.improvedtv.player.DisplayModeInfo
import app.improvedtv.player.FrameRatePolicy
import app.improvedtv.ui.Root
import app.improvedtv.ui.isTelevision
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as ImprovedTvApp).container }

    /** Mode d'affichage avant toute bascule : celui qu'on retrouve si le calage est désactivé. */
    private lateinit var originalMode: DisplayModeInfo

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Barres système transparentes ; la couleur de leurs icônes suit le thème choisi (Root, Réglages > Apparence).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        originalMode = currentDisplay().mode.toInfo()
        val television = isTelevision(this)
        setContent { Root(container, television) }

        // Calage de cadence : jamais pendant l'aperçu, au passage en plein écran, conservé au retour à la liste.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(container.player.viewMode, container.player.contentFps, container.playerSettings.prefs) { mode, fps, prefs ->
                    Triple(mode, fps, prefs.frameRateMatching)
                }.collect { (mode, fps, enabled) -> mode?.let { applyDisplayMode(it, fps, enabled) } }
            }
        }
    }

    private fun applyDisplayMode(mode: app.improvedtv.player.ViewMode, fps: Float?, enabled: Boolean) {
        val display = currentDisplay()
        val target = FrameRatePolicy.target(
            mode = mode,
            enabled = enabled,
            fps = fps,
            current = display.mode.toInfo(),
            modes = display.supportedModes.map { it.toInfo() },
            original = originalMode,
        ) ?: return
        if (window.attributes.preferredDisplayModeId != target.modeId) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = target.modeId }
        }
    }

    override fun onStart() {
        super.onStart()
        container.parentalLock.onAppForeground()
        container.player.onAppForeground()
    }

    // Plus de son ni de connexion au fournisseur quand l'app n'est plus visible ; l'écran retrouve son mode d'origine.
    override fun onStop() {
        // Sortie de l'app (retour) : le lecteur, commun au processus, oublie la chaîne ; elle ne repartira pas toute
        // seule au prochain lancement. Simple passage en arrière-plan : elle reprendra au retour.
        if (isFinishing) container.player.stop()
        container.player.onAppBackground()
        container.parentalLock.onAppBackground()
        window.attributes = window.attributes.apply { preferredDisplayModeId = 0 }
        super.onStop()
    }

    private fun currentDisplay(): Display =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display!! else @Suppress("DEPRECATION") windowManager.defaultDisplay

    private fun Display.Mode.toInfo() = DisplayModeInfo(modeId, physicalWidth, physicalHeight, refreshRate)
}
