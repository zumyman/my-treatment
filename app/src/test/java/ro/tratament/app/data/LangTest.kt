package ro.tratament.app.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class LangTest {
    @After
    fun back() = Lang.apply(Lang.RO)

    private val med = Medication(name = "X", times = listOf("08:00", "20:00"), frequency = Frequency.WEEKDAYS, weekdays = listOf(1, 3))

    @Test
    fun describeInBothLanguages() {
        Lang.apply(Lang.RO)
        assertEquals("L, Mi la 08:00, 20:00", Schedule.describe(med))
        Lang.apply(Lang.EN)
        assertEquals("Mon, Wed at 08:00, 20:00", Schedule.describe(med))
    }

    @Test
    fun storedTextStaysRomanianAndIsTranslatedForDisplay() {
        Lang.apply(Lang.EN)
        val stored = Lang.inRo { "Program: " + Schedule.describe(med) }
        assertEquals("Program: L, Mi la 08:00, 20:00", stored)
        assertEquals("Schedule: Mon, Wed at 08:00, 20:00", Lang.stored(stored))
        assertEquals("Dose: 1 → 2\nType: Pill → Injection", Lang.stored("Doză: 1 → 2\nTip: Pastilă → Injecție"))
        assertEquals("+30 pcs (total 40)", Lang.stored("+30 buc (total 40)"))
        assertEquals("From 01.01.2027: 500 mg · Every 7 days at 09:00", Lang.stored("Din 01.01.2027: 500 mg · La fiecare 7 zile la 09:00"))
        assertEquals("Treatment stopped", Lang.kind("Oprire tratament"))
        assertEquals("Note (Alta)", Lang.kind("Notă (Alta)"))
        assertEquals("Imported from Alta", Lang.stored("Importat din Alta"))
        assertEquals("Left thigh", Lang.site("Coapsă stângă"))
    }

    @Test
    fun otherLanguagesUseTranslationTables() {
        Lang.apply(Lang.DE)
        assertEquals("Heute", tr("Azi", "Today"))
        assertEquals("3 von 5 genommen", tr("{0} din {1} luate", "{0} of {1} taken", 3, 5))
        assertEquals("Mo, Mi um 08:00, 20:00", Schedule.describe(med))
        assertEquals("Linker Oberschenkel", Lang.site("Coapsă stângă"))
        assertEquals("1 Tablette", Lang.dose("1 pastilă"))
        Lang.apply(Lang.FR)
        assertEquals("Aujourd'hui", tr("Azi", "Today"))
        // Un text fără traducere apare în engleză.
        assertEquals("Untranslated", tr("Netradus", "Untranslated"))
    }

    @Test
    fun romanianShowsStoredTextUnchanged() {
        Lang.apply(Lang.RO)
        assertEquals("Program: Zilnic la 08:00", Lang.stored("Program: Zilnic la 08:00"))
        assertEquals("Coapsă stângă", Lang.site("Coapsă stângă"))
    }
}
