package ro.tratament.app.ui

import ro.tratament.app.data.Lang
import ro.tratament.app.data.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ro.tratament.app.data.AppData
import ro.tratament.app.data.Medication
import ro.tratament.app.data.Repo
import ro.tratament.app.data.Schedule
import ro.tratament.app.data.num

@Composable
fun MedsScreen(data: AppData, repo: Repo, onEdit: (String?) -> Unit) {
    var refill by remember { mutableStateOf<Medication?>(null) }
    val active = data.meds.filter { it.active }.sortedBy { it.name.lowercase() }
    val stopped = data.meds.filter { !it.active }.sortedBy { it.name.lowercase() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Header(tr("Medicamente", "Medications"))
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (data.meds.isEmpty()) {
                    item { EmptyState(tr("Niciun medicament încă. Apasă „Adaugă” pentru pastile, injecții sau alte tratamente.", "No medications yet. Tap “Add” for pills, injections or other treatments.")) }
                }
                items(active, key = { it.id }) { m -> MedCard(m, onClick = { onEdit(m.id) }, onRefill = { refill = m }) }
                if (stopped.isNotEmpty()) {
                    item { SectionTitle(tr("Tratamente oprite", "Stopped treatments")) }
                    items(stopped, key = { it.id }) { m -> MedCard(m, onClick = { onEdit(m.id) }, onRefill = { refill = m }) }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { onEdit(null) },
            icon = { Icon(Icons.Default.Add, contentDescription = null) },
            text = { Text(tr("Adaugă", "Add")) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
    refill?.let { m ->
        RefillDialog(m, onDismiss = { refill = null }, onConfirm = { amt -> repo.refill(m.id, amt); refill = null })
    }
}

@Composable
private fun MedCard(m: Medication, onClick: () -> Unit, onRefill: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = if (m.active) typeColors(m.type).first else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.padding(14.dp)) {
            val e = Schedule.current(m)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypeBadge(m.type, 40.dp, onCard = m.active)
                androidx.compose.foundation.layout.Spacer(Modifier.padding(start = 12.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.name, style = MaterialTheme.typography.titleMedium)
                    Text(listOf(m.type.label, Lang.dose(e.dose)).filter { it.isNotBlank() }.joinToString(" · "))
                }
            }
            Text(Schedule.describe(e), style = MaterialTheme.typography.bodySmall)
            Schedule.planned(m).forEach { v ->
                Text(
                    tr("Din ", "From ") + "${Schedule.fmtIso(v.from)}: ${Schedule.describeAt(m, v.from)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (m.trackSites) Text(tr("Rotație loc injectare activă", "Injection site rotation on"), style = MaterialTheme.typography.bodySmall)
            if (!m.active) Text(tr("Oprit", "Stopped"), color = MaterialTheme.colorScheme.error)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val s = m.stock
                val txt = if (s == null) tr("Stoc: neurmărit", "Stock: not tracked") else {
                    tr("Stoc: ", "Stock: ") + "${num(s)} ${m.type.unit}" + (Schedule.daysLeft(m)?.let { " (~${it.toInt()} ${tr("zile", "days")})" } ?: "")
                }
                Text(
                    txt,
                    modifier = Modifier.weight(1f),
                    color = if (Schedule.isLow(m)) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
                TextButton(onClick = onRefill) { Text(tr("Reînnoiește", "Refill")) }
            }
        }
    }
}

@Composable
private fun RefillDialog(m: Medication, onDismiss: () -> Unit, onConfirm: (Double) -> Unit) {
    var amount by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Reînnoiește stocul", "Refill stock")) },
        text = {
            Column {
                Text("${m.name} – " + tr("stoc actual: ", "current stock: ") + "${num(m.stock ?: 0.0)} ${m.type.unit}")
                OutlinedTextField(
                    amount, { amount = it },
                    label = { Text(tr("Cantitate adăugată", "Amount added") + " (${m.type.unit})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { parseNum(amount)?.takeIf { it > 0 }?.let(onConfirm) }) { Text(tr("Adaugă", "Add")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Renunță", "Cancel")) } },
    )
}
