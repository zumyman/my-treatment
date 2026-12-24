package ro.tratament.app.ui

import androidx.compose.material3.Surface
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ro.tratament.app.alarm.AlarmScheduler
import ro.tratament.app.data.AppData
import ro.tratament.app.data.DoseLog
import ro.tratament.app.data.DoseStatus
import ro.tratament.app.data.Frequency
import ro.tratament.app.data.Lang
import ro.tratament.app.data.Medication
import ro.tratament.app.data.Repo
import ro.tratament.app.data.Schedule
import ro.tratament.app.data.ScheduledDose
import ro.tratament.app.data.num
import ro.tratament.app.data.tr
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

private data class EditReq(val dose: ScheduledDose, val preset: DoseStatus?)

private enum class Moment(private val ro: String, private val en: String) {
    MORNING("Dimineața", "Morning"),
    MIDDAY("La prânz și după-amiaza", "Midday and afternoon"),
    EVENING("Seara", "Evening"),
    ;

    val label: String get() = tr(ro, en)
}

private fun momentOf(at: Long): Moment {
    val h = Schedule.parseTime(Schedule.fmtT(at))?.hour ?: 0
    return when {
        h in 4..10 -> Moment.MORNING
        h in 11..16 -> Moment.MIDDAY
        else -> Moment.EVENING
    }
}

/** „în 6 h 10 min”, „acum 2 h” */
private fun relative(at: Long, now: Long): String {
    val min = (at - now) / 60_000
    val a = kotlin.math.abs(min)
    val txt = when {
        a < 1 -> return tr("acum", "now")
        a < 60 -> "$a min"
        a < 24 * 60 -> "${a / 60} h" + (if (a % 60 >= 5) " ${a % 60} min" else "")
        else -> "${a / (24 * 60)} " + tr("zile", "days")
    }
    return if (min > 0) tr("în {0}", "in {0}", txt) else tr("de {0}", "{0} ago", txt)
}

