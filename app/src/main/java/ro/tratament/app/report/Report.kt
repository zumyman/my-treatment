package ro.tratament.app.report

import ro.tratament.app.data.tr
import ro.tratament.app.data.Lang
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import ro.tratament.app.data.AppData
import ro.tratament.app.data.DoseStatus
import ro.tratament.app.data.KIND_REFILL
import ro.tratament.app.data.Schedule
import ro.tratament.app.data.num
import java.io.File
import java.time.LocalDate

/** Raport PDF A4 pentru medic. */
object Report {
    private const val W = 595
    private const val H = 842
    private const val M = 40f

    fun generate(ctx: Context, data: AppData, patient: String, days: Int): File {
        val now = System.currentTimeMillis()
        val from = now - days * 86_400_000L
        val doc = PdfDocument()

        val title = Paint().apply { textSize = 18f; isFakeBoldText = true; isAntiAlias = true }
        val h2 = Paint().apply { textSize = 13f; isFakeBoldText = true; isAntiAlias = true; color = 0xFF00695C.toInt() }
        val body = Paint().apply { textSize = 10f; isAntiAlias = true }
        val bold = Paint(body).apply { isFakeBoldText = true }
        val small = Paint().apply { textSize = 8.5f; isAntiAlias = true; color = Color.DKGRAY }
        val line = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.6f }

        var pageNo = 0
        var page: PdfDocument.Page? = null
        var y = 0f

        fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNo++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
            page = p
            y = M
            p.canvas.drawText(tr("Pagina ", "Page ") + pageNo, W - M - 40f, H - 20f, small)
            if (patient.isNotBlank()) p.canvas.drawText(tr("Raport tratament · ", "Treatment report · ") + patient, M, H - 20f, small)
        }

        fun text(s: String, p: Paint, indent: Float = 0f, gap: Float = 3f) {
            for (raw in s.split("\n")) {
                var rest = raw
                if (rest.isEmpty()) { y += p.textSize; continue }
                while (rest.isNotEmpty()) {
                    val maxW = W - 2 * M - indent
                    var n = p.breakText(rest, true, maxW, null)
                    if (n < rest.length) {
                        val sp = rest.lastIndexOf(' ', n)
                        if (sp > 0) n = sp
                    }
                    val part = rest.substring(0, n)
                    rest = rest.substring(n).trimStart()
                    if (y + p.textSize > H - M) newPage()
                    y += p.textSize
                    page!!.canvas.drawText(part, M + indent, y, p)
                    y += gap
                }
            }
        }

        fun section(t: String) {
            if (y > H - M - 60) newPage()
            y += 12f
            text(t, h2)
            page!!.canvas.drawLine(M, y, W - M, y, line)
            y += 6f
        }

        newPage()
        text(tr("Raport tratament", "Treatment report"), title, gap = 6f)
        if (patient.isNotBlank()) text(tr("Pacient: ", "Patient: ") + patient, bold)
        text(tr("Generat: ", "Generated: ") + Schedule.fmtDT(now), small)
        text(tr("Perioada analizată: ultimele {0} zile", "Period: last {0} days", days) + " (${Schedule.fmtD(from)} – ${Schedule.fmtD(now)})", small)

        // Tratament actual
        section(tr("Tratament actual", "Current treatment"))
        val active = data.meds.filter { it.active }.sortedBy { it.name.lowercase() }
        if (active.isEmpty()) text(tr("Niciun medicament activ.", "No active medications."), body)
        active.forEach { m ->
            val e = Schedule.current(m)
            text("• ${m.name} — ${m.type.label}" + (if (e.dose.isNotBlank()) ", ${Lang.dose(e.dose)}" else ""), bold)
            text(tr("Program: ", "Schedule: ") + Schedule.describe(e), body, 12f)
            text(tr("Început tratament: ", "Treatment start: ") + Schedule.fmtIso(m.startDate), body, 12f)
            Schedule.versionAt(m, LocalDate.now())?.let { text(tr("Program actual în vigoare din: ", "Current schedule in effect since: ") + Schedule.fmtIso(it.from), body, 12f) }
            if (e.instructions.isNotBlank()) text(tr("Instrucțiuni: ", "Instructions: ") + e.instructions, body, 12f)
            Schedule.planned(m).forEach { v ->
                text(tr("Modificare programată din ", "Scheduled change from ") + "${Schedule.fmtIso(v.from)}: ${Schedule.describeAt(m, v.from)}", body, 12f)
            }
            m.stock?.let { s ->
                text(tr("Stoc: ", "Stock: ") + "${num(s)} ${m.type.unit}" + (Schedule.daysLeft(m)?.let { " (~${it.toInt()} ${tr("zile", "days")})" } ?: ""), body, 12f)
            }
            y += 4f
        }
        val stopped = data.meds.filter { !it.active }
        if (stopped.isNotEmpty()) {
            text(tr("Tratamente oprite: ", "Stopped treatments: ") + stopped.joinToString(", ") { it.name }, small)
        }

        // Modificări
        section(tr("Modificări de tratament în perioadă", "Treatment changes in the period"))
        val changes = data.changes.filter { it.at >= from && it.kind != KIND_REFILL }.sortedByDescending { it.at }
        if (changes.isEmpty()) text(tr("Nicio modificare în această perioadă.", "No changes in this period."), body)
        changes.forEach { c ->
            text("${Schedule.fmtDT(c.at)} — ${Lang.kind(c.kind)}: ${c.medName}", bold)
            if (c.details.isNotBlank()) text(Lang.stored(c.details), body, 12f)
            if (c.reason.isNotBlank()) text(tr("Motiv: ", "Reason: ") + c.reason, body, 12f)
            y += 4f
        }

        // Aderență
        section(tr("Aderență (doze confirmate)", "Adherence (confirmed doses)"))
        if (active.isEmpty()) text("—", body)
        active.forEach { m ->
            val a = Schedule.adherence(data, m, from, now)
            val txt = if (a.expected == 0) tr("nicio doză programată în perioadă", "no doses scheduled in the period")
            else tr(
                "{0}% — {1} din {2} luate, {3} sărite, {4} neconfirmate",
                "{0}% — {1} of {2} taken, {3} skipped, {4} not confirmed",
                a.pct, a.taken, a.expected, a.skipped, a.missed,
            )
            text("• ${m.name}: $txt", body)
        }

        // Locuri injectare
        val injMeds = data.meds.filter { it.trackSites }
        if (injMeds.isNotEmpty()) {
            section(tr("Locuri de injectare (ultimele 10)", "Injection sites (last 10)"))
            injMeds.forEach { m ->
                val inj = data.doses.filter { it.medId == m.id && it.status == DoseStatus.TAKEN && it.site != null }
                    .sortedByDescending { it.scheduledAt }.take(10)
                text(m.name, bold)
                if (inj.isEmpty()) text("—", body, 12f)
                inj.forEach { text("${Schedule.fmtDT(it.scheduledAt)} — ${Lang.site(it.site!!)}", body, 12f) }
                y += 4f
            }
        }

        // Jurnal
        section(tr("Jurnal doze", "Dose log"))
        val logs = data.doses.filter { it.scheduledAt >= from }.sortedByDescending { it.scheduledAt }
        if (logs.isEmpty()) text(tr("Nicio doză înregistrată în perioadă.", "No doses recorded in the period."), body)
        logs.take(600).forEach { l ->
            val st = if (l.status == DoseStatus.TAKEN) tr("Luat la ", "Taken at ") + Schedule.fmtT(l.actedAt) else l.status.label
            val site = l.site?.let { " · " + Lang.site(it) } ?: ""
            text("${Schedule.fmtDT(l.scheduledAt)}  ${l.medName}${if (l.dose.isNotBlank()) " " + Lang.dose(l.dose) else ""} — $st$site", body, gap = 2f)
        }
        if (logs.size > 600) text(tr("… și încă {0} înregistrări (vezi istoric-doze.csv pe server).", "… and {0} more entries (see istoric-doze.csv on the server).", logs.size - 600), small)

        y += 16f
        text(tr("Date înregistrate de pacient în aplicația „{0}”.", "Data recorded by the patient in the “{0}” app.", Lang.appName), small)

        page?.let { doc.finishPage(it) }
        val dir = File(ctx.cacheDir, "rapoarte").apply { mkdirs() }
        val f = File(dir, tr("raport-tratament-", "treatment-report-") + "${LocalDate.now()}.pdf")
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        return f
    }

    fun share(ctx: Context, f: File, mime: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, f.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, chooserTitle))
    }
}
