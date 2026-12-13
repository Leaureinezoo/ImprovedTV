package app.improvedtv.probe

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    private val vm: ProbeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Évite de taper l'adresse à la télécommande :
        // adb shell am start -n app.improvedtv.probe/.MainActivity --es address '<adresse de playlist>'
        if (savedInstanceState == null) intent.getStringExtra(EXTRA_ADDRESS)?.let(vm::onAddressChanged)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    if (vm.connected) CatalogScreen(vm, onPlay = ::play) else AddressScreen(vm)
                }
            }
        }
    }

    private fun play(url: String, title: String, isLive: Boolean) {
        // Branché sur le lecteur à la tâche 8.
    }

    companion object {
        const val EXTRA_ADDRESS = "address"
    }
}
