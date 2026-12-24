package ro.tratament.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ro.tratament.app.alarm.AlarmScheduler
import ro.tratament.app.alarm.Notifications
import ro.tratament.app.sync.SyncWorker
import java.io.File
import java.time.LocalDate
import kotlin.math.max

/** Toate datele stau într-un fișier JSON în memoria privată a aplicației. */
class Repo private constructor(private val ctx: Context) {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private val dataFile = File(ctx.filesDir, "data.json")
    private val settingsFile = File(ctx.filesDir, "settings.json")

    private val _data = MutableStateFlow(loadData())
    val data: StateFlow<AppData> = _data
    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings

    private fun loadData(): AppData {
        if (!dataFile.exists()) return AppData()
        return try {
            json.decodeFromString<AppData>(dataFile.readText())
        } catch (e: Exception) {
            dataFile.copyTo(File(ctx.filesDir, "data-corupt-${System.currentTimeMillis()}.json"), overwrite = true)
            AppData()
        }
    }

    private fun loadSettings(): AppSettings = try {
        if (settingsFile.exists()) json.decodeFromString<AppSettings>(settingsFile.readText()) else AppSettings()
    } catch (e: Exception) {
        AppSettings()
    }

    private fun writeAtomic(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }

    @Synchronized
    private fun mutate(sync: Boolean = true, f: (AppData) -> AppData) {
        val old = _data.value
        // Textele salvate (istoricul modificărilor) rămân mereu în română; la afișare le traduce Lang.
        val n = Lang.inRo { f(old) }
        if (n === old) return
        val stamped = n.copy(updatedAt = System.currentTimeMillis())
        writeAtomic(dataFile, json.encodeToString(stamped))
        _data.value = stamped
        val removed = old.meds.map { it.id } - stamped.meds.map { it.id }.toSet()
        AlarmScheduler.rescheduleAll(ctx, stamped, removed)
        if (sync && _settings.value.url.isNotBlank()) SyncWorker.enqueueSoon(ctx)
    }

    @Synchronized
    fun updateSettings(f: (AppSettings) -> AppSettings) {
        val n = f(_settings.value)
        writeAtomic(settingsFile, json.encodeToString(n))
        _settings.value = n
    }

    fun setSyncStatus(ok: Boolean, msg: String) = updateSettings {
        it.copy(lastSyncAt = if (ok) System.currentTimeMillis() else it.lastSyncAt, lastSyncMsg = msg)
    }

    fun exportJson(): String = json.encodeToString(_data.value)

    fun importJson(text: String, syncAfter: Boolean) {
        val d = json.decodeFromString<AppData>(text)
        mutate(sync = syncAfter) { d }
    }

    /** Import din CSV (export de aplicație sau tabel simplu). Verificarea se face înainte, ca erorile să fie în limba interfeței. */
    fun importCsv(csv: String): CsvImport.Summary {
        CsvImport.check(csv)
        var summary: CsvImport.Summary? = null
        mutate { d ->
            val (nd, s) = CsvImport.importInto(d, csv)
            summary = s
            nd
        }
        return summary!!
    }

    // ---------- Medicamente ----------

    /**
     * Salvează medicamentul din formular. Pentru unul existent, doza/programul noi se aplică de la `from`
     * (azi, o dată viitoare = schimbare programată, sau una trecută dacă ai uitat s-o notezi);
     * zilele dinainte rămân cu programul vechi.
     */
    fun saveMedication(form: Medication, from: String, reason: String) = mutate { d ->
        val old = d.meds.find { it.id == form.id }
        if (old == null) {
            val ch = TreatmentChange(medId = form.id, medName = form.name, kind = "Început tratament", details = summary(form), reason = reason)
            return@mutate d.copy(meds = d.meds + form, changes = listOf(ch) + d.changes)
        }
        val today = LocalDate.now()
        val fromD = Schedule.parseDate(from) ?: today
        val prevEff = Schedule.effective(old, fromD)
        val (upd, asVersion) = applyEdit(d, old, form, fromD)
        val newSched = Schedule.versionOf(form, fromD.toString())

        val details = buildList {
            diff(prevEff, Schedule.effective(upd, fromD)).takeIf { it.isNotEmpty() }?.let { add(it) }
            if (old.startDate != upd.startDate) {
                add("Început: ${Schedule.fmtIso(old.startDate)} → ${Schedule.fmtIso(upd.startDate)}")
            }
            if (asVersion) {
                add("Se aplică de la: ${Schedule.fmtIso(newSched.from)}")
                upd.versions.find { it.from == newSched.from }?.anchor?.let {
                    add("Intervalul se numără de la ultima doză: ${Schedule.fmtIso(it)}")
                }
                Schedule.nextOccurrence(upd, System.currentTimeMillis())?.let { add("Următoarea doză: ${Schedule.fmtDT(it)}") }
            }
        }.joinToString("\n")
        val ch = details.takeIf { it.isNotEmpty() }?.let {
            TreatmentChange(
                medId = old.id, medName = upd.name,
                kind = if (asVersion && fromD.isAfter(today)) "Modificare programată" else "Modificare tratament",
                details = it, reason = reason,
            )
        }
        d.copy(meds = d.meds.map { if (it.id == old.id) upd else it }, changes = listOfNotNull(ch) + d.changes)
    }

