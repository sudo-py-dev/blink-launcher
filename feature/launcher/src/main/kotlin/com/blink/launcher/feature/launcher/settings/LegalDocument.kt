package com.blink.launcher.feature.launcher.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.blink.launcher.feature.launcher.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Bundled legal text stays readable offline and is loaded away from the UI thread. */
@Composable
internal fun LegalDocument(
    title: Int,
    asset: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val paragraphs by produceState<List<String>>(emptyList(), asset) {
        value =
            withContext(Dispatchers.IO) {
                context.assets
                    .open("legal/$asset")
                    .bufferedReader()
                    .use { it.readText() }
                    .split("\n\n")
            }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                items(paragraphs) { paragraph ->
                    Text("$paragraph\n", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_ok)) }
        },
    )
}
