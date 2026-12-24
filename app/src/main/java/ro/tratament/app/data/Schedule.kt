package ro.tratament.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

data class ScheduledDose(val med: Medication, val at: Long)

fun num(d: Double): String =
    if (d % 1.0 == 0.0) d.toLong().toString()
    else String.format(Locale.US, "%.2f", d).trimEnd('0').trimEnd('.')

object Schedule {
    val RO: Locale = Locale("ro", "RO")
    private val DAY_SHORT_RO = listOf("L", "Ma", "Mi", "J", "V", "S", "D")
    /** Zilele săptămânii, scurt (luni = prima), în limba interfeței. */
    val DAY_SHORT: List<String>
        get() = if (Lang.current == Lang.RO) DAY_SHORT_RO
        else java.time.DayOfWeek.values().map { it.getDisplayName(java.time.format.TextStyle.SHORT, Lang.locale).removeSuffix(".") }
    val fmtDate: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", RO)
    val fmtTime: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", RO)
    val fmtDateTime: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", RO)


    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun parseDate(s: String?): LocalDate? =
        s?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun parseTime(s: String): LocalTime? = runCatching { LocalTime.parse(s) }.getOrNull()

    fun toMillis(d: LocalDate, t: LocalTime): Long = d.atTime(t).atZone(zone).toInstant().toEpochMilli()
    fun dateOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    fun fmtD(ms: Long): String = fmtDate.format(Instant.ofEpochMilli(ms).atZone(zone))
    fun fmtT(ms: Long): String = fmtTime.format(Instant.ofEpochMilli(ms).atZone(zone))
    fun fmtDT(ms: Long): String = fmtDateTime.format(Instant.ofEpochMilli(ms).atZone(zone))
    fun fmtIso(s: String?): String = parseDate(s)?.let { fmtDate.format(it) } ?: "—"

    fun dayTitle(d: LocalDate): String {
        val today = LocalDate.now()
        val prefix = when (d) {
            today -> tr("Azi · ", "Today · ")
            today.plusDays(1) -> tr("Mâine · ", "Tomorrow · ")
            today.minusDays(1) -> tr("Ieri · ", "Yesterday · ")
            else -> ""
        }
        val f = DateTimeFormatter.ofPattern("EEEE, d MMMM", Lang.locale)
        return prefix + f.format(d).replaceFirstChar { it.uppercase() }
    }

    fun isDueOn(m: Medication, date: LocalDate): Boolean {
        val start = parseDate(m.startDate)
        if (start != null && date.isBefore(start)) return false
        val end = parseDate(m.endDate)
        if (end != null && date.isAfter(end)) return false
        return when (m.frequency) {
            Frequency.DAILY -> true
            Frequency.WEEKDAYS -> date.dayOfWeek.value in m.weekdays
            Frequency.INTERVAL -> {
                val s = start ?: dateOf(m.createdAt)
                ChronoUnit.DAYS.between(s, date) % m.intervalDays.coerceAtLeast(1) == 0L
            }
        }
    }

    fun sortedTimes(m: Medication): List<LocalTime> = m.times.mapNotNull { parseTime(it) }.distinct().sorted()

    // ---------- Versiuni de program ----------

    /** Versiunea valabilă la data dată (null = programul inițial). Datele ISO se compară corect ca text. */
    fun versionAt(m: Medication, date: LocalDate): ScheduleVersion? {
        val key = date.toString()
        return m.versions.filter { it.from <= key }.maxByOrNull { it.from }
    }

    /**
     * Medicamentul cu doza/programul valabile la data dată.
     * Apelează-l doar pe medicamentul salvat, nu pe o copie deja „efectivă”.
     */
    fun effective(m: Medication, date: LocalDate): Medication {
        val v = versionAt(m, date) ?: return m
        return m.copy(
            dose = v.dose, unitsPerDose = v.unitsPerDose, times = v.times, frequency = v.frequency,
            weekdays = v.weekdays, intervalDays = v.intervalDays, instructions = v.instructions,
            // Zilele dinainte de `from` folosesc altă versiune, deci ancora poate fi mai devreme fără efect asupra lor.
            startDate = v.anchor ?: v.from,
        )
    }

    /** De când se calculează dozele din program (înainte = doar jurnal / istoric importat). */
    fun scheduleFrom(m: Medication): Long =
        m.historyUntil?.let { it + 1 } ?: toMillis(dateOf(m.createdAt), LocalTime.MIDNIGHT)

    fun nextN(m: Medication, n: Int, after: Long = System.currentTimeMillis()): List<Long> {
        val out = mutableListOf<Long>()
        var t = after
        while (out.size < n) {
            val x = nextOccurrence(m, t) ?: break
            out += x
            t = x
        }
        return out
    }

    fun current(m: Medication): Medication = effective(m, LocalDate.now())