    /** Cum ar arăta medicamentul după salvare (pentru previzualizarea următoarelor doze). */
    fun previewEdit(form: Medication, from: String): Medication {
        val d = _data.value
        val old = d.meds.find { it.id == form.id } ?: return form
        return applyEdit(d, old, form, Schedule.parseDate(from) ?: LocalDate.now()).first
    }

    private fun applyEdit(d: AppData, old: Medication, form: Medication, fromD: LocalDate) =
        MedEdit.apply(d, old, form, fromD)

    /** Logică pură (fără Android), testabilă separat. */
    internal object MedEdit {
    /** Întoarce medicamentul actualizat și dacă doza/programul au devenit o versiune nouă. */
    fun apply(d: AppData, old: Medication, form: Medication, fromD: LocalDate): Pair<Medication, Boolean> {
        val prevEff = Schedule.effective(old, fromD)
        var newSched = Schedule.versionOf(form, fromD.toString())
        val schedChanged = Schedule.versionOf(prevEff, fromD.toString()) != newSched

        var upd = old.copy(
            name = form.name, type = form.type, startDate = form.startDate, endDate = form.endDate,
            stock = form.stock, refillAt = form.refillAt, trackSites = form.trackSites,
        )
        val start = Schedule.parseDate(upd.startDate)
        // Dacă schimbarea începe odată cu tratamentul, corectăm direct programul inițial.
        val asVersion = schedChanged && start != null && fromD.isAfter(start)
        if (!schedChanged) return upd to false
        if (asVersion) {
            // „La fiecare N zile” se numără de la ultima doză luată (ex. ultima injecție), nu de la data modificării.
            if (form.frequency == Frequency.INTERVAL) {
                val lastTaken = d.doses
                    .filter { it.medId == old.id && it.status == DoseStatus.TAKEN }
                    .map { Schedule.dateOf(it.scheduledAt) }
                    .filter { !it.isAfter(fromD) }
                    .maxOrNull()
                if (lastTaken != null && lastTaken.isBefore(fromD)) newSched = newSched.copy(anchor = lastTaken.toString())
            }
            upd = upd.copy(versions = (upd.versions.filter { it.from != newSched.from } + newSched).sortedBy { it.from })
        } else {
            upd = upd.copy(
                dose = form.dose, unitsPerDose = form.unitsPerDose, times = form.times, frequency = form.frequency,
                weekdays = form.weekdays, intervalDays = form.intervalDays, instructions = form.instructions,
            )
        }
        return upd to asVersion
    }
    }

    fun cancelVersion(medId: String, from: String) = mutate { d ->
        val m = d.meds.find { it.id == medId } ?: return@mutate d
        val v = m.versions.find { it.from == from } ?: return@mutate d
        val ch = TreatmentChange(
            medId = medId, medName = m.name, kind = "Modificare programată anulată",
            details = "Din ${Schedule.fmtIso(from)}: ${Schedule.describeAt(m, from)}",
        )
        d.copy(
            meds = d.meds.map { if (it.id == medId) it.copy(versions = it.versions - v) else it },
            changes = listOf(ch) + d.changes,
        )
    }

    fun setActive(id: String, active: Boolean, reason: String) = mutate { d ->
        val m = d.meds.find { it.id == id } ?: return@mutate d
        val n = m.copy(active = active)
        val ch = TreatmentChange(
            medId = id, medName = m.name,
            kind = if (active) "Reluare tratament" else "Oprire tratament",
            details = if (active) summary(m) else "Ultimul program: ${Schedule.describe(Schedule.current(m))}",
            reason = reason,
        )
        d.copy(meds = d.meds.map { if (it.id == id) n else it }, changes = listOf(ch) + d.changes)
    }

    fun deleteMed(id: String, reason: String) = mutate { d ->
        val m = d.meds.find { it.id == id } ?: return@mutate d
        val ch = TreatmentChange(medId = id, medName = m.name, kind = "Șters din listă", details = summary(m), reason = reason)
        d.copy(meds = d.meds.filter { it.id != id }, changes = listOf(ch) + d.changes)
    }

