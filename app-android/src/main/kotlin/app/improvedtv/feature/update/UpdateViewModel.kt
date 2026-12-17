package app.improvedtv.feature.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.improvedtv.core.update.AppUpdate
import app.improvedtv.core.update.UpdateChecker
import app.improvedtv.core.update.UpdateException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import java.io.File

/** Installation d'un fichier .apk par Android (testable sans appareil). */
interface ApkInstaller {
    /** Vrai si Android autorise ImprovedTV à installer des apps (réglage « sources inconnues »). */
    fun canInstall(): Boolean

    /** Ouvre le réglage d'Android qui autorise ImprovedTV à installer des apps. */
    fun askInstallPermission()

    /** Erreur affichable si [file] n'est pas ImprovedTV en version [version], sinon null. */
    fun verify(file: File, version: String): String?

    /** Confie le fichier à l'installeur d'Android, qui demande confirmation. */
    fun install(file: File)
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object DebugBuild : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val update: AppUpdate) : UpdateState
    data class Downloading(val version: String, val progress: Float) : UpdateState
    data class NeedsPermission(val update: AppUpdate) : UpdateState
    data object Installing : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Réglages > Mises à jour : version publiée sur GitHub (tag « android-v… »), téléchargée, vérifiée (même app, même
 * version), puis confiée à l'installeur d'Android. Android refuse de lui-même un fichier signé par une autre clé.
 */
class UpdateViewModel(
    private val checker: UpdateChecker,
    private val installer: ApkInstaller,
    val currentVersion: String,
    private val downloadDir: File,
    debugBuild: Boolean,
) : ViewModel() {
    private val _state = MutableStateFlow<UpdateState>(if (debugBuild) UpdateState.DebugBuild else UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var checking: Job? = null
    private var downloading: Job? = null

    fun check() {
        if (_state.value == UpdateState.DebugBuild || checking?.isActive == true || downloading?.isActive == true) return
        checking = viewModelScope.launch {
            _state.value = UpdateState.Checking
            _state.value = try {
                withContext(Dispatchers.IO) { checker.latest(currentVersion) }?.let { UpdateState.Available(it) } ?: UpdateState.UpToDate
            } catch (e: UpdateException) {
                UpdateState.Failed(e.message.orEmpty())
            }
        }
    }

    /** Seul un téléchargement en cours bloque (« Installer » touché pendant la fin de la recherche est pris en compte). */
    fun install(update: AppUpdate) {
        if (downloading?.isActive == true) return
        if (!installer.canInstall()) {
            installer.askInstallPermission()
            _state.value = UpdateState.NeedsPermission(update)
            return
        }
        downloading = viewModelScope.launch {
            try {
                val file = File(downloadDir, "improvedtv-${update.version}.apk")
                withContext(Dispatchers.IO) {
                    downloadDir.mkdirs()
                    downloadDir.listFiles { f -> f.name.endsWith(".apk") && f != file }?.forEach { it.delete() } // anciennes versions
                    checker.download(update, Path(file.path)) { progress -> _state.value = UpdateState.Downloading(update.version, progress) }
                }
                val problem = withContext(Dispatchers.IO) { installer.verify(file, update.version) }
                if (problem != null) {
                    file.delete()
                    _state.value = UpdateState.Failed(problem)
                    return@launch
                }
                installer.install(file)
                _state.value = UpdateState.Installing
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateException) {
                _state.value = UpdateState.Failed(e.message.orEmpty())
            } catch (e: Exception) {
                _state.value = UpdateState.Failed("Téléchargement interrompu. Réessaie.")
            }
        }
    }

    /** Échec signalé par l'installeur d'Android (refus, signature différente, place insuffisante…). */
    fun installFailed(message: String) {
        _state.value = UpdateState.Failed(message)
    }

    fun dismiss() {
        if (_state.value !is UpdateState.Downloading) _state.value = UpdateState.Idle
    }
}
