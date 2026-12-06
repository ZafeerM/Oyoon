package oyoon.feature.tryon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import oyoon.feature.tryon.R
import java.util.Locale

/** Sensible adult PD range, only to catch typing mistakes. */
internal const val MIN_PD_MM = 40.0
internal const val MAX_PD_MM = 80.0

/** Parses a typed PD, or null when it is not a number in the sensible range. */
internal fun parsePdMm(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in MIN_PD_MM..MAX_PD_MM }

/**
 * First screen: the user types their PD (until the PD app hands it over). Debug builds can also
 * change the server address.
 */
@Composable
fun PdEntryScreen(
    initialPdMm: Double?,
    serverUrl: String,
    showServerField: Boolean,
    onContinue: (pdMm: Double, serverUrl: String) -> Unit,
) {
    var pdText by rememberSaveable { mutableStateOf(initialPdMm?.let { String.format(Locale.US, "%.1f", it) } ?: "") }
    var serverText by rememberSaveable { mutableStateOf(serverUrl) }
    val pdMm = parsePdMm(pdText)
    val submit = { pdMm?.let { onContinue(it, serverText) } }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.tryon_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.tryon_pd_intro), style = MaterialTheme.typography.bodyLarge)
            OutlinedTextField(
                value = pdText,
                onValueChange = { pdText = it },
                label = { Text(stringResource(R.string.tryon_pd_label)) },
                supportingText = {
                    Text(
                        if (pdText.isNotBlank() && pdMm == null) stringResource(R.string.tryon_pd_invalid, MIN_PD_MM, MAX_PD_MM)
                        else stringResource(R.string.tryon_pd_hint)
                    )
                },
                singleLine = true,
                isError = pdText.isNotBlank() && pdMm == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (showServerField) {
                OutlinedTextField(
                    value = serverText,
                    onValueChange = { serverText = it },
                    label = { Text(stringResource(R.string.tryon_server_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Button(onClick = { submit() }, enabled = pdMm != null, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(stringResource(R.string.tryon_continue))
            }
        }
    }
}
