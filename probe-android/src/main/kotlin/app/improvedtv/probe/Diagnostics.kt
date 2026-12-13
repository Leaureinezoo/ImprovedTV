package app.improvedtv.probe

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.text.DateFormat
import java.util.Date

private val queryCredentials = Regex("((?:username|password)=)[^&\\s]*", RegexOption.IGNORE_CASE)
private val pathCredentials = Regex("/(live|movie|series|timeshift)/[^/\\s]+/[^/\\s]+/")

/** Masque les identifiants Xtream dans un texte (paramètres d'URL et chemins de flux). */
fun redactSecrets(text: String): String {
    val withoutQuery = queryCredentials.replace(text) { it.groupValues[1] + "***" }
    return pathCredentials.replace(withoutQuery) { "/${it.groupValues[1]}/***/***/" }
}

/**
 * Rapport de plantage de la sonde : sans câble ni adb, c'est le seul moyen de connaître la cause
 * d'une fermeture. Affiché au lancement suivant, identifiants masqués.
 */
object CrashLog {
    private const val FILE_NAME = "last-crash.txt"
    private const val PREFS = "diagnostics"
    private const val SEEN_EXIT = "seenExitTimestamp"

    fun install(context: Context) {
        val file = File(context.filesDir, FILE_NAME)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { file.writeText(redactSecrets("Fil « ${thread.name} »\n${error.stackTraceToString()}")) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun lastReport(context: Context): String? {
        val parts = mutableListOf<String>()
        val file = File(context.filesDir, FILE_NAME)
        if (file.exists()) parts += "Plantage enregistré :\n" + file.readText().take(6000)
        lastAbnormalExit(context)?.let { parts += it }
        return parts.takeIf { it.isNotEmpty() }?.joinToString("\n\n")
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            latestExit(context)?.let { prefs(context).edit().putLong(SEEN_EXIT, it.timestamp).apply() }
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun recentExits(context: Context): List<ApplicationExitInfo> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val am = context.getSystemService(ActivityManager::class.java)
        return am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
    }

    private fun latestExit(context: Context): ApplicationExitInfo? = recentExits(context).firstOrNull()

    private fun reasonLabel(reason: Int): String? = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "plantage (exception Java/Kotlin)"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "plantage natif"
        ApplicationExitInfo.REASON_ANR -> "gel de l'interface (ANR)"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "manque de mémoire"
        ApplicationExitInfo.REASON_SIGNALED -> "processus tué par le système"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "consommation excessive de ressources"
        else -> null // fermeture normale (utilisateur, mise à jour…)
    }

    /** La plus récente fermeture anormale non encore vue (une mise à jour de l'app peut s'intercaler). */
    private fun lastAbnormalExit(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val seen = prefs(context).getLong(SEEN_EXIT, 0)
        val info = recentExits(context).firstOrNull { it.timestamp > seen && reasonLabel(it.reason) != null } ?: return null
        val reason = reasonLabel(info.reason)
        val builder = StringBuilder("Dernière fermeture anormale : $reason")
        info.description?.let { builder.append(" — ").append(redactSecrets(it)) }
        builder.append(" (").append(DateFormat.getDateTimeInstance().format(Date(info.timestamp))).append(")")
        builder.append("\nMémoire utilisée : ${info.pss / 1024} Mo (PSS)")
        if (info.reason == ApplicationExitInfo.REASON_ANR) {
            runCatching {
                info.traceInputStream?.bufferedReader()?.use { reader ->
                    builder.append("\n").append(redactSecrets(reader.readLines().take(80).joinToString("\n")))
                }
            }
        }
        return builder.toString()
    }
}
