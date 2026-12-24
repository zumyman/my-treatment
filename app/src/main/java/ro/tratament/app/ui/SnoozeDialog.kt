package ro.tratament.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ro.tratament.app.alarm.AlarmScheduler
import ro.tratament.app.data.tr

/** „30 min”, „1 oră”, „2 ore” */
fun snoozeLabel(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes == 60 -> tr("1 oră", "1 hour")
    else -> "${minutes / 60} " + tr("ore", "hours")
}

/** Alegerea duratei de amânare: din ecranul Azi și din notificare. */
@Composable
fun SnoozeDialog(medName: String, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Amână", "Snooze") + if (medName.isNotBlank()) " · $medName" else "") },
        text = {
            Column {
                Text(
                    tr("Îți amintesc din nou peste:", "Remind me again in:"),
                    style = MaterialTheme.typography.bodyMedium,
                )
                AlarmScheduler.SNOOZE_MINUTES.forEach { min ->
                    OutlinedButton(onClick = { onPick(min) }, modifier = Modifier.fillMaxWidth()) {
                        Text(snoozeLabel(min))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Renunță", "Cancel")) } },
    )
}
