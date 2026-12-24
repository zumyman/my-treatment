package ro.tratament.app.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.max

/**
 * Import din CSV: exportul unei aplicații de evidență a medicamentelor
 * (coloane: actual_date, scheduled_date, type, name, value, unit, status, note)
 * sau orice tabel simplu cu dată/oră, medicament și, opțional, doză și stare (vezi `genericRows`).
 * Formatul se recunoaște singur. Adaugă la datele existente; un import repetat nu dublează nimic.
 */
object CsvImport {
    data class Summary(
        val medsAdded: Int,
        val medsMerged: Int,
        val active: List<String>,
        val doses: Int,
        val duplicates: Int,
        val notes: Int,
        val firstDate: String?,
        val lastDate: String?,
    )

    private class Row(
        val actual: Long?,
        val sched: Long,
        val type: String,
        val name: String,
        val value: Double,
        val unit: String,
        val status: String,
        val note: String,
        /** Doza ca text liber (CSV generic, ex. „500 mg”); null la exportul de aplicație. */
        val doseText: String? = null,
    )

    private class Parsed(val rows: List<Row>, val source: String)

    private val dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm[:ss]")

    private fun parseDT(s: String): Long? = s.trim().takeIf { it.isNotEmpty() }?.let {
        runCatching { LocalDateTime.parse(it, dtf).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
    }

    /** Verifică fișierul înainte de import; mesajele de eroare sunt în limba interfeței. */
    fun check(csv: String) {
        val p = parse(csv)
        require(p.rows.any { it.type == "drug" && it.name.isNotBlank() }) {
            tr("Nu am găsit medicamente în fișier.", "No medications found in the file.")
        }
    }

    private fun parse(csv: String): Parsed {
        val text = csv.removePrefix("﻿")
        val table = parseCsv(text, delimiterOf(text))
        require(table.isNotEmpty()) { tr("Fișierul este gol.", "The file is empty.") }
        val h = table[0].map { it.trim().lowercase() }
        return if ("scheduled_date" in h && "type" in h && "name" in h && "status" in h) Parsed(appExportRows(table), "CSV")
        else Parsed(genericRows(table), "CSV")
    }

    private fun appExportRows(table: List<List<String>>): List<Row> {
        val h = table[0].map { it.trim().lowercase() }
        val cSched = h.indexOf("scheduled_date")
        val cAct = h.indexOf("actual_date")
        val cType = h.indexOf("type")
        val cName = h.indexOf("name")
        val cVal = h.indexOf("value")
        val cUnit = h.indexOf("unit")
        val cStatus = h.indexOf("status")
        val cNote = h.indexOf("note")
        fun cell(r: List<String>, i: Int) = if (i in r.indices) r[i].trim() else ""
        return table.drop(1).mapNotNull { r ->
            val actual = parseDT(cell(r, cAct))
            val sched = parseDT(cell(r, cSched)) ?: actual ?: return@mapNotNull null
            Row(
                actual, sched, cell(r, cType).lowercase(), cell(r, cName),
                cell(r, cVal).replace(',', '.').toDoubleOrNull() ?: 1.0,
                cell(r, cUnit).lowercase(), cell(r, cStatus).lowercase(), cell(r, cNote),
            )
        }
    }

    // ---------- CSV generic ----------

    private val COL_DATETIME = setOf("date time", "datetime", "data si ora", "data și ora", "data ora", "timestamp", "datum uhrzeit", "date et heure", "fecha y hora", "data e ora", "date/time")
    private val COL_DATE = setOf("date", "data", "datum", "fecha", "zi", "day", "dată")
    private val COL_TIME = setOf("time", "ora", "ora programată", "ora programata", "scheduled time", "oră", "hour", "uhrzeit", "zeit", "heure", "hora", "orario")
    private val COL_NAME = setOf("medication", "medicine", "drug", "name", "medicament", "medicamentul", "nume", "denumire", "medikament", "arzneimittel", "médicament", "medicamento", "farmaco", "medicinale")
    private val COL_DOSE = setOf("dose", "doză", "doza", "dosage", "amount", "cantitate", "quantity", "dosis", "dosierung", "menge", "quantité", "cantidad", "dose_amount")
    private val COL_UNIT = setOf("unit", "unitate", "einheit", "unité", "unidad", "unità")
    private val COL_STATUS = setOf("status", "stare", "taken", "luat", "state", "result", "zustand", "état", "estado", "stato")
    private val COL_NOTE = setOf("note", "notes", "notă", "nota", "observații", "observatii", "comment", "comentariu", "notiz", "bemerkung", "remarque", "comentario")

    private val dateFormats = listOf("yyyy-MM-dd", "dd.MM.yyyy", "dd/MM/yyyy", "d.M.yyyy", "d/M/yyyy", "yyyy/MM/dd", "dd-MM-yyyy", "MM/dd/yyyy")
        .map { DateTimeFormatter.ofPattern(it) }
    private val timeFormats = listOf("HH:mm[:ss]", "H:mm[:ss]").map { DateTimeFormatter.ofPattern(it) }

    private fun parseDate(s: String): LocalDate? = dateFormats.firstNotNullOfOrNull { f -> runCatching { LocalDate.parse(s.trim(), f) }.getOrNull() }
    private fun parseTime(s: String): LocalTime? = timeFormats.firstNotNullOfOrNull { f -> runCatching { LocalTime.parse(s.trim(), f) }.getOrNull() }

    /** „2026-01-31 08:00”, „31.01.2026 08:00”, „2026-01-31T08:00” etc. */
    private fun parseDateTime(s: String): Long? {
        val t = s.trim().replace('T', ' ')
        if (t.isEmpty()) return null
        val sp = t.indexOf(' ')
        val date = parseDate(if (sp > 0) t.substring(0, sp) else t) ?: return null
        val time = if (sp > 0) parseTime(t.substring(sp + 1).trim()) ?: return null else LocalTime.of(8, 0)
        return LocalDateTime.of(date, time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** Stare: luat / sărit / ratat, în mai multe limbi; gol = luat. */
    private fun statusOf(s: String): String {
        val v = s.trim().lowercase()
        return when {
            v.isEmpty() || v in setOf("1", "da", "yes", "y", "ja", "oui", "sí", "si", "true", "x", "✓", "ok") -> "confirmed"
            listOf("luat", "taken", "genommen", "pris", "tomad", "pres", "confirm", "done").any { v.startsWith(it) } -> "confirmed"
            listOf("ratat", "missed", "uitat", "vergessen", "oubli", "olvid", "dimentic").any { v.startsWith(it) } -> "skipped"
            listOf("sărit", "sarit", "skip", "nu", "no", "0", "false", "nein", "non", "übersprungen", "saut", "omit", "salta", "reject").any { v.startsWith(it) } -> "rejected"
            else -> "confirmed"
        }
    }

    /** Unitatea dintr-o doză scrisă liber („2 pastile”, „1 tablet”) în forma folosită la import. */
    private fun unitWord(w: String): String? {
        val v = w.trim().lowercase()
        return when {
            listOf("pastil", "tablet", "comprim", "tabl", "pill", "cp").any { v.startsWith(it) } -> "pill"
            listOf("capsul", "kapsel", "caps").any { v.startsWith(it) } -> "capsule"
            listOf("picătur", "picatur", "drop", "tropfen", "goutte", "gota", "gocc").any { v.startsWith(it) } -> "drop"
            listOf("injec", "spritze", "siringa", "jeringa", "fiol", "pen").any { v.startsWith(it) } -> "injection"
            listOf("puf", "puff", "hub", "bouff", "inhal").any { v.startsWith(it) } -> "puff"
            listOf("aplic", "applic", "anwend", "aplica").any { v.startsWith(it) } -> "application"
            listOf("plastur", "patch", "pflaster", "parche", "cerott").any { v.startsWith(it) } -> "patch"
            v == "ml" -> "ml"
            else -> null
        }
    }

    /**
     * Tabel simplu: o coloană cu data (și ora) sau două coloane separate, o coloană cu numele medicamentului
     * și, opțional, doză, unitate, stare și notă. Denumirile coloanelor pot fi în română, engleză, germană,
     * franceză, spaniolă sau italiană.
     */
    private fun genericRows(table: List<List<String>>): List<Row> {
        val h = table[0].map { it.trim().lowercase().replace('_', ' ') }
        fun col(names: Set<String>) = h.indexOfFirst { it in names }
        val cDT = col(COL_DATETIME)
        val cDate = col(COL_DATE)
        val cTime = col(COL_TIME)
        val cName = col(COL_NAME)
        val cDose = col(COL_DOSE)
        val cUnit = col(COL_UNIT)
        val cStatus = col(COL_STATUS)
        val cNote = col(COL_NOTE)
        require(cName >= 0 && (cDT >= 0 || cDate >= 0)) {
            tr(
                "Nu recunosc coloanele. Fișierul trebuie să aibă pe primul rând cel puțin „Data” (sau „Data și ora”) și „Medicament”.",
                "Columns not recognized. The first row must have at least “Date” (or “Date time”) and “Medication”.",
            )
        }
        fun cell(r: List<String>, i: Int) = if (i in r.indices) r[i].trim() else ""
        return table.drop(1).mapNotNull { r ->
            val name = cell(r, cName).takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val at = if (cDT >= 0) parseDateTime(cell(r, cDT)) else {
                val raw = cell(r, cDate)
                val date = parseDate(raw)
                if (date != null) {
                    val time = parseTime(cell(r, cTime)) ?: LocalTime.of(8, 0)
                    LocalDateTime.of(date, time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                } else parseDateTime(raw)
            } ?: return@mapNotNull null
            val doseRaw = cell(r, cDose)
            val explicitUnit = cell(r, cUnit)
            val num = Regex("^\\s*(\\d+(?:[.,]\\d+)?)\\s*(.*)$").find(doseRaw)
            val n = num?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
            val rest = num?.groupValues?.get(2)?.trim().orEmpty()
            val unit = unitWord(explicitUnit.ifBlank { rest }) ?: ""
            // Unitate de numărat (pastile, picături...) -> cantitate; altfel (ex. „500 mg”) doza rămâne text, cantitatea 1.
            val countable = unit.isNotEmpty() && n != null
            Row(
                actual = at, sched = at, type = "drug", name = name,
                value = if (countable) n!! else 1.0,
                unit = unit,
                status = statusOf(cell(r, cStatus)), note = cell(r, cNote),
                doseText = if (countable || doseRaw.isBlank()) null else listOf(doseRaw, explicitUnit).filter { it.isNotBlank() }.joinToString(" "),
            )
        }
    }

    /** Cel mai probabil separator: virgulă, punct și virgulă sau tab (după primul rând). */
    private fun delimiterOf(text: String): Char {
        val first = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return ','
        return listOf(',', ';', '\t').maxBy { c -> first.count { it == c } }
    }

    fun importInto(d: AppData, csv: String, now: Long = System.currentTimeMillis()): Pair<AppData, Summary> {
        val parsed = parse(csv)
        val rows = parsed.rows
        val source = parsed.source
        val drugs = rows.filter { it.type == "drug" && it.name.isNotBlank() }
        require(drugs.isNotEmpty()) { tr("Nu am găsit medicamente în fișier.", "No medications found in the file.") }

        // Locuri de injectare înregistrate separat, la aceeași oră cu doza.
        val sites = rows.filter { it.type == "injection" && it.name.isNotBlank() }.associate { it.sched to prettySite(it.name) }

        // Grupare după nume, cu unirea denumirilor scrise ușor diferit (ex. Ibuprofen / Ibuprofn).
        val byKey = drugs.groupBy { key(it.name) }
        val canon = mutableListOf<String>()
        val mapTo = HashMap<String, String>()
        for (k in byKey.keys.sortedByDescending { byKey.getValue(it).size }) {
            val c = canon.firstOrNull { similar(k, it) }
            if (c == null) { canon += k; mapTo[k] = k } else mapTo[k] = c
        }
        val groups = drugs.groupBy { mapTo.getValue(key(it.name)) }

        val today = Schedule.dateOf(now)
        val meds = d.meds.toMutableList()
        val newDoses = mutableListOf<DoseLog>()
        val newChanges = mutableListOf<TreatmentChange>()
        val changeKeys = d.changes.map { changeKey(it) }.toHashSet()
        fun addChange(c: TreatmentChange) {
            if (changeKeys.add(changeKey(c))) newChanges += c
        }
        var added = 0
        var merged = 0
        var dup = 0
        var notes = 0
        val active = mutableListOf<String>()

        for ((k, list) in groups) {
            val sorted = list.sortedBy { it.sched }
            val name = list.groupingBy { it.name }.eachCount().maxBy { it.value }.key
            val unit = list.groupingBy { it.unit }.eachCount().maxBy { it.value }.key
            val type = typeOf(unit)
            val units = list.groupingBy { it.value }.eachCount().maxBy { it.value }.key
            val amount = list.mapNotNull { it.doseText }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                ?: unitText(units, unit)

            val firstOfDay = LinkedHashMap<LocalDate, Long>()
            sorted.forEach { firstOfDay.putIfAbsent(Schedule.dateOf(it.sched), it.sched) }
            val dates = firstOfDay.keys.toList()
            val gaps = dates.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }
            val recent = gaps.takeLast(6)
            val median = recent.sorted().let { if (it.isEmpty()) 1 else it[it.size / 2] }
            val isInterval = median > 1
            val interval = if (!isInterval) 1 else {
                val persisted = (gaps.size - 1 downTo 1).firstOrNull { gaps[it] == gaps[it - 1] }
                persisted?.let { gaps[it] } ?: recent.last()
            }
            val lastDate = dates.last()
            val lastSched = sorted.last().sched
            val times = if (isInterval) listOf(Schedule.fmtT(lastSched))
            else sorted.filter { !Schedule.dateOf(it.sched).isBefore(lastDate.minusDays(13)) }
                .map { Schedule.fmtT(it.sched) }.distinct().sorted()
            val graceDays = max(3, ceil(interval * 1.5).toInt()).toLong()
            val isActive = !lastDate.isBefore(today.minusDays(graceDays))

            val existingIdx = meds.indexOfFirst { similar(key(it.name), k) }
            val medId: String
            val medName: String
            if (existingIdx >= 0) {
                val ex = meds[existingIdx]
                medId = ex.id
                medName = ex.name
                meds[existingIdx] = ex.copy(historyUntil = maxOf(ex.historyUntil ?: 0L, lastSched))
                merged++
            } else {
                medId = newId()
                medName = name
                val freq = if (isInterval) Frequency.INTERVAL else Frequency.DAILY
                val m = Medication(
                    id = medId, name = name, type = type, dose = amount, unitsPerDose = units,
                    times = times, frequency = freq, intervalDays = max(interval, 2),
                    startDate = dates.first().toString(), active = isActive,
                    trackSites = type == MedType.INJECTION, createdAt = now, historyUntil = lastSched,
                    versions = if (isInterval) listOf(
                        ScheduleVersion(
                            from = lastDate.toString(), dose = amount, unitsPerDose = units, times = times,
                            frequency = Frequency.INTERVAL, weekdays = (1..7).toList(), intervalDays = interval,
                            instructions = "",
                        )
                    ) else emptyList(),
                )
                meds += m
                added++
                if (isActive) active += "$name — ${Schedule.describe(Schedule.effective(m, today))}"
                addChange(
                    TreatmentChange(
                        medId = medId, medName = name, at = sorted.first().sched, kind = "Început tratament",
                        details = "Importat din $source\nDoză: $amount",
                    )
                )
                if (!isActive) {
                    addChange(
                        TreatmentChange(
                            medId = medId, medName = name, at = lastSched + 60_000, kind = "Oprire tratament",
                            details = "Ultima doză înregistrată în $source: ${Schedule.fmtDT(lastSched)}",
                        )
                    )
                }
            }

            // Schimbări de interval (ex. 14 → 18 → 16 zile), doar dacă noul interval se repetă.
            if (isInterval && gaps.size >= 2) {
                var cur = gaps[0]
                for (i in 1 until gaps.size) {
                    val g = gaps[i]
                    if (g > 60) continue // pauză în tratament
                    if (g != cur && i + 1 < gaps.size && gaps[i + 1] == g) {
                        addChange(
                            TreatmentChange(
                                medId = medId, medName = medName, at = firstOfDay.getValue(dates[i]),
                                kind = "Modificare tratament",
                                details = "Interval: la fiecare $cur zile → la fiecare $g zile\n(dedus din istoricul $source)",
                            )
                        )
                        cur = g
                    }
                }
            }

            val existing = d.doses.filter { it.medId == medId }.map { it.scheduledAt }.toHashSet()
            for (r in sorted) {
                val st = when {
                    r.status.startsWith("confirm") -> DoseStatus.TAKEN
                    r.status.startsWith("reject") -> DoseStatus.SKIPPED
                    r.status.contains("skip") -> DoseStatus.MISSED
                    else -> null
                } ?: continue
                if (!existing.add(r.sched)) { dup++; continue }
                newDoses += DoseLog(
                    medId = medId, medName = medName, dose = r.doseText ?: unitText(r.value, r.unit), scheduledAt = r.sched,
                    status = st, actedAt = r.actual ?: r.sched,
                    site = if (type == MedType.INJECTION) sites[r.sched] else null,
                )
                if (r.note.isNotBlank()) {
                    val before = newChanges.size
                    addChange(TreatmentChange(medId = medId, medName = medName, at = r.sched, kind = "Notă ($source)", details = r.note))
                    if (newChanges.size > before) notes++
                }
            }
        }

        val all = drugs.map { it.sched }
        val summary = Summary(
            medsAdded = added, medsMerged = merged, active = active.sorted(), doses = newDoses.size,
            duplicates = dup, notes = notes,
            firstDate = all.minOrNull()?.let { Schedule.fmtD(it) }, lastDate = all.maxOrNull()?.let { Schedule.fmtD(it) },
        )
        return d.copy(meds = meds, doses = newDoses + d.doses, changes = newChanges + d.changes) to summary
    }

    // ---------- ajutătoare ----------

    /** Cheia de duplicat nu ține cont de numele sursei, care diferă la importurile mai vechi. */
    private fun changeKey(c: TreatmentChange): String {
        val kind = c.kind.substringBefore(" (")
        val details = c.details.replace(Regex("dedus din istoricul [^)]+"), "dedus din istoric")
        return "${c.medId}|${c.at}|$kind|$details"
    }

    /** "Medicament 40 mg / 0,8 ml Injektionslösung" → "medicament" */
    fun key(name: String): String {
        val words = name.lowercase().split(Regex("[\\s/]+")).filter { it.isNotBlank() }
        val k = words.takeWhile { w -> w.none(Char::isDigit) }
            .map { w -> w.filter(Char::isLetter) }.filter { it.isNotEmpty() }.joinToString(" ")
        return k.ifEmpty { name.lowercase().trim() }
    }

    /** Aceeași denumire sau o greșeală de tastare (doar pentru nume dintr-un singur cuvânt, de minim 6 litere). */
    fun similar(a: String, b: String): Boolean {
        if (a == b) return true
        if (' ' in a || ' ' in b || minOf(a.length, b.length) < 6) return false
        return lev(a, b) <= 2
    }

    private fun lev(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }

    private fun typeOf(unit: String): MedType = when {
        unit.startsWith("pill") || unit.startsWith("tablet") -> MedType.PILL
        unit.startsWith("capsule") -> MedType.CAPSULE
        unit.startsWith("drop") -> MedType.DROPS
        unit.startsWith("injection") || unit.startsWith("syringe") || unit.startsWith("pen") -> MedType.INJECTION
        unit.startsWith("application") -> MedType.CREAM
        unit.startsWith("puff") || unit.startsWith("inhal") -> MedType.INHALER
        unit.startsWith("patch") -> MedType.PATCH
        unit == "ml" || unit.startsWith("spoon") || unit.startsWith("teaspoon") -> MedType.SYRUP
        else -> MedType.OTHER
    }

    private fun unitText(v: Double, unit: String): String {
        val one = v == 1.0
        val w = when {
            unit.startsWith("pill") || unit.startsWith("tablet") -> if (one) "pastilă" else "pastile"
            unit.startsWith("capsule") -> if (one) "capsulă" else "capsule"
            unit.startsWith("drop") -> if (one) "picătură" else "picături"
            unit.startsWith("injection") -> if (one) "injecție" else "injecții"
            unit.startsWith("application") -> if (one) "aplicare" else "aplicări"
            unit.startsWith("puff") -> if (one) "puf" else "pufuri"
            unit.startsWith("unit") -> if (one) "unitate" else "unități"
            unit.isBlank() -> ""
            else -> unit
        }
        return "${num(v)} $w".trim()
    }

    /** "inj_abdomen_4" → "Abdomen (zona 4)" */
    private fun prettySite(raw: String): String {
        val parts = raw.lowercase().removePrefix("inj_").split('_', ' ').filter { it.isNotBlank() }
        val zone = parts.firstOrNull { p -> p.all(Char::isDigit) }
        val side = when {
            parts.any { it == "left" || it == "l" } -> " stânga"
            parts.any { it == "right" || it == "r" } -> " dreapta"
            else -> ""
        }
        val body = when {
            parts.any { it.startsWith("abdomen") || it.startsWith("belly") } -> "Abdomen"
            parts.any { it.startsWith("thigh") || it.startsWith("leg") } -> "Coapsă"
            parts.any { it.startsWith("arm") } -> "Braț"
            parts.any { it.startsWith("butt") || it.startsWith("glute") } -> "Fesă"
            else -> return raw
        }
        return body + side + (zone?.let { " (zona $it)" } ?: "")
    }

    fun parseCsv(text: String, sep: Char = ','): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val sb = StringBuilder()
        var q = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (q) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { sb.append('"'); i++ } else q = false
                } else sb.append(c)
            } else when (c) {
                '"' -> q = true
                sep -> { row.add(sb.toString()); sb.clear() }
                '\n' -> { row.add(sb.toString()); sb.clear(); rows.add(row); row = mutableListOf() }
                '\r' -> {}
                else -> sb.append(c)
            }
            i++
        }
        if (sb.isNotEmpty() || row.isNotEmpty()) { row.add(sb.toString()); rows.add(row) }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }
}
