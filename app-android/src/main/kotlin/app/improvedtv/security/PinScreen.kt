package app.improvedtv.security

import app.improvedtv.core.security.PinCheck
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.improvedtv.ui.theme.AppIcons
import app.improvedtv.ui.theme.NuitBleutee
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PIN_LENGTH = 4

/**
 * Saisie du code d'une playlist (révision du 15/12) : 4 chiffres, au pavé ou aux touches chiffres (télécommande,
 * clavier). [onSubmit] vérifie le code (hors du fil principal : l'empreinte est volontairement lente).
 */
@Composable
fun PinScreen(title: String, subtitle: String, onSubmit: (String) -> PinCheck, onSuccess: (String) -> Unit, onCancel: () -> Unit) {
    var message by remember { mutableStateOf<String?>(null) }
    var lockedSeconds by remember { mutableLongStateOf(0L) }
    var resetKey by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    LaunchedEffect(lockedSeconds > 0) {
        while (lockedSeconds > 0) {
            message = "Trop d'essais : réessaie dans $lockedSeconds s"
            delay(1_000)
            lockedSeconds--
        }
        if (message?.startsWith("Trop d'essais") == true) message = null
    }
    PinPad(title, subtitle, message, enabled = lockedSeconds == 0L, resetKey = resetKey, onCancel = onCancel) { pin ->
        scope.launch {
            when (val result = withContext(Dispatchers.Default) { onSubmit(pin) }) {
                PinCheck.Ok -> onSuccess(pin)
                is PinCheck.Wrong -> message = "Code faux : encore ${result.attemptsLeft} essai" + if (result.attemptsLeft > 1) "s" else ""
                is PinCheck.Locked -> lockedSeconds = result.secondsLeft
            }
            resetKey++
        }
    }
}

/** Choix d'un nouveau code : saisi deux fois. */
@Composable
fun PinSetupScreen(title: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var resetKey by remember { mutableStateOf(0) }
    PinPad(
        title = title,
        subtitle = if (first == null) "Choisis un code de 4 chiffres" else "Confirme le code",
        message = message,
        enabled = true,
        resetKey = resetKey,
        onCancel = onCancel,
    ) { pin ->
        val chosen = first
        when {
            chosen == null -> {
                first = pin
                message = null
            }
            chosen == pin -> onDone(pin)
            else -> {
                first = null
                message = "Les deux codes diffèrent : recommence"
            }
        }
        resetKey++
    }
}

@Composable
private fun PinPad(
    title: String,
    subtitle: String,
    message: String?,
    enabled: Boolean,
    resetKey: Int,
    onCancel: () -> Unit,
    onComplete: (String) -> Unit,
) {
    var digits by remember(resetKey) { mutableStateOf("") }
    // Focus sur la touche 1 (télé sans touches chiffres : flèches puis OK) ; redemandé après chaque vérification.
    val focus = remember { FocusRequester() }
    LaunchedEffect(resetKey, enabled) { if (enabled) runCatching { focus.requestFocus() } }
    BackHandler(onBack = onCancel)

    fun type(digit: Char) {
        if (!enabled || digits.length >= PIN_LENGTH) return
        digits += digit
        if (digits.length == PIN_LENGTH) onComplete(digits)
    }

    fun erase() {
        if (digits.isNotEmpty()) digits = digits.dropLast(1)
    }

    Box(
        Modifier.fillMaxSize().background(NuitBleutee.Background)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val digit = DIGIT_KEYS[event.key]
                when {
                    digit != null -> type(digit)
                    event.key == Key.Backspace || event.key == Key.Delete -> erase()
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = NuitBleutee.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                repeat(PIN_LENGTH) { index ->
                    val filled = index < digits.length
                    Box(
                        Modifier.size(16.dp).border(2.dp, NuitBleutee.TextSecondary, CircleShape)
                            .then(if (filled) Modifier.background(NuitBleutee.Text, CircleShape) else Modifier),
                    )
                }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            listOf("123", "456", "789").forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { PadKey(it, enabled, if (it == '1') Modifier.focusRequester(focus) else Modifier) { type(it) } }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp))
                PadKey('0', enabled) { type('0') }
                FilledTonalIconButton(onClick = ::erase, modifier = Modifier.size(64.dp)) {
                    Icon(AppIcons.Backspace, contentDescription = "Effacer")
                }
            }
            TextButton(onClick = onCancel) { Text("Annuler") }
        }
    }
}

@Composable
private fun PadKey(digit: Char, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, enabled = enabled, shape = CircleShape, modifier = modifier.size(64.dp).testTag("pinKey$digit")) {
        Text(digit.toString(), style = MaterialTheme.typography.titleLarge)
    }
}

private val DIGIT_KEYS: Map<Key, Char> = mapOf(
    Key.Zero to '0', Key.One to '1', Key.Two to '2', Key.Three to '3', Key.Four to '4',
    Key.Five to '5', Key.Six to '6', Key.Seven to '7', Key.Eight to '8', Key.Nine to '9',
    Key.NumPad0 to '0', Key.NumPad1 to '1', Key.NumPad2 to '2', Key.NumPad3 to '3', Key.NumPad4 to '4',
    Key.NumPad5 to '5', Key.NumPad6 to '6', Key.NumPad7 to '7', Key.NumPad8 to '8', Key.NumPad9 to '9',
)
