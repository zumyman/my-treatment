package ro.tratament.app.ui

import ro.tratament.app.data.tr
import ro.tratament.app.data.Lang
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ro.tratament.app.alarm.AlarmScheduler
import ro.tratament.app.alarm.Notifications
import ro.tratament.app.data.AppSettings
import ro.tratament.app.data.MyTherapy
import ro.tratament.app.data.Repo
import ro.tratament.app.data.Schedule
import ro.tratament.app.report.Report
import ro.tratament.app.sync.WebDav
import java.io.File
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(settings: AppSettings, repo: Repo) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var patient by rememberSaveable { mutableStateOf(settings.patientName) }
    var url by rememberSaveable { mutableStateOf(settings.url) }
    var user by rememberSaveable { mutableStateOf(settings.user) }
    var pass by rememberSaveable { mutableStateOf(settings.password) }
    var trust by rememberSaveable { mutableStateOf(settings.trustAll) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var reportDays by rememberSaveable { mutableIntStateOf(30) }
    var confirmRestore by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val txt = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                }
                repo.importJson(txt, syncAfter = true)
                toast(ctx, tr("Datele au fost importate", "Data imported"))
            } catch (e: Exception) {
                toast(ctx, tr("Fișier invalid: ", "Invalid file: ") + e.message)
            }
        }
    }

    var importResult by remember { mutableStateOf<MyTherapy.Summary?>(null) }
    val myTherapyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        status = null
        scope.launch {
            try {
                importResult = withContext(Dispatchers.IO) {
                    val txt = ctx.contentResolver.openInputStream(uri)!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    repo.importMyTherapy(txt)
                }
            } catch (e: Exception) {
                status = tr("Import eșuat: ", "Import failed: ") + e.message
            }
            busy = false
        }
    }

    fun saveNas() =repo.updateSettings { it.copy(url = url.trim(), user = user.trim(), password = pass, trustAll = trust) }

    fun runBusy(block: suspend () -> String) {
        busy = true
        status = null
        scope.launch {
            status = try { block() } catch (e: Exception) { tr("Eroare: ", "Error: ") + WebDav.explain(e) }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        Header(tr("Setări", "Settings"))
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionTitle(if (Lang.current == Lang.EN) "Language" else tr("Limba", "Language") + " / Language")
            LanguageChoice(settings.language) { lang ->
                repo.updateSettings { it.copy(language = lang) }
                Lang.apply(lang)
                Notifications.createChannels(ctx)
            }

            if (Build.VERSION.SDK_INT >= 31) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Culori din wallpaper", "Colors from wallpaper"))
                        Text(
                            tr("Altfel, aplicația folosește culorile ei", "Otherwise the app uses its own colors"),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = settings.dynamicColor,
                        onCheckedChange = { on -> repo.updateSettings { it.copy(dynamicColor = on) } },
                    )
                }
            }

            SectionTitle(tr("Pacient", "Patient"))
            OutlinedTextField(
                patient,
                { patient = it; repo.updateSettings { s -> s.copy(patientName = it) } },
                label = { Text(tr("Nume (apare pe raportul pentru medic)", "Name (shown on the doctor report)")) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )

            SectionTitle(tr("Sincronizare (WebDAV)", "Sync (WebDAV)"))
            Text(
                tr(
                    "Opțional: o copie a datelor pe un server WebDAV al tău (NAS, Nextcloud etc.). " +
                        "Adresa trebuie să ducă la un folder în care ai drept de scriere.",
                    "Optional: a copy of your data on your own WebDAV server (NAS, Nextcloud, etc.). " +
                        "The address must point to a folder you can write to.",
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                url, { url = it }, label = { Text(tr("Adresă WebDAV", "WebDAV address")) },
                placeholder = { Text("https://server.example/webdav/folder") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            OutlinedTextField(user, { user = it }, label = { Text(tr("Utilizator", "User")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                pass, { pass = it }, label = { Text(tr("Parolă", "Password")) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Acceptă certificat HTTPS propriu (self-signed)", "Accept own HTTPS certificate (self-signed)"))
                    Text(tr("Doar pentru un server propriu, în rețeaua locală", "Only for your own server, on your local network"), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = trust, onCheckedChange = { trust = it })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy && url.isNotBlank(), onClick = {
                    saveNas()
                    runBusy { withContext(Dispatchers.IO) { WebDav.test(repo.settings.value) } }
                }) { Text(tr("Salvează și testează", "Save and test")) }
                Button(enabled = !busy && url.isNotBlank(), onClick = {
                    saveNas()
                    runBusy {
                        try {
                            withContext(Dispatchers.IO) { WebDav.uploadAll(repo.settings.value, repo.data.value, repo.exportJson()) }
                            repo.setSyncStatus(true, tr("Sincronizat", "Synced"))
                            tr("Sincronizare reușită ✓", "Sync successful ✓")
                        } catch (e: Exception) {
                            repo.setSyncStatus(false, tr("Eroare: ", "Error: ") + WebDav.explain(e))
                            throw e
                        }
                    }
                }) { Text(tr("Sincronizează acum", "Sync now")) }
                OutlinedButton(enabled = !busy && url.isNotBlank(), onClick = { saveNas(); confirmRestore = true }) {
                    Text(tr("Restaurează de pe server", "Restore from server"))
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Text(
                tr("Ultima sincronizare: ", "Last sync: ") + (settings.lastSyncAt?.let { Schedule.fmtDT(it) } ?: tr("niciodată", "never")) +
                    (settings.lastSyncMsg?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                tr(
                    "Datele rămân pe telefon (notificările merg și fără internet) și se trimit automat pe server, în folderul TratamentulMeu, " +
                        "după fiecare modificare și la câteva ore, când serverul e accesibil. Acolo găsești și istoricul în format CSV (Excel) și o copie zilnică.",
                    "Data stays on the phone (reminders work without internet) and is sent automatically to the server, in the TratamentulMeu folder, " +
                        "after every change and every few hours, when the server is reachable. There you also find the history as CSV (Excel) and a daily copy.",
                ),
                style = MaterialTheme.typography.bodySmall,
            )

            SectionTitle(tr("Raport pentru medic", "Report for the doctor"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 90, 180, 365).forEach { d ->
                    FilterChip(selected = reportDays == d, onClick = { reportDays = d }, label = { Text("$d " + tr("zile", "days")) })
                }
            }
            Button(enabled = !busy, onClick = {
                runBusy {
                    val s = repo.settings.value
                    val f = withContext(Dispatchers.IO) { Report.generate(ctx, repo.data.value, s.patientName, reportDays) }
                    val nasMsg = if (s.url.isNotBlank()) withContext(Dispatchers.IO) {
                        try { WebDav.uploadReport(s, f); tr(" Salvat și pe server.", " Also saved on the server.") } catch (e: Exception) {
                            tr(" (Nu s-a putut salva pe server: ", " (Could not save on the server: ") + WebDav.explain(e) + ")"
                        }
                    } else ""
                    Report.share(ctx, f, "application/pdf", tr("Trimite raportul", "Send the report"))
                    tr("Raport generat.", "Report generated.") + nasMsg
                }
            }) { Text(tr("Generează PDF și trimite", "Create PDF and send")) }
            Text(
                tr(
                    "Conține tratamentul actual, modificările din perioadă, aderența, locurile de injectare și jurnalul dozelor.",
                    "Contains the current treatment, changes in the period, adherence, injection sites and the dose log.",
                ),
                style = MaterialTheme.typography.bodySmall,
            )

            SectionTitle(tr("Import din CSV", "Import from CSV"))
            Text(
                tr(
                    "Merge cu exporturi din aplicații asemănătoare sau cu orice tabel CSV cu coloanele „Data” (și „Ora”), „Medicament” " +
                        "și, opțional, „Doză” și „Stare” (luat / sărit). Istoricul se adaugă la datele existente; " +
                        "un import repetat nu dublează nimic.",
                    "Works with exports from similar apps or any CSV table with the columns “Date” (and “Time”), “Medication” " +
                        "and, optionally, “Dose” and “Status” (taken / skipped). The history is added to existing data; " +
                        "importing again does not duplicate anything.",
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(enabled = !busy, onClick = {
                myTherapyLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream", "*/*"))
            }) { Text(tr("Importă CSV", "Import CSV")) }

            SectionTitle(tr("Backup local", "Local backup"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { exportBackup(ctx, repo) }) { Text(tr("Exportă (JSON)", "Export (JSON)")) }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                    Text(tr("Importă (JSON)", "Import (JSON)"))
                }
            }
            Text(
                tr(
                    "La export alege Google Drive (sau altă aplicație) din meniul de trimitere. " +
                        "Telefonul face în plus, automat, o copie de siguranță în contul Google, dacă e activată în setările Android.",
                    "When exporting, choose Google Drive (or another app) in the share menu. " +
                        "The phone also makes an automatic backup to your Google account, if enabled in Android settings.",
                ),
                style = MaterialTheme.typography.bodySmall,
            )

            SectionTitle(tr("Ca mementourile să sune la timp", "So reminders ring on time"))
            PermissionsSection()

            val version = remember {
                runCatching {
                    val p = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
                    "${p.versionName} (build ${if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()})"
                }.getOrDefault("?")
            }
            SectionTitle(tr("Despre", "About"))
            Text(Lang.appName, style = MaterialTheme.typography.titleMedium)
            Text(
                tr("Versiunea", "Version") + " $version",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                tr(
                    "Evidența tratamentelor: mementouri pentru doze, stoc, locul injecțiilor, istoric și raport PDF pentru medic.",
                    "Treatment tracking: dose reminders, stock, injection sites, history and a PDF report for your doctor.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                tr(
                    "Confidențialitate: datele rămân pe telefon. Aplicația nu are cont, reclame sau statistici și nu trimite nimic nicăieri, " +
                        "în afară de serverul WebDAV propriu, dacă îl configurezi, și de fișierele pe care alegi tu să le trimiți.",
                    "Privacy: your data stays on the phone. The app has no account, ads or analytics and sends nothing anywhere, " +
                        "except to your own WebDAV server, if you set one up, and the files you choose to share.",
                ),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                tr(
                    "Aplicația te ajută să ții evidența, dar nu oferă sfaturi medicale. Pentru orice schimbare de tratament, întreabă medicul.",
                    "The app helps you keep track, but does not give medical advice. Ask your doctor before changing any treatment.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
            )
        }
    }

    importResult?.let { r ->
        AlertDialog(
            onDismissRequest = { importResult = null },
            title = { Text(tr("Import reușit", "Import successful")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(tr("Perioadă: ", "Period: ") + "${r.firstDate ?: "—"} – ${r.lastDate ?: "—"}")
                    Text(tr("Medicamente noi: ", "New medications: ") + r.medsAdded + if (r.medsMerged > 0) tr(", completate: ", ", updated: ") + r.medsMerged else "")
                    Text(tr("Doze adăugate: ", "Doses added: ") + r.doses + if (r.duplicates > 0) " (${r.duplicates} " + tr("existau deja", "already existed") + ")" else "")
                    if (r.notes > 0) Text(tr("Note: ", "Notes: ") + r.notes)
                    if (r.active.isNotEmpty()) {
                        Text(tr("Tratamente active (verifică-le în Medicamente):", "Active treatments (check them in Medications):"), modifier = Modifier.padding(top = 8.dp))
                        r.active.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                    Text(
                        tr(
                            "Stocul și concentrația (ex. 40 mg) nu există în export – completează-le la fiecare medicament.",
                            "Stock and strength (e.g. 40 mg) are not in the export – fill them in for each medication.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { importResult = null }) { Text("OK") } },
        )
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text(tr("Restaurezi de pe server?", "Restore from the server?")) },
            text = { Text(tr("Datele de pe acest telefon vor fi înlocuite cu cele salvate pe server (TratamentulMeu/data.json).", "The data on this phone will be replaced with the data saved on the server (TratamentulMeu/data.json).")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = false
                    runBusy {
                        val txt = withContext(Dispatchers.IO) { WebDav.download(repo.settings.value) }
                        if (txt == null) tr("Nu există încă date salvate pe server.", "There is no data saved on the server yet.")
                        else { repo.importJson(txt, syncAfter = false); tr("Datele au fost restaurate de pe server ✓", "Data restored from the server ✓") }
                    }
                }) { Text(tr("Restaurează", "Restore")) }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text(tr("Renunță", "Cancel")) } },
        )
    }
}

private fun exportBackup(ctx: Context, repo: Repo) {
    val dir = File(ctx.cacheDir, "export").apply { mkdirs() }
    val f = File(dir, "tratament-backup-${LocalDate.now()}.json")
    f.writeText(repo.exportJson())
    Report.share(ctx, f, "application/json", tr("Salvează backup-ul", "Save the backup"))
}

@Composable
private fun PermissionsSection() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val notifOk = remember(tick) { NotificationManagerCompat.from(ctx).areNotificationsEnabled() }
    val exactOk = remember(tick) { AlarmScheduler.canExact(ctx) }
    val batteryOk = remember(tick) {
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    }

    PermRow(tr("Notificări permise", "Notifications allowed"), notifOk) {
        ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
    }
    if (Build.VERSION.SDK_INT >= 31) {
        PermRow(tr("Alarme exacte (la minut)", "Exact alarms (to the minute)"), exactOk) {
            ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
        }
    }
    PermRow(tr("Fără restricții de baterie", "No battery restrictions"), batteryOk) {
        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
    }
    OutlinedButton(onClick = {
        if (!Notifications.showTest(ctx)) toast(ctx, tr("Notificările nu sunt permise", "Notifications are not allowed"))
    }) { Text(tr("Trimite o notificare de test", "Send a test notification")) }
}

@Composable
private fun PermRow(label: String, ok: Boolean, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            (if (ok) "✓ " else "✗ ") + label,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        if (!ok) TextButton(onClick = onFix) { Text(tr("Activează", "Enable")) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageChoice(current: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (listOf(Lang.AUTO to tr("Automat (limba telefonului)", "Automatic (phone language)")) + Lang.SUPPORTED).forEach { (code, label) ->
            FilterChip(selected = current == code, onClick = { onPick(code) }, label = { Text(label) })
        }
    }
}