@Composable
fun TodayScreen(data: AppData, repo: Repo) {
    val ctx = LocalContext.current
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val date = LocalDate.parse(day)
    val isToday = date == LocalDate.now()
    val doses = remember(data, day) { dosesForDay(data, date) }
    val logs = remember(data.doses) { data.doses.associateBy { it.medId to it.scheduledAt } }
    val low = data.meds.filter { Schedule.isLow(it) }
    var editFor by remember { mutableStateOf<EditReq?>(null) }
    var snoozeFor by remember { mutableStateOf<ScheduledDose?>(null) }
    var adhInfo by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()

    val taken = doses.count { logs[it.med.id to it.at]?.status == DoseStatus.TAKEN }
    val adherence = remember(data) {
        val from = now - 30 * 86_400_000L
        val all = data.meds.filter { it.active }.map { Schedule.adherence(data, it, from, now) }
        val e = all.sumOf { it.expected }
        if (e == 0) null else all.sumOf { it.taken } * 100 / e
    }
    // Doza evidențiată: prima neconfirmată de azi (inclusiv întârziată).
    val hero = if (isToday) doses.firstOrNull { logs[it.med.id to it.at] == null } else null
    // Toate dozele zilei apar și în listă (inclusiv cea evidențiată sus), cu starea lor: bifate sau nebifate.
    val rest = doses
    val upcoming = remember(data, day) { if (isToday) upcomingOtherDays(data.meds, date) else emptyList() }

    fun take(d: ScheduledDose) {
        if (d.med.trackSites || d.at < now - 3_600_000L) editFor = EditReq(d, DoseStatus.TAKEN)
        else repo.logDose(d.med.id, d.at, DoseStatus.TAKEN, null)
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(taken, doses.size)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(Schedule.dayTitle(date), style = MaterialTheme.typography.titleLarge)
                    Text(
                        when {
                            doses.isEmpty() -> tr("Nicio doză programată", "No doses scheduled")
                            taken == doses.size -> tr("Toate dozele luate", "All doses taken")
                            else -> tr("{0} din {1} luate", "{0} of {1} taken", taken, doses.size)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    adherence?.let {
                        Row(
                            Modifier.clickable { adhInfo = true }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                tr("Aderență 30 zile: {0}%", "30-day adherence: {0}%", it),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Outlined.Info, contentDescription = tr("Ce este aderența?", "What is adherence?"), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                IconButton(onClick = { day = date.minusDays(1).toString() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = tr("Ziua anterioară", "Previous day"))
                }
                IconButton(onClick = { day = date.plusDays(1).toString() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = tr("Ziua următoare", "Next day"))
                }
            }
            if (!isToday) {
                TextButton(onClick = { day = LocalDate.now().toString() }) { Text(tr("Înapoi la azi", "Back to today")) }
            }
        }

        items(low, key = { "low" + it.id }) { LowStockCard(it) }

        if (data.meds.isEmpty()) {
            item { EmptyState(tr("Adaugă primul medicament din fila Medicamente.", "Add your first medication in the Medications tab.")) }
        }

        if (hero != null) {
            item(key = "hero") {
                HeroCard(
                    hero, now,
                    onTake = { take(hero) },
                    onSnooze = { snoozeFor = hero },
                    onSkip = { repo.logDose(hero.med.id, hero.at, DoseStatus.SKIPPED, null) },
                )
            }
        } else if (isToday && doses.isNotEmpty()) {
            item(key = "done") { DoneCard() }
        }

        Moment.entries.forEach { mo ->
            val list = rest.filter { momentOf(it.at) == mo }
            if (list.isNotEmpty()) {
                item(key = "m-$mo") { MomentHeader(mo) }
                items(list, key = { it.med.id + "@" + it.at }) { d ->
                    DoseRow(d, logs[d.med.id to d.at], now, onTake = { take(d) }, onEdit = { editFor = EditReq(d, null) })
                }
            }
        }

        if (upcoming.isNotEmpty()) {
            item(key = "up") {
                Text(
                    tr("În zilele următoare", "In the coming days"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(upcoming, key = { "up" + it.med.id }) { UpcomingCard(it, date) }
        }
    }

    if (adhInfo) AdherenceInfoDialog { adhInfo = false }

    snoozeFor?.let { d ->
        SnoozeDialog(
            d.med.name,
            onPick = { min ->
                AlarmScheduler.snooze(ctx, d.med.id, d.at, min)
                toast(ctx, tr("Îți amintesc din nou peste ", "I'll remind you again in ") + snoozeLabel(min))
                snoozeFor = null
            },
            onDismiss = { snoozeFor = null },
        )
    }

    editFor?.let { r ->
        DoseEditDialog(r.dose, logs[r.dose.med.id to r.dose.at], r.preset, repo, onDismiss = { editFor = null })
    }
}

/** Dozele din program + cele din jurnal care nu mai corespund programului (ex. istoric importat). */
private fun dosesForDay(data: AppData, date: LocalDate): List<ScheduledDose> {
    val sched = Schedule.dosesOn(data.meds, date).filter { it.at >= Schedule.scheduleFrom(it.med) }
    val keys = sched.map { it.med.id to it.at }.toHashSet()
    val start = Schedule.toMillis(date, LocalTime.MIDNIGHT)
    val end = Schedule.toMillis(date.plusDays(1), LocalTime.MIDNIGHT)
    val extra = data.doses
        .filter { it.scheduledAt in start until end && (it.medId to it.scheduledAt) !in keys }
        .map { doseOf(data.meds, it) }
    return (sched + extra).sortedWith(compareBy({ it.at }, { it.med.name.lowercase() }))
}

/** Următoarea doză (în 60 de zile) pentru tratamentele care nu sunt zilnice, ex. injecția la 21 de zile. */
private fun upcomingOtherDays(meds: List<Medication>, today: LocalDate): List<ScheduledDose> {
    val endOfToday = Schedule.toMillis(today.plusDays(1), LocalTime.MIDNIGHT) - 1
    val limit = Schedule.toMillis(today.plusDays(60), LocalTime.MIDNIGHT)
    return meds.filter { it.active && Schedule.current(it).let { e -> e.frequency != Frequency.DAILY && !(e.frequency == Frequency.WEEKDAYS && e.weekdays.size >= 7) } }
        .mapNotNull { m ->
            Schedule.nextOccurrence(m, endOfToday)?.takeIf { it < limit }
                ?.let { at -> ScheduledDose(Schedule.effective(m, Schedule.dateOf(at)), at) }
        }
        .sortedBy { it.at }
}

@Composable
private fun ProgressRing(done: Int, total: Int) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val fill = MaterialTheme.colorScheme.primary
    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(64.dp)) {
            val stroke = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke.width, size.height - stroke.width)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = stroke)
            if (total > 0 && done > 0) drawArc(fill, -90f, 360f * done / total, false, topLeft, arcSize, style = stroke)
        }
        Text(if (total == 0) "—" else "$done/$total", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun HeroCard(d: ScheduledDose, now: Long, onTake: () -> Unit, onSnooze: () -> Unit, onSkip: () -> Unit) {
    val m = d.med
    val late = d.at < now
    val cs = MaterialTheme.colorScheme
    val bg = if (late) cs.errorContainer else cs.primaryContainer
    val fg = if (late) cs.onErrorContainer else cs.onPrimaryContainer
    Card(
        colors = CardDefaults.cardColors(containerColor = bg, contentColor = fg),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                (if (late) tr("Întârziată · ", "Late · ") else tr("Următoarea · ", "Next · ")) + relative(d.at, now),
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypeBadge(m.type, 48.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("${Schedule.fmtT(d.at)}  ${m.name}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
                    Text(
                        listOf(Lang.dose(m.dose).ifBlank { m.type.label }, m.instructions).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                // Fără bifă pe buton: doza încă nu e luată, bifa apare doar după confirmare.
                Button(onClick = onTake, contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)) {
                    Text(tr("Am luat", "Mark taken"), style = MaterialTheme.typography.titleMedium)
                }
                FilledTonalButton(onClick = onSnooze, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(tr("Amână…", "Snooze…"))
                }
                TextButton(onClick = onSkip) { Text(tr("Sărit", "Skip"), color = fg) }
            }
        }
    }
}

@Composable
private fun DoneCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Text(tr("Gata pe azi. Toate dozele sunt confirmate.", "Done for today. All doses are confirmed."), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun StatusDot(log: DoseLog?, overdue: Boolean) {
    val cs = MaterialTheme.colorScheme
    val size = 26.dp
    when (log?.status) {
        DoseStatus.TAKEN -> Box(Modifier.size(size).background(cs.primary, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Check, contentDescription = tr("Luat", "Taken"), tint = cs.onPrimary, modifier = Modifier.size(16.dp))
        }
        DoseStatus.SKIPPED -> Box(Modifier.size(size).background(cs.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Close, contentDescription = tr("Sărit", "Skipped"), tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
        }
        DoseStatus.MISSED -> Box(Modifier.size(size).background(cs.errorContainer, CircleShape), contentAlignment = Alignment.Center) {
            Text("!", color = cs.onErrorContainer, fontWeight = FontWeight.Bold)
        }
        null -> Box(Modifier.size(size).border(2.dp, if (overdue) cs.error else cs.outline, CircleShape))
    }
}

@Composable
private fun DoseRow(d: ScheduledDose, log: DoseLog?, now: Long, onTake: () -> Unit, onEdit: () -> Unit) {
    val m = d.med
    val overdue = log == null && d.at < now
    val cs = MaterialTheme.colorScheme
    // Dozele de luat sunt colorate în culoarea tipului; cele confirmate devin neutre.
    val bg = if (log == null) typeColors(m.type).first else cs.surfaceContainerLow
    Surface(color = bg, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(log, overdue)
            Spacer(Modifier.width(12.dp))
            TypeBadge(m.type, 36.dp, onCard = log == null)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.titleMedium)
                val sub = buildString {
                    append(Schedule.fmtT(d.at))
                    if (m.dose.isNotBlank()) append(" · ${Lang.dose(m.dose)}")
                    when (log?.status) {
                        DoseStatus.TAKEN -> append(tr(" · luat ", " · taken ") + Schedule.fmtT(log.actedAt) + (log.site?.let { ", " + Lang.site(it) } ?: ""))
                        DoseStatus.SKIPPED -> append(tr(" · sărit", " · skipped"))
                        DoseStatus.MISSED -> append(tr(" · ratat", " · missed"))
                        null -> if (overdue) append(tr(" · neconfirmat", " · not confirmed")) else if (m.instructions.isNotBlank()) append(" · ${m.instructions}")
                    }
                }
                Text(
                    sub,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (overdue) cs.error else cs.onSurfaceVariant,
                )
            }
            if (log == null) {
                FilledTonalButton(onClick = onTake) { Text(tr("Am luat", "Mark taken")) }
            }
        }
    }
}

@Composable
private fun MomentHeader(mo: Moment) {
    val (bg, fg) = momentColors(mo.ordinal)
    Row(Modifier.padding(top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(fg, CircleShape))
        Spacer(Modifier.width(8.dp))
        Surface(color = bg, shape = RoundedCornerShape(50)) {
            Text(
                mo.label,
                style = MaterialTheme.typography.titleSmall,
                color = fg,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun UpcomingCard(d: ScheduledDose, today: LocalDate) {
    val days = ChronoUnit.DAYS.between(today, Schedule.dateOf(d.at))
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            TypeBadge(d.med.type, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.med.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    Schedule.dayTitle(Schedule.dateOf(d.at)) + " · " + Schedule.fmtT(d.at),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                if (days == 1L) tr("mâine", "tomorrow") else tr("peste {0} zile", "in {0} days", days),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun LowStockCard(m: Medication) {
    val left = Schedule.daysLeft(m)?.let { " (~${it.toInt()} ${tr("zile", "days")})" } ?: ""
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(tr("Stoc scăzut: ", "Low stock: ") + m.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(tr("Mai ai {0} rămase. Cumpără sau cere rețeta.", "You have {0} left. Buy more or ask for a prescription.", "${num(m.stock ?: 0.0)} ${m.type.unit}$left"))
        }
    }
}
