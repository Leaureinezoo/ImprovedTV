package app.improvedtv.probe

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    private val vm: ProbeViewModel by viewModels()

    private var crashReport by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(applicationContext)
        crashReport = CrashLog.lastReport(this)
        // Évite de taper l'adresse à la télécommande :
        // adb shell am start -n app.improvedtv.probe/.MainActivity --es address '<adresse de playlist>'
        if (savedInstanceState == null) intent.getStringExtra(EXTRA_ADDRESS)?.let(vm::onAddressChanged)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    // Android 15+ affiche les apps sous les barres système : on réserve leur place.
                    Box(Modifier.safeDrawingPadding()) {
                        if (vm.connected) {
                            CatalogScreen(vm, onPlay = ::play)
                        } else {
                            AddressScreen(vm, appVersion(), crashReport, onClearCrashReport = {
                                CrashLog.clear(this@MainActivity)
                                crashReport = null
                            })
                        }
                    }
                }
            }
        }
    }

    private fun play(url: String, title: String, isLive: Boolean) = PlayerActivity.start(this, url, title, isLive)

    private fun appVersion(): String =
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"

    companion object {
        const val EXTRA_ADDRESS = "address"
    }
}
