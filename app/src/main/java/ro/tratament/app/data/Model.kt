package ro.tratament.app.data

import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

@Serializable
enum class MedType(val ro: String, val en: String, val roUnit: String, val enUnit: String) {
    PILL("Pastilă", "Pill", "buc", "pcs"),
    CAPSULE("Capsulă", "Capsule", "buc", "pcs"),
    INJECTION("Injecție", "Injection", "fiole", "vials"),
    DROPS("Picături", "Drops", "picături", "drops"),
    SYRUP("Sirop", "Syrup", "ml", "ml"),
    INHALER("Inhalator", "Inhaler", "pufuri", "puffs"),
    PATCH("Plasture", "Patch", "buc", "pcs"),
    CREAM("Cremă / unguent", "Cream / ointment", "aplicări", "applications"),
    OTHER("Altul", "Other", "buc", "pcs"),
    ;

    val label: String get() = tr(ro, en)
    val unit: String get() = tr(roUnit, enUnit)
}

@Serializable
enum class Frequency(private val ro: String, private val en: String) {
    DAILY("Zilnic", "Daily"),
    WEEKDAYS("Anumite zile", "Certain days"),
    INTERVAL("La N zile", "Every N days"),
    ;

    val label: String get() = tr(ro, en)
}

@Serializable
data class Medication(
    val id: String = newId(),
    val name: String = "",
    val type: MedType = MedType.PILL,
    /** Text liber: "500 mg", "1 comprimat", "40 UI" */
    val dose: String = "",
    /** Cât se scade din stoc la fiecare doză luată. */
    val unitsPerDose: Double = 1.0,
    /** Ore "HH:mm" */
    val times: List<String> = listOf("08:00"),
    val frequency: Frequency = Frequency.DAILY,
    /** 1 = luni ... 7 = duminică */
    val weekdays: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    val intervalDays: Int = 2,
    /** ISO yyyy-MM-dd */
    val startDate: String = "",
    val endDate: String? = null,
    val stock: Double? = null,
    val refillAt: Double? = null,
    val instructions: String = "",
    val trackSites: Boolean = false,
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * Schimbări de doză/program cu data de la care se aplică.
     * Câmpurile de mai sus = programul inițial (de la startDate); o versiune îl înlocuiește începând cu `from`.
     */
    val versions: List<ScheduleVersion> = emptyList(),
    /**
     * Pentru istoric importat: până la acest moment dozele există doar ca jurnal (nu se calculează din program).
     */
    val historyUntil: Long? = null,
)

@Serializable
data class ScheduleVersion(
    /** ISO yyyy-MM-dd */
    val from: String,
    val dose: String,
    val unitsPerDose: Double,
    val times: List<String>,
    val frequency: Frequency,
    val weekdays: List<Int>,
    val intervalDays: Int,
    val instructions: String,
    /** Pentru „la N zile”: ziua de la care se numără (ex. ultima injecție). null = `from`. */
    val anchor: String? = null,
)

@Serializable
enum class DoseStatus(private val ro: String, private val en: String) {
    TAKEN("Luat", "Taken"),
    SKIPPED("Sărit", "Skipped"),
    /** Nu s-a răspuns la memento (ex. "auto skipped" într-un export importat). */
    MISSED("Ratat", "Missed"),
    ;

    val label: String get() = tr(ro, en)
}

@Serializable
data class DoseLog(
    val id: String = newId(),
    val medId: String,
    val medName: String,
    val dose: String,
    val scheduledAt: Long,
    val status: DoseStatus,
    val actedAt: Long = System.currentTimeMillis(),
    val site: String? = null,
)

@Serializable
data class TreatmentChange(
    val id: String = newId(),
    val medId: String,
    val medName: String,
    val at: Long = System.currentTimeMillis(),
    val kind: String,
    val details: String,
    val reason: String = "",
)

@Serializable
data class AppData(
    val version: Int = 1,
    val meds: List<Medication> = emptyList(),
    val doses: List<DoseLog> = emptyList(),
    val changes: List<TreatmentChange> = emptyList(),
    val updatedAt: Long = 0,
)

/** Setări locale (nu se sincronizează pe NAS). */
@Serializable
data class AppSettings(
    val patientName: String = "",
    val url: String = "",
    val user: String = "",
    val password: String = "",
    val trustAll: Boolean = false,
    val lastSyncAt: Long? = null,
    val lastSyncMsg: String? = null,
    /** "auto" (limba telefonului), "ro" sau "en". */
    val language: String = Lang.AUTO,
    /** true: culorile din wallpaper (Material You, Android 12+); false: culorile aplicației. */
    val dynamicColor: Boolean = false,
)

const val KIND_REFILL = "Stoc reînnoit"

val INJECTION_SITES = listOf(
    "Abdomen stânga", "Abdomen dreapta",
    "Coapsă stângă", "Coapsă dreaptă",
    "Braț stâng", "Braț drept",
    "Fesă stângă", "Fesă dreaptă",
)
