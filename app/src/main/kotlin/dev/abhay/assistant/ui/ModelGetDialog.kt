package dev.abhay.assistant.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.abhay.assistant.voice.ModelGet
import dev.abhay.assistant.voice.OptionalModel
import kotlinx.coroutines.delay

/**
 * Getting [model] onto the phone ([ModelGet]): Download opens its pinned file in the browser (Ferb
 * itself never connects; the link is also there to copy), Pick the file opens Android's file picker
 * (no storage permission), then the copy's progress, why a file was refused, or done with the offer
 * to delete the download.
 */
@Composable
internal fun ModelGetDialog(
    model: OptionalModel,
    state: ModelGet,
    onPicked: (Uri) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var note by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onPicked(uri) }
    fun download() {
        val opened = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(model.url))) }.isSuccess
        if (!opened) note = ModelGet.NO_BROWSER
    }
    val copying = state is ModelGet.Copying
    AlertDialog(
        onDismissRequest = { if (!copying) onClose() },
        title = { Text("Get ${model.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (state) {
                    ModelGet.Start, is ModelGet.Refused -> {
                        if (state is ModelGet.Refused) Text(state.message, color = MaterialTheme.colorScheme.error)
                        Text(ModelGet.START)
                        Text(ModelGet.YOURSELF, style = MaterialTheme.typography.bodySmall)
                        SelectionContainer { Text(model.url, style = MaterialTheme.typography.bodySmall) }
                        TextButton(onClick = { clipboard.setText(AnnotatedString(model.url)); note = "Link copied" }) { Text("Copy link") }
                        Text(ModelGet.CREDIT, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    is ModelGet.Copying -> {
                        // Shown only if the copy takes a moment: a bar that flashes reads as a glitch.
                        var shown by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { delay(300); shown = true }
                        if (shown) {
                            Text(state.line(model))
                            state.fraction?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                                ?: LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                    is ModelGet.Ready -> {
                        Text(ModelGet.READY)
                        when (state.deleted) {
                            null -> Text(if (state.canDelete) ModelGet.DELETE_ASK else ModelGet.DELETE_YOURSELF)
                            true -> Text(ModelGet.DELETED)
                            false -> Text(ModelGet.NOT_DELETED)
                        }
                    }
                }
                note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        confirmButton = {
            when (state) {
                ModelGet.Start, is ModelGet.Refused -> TextButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text("Pick the file") }
                is ModelGet.Ready -> if (state.canDelete && state.deleted == null) TextButton(onClick = onDelete) { Text("Delete") }
                    else TextButton(onClick = onClose) { Text("Done") }
                is ModelGet.Copying -> {}
            }
        },
        dismissButton = {
            when (state) {
                ModelGet.Start, is ModelGet.Refused -> TextButton(onClick = { download() }) { Text("Download (${ModelGet.size(model)})") }
                is ModelGet.Ready -> if (state.canDelete && state.deleted == null) TextButton(onClick = onClose) { Text("Keep") }
                is ModelGet.Copying -> {}
            }
        },
    )
}
