package ro.tratament.app.ui

import ro.tratament.app.data.Lang
import ro.tratament.app.data.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ro.tratament.app.data.AppData
import ro.tratament.app.data.DoseLog
import ro.tratament.app.data.DoseStatus
import ro.tratament.app.data.Repo
import ro.tratament.app.data.Schedule

@Composable
fun HistoryScreen(data: AppData, repo: Repo) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Header(tr("Istoric", "History"))
        TabRow(selectedTabIndex = tab) {
            listOf(tr("Doze", "Doses"), tr("Modificări", "Changes"), tr("Aderență", "Adherence")).forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
            }
        }
        when (tab) {
            0 -> DoseHistory(data, repo)
            1 -> ChangeHistory(data)
            else -> Adherence(data)
        }
    }
}

@Composable
private fun DoseHistory(data: AppData, repo: Repo) {
    var edit by remember { mutableStateOf<DoseLog?>(null) }
    edit?.let { l -> DoseEditDialog(doseOf(data.meds, l), l, null, repo, onDismiss = { edit = null }) }
    val groups = remember(data.doses) {
        data.doses.sortedByDescending { it.scheduledAt }.take(1500).groupBy { Schedule.dateOf(it.scheduledAt) }
    }
    if (groups.isEmpty()) {
        EmptyState(tr("Nicio doză confirmată încă. Apasă „Luat” sau „Sărit” pe ecranul Azi sau din notificare.", "No confirmed doses yet. Tap “Taken” or “Skip” on the Today screen or in the notification."))
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxSize()) {
        groups.forEach { (day, list) ->
            item(key = "h$day") {
                Text(
                    Schedule.dayTitle(day),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                )
            }
            items(list, key = { it.id }) { l ->
                Row(Modifier.fillMaxWidth().clickable { edit = l }.padding(vertical = 6.dp)) {
                    Text(Schedule.fmtT(l.scheduledAt), fontWeight = FontWeight.Bold, modifier = Modifier.width(56.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.medName + if (l.dose.isNotBlank()) " · ${Lang.dose(l.dose)}" else "")
                        val ok = l.status == DoseStatus.TAKEN
                        Text(
                            if (ok) tr("Luat la ", "Taken at ") + Schedule.fmtT(l.actedAt) + (l.site?.let { " · " + Lang.site(it) } ?: "") else l.status.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ChangeHistory(data: AppData) {
    if (data.changes.isEmpty()) {
        EmptyState(tr("Aici apar automat toate modificările de tratament: doze noi, ore schimbate, opriri, reluări.", "All treatment changes appear here automatically: new doses, changed times, stops, restarts."))
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(data.changes.sortedByDescending { it.at }, key = { it.id }) { c ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(Schedule.fmtDT(c.at), style = MaterialTheme.typography.labelMedium)
                    Text("${Lang.kind(c.kind)} · ${c.medName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (c.details.isNotBlank()) Text(Lang.stored(c.details), style = MaterialTheme.typography.bodyMedium)
                    if (c.reason.isNotBlank()) Text(tr("Motiv: ", "Reason: ") + c.reason, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun Adherence(data: AppData) {
    val now = System.currentTimeMillis()
    val meds = data.meds.filter { it.active }.sortedBy { it.name.lowercase() }
    if (meds.isEmpty()) {
        EmptyState(tr("Nu există tratamente active.", "There are no active treatments."))
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "info") {
            Text(
                tr(
                    "Aderența = dozele luate din cele programate. Dozele sărite sau neconfirmate o scad.",
                    "Adherence = doses taken out of doses scheduled. Skipped or unconfirmed doses lower it.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(meds, key = { it.id }) { m ->
            val w = remember(data) { Schedule.adherence(data, m, now - 7 * 86_400_000L, now) }
            val mo = remember(data) { Schedule.adherence(data, m, now - 30 * 86_400_000L, now) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(m.name, style = MaterialTheme.typography.titleMedium)
                    Text(tr("Ultimele 7 zile: ", "Last 7 days: ") + fmtAdh(w))
                    Text(tr("Ultimele 30 zile: ", "Last 30 days: ") + fmtAdh(mo))
                }
            }
        }
    }
}

private fun fmtAdh(a: Schedule.Adh): String =
    if (a.expected == 0) tr("nicio doză programată", "no doses scheduled")
    else tr(
        "{0}% · {1}/{2} luate, {3} sărite, {4} neconfirmate",
        "{0}% · {1}/{2} taken, {3} skipped, {4} not confirmed",
        a.pct, a.taken, a.expected, a.skipped, a.missed,
    )
