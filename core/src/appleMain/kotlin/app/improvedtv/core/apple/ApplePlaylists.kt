package app.improvedtv.core.apple

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.playlist.ProtectionLevel
import app.improvedtv.core.playlist.SavedPlaylist
import app.improvedtv.core.security.ParentalLock
import app.improvedtv.core.security.PinCheck
import app.improvedtv.core.security.PlaylistProtection
import app.improvedtv.core.session.EditResult
import app.improvedtv.core.session.PlaylistEdit
import app.improvedtv.core.sync.SyncStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource

/** Résultat d'une saisie du code, simple à lire en Swift. */
data class PinResult(val ok: Boolean, val attemptsLeft: Int, val lockedSeconds: Long) {
    /** Message à afficher, ou null si le code est bon. */
    val message: String?
        get() = when {
            ok -> null
            lockedSeconds > 0 -> "Trop d’essais : réessaie dans $lockedSeconds s."
            else -> "Code faux : encore $attemptsLeft essai" + if (attemptsLeft > 1) "s" else ""
        }
}

/** Ligne de l'écran Playlists. [protection] : 0 aucune, 1 protégée, 2 contrôle parental. */
data class PlaylistRowItem(
    val id: Long,
    val name: String,
    val active: Boolean,
    val status: String,
    val incomplete: Boolean,
    val protection: Int,
)

/**
 * Écran Playlists, code de protection, contrôle parental et modification d'une playlist pour l'Apple TV (étape 3) ;
 * mêmes règles qu'Android (cœur commun).
 */
class ApplePlaylists internal constructor(private val core: AppleCore) {
    private val protection = PlaylistProtection(core.playlistRepo, core.secrets, core.nowEpochSeconds)
    private val start = TimeSource.Monotonic.markNow()

    /** Contrôle parental : playlists déverrouillées pendant cette session. */
    val parentalLock = ParentalLock { start.elapsedNow().inWholeMilliseconds }

    fun watchUnlocked(onChange: (Set<Long>) -> Unit): WatchHandle = core.watchFlow(parentalLock.unlockedPlaylists, onChange)

    fun rows(): List<PlaylistRowItem> = core.playlistRepo.all().map { p ->
        val complete = core.sync.isComplete(p.id)
        val status = if (complete) {
            val ago = core.catalogStore.state(p.id, CatalogKind.LIVE)?.syncedAtEpochSeconds?.let { agoLabel(core.nowEpochSeconds() - it) }.orEmpty()
            if (p.isActive) "Active · chargée $ago" else "Chargée $ago"
        } else {
            val missing = core.session.missingSteps(p.id)
            if (missing.size == SyncStep.entries.size) "Jamais chargée" else "Chargement incomplet : " + missing.joinToString(", ") { it.label() }
        }
        val shown = if (p.protection == ProtectionLevel.PARENTAL) "Contrôle parental · $status" else status
        PlaylistRowItem(p.id, p.name, p.isActive, shown, !complete, p.protection.ordinal)
    }

    /** Vrai si la playlist doit demander son code avant d'afficher quoi que ce soit (contrôle parental verrouillé). */
    fun isLocked(playlistId: Long): Boolean {
        val p = core.playlistRepo.all().firstOrNull { it.id == playlistId } ?: return false
        return p.protection == ProtectionLevel.PARENTAL && !parentalLock.isUnlocked(playlistId)
    }

    fun checkPin(playlistId: Long, pin: String): PinResult = when (val result = protection.check(playlistId, pin)) {
        PinCheck.Ok -> PinResult(true, 0, 0)
        is PinCheck.Wrong -> PinResult(false, result.attemptsLeft, 0)
        is PinCheck.Locked -> PinResult(false, 0, result.secondsLeft)
    }

    /** Bon code : la playlist parentale reste ouverte jusqu'à 1 min en arrière-plan. */
    fun unlockWithPin(playlistId: Long, pin: String): PinResult = checkPin(playlistId, pin).also { if (it.ok) parentalLock.unlock(playlistId) }

    /** Ouverture depuis l'écran Playlists : le contrôle parental redemande toujours le code. */
    fun open(playlistId: Long) {
        if (core.playlistRepo.all().firstOrNull { it.id == playlistId }?.protection == ProtectionLevel.PARENTAL) parentalLock.lock(playlistId)
        core.session.openPlaylist(playlistId)
    }

    /** [level] : 1 protégée, 2 contrôle parental. Le code sert aussi à déverrouiller la playlist sur la page à distance. */
    @Throws(Exception::class)
    suspend fun protect(playlistId: Long, level: Int, pin: String) {
        val chosen = ProtectionLevel.entries.getOrNull(level)?.takeIf { it != ProtectionLevel.NONE } ?: return
        withContext(Dispatchers.IO) { protection.protect(playlistId, chosen, pin) }
        core.remote.rememberPin(playlistId, pin)
        if (chosen == ProtectionLevel.PARENTAL) parentalLock.unlock(playlistId) // celui qui vient de poser le code garde l'accès
        core.session.reloadPlaylists()
    }

    @Throws(Exception::class)
    suspend fun unprotect(playlistId: Long, pin: String): PinResult {
        val result = withContext(Dispatchers.IO) { protection.unprotect(playlistId, pin) }
        if (result == PinCheck.Ok) core.remote.rememberPin(playlistId, null)
        core.session.reloadPlaylists()
        return checkResult(result)
    }

    /** Modification : erreur affichable, ou null si enregistrée. [password] vide : mot de passe gardé. */
    @Throws(Exception::class)
    suspend fun edit(playlistId: Long, name: String, address: String, username: String, password: String): String? =
        when (val result = core.session.edit(playlistId, PlaylistEdit(name, address, username, password))) {
            EditResult.Saved -> null
            is EditResult.Rejected -> result.message
        }

    /** Adresse et identifiant pour préremplir la modification (jamais le mot de passe). */
    fun editDefaults(playlistId: Long): List<String> {
        val p = core.playlistRepo.all().firstOrNull { it.id == playlistId } ?: return listOf("", "", "")
        return listOf(p.name, p.server.baseUrl, p.username)
    }

    fun delete(playlistId: Long) {
        val p: SavedPlaylist = core.playlistRepo.all().firstOrNull { it.id == playlistId } ?: return
        core.session.deletePlaylist(p)
    }

    fun onBackground() = parentalLock.onAppBackground()

    fun onForeground() = parentalLock.onAppForeground()

    private fun checkResult(result: PinCheck) = when (result) {
        PinCheck.Ok -> PinResult(true, 0, 0)
        is PinCheck.Wrong -> PinResult(false, result.attemptsLeft, 0)
        is PinCheck.Locked -> PinResult(false, 0, result.secondsLeft)
    }

    private fun SyncStep.label() = when (this) {
        SyncStep.LIVE -> "direct"
        SyncStep.GUIDE -> "guide TV"
        SyncStep.MOVIES -> "films"
        SyncStep.SERIES -> "séries"
    }

    private fun agoLabel(seconds: Long): String = when {
        seconds < 60 -> "à l’instant"
        seconds < 3_600 -> "il y a ${seconds / 60} min"
        seconds < 86_400 -> "il y a ${seconds / 3_600} h"
        else -> "il y a ${seconds / 86_400} j"
    }
}
