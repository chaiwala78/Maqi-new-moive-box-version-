package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ops.AppOpsManager
import kotlinx.coroutines.launch

/**
 * Material 3 dialog allowing users to report broken streams or request new movies/anime.
 * Submissions write directly to Firestore `user_reports` and appear live in the Admin Inbox.
 */
@Composable
fun ReportRequestDialog(
    initialKind: String = "broken_stream",
    initialTitle: String = "",
    mediaType: String = "movie",
    contentId: String = "",
    serverName: String = "",
    season: Int? = null,
    episode: Int? = null,
    onDismiss: () -> Unit,
    onSubmitted: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var kind by remember { mutableStateOf(initialKind) }
    var title by remember { mutableStateOf(initialTitle) }
    var note by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        containerColor = com.example.ui.theme.MaQiDesign.Surface,
        shape = com.example.ui.theme.MaQiDesign.DialogShape,
        title = {
            Text(
                text = if (kind == "request") "Request Content" else "Report Broken Stream",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == "broken_stream",
                        onClick = { kind = "broken_stream" },
                        label = { Text("Broken Link") },
                        modifier = Modifier.testTag("report_kind_broken_chip")
                    )
                    FilterChip(
                        selected = kind == "request",
                        onClick = { kind = "request" },
                        label = { Text("Request Title") },
                        modifier = Modifier.testTag("report_kind_request_chip")
                    )
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it.take(160)
                        errorText = null
                    },
                    label = { Text("Movie / Anime Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_title_input")
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(350) },
                    label = {
                        Text(
                            if (kind == "request") "Language / Season details (optional)"
                            else "Issue details (buffering, audio, dead server...)"
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_note_input")
                )

                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !submitting,
                modifier = Modifier.testTag("report_submit_button"),
                onClick = {
                    if (title.trim().isEmpty()) {
                        errorText = "Please enter a title"
                        return@Button
                    }
                    submitting = true
                    scope.launch {
                        val res = AppOpsManager.submitReport(
                            context = context,
                            kind = kind,
                            title = title,
                            mediaType = mediaType,
                            contentId = contentId,
                            season = season,
                            episode = episode,
                            serverName = serverName,
                            note = note
                        )
                        submitting = false
                        if (res.isSuccess) {
                            val msg = if (kind == "request") {
                                "Request sent to MaQi team!"
                            } else {
                                "Report submitted — we'll fix this stream soon!"
                            }
                            onSubmitted(msg)
                            onDismiss()
                        } else {
                            errorText = res.exceptionOrNull()?.message ?: "Failed to submit. Try again."
                        }
                    }
                }
            ) {
                Text(if (submitting) "Sending..." else "Submit")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !submitting,
                onClick = onDismiss,
                modifier = Modifier.testTag("report_cancel_button")
            ) {
                Text("Cancel")
            }
        }
    )
}
