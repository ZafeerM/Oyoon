package oyoon.feature.tryon

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/**
 * Try-on entry screen. Lives in :shared:feature-tryon so any app can launch it;
 * the app module that wants it declares it in its own manifest (see apps/tryon).
 *
 * For now the PD is typed in by hand (later it comes from :shared:feature-measure).
 * The PD feeds fit scoring, not the frame size on screen: try-on sizes the frame
 * from the live iris scale and the frame's real width.
 */
class TryOnActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { TryOnScreen() }
    }
}

/** Sensible adult PD range, only to catch typing mistakes. */
private const val MIN_PD_MM = 40.0
private const val MAX_PD_MM = 80.0

/** Parses a typed PD, or null when it is not a number in the sensible range. */
internal fun parsePdMm(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in MIN_PD_MM..MAX_PD_MM }

@Composable
private fun TryOnScreen() {
    var pdText by rememberSaveable { mutableStateOf("") }
    val pdMm = parsePdMm(pdText)

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.safeDrawingPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.tryon_title), style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(
                    value = pdText,
                    onValueChange = { pdText = it },
                    label = { Text(stringResource(R.string.tryon_pd_label)) },
                    singleLine = true,
                    isError = pdText.isNotBlank() && pdMm == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    when {
                        pdText.isBlank() -> stringResource(R.string.tryon_pd_hint)
                        pdMm == null -> stringResource(R.string.tryon_pd_invalid, MIN_PD_MM, MAX_PD_MM)
                        else -> stringResource(R.string.tryon_pd_set, pdMm)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(stringResource(R.string.tryon_not_built), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
