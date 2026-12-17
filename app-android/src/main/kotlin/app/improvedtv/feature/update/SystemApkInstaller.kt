package app.improvedtv.feature.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File

/** Installation par l'installeur d'Android (session PackageInstaller) : Android demande confirmation à l'utilisateur. */
class SystemApkInstaller(private val context: Context) : ApkInstaller {
    override fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun askInstallPermission() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    override fun verify(file: File, version: String): String? {
        val info = context.packageManager.getPackageArchiveInfo(file.path, 0)
            ?: return "Le fichier téléchargé est illisible. Réessaie."
        if (info.packageName != context.packageName || info.versionName != version) return "Ce fichier n'est pas ImprovedTV $version."
        return null
    }

    override fun install(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            file.inputStream().use { input ->
                session.openWrite("improvedtv.apk", 0, file.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val intent = Intent(context, UpdateInstallReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pending.intentSender)
        }
    }
}

/** Réponses de l'installeur d'Android : confirmation à demander, ou échec à afficher. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT))
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { runCatching { context.startActivity(it) } }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // l'app redémarre dans sa nouvelle version
            else -> UpdateEvents.failures.tryEmit(message(status))
        }
    }

    private fun message(status: Int) = when (status) {
        PackageInstaller.STATUS_FAILURE_ABORTED -> "Installation annulée."
        PackageInstaller.STATUS_FAILURE_CONFLICT -> "Ce fichier n'est pas signé avec la clé d'ImprovedTV : installation refusée."
        PackageInstaller.STATUS_FAILURE_STORAGE -> "Pas assez de place pour installer la mise à jour."
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Cette version n'est pas compatible avec l'appareil."
        else -> "L'installation a échoué."
    }
}

/** Échecs d'installation, relayés à l'écran des réglages. */
object UpdateEvents {
    val failures = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val failuresFlow: SharedFlow<String> = failures.asSharedFlow()
}

/** Vrai si l'app est la version de test (identifiant « .debug »), qui ne se met pas à jour depuis GitHub. */
fun isDebugBuild(context: Context): Boolean = context.packageName.endsWith(".debug")

/** Version installée. */
fun installedVersion(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_META_DATA).versionName }.getOrNull() ?: "0"