    /** Schimbările care încep după azi. */
    fun planned(m: Medication): List<ScheduleVersion> {
        val k = LocalDate.now().toString()
        return m.versions.filter { it.from > k }.sortedBy { it.from }
    }

    fun versionOf(m: Medication, from: String) = ScheduleVersion(
        from = from, dose = m.dose, unitsPerDose = m.unitsPerDose, times = m.times.distinct().sorted(),
        frequency = m.frequency, weekdays = m.weekdays.sorted(), intervalDays = m.intervalDays,
        instructions = m.instructions,
    )

    /** Text scurt pentru o schimbare programată: "1000 mg · Zilnic la 08:00, 20:00" */
    fun describeAt(m: Medication, iso: String): String {
        val e = parseDate(iso)?.let { effective(m, it) } ?: m
        return listOf(e.dose, describe(e)).filter { it.isNotBlank() }.joinToString(" · ")
    }

    fun dosesOn(meds: List<Medication>, date: LocalDate): List<ScheduledDose> =
        meds.filter { it.active }
            .map { effective(it, date) }
            .filter { isDueOn(it, date) }
            .flatMap { m -> sortedTimes(m).map { ScheduledDose(m, toMillis(date, it)) } }
            .sortedWith(compareBy({ it.at }, { it.med.name.lowercase() }))

    fun nextOccurrence(m: Medication, after: Long): Long? {
        if (!m.active) return null
        if (m.times.isEmpty() && m.versions.all { it.times.isEmpty() }) return null
        var d = dateOf(after)
        repeat(400) {
            val e = effective(m, d)
            if (isDueOn(e, d)) for (t in sortedTimes(e)) {
                val ms = toMillis(d, t)
                if (ms > after) return ms
            }
            d = d.plusDays(1)
        }
        return null
    }

    fun expectedBetween(meds: List<Medication>, from: Long, to: Long): List<ScheduledDose> {
        val out = mutableListOf<ScheduledDose>()
        var d = dateOf(from)
        val last = dateOf(to)
        while (!d.isAfter(last)) {
            dosesOn(meds, d).filterTo(out) { it.at in from..to }
            d = d.plusDays(1)
        }
        return out
    }

    data class Adh(val expected: Int, val taken: Int, val skipped: Int) {
        val missed get() = (expected - taken - skipped).coerceAtLeast(0)
        val pct: Int? get() = if (expected == 0) null else taken * 100 / expected
    }

    fun adherence(data: AppData, m: Medication, from: Long, to: Long): Adh {
        val cutoff = m.historyUntil?.let { it + 1 } ?: m.createdAt
        val logs = data.doses.filter { it.medId == m.id }
        val byAt = logs.associateBy { it.scheduledAt }
        var e = 0
        var t = 0
        var s = 0
        fun count(st: DoseStatus?) {
            e++
            when (st) {
                DoseStatus.TAKEN -> t++
                DoseStatus.SKIPPED -> s++
                DoseStatus.MISSED, null -> {}
            }
        }
        // Istoric importat: fiecare doză din jurnal e o doză programată.
        logs.filter { it.scheduledAt in from..to && it.scheduledAt < cutoff }.forEach { count(it.status) }
        // De când e în aplicație: după program.
        expectedBetween(listOf(m), maxOf(from, cutoff), to).forEach { count(byAt[it.at]?.status) }
        return Adh(e, t, s)
    }

    fun describe(m: Medication): String {
        val times = sortedTimes(m).joinToString(", ") { fmtTime.format(it) }
        val f = when (m.frequency) {
            Frequency.DAILY -> tr("Zilnic", "Daily")
            Frequency.WEEKDAYS ->
                if (m.weekdays.size >= 7) tr("Zilnic", "Daily")
                else m.weekdays.sorted().joinToString(", ") { DAY_SHORT.getOrElse(it - 1) { "?" } }
            Frequency.INTERVAL ->
                if (m.intervalDays <= 1) tr("Zilnic", "Daily") else tr("La fiecare {0} zile", "Every {0} days", m.intervalDays)
        }
        val end = parseDate(m.endDate)?.let { tr(" · până la ", " · until ") + fmtDate.format(it) } ?: ""
        return f + tr(" la ", " at ") + times + end
    }

    fun dosesPerDay(m: Medication): Double = sortedTimes(m).size * when (m.frequency) {
        Frequency.DAILY -> 1.0
        Frequency.WEEKDAYS -> m.weekdays.size / 7.0
        Frequency.INTERVAL -> 1.0 / m.intervalDays.coerceAtLeast(1)
    }

    fun daysLeft(m: Medication): Double? {
        val s = m.stock ?: return null
        val e = current(m)
        val per = dosesPerDay(e) * e.unitsPerDose
        return if (per > 0) s / per else null
    }

    fun isLow(m: Medication): Boolean {
        val stock = m.stock ?: return false
        if (!m.active) return false
        m.refillAt?.let { return stock <= it }
        return (daysLeft(m) ?: 99.0) <= 5.0
    }
}
