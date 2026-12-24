package ro.tratament.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Import dintr-un tabel CSV simplu (nu export de aplicație). Date inventate. */
class GenericCsvImportTest {

    private val csv = """
        Data;Ora;Medicament;Doză;Stare
        01.03.2026;08:00;Vitamina D;1 capsulă;luat
        02.03.2026;08:00;Vitamina D;1 capsulă;luat
        03.03.2026;08:00;Vitamina D;1 capsulă;sărit
        01.03.2026;20:00;Paracetamol;500 mg;
        02.03.2026;20:00;Paracetamol;500 mg;ratat
    """.trimIndent()

    @Test
    fun importsSimpleTable() {
        CsvImport.check(csv)
        val (data, s) = CsvImport.importInto(AppData(), csv)
        assertEquals(2, s.medsAdded)
        assertEquals(5, s.doses)

        val vit = data.meds.first { it.name == "Vitamina D" }
        assertEquals(MedType.CAPSULE, vit.type)
        assertEquals(listOf("08:00"), vit.times)
        val vitDoses = data.doses.filter { it.medId == vit.id }.sortedBy { it.scheduledAt }
        assertEquals(listOf(DoseStatus.TAKEN, DoseStatus.TAKEN, DoseStatus.SKIPPED), vitDoses.map { it.status })

        val para = data.meds.first { it.name == "Paracetamol" }
        assertEquals("500 mg", para.dose)
        val paraDoses = data.doses.filter { it.medId == para.id }.sortedBy { it.scheduledAt }
        assertEquals(listOf(DoseStatus.TAKEN, DoseStatus.MISSED), paraDoses.map { it.status })
        assertEquals("500 mg", paraDoses.first().dose)

        // Re-import: nu dublează nimic.
        val (_, s2) = CsvImport.importInto(data, csv)
        assertEquals(0, s2.doses)
    }

    @Test
    fun englishCommaSeparatedWithDateTimeColumn() {
        val en = "Date time,Medication,Dose,Status\n2026-03-01 07:30,Ibuprofen,2 tablets,taken\n2026-03-02 07:30,Ibuprofen,2 tablets,skipped\n"
        val (data, s) = CsvImport.importInto(AppData(), en)
        assertEquals(1, s.medsAdded)
        val m = data.meds.single()
        assertEquals(MedType.PILL, m.type)
        assertEquals(2.0, m.unitsPerDose, 0.0)
        assertTrue(data.doses.any { it.status == DoseStatus.SKIPPED })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownColumns() {
        CsvImport.check("a,b,c\n1,2,3\n")
    }
}
