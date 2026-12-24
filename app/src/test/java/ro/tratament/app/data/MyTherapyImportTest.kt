package ro.tratament.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Rulează importul pe un export MyTherapy real, dat prin variabila de mediu MYTHERAPY_CSV.
 * Fără variabilă testul este sărit (fișierul personal nu face parte din proiect).
 */
class MyTherapyImportTest {

    @Test
    fun parsesQuotedCsv() {
        val rows = MyTherapy.parseCsv("a,b,c\n\"x, y\",\"he said \"\"hi\"\"\",z\r\n")
        assertEquals(listOf("x, y", "he said \"hi\"", "z"), rows[1])
    }

    @Test
    fun mergesTypos() {
        assertTrue(MyTherapy.similar(MyTherapy.key("Amoxicilna"), MyTherapy.key("Amoxicilina 500 mg Kapseln")))
        assertTrue(MyTherapy.similar(MyTherapy.key("Ibuprofn"), MyTherapy.key("Ibuprofen")))
        assertTrue(!MyTherapy.similar(MyTherapy.key("Vitamina D"), MyTherapy.key("Vitamina C")))
    }

    @Test
    fun realExport() {
        val path = System.getenv("MYTHERAPY_CSV")
        assumeTrue(path != null && File(path).exists())
        val csv = File(path!!).readText()

        val (data, s) = MyTherapy.importInto(AppData(), csv)
        println("SUMAR: $s")
        data.meds.sortedBy { it.name }.forEach { m ->
            val e = Schedule.current(m)
            println("MED ${m.name} | ${m.type} | activ=${m.active} | ${Schedule.describe(e)} | început ${m.startDate} | doze=${data.doses.count { it.medId == m.id }}")
        }
        println("MODIFICĂRI:")
        data.changes.sortedBy { it.at }.forEach { println("  ${Schedule.fmtDT(it.at)} ${it.kind} · ${it.medName}: ${it.details.replace("\n", " | ")}") }

        val now = System.currentTimeMillis()
        data.meds.filter { it.active }.forEach { m ->
            val a = Schedule.adherence(data, m, now - 30 * 86_400_000L, now)
            println("ADERENȚĂ 30z ${m.name}: ${a.pct}% ${a.taken}/${a.expected} sărite=${a.skipped} ratate=${a.missed}")
            println("URMĂTOARE ${m.name}: " + Schedule.nextN(m, 3).joinToString { Schedule.fmtDT(it) })
        }

        // Dozele importate țin de istoric (înainte de scheduleFrom), deci în aplicație nu au „Șterge marcajul”.
        data.doses.forEach { l ->
            val m = data.meds.first { it.id == l.medId }
            assertTrue("doza ${l.medName} ${Schedule.fmtDT(l.scheduledAt)} e în zona programului", l.scheduledAt < Schedule.scheduleFrom(m))
        }

        // Re-import: nu dublează nimic.
        val (again, s2) = MyTherapy.importInto(data, csv)
        println("RE-IMPORT: $s2")
        assertEquals(0, s2.doses)
        assertEquals(data.meds.size, again.meds.size)
        assertEquals(data.changes.size, again.changes.size)

        // O injecție activă (dacă există): schimbare la 21 de zile aplicată de azi -> se numără de la ultima doză.
        data.meds.firstOrNull { it.active && it.type == MedType.INJECTION }?.let { inj ->
            val form = Schedule.current(inj).copy(intervalDays = 21, startDate = inj.startDate)
            val (upd, asVersion) = Repo.MedEdit.apply(data, inj, form, LocalDate.now())
            println("INJECȚIE 21z: versiune=$asVersion ${upd.versions.last()} -> " + Schedule.nextN(upd, 3).joinToString { Schedule.fmtDT(it) })
            assertTrue(asVersion)
        }
    }
}
