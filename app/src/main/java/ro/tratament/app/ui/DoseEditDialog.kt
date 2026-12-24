package ro.tratament.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ro.tratament.app.data.DoseLog
import ro.tratament.app.data.DoseStatus
import ro.tratament.app.data.INJECTION_SITES
import ro.tratament.app.data.Lang
import ro.tratament.app.data.Medication
import ro.tratament.app.data.Repo
import ro.tratament.app.data.Schedule
import ro.tratament.app.data.ScheduledDose
import ro.tratament.app.data.tr

/** Doza programată pentru o înregistrare din jurnal (și când medicamentul a fost șters). */
fun doseOf(meds: List<Medication>, l: DoseLog): ScheduledDose {
    val m = meds.find { it.id == l.medId }?.let { Schedule.effective(it, Schedule.dateOf(l.scheduledAt)) }
        ?: Medication(id = l.medId, name = l.medName, dose = l.dose)
    return ScheduledDose(m, l.scheduledAt)
}

/**
 * Marchează sau corectează o doză: Luat (cu ora reală și locul injecției) / Sărit / Ratat.
 * „Șterge marcajul” apare doar pentru dozele care țin de programul din aplicație; cele din istoricul
 * importat nu se pot șterge, altfel ar dispărea complet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoseEditDialog(
    d: ScheduledDose,
    log: DoseLog?,
    preset: DoseStatus?,
    repo: Repo,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val m = d.med
    val now = remember { System.currentTimeMillis() }
    // Nimic bifat dinainte pentru o doză neconfirmată: alegi tu Luat / Sărit / Ratat.
    var status by remember { mutableStateOf(preset ?: log?.status) }
    var takenAt by remember {
        mutableLongStateOf(log?.takeIf { it.status == DoseStatus.TAKEN }?.actedAt ?: if (d.at <= now) d.at else now)
    }
    val suggested = remember { if (m.trackSites) repo.suggestedSite(m.id) else null }
    var site by remember { mutableStateOf(log?.site ?: suggested) }
    val sites = remember { (listOfNotNull(log?.site) + INJECTION_SITES).distinct() }
    val lastUse = remember { if (m.trackSites) repo.lastSiteUse(m.id) else emptyMap() }
    val known = remember { repo.data.value.meds.any { it.id == m.id } }
    val canClear = log != null && known && d.at >= Schedule.scheduleFrom(m)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(m.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    tr("Programată: ", "Scheduled: ") + Schedule.dayTitle(Schedule.dateOf(d.at)) + tr(", ora ", ", at ") + Schedule.fmtT(d.at) +
                        (m.dose.takeIf { it.isNotBlank() }?.let { " · " + Lang.dose(it) } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                )
                DoseStatus.entries.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().clickable { status = s },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = status == s, onClick = { status = s })
                        Text(
                            when (s) {
                                DoseStatus.TAKEN -> tr("Luat", "Taken")
                                DoseStatus.SKIPPED -> tr("Sărit (am decis să nu o iau)", "Skipped (I chose not to take it)")
                                DoseStatus.MISSED -> tr("Ratat (am uitat)", "Missed (I forgot)")
                            }
                        )
                    }
                }
                if (status == DoseStatus.TAKEN) {
                    OutlinedButton(
                        onClick = {
                            pickTime(ctx, Schedule.fmtT(takenAt)) { hm ->
                                Schedule.parseTime(hm)?.let { takenAt = Schedule.toMillis(Schedule.dateOf(d.at), it) }
                            }
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    ) { Text(tr("Luat la ora: ", "Taken at: ") + Schedule.fmtT(takenAt)) }
                    if (m.trackSites) {
                        Text(
                            tr("Locul injecției", "Injection site"),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            sites.forEach { s ->
                                FilterChip(
                                    selected = site == s,
                                    onClick = { site = s },
                                    label = { Text(Lang.site(s) + if (s == suggested) tr(" (sugerat)", " (suggested)") else "") },
                                )
                            }
                        }
                        site?.let { s ->
                            Text(
                                lastUse[s]?.let { tr("„{0}” folosit ultima dată: ", "“{0}” last used: ", Lang.site(s)) + Schedule.fmtD(it) }
                                    ?: tr("„{0}” nefolosit încă", "“{0}” not used yet", Lang.site(s)),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = status != null, onClick = {
                val st = status ?: return@TextButton
                val taken = st == DoseStatus.TAKEN
                repo.logDose(
                    m.id, d.at, st,
                    site = if (taken && m.trackSites) site else null,
                    actedAt = if (taken) takenAt else System.currentTimeMillis(),
                )
                onDismiss()
            }) { Text(tr("Salvează", "Save")) }
        },
        dismissButton = {
            Row {
                if (canClear) {
                    TextButton(
                        onClick = { repo.clearDose(m.id, d.at); onDismiss() },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text(tr("Șterge marcajul", "Clear mark")) }
                }
                TextButton(onClick = onDismiss) { Text(tr("Renunță", "Cancel")) }
            }
        },
    )
}
