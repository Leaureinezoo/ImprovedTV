package app.improvedtv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.improvedtv.ui.Root
import app.improvedtv.ui.isTelevision

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ImprovedTvApp).container
        val television = isTelevision(this)
        setContent { Root(container, television) }
    }
}
