package io.github.timefreak7.fileforge.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** Handles Back for an editing screen and returns the action for its Close button: both ask first when there are [unsaved] changes. */
@Composable
fun confirmClose(unsaved: Boolean, onClose: () -> Unit): () -> Unit {
    var asking by remember { mutableStateOf(false) }
    val close = { if (unsaved) asking = true else onClose() }
    BackHandler(onBack = close)
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Discard your changes?") },
            text = { Text("They have not been saved. The original PDF stays as it was.") },
            confirmButton = { Button(onClick = onClose) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Keep editing") } },
        )
    }
    return close
}