    fun refill(id: String, amount: Double) = mutate { d ->
        val m = d.meds.find { it.id == id } ?: return@mutate d
        val total = (m.stock ?: 0.0) + amount
        val n = m.copy(stock = total)
        val ch = TreatmentChange(
            medId = id, medName = m.name, kind = KIND_REFILL,
            details = "+${num(amount)} ${m.type.unit} (total ${num(total)})",
        )
        d.copy(meds = d.meds.map { if (it.id == id) n else it }, changes = listOf(ch) + d.changes)
    }

    // ---------- Doze ----------

    /**
     * Marchează (sau remarchează) doza programată la `at`.
     * `actedAt` = când a fost luată de fapt (implicit acum). Merge și pentru medicamente șterse din listă,
     * dacă doza există deja în jurnal (se schimbă doar starea, fără stoc).
     */
    fun logDose(medId: String, at: Long, status: DoseStatus, site: String?, actedAt: Long = System.currentTimeMillis()) {
        var lowMed: Medication? = null
        mutate { d ->
            val m = d.meds.find { it.id == medId }
            val prev = d.doses.find { it.medId == medId && it.scheduledAt == at }
            if (m == null && prev == null) return@mutate d
            val eff = m?.let { Schedule.effective(it, Schedule.dateOf(at)) }
            var nm = m
            if (m != null && eff != null) {
                var delta = 0.0
                if (prev?.status == DoseStatus.TAKEN) delta += eff.unitsPerDose
                if (status == DoseStatus.TAKEN) delta -= eff.unitsPerDose
                if (m.stock != null && delta != 0.0) nm = m.copy(stock = max(0.0, m.stock + delta))
                if (status == DoseStatus.TAKEN && nm != null && Schedule.isLow(nm)) lowMed = nm
            }
            val log = DoseLog(
                id = prev?.id ?: newId(), medId = medId,
                medName = m?.name ?: prev!!.medName,
                // Păstrăm doza din jurnal (ex. istoric importat); altfel doza valabilă în ziua respectivă.
                dose = prev?.dose?.takeIf { it.isNotBlank() } ?: eff?.dose ?: "",
                scheduledAt = at, status = status, actedAt = actedAt, site = site,
            )
            d.copy(
                meds = if (nm === m) d.meds else d.meds.map { if (it.id == medId) nm!! else it },
                doses = listOf(log) + d.doses.filter { it !== prev },
            )
        }
        Notifications.cancelDose(ctx, medId, at)
        lowMed?.let { Notifications.showLowStock(ctx, it) }
    }

    fun clearDose(medId: String, at: Long) = mutate { d ->
        val prev = d.doses.find { it.medId == medId && it.scheduledAt == at } ?: return@mutate d
        val meds = d.meds.map {
            if (it.id == medId && prev.status == DoseStatus.TAKEN && it.stock != null) {
                it.copy(stock = it.stock + Schedule.effective(it, Schedule.dateOf(at)).unitsPerDose)
            } else it
        }
        d.copy(meds = meds, doses = d.doses.filter { it !== prev })
    }

    fun lastSiteUse(medId: String): Map<String, Long> {
        val out = HashMap<String, Long>()
        for (l in _data.value.doses) {
            val site = l.site ?: continue
            if (l.medId != medId || l.status != DoseStatus.TAKEN) continue
            val cur = out[site]
            if (cur == null || l.scheduledAt > cur) out[site] = l.scheduledAt
        }
        return out
    }

    /** Locul folosit cel mai demult (sau niciodată). */
    fun suggestedSite(medId: String): String {
        val last = lastSiteUse(medId)
        return INJECTION_SITES.minBy { last[it] ?: 0L }
    }

    // ---------- Texte pentru istoric ----------

    private fun summary(m: Medication): String {
        val e = Schedule.current(m)
        return listOfNotNull(
            e.dose.takeIf { it.isNotBlank() }?.let { "Doză: $it" },
            "Program: ${Schedule.describe(e)}",
            "Început: ${Schedule.fmtIso(m.startDate)}",
            e.instructions.takeIf { it.isNotBlank() }?.let { "Instrucțiuni: $it" },
        ).joinToString("\n")
    }

    private fun diff(a: Medication, b: Medication): String {
        val out = mutableListOf<String>()
        fun c(label: String, x: String, y: String) {
            if (x != y) out += "$label: ${x.ifBlank { "—" }} → ${y.ifBlank { "—" }}"
        }
        c("Nume", a.name, b.name)
        c("Tip", a.type.label, b.type.label)
        c("Doză", a.dose, b.dose)
        c("Cantitate pe doză", num(a.unitsPerDose), num(b.unitsPerDose))
        c("Program", Schedule.describe(a), Schedule.describe(b))
        c("Instrucțiuni", a.instructions, b.instructions)
        return out.joinToString("\n")
    }

    companion object {
        @Volatile
        private var inst: Repo? = null

        fun get(ctx: Context): Repo =
            inst ?: synchronized(this) { inst ?: Repo(ctx.applicationContext).also { inst = it } }
    }
}
