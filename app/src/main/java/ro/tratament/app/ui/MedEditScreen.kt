package ro.tratament.app.ui

import ro.tratament.app.data.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ro.tratament.app.data.AppData
import ro.tratament.app.data.Frequency
import ro.tratament.app.data.MedType
import ro.tratament.app.data.Medication
import ro.tratament.app.data.Repo
import ro.tratament.app.data.Schedule
import ro.tratament.app.data.num
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MedEditScreen(medId: String?, data: AppData, repo: Repo, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val orig = remember(medId) { data.meds.find { it.id == medId } }
    val base = remember(medId) { orig ?: Medication(startDate = LocalDate.now().toString()) }
    // Doza și programul afișate = cele valabile azi.
    val eff = remember(medId) { orig?.let { Schedule.current(it) } ?: base }
    val todayIso = remember { LocalDate.now().toString() }

    var name by rememberSaveable { mutableStateOf(base.name) }
    var type by rememberSaveable { mutableStateOf(base.type) }
    var dose by rememberSaveable { mutableStateOf(eff.dose) }
    var units by rememberSaveable { mutableStateOf(num(eff.unitsPerDose)) }
    var times by remember { mutableStateOf(eff.times) }
    var freq by rememberSaveable { mutableStateOf(eff.frequency) }
    var weekdays by remember { mutableStateOf(eff.weekdays.toSet()) }
    var interval by rememberSaveable { mutableStateOf(eff.intervalDays.toString()) }
    var applyFrom by rememberSaveable { mutableStateOf(todayIso) }
    var start by rememberSaveable { mutableStateOf(base.startDate) }
    var end by rememberSaveable { mutableStateOf(base.endDate) }
    var stock by rememberSaveable { mutableStateOf(base.stock?.let { num(it) } ?: "") }
    var refillAt by rememberSaveable { mutableStateOf(base.refillAt?.let { num(it) } ?: "") }
    var instr by rememberSaveable { mutableStateOf(eff.instructions) }
    var sites by rememberSaveable { mutableStateOf(base.trackSites) }
    var reason by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun formMed(): Medication = base.copy(
        name = name.trim(), type = type, dose = dose.trim(),
        unitsPerDose = parseNum(units)?.takeIf { it >= 0 } ?: 1.0,
        times = times.distinct().sorted(), frequency = freq,
        weekdays = weekdays.sorted(), intervalDays = interval.toIntOrNull()?.coerceAtLeast(1) ?: 1,
        startDate = start, endDate = end,
        stock = parseNum(stock), refillAt = parseNum(refillAt),
        instructions = instr.trim(), trackSites = sites,
    )

    fun build(): Medication? {
        if (name.isBlank()) { error = tr("Completează numele medicamentului.", "Enter the medication name."); return null }
        if (times.isEmpty()) { error = tr("Adaugă cel puțin o oră.", "Add at least one time."); return null }
        if (freq == Frequency.WEEKDAYS && weekdays.isEmpty()) { error = tr("Alege cel puțin o zi.", "Choose at least one day."); return null }
        return formMed()
    }

    fun save() {
        build()?.let {
            repo.saveMedication(it, applyFrom, reason.trim())
            onClose()
        }
    }

    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (orig == null) tr("Medicament nou", "New medication") else tr("Editează tratamentul", "Edit treatment")) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Înapoi", "Back")) }
                },
                actions = { TextButton(onClick = { save() }) { Text(tr("Salvează", "Save")) } },
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                name, { name = it }, label = { Text(tr("Nume medicament", "Medication name")) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )

            Text(tr("Tip", "Type"), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MedType.entries.forEach { t ->
                    FilterChip(
                        selected = type == t,
                        onClick = {
                            type = t
                            if (orig == null) sites = t == MedType.INJECTION
                        },
                        label = { Text(t.label) },
                    )
                }
            }

            OutlinedTextField(
                dose, { dose = it }, label = { Text(tr("Doză", "Dose")) },
                placeholder = { Text(tr("ex: 500 mg, 1 comprimat, 40 UI", "e.g. 500 mg, 1 tablet, 40 IU")) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )

            Text(tr("Ore de administrare", "Times"), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                times.sorted().forEach { t ->
                    InputChip(
                        selected = false,
                        onClick = { pickTime(ctx, t) { nt -> times = (times - t + nt).distinct() } },
                        label = { Text(t) },
                        trailingIcon = {
                            Icon(
                                Icons.Default.Close, contentDescription = tr("Șterge ora", "Remove time"),
                                modifier = Modifier.size(18.dp).clickable { times = times - t },
                            )
                        },
                    )
                }
                AssistChip(
                    onClick = { pickTime(ctx, "08:00") { nt -> times = (times + nt).distinct() } },
                    label = { Text(tr("Adaugă oră", "Add time")) },
                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }

            Text(tr("Frecvență", "Frequency"), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Frequency.entries.forEach { f ->
                    FilterChip(selected = freq == f, onClick = { freq = f }, label = { Text(f.label) })
                }
            }
            when (freq) {
                Frequency.WEEKDAYS -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..7).forEach { d ->
                        FilterChip(
                            selected = d in weekdays,
                            onClick = { weekdays = if (d in weekdays) weekdays - d else weekdays + d },
                            label = { Text(Schedule.DAY_SHORT[d - 1]) },
                        )
                    }
                }
                Frequency.INTERVAL -> OutlinedTextField(
                    interval, { interval = it.filter(Char::isDigit) },
                    label = { Text(tr("La fiecare câte zile?", "Every how many days?")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Frequency.DAILY -> {}
            }

            OutlinedTextField(
                instr, { instr = it }, label = { Text(tr("Instrucțiuni (ex: după masă)", "Instructions (e.g. after meals)")) },
                modifier = Modifier.fillMaxWidth(),
            )

            val preview = remember(data, name, type, dose, units, times, freq, weekdays, interval, start, end, instr, applyFrom) {
                val f = formMed()
                val m = if (orig != null) repo.previewEdit(f, applyFrom) else f
                if (times.isEmpty()) emptyList() else Schedule.nextN(m, 3)
            }
            Text(
                if (preview.isEmpty()) tr("Următoarele doze: —", "Next doses: —")
                else tr("Următoarele doze: ", "Next doses: ") + preview.joinToString(", ") { "${Schedule.fmtD(it).substring(0, 5)} ${Schedule.fmtT(it)}" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            if (orig != null) {
                val live = data.meds.find { it.id == orig.id } ?: orig
                OutlinedButton(onClick = { pickDate(ctx, applyFrom) { applyFrom = it } }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        tr("Doza și programul de mai sus se aplică de la: ", "The dose and schedule above apply from: ") +
                            Schedule.fmtIso(applyFrom) + if (applyFrom == todayIso) tr(" (azi)", " (today)") else ""
                    )
                }
                Text(
                    tr(
                        "Alege o dată viitoare ca să programezi schimbarea în avans, sau una trecută dacă ai uitat s-o notezi. " +
                            "Zilele dinainte rămân cu programul vechi.",
                        "Choose a future date to schedule the change in advance, or a past one if you forgot to record it. " +
                            "Earlier days keep the old schedule.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                val planned = Schedule.planned(live)
                if (planned.isNotEmpty()) {
                    Text(tr("Modificări programate", "Scheduled changes"), style = MaterialTheme.typography.labelLarge)
                    planned.forEach { v ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                tr("Din ", "From ") + "${Schedule.fmtIso(v.from)}: ${Schedule.describeAt(live, v.from)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { repo.cancelVersion(orig.id, v.from) }) { Text(tr("Anulează", "Cancel")) }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickDate(ctx, start) { start = it } }, modifier = Modifier.weight(1f)) {
                    Text(tr("Început: ", "Start: ") + Schedule.fmtIso(start))
                }
                OutlinedButton(onClick = { pickDate(ctx, end ?: start) { end = it } }, modifier = Modifier.weight(1f)) {
                    Text(end?.let { tr("Sfârșit: ", "End: ") + Schedule.fmtIso(it) } ?: tr("Fără sfârșit", "No end date"))
                }
            }
            if (end != null) TextButton(onClick = { end = null }) { Text(tr("Elimină data de sfârșit", "Remove end date")) }

            SectionTitle(tr("Stoc", "Stock"))
            OutlinedTextField(
                units, { units = it },
                label = { Text(tr("Se scade din stoc la fiecare doză", "Taken from stock with each dose") + " (${type.unit})") },
                singleLine = true, keyboardOptions = decimal, modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    stock, { stock = it }, label = { Text(tr("Stoc actual", "Current stock")) },
                    singleLine = true, keyboardOptions = decimal, modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    refillAt, { refillAt = it }, label = { Text(tr("Alertă sub", "Alert below")) },
                    singleLine = true, keyboardOptions = decimal, modifier = Modifier.weight(1f),
                )
            }
            Text(
                tr(
                    "Lasă stocul gol dacă nu vrei evidența lui. Fără prag de alertă, te anunț când mai ai pentru ~5 zile.",
                    "Leave stock empty if you don't want to track it. Without an alert level, I'll warn you when ~5 days are left.",
                ),
                style = MaterialTheme.typography.bodySmall,
            )

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Rotația locului de injectare", "Injection site rotation"))
                    Text(tr("La fiecare doză îți sugerez locul folosit cel mai demult", "At each dose I suggest the site used longest ago"), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = sites, onCheckedChange = { sites = it })
            }

            if (orig != null) {
                OutlinedTextField(
                    reason, { reason = it }, label = { Text(tr("Motivul modificării (opțional)", "Reason for the change (optional)")) },
                    placeholder = { Text(tr("ex: indicația medicului la control", "e.g. doctor's advice at check-up")) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text(tr("Salvează", "Save")) }
            if (orig != null) {
                OutlinedButton(
                    onClick = { repo.setActive(orig.id, !orig.active, reason.trim()); onClose() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (orig.active) tr("Oprește tratamentul", "Stop treatment") else tr("Reia tratamentul", "Resume treatment")) }
                TextButton(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(tr("Șterge medicamentul", "Delete medication")) }
            }
        }
    }

    if (confirmDelete && orig != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("Ștergi {0}?", "Delete {0}?", orig.name)) },
            text = {
                Text(
                    tr(
                        "Istoricul dozelor și al modificărilor rămâne păstrat. Dacă doar s-a întrerupt tratamentul, folosește „Oprește tratamentul”.",
                        "The dose and change history is kept. If the treatment was only paused, use “Stop treatment”.",
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { repo.deleteMed(orig.id, reason.trim()); confirmDelete = false; onClose() }) { Text(tr("Șterge", "Delete")) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Renunță", "Cancel")) } },
        )
    }
}
