package ro.tratament.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Limba interfeței: română, engleză, germană, franceză, spaniolă sau italiană.
 * Setarea e în AppSettings.language: "auto" (limba telefonului, dacă e una dintre cele de mai sus, altfel engleza)
 * sau codul limbii. `code` e stare Compose, deci ecranele se redesenează imediat la schimbare.
 *
 * Textele se scriu în cod ca `tr("română", "English")`; celelalte limbi vin din `Translations`, după textul englezesc.
 * Textele salvate în date (istoricul modificărilor, locurile de injectare) rămân mereu în română,
 * ca datele să arate la fel pe orice telefon și pe server; la afișare le traduc `kind`, `site` și `stored`.
 */
object Lang {
    const val AUTO = "auto"
    const val RO = "ro"
    const val EN = "en"
    const val DE = "de"
    const val FR = "fr"
    const val ES = "es"
    const val IT = "it"

    /** Limbile disponibile, cu numele lor în limba respectivă. */
    val SUPPORTED = listOf(RO to "Română", EN to "English", DE to "Deutsch", FR to "Français", ES to "Español", IT to "Italiano")

    var code by mutableStateOf(RO)
        private set

    private val forceRo = ThreadLocal<Boolean>()

    fun apply(setting: String) {
        val codes = SUPPORTED.map { it.first }
        code = if (setting in codes) setting else Locale.getDefault().language.let { if (it in codes) it else EN }
    }

    /** Limba folosită acum (româna într-un bloc `inRo`). */
    val current: String get() = if (forceRo.get() == true) RO else code

    /** Orice altă limbă decât româna: textele salvate în română se traduc la afișare. */
    val isEn: Boolean get() = current != RO

    val locale: Locale get() = when (val c = current) {
        RO -> Schedule.RO
        EN -> Locale.UK
        else -> Locale.forLanguageTag(c)
    }

    /** Rulează blocul cu textele în română (pentru ce se salvează în date). */
    fun <T> inRo(block: () -> T): T {
        val prev = forceRo.get()
        forceRo.set(true)
        try {
            return block()
        } finally {
            forceRo.set(prev)
        }
    }

    /** Numele aplicației în limba interfeței. */
    val appName: String get() = tr("Tratamentul meu", "My Treatment")

    /** Un text englezesc în limba curentă (pentru cele care nu au și variantă română în cod). */
    fun fromEn(en: String): String = when (val c = current) {
        EN, RO -> en
        else -> Translations.get(c, en) ?: en
    }

    // ---------- Texte salvate în română, afișate în engleză ----------

    private val KINDS = mapOf(
        "Început tratament" to "Treatment started",
        "Modificare programată anulată" to "Scheduled change cancelled",
        "Modificare programată" to "Scheduled change",
        "Modificare tratament" to "Treatment changed",
        "Reluare tratament" to "Treatment resumed",
        "Oprire tratament" to "Treatment stopped",
        "Șters din listă" to "Removed from list",
        KIND_REFILL to "Stock refilled",
        "Notă (CSV)" to "Note (CSV)",
    )

    private val SITES = mapOf(
        "Abdomen stânga" to "Abdomen left", "Abdomen dreapta" to "Abdomen right",
        "Coapsă stângă" to "Left thigh", "Coapsă dreaptă" to "Right thigh",
        "Braț stâng" to "Left arm", "Braț drept" to "Right arm",
        "Fesă stângă" to "Left buttock", "Fesă dreaptă" to "Right buttock",
        "Abdomen" to "Abdomen", "Coapsă" to "Thigh", "Braț" to "Arm", "Fesă" to "Buttock",
    )

    private val DAYS = mapOf("L" to "Mon", "Ma" to "Tue", "Mi" to "Wed", "J" to "Thu", "V" to "Fri", "S" to "Sat", "D" to "Sun")

    /** Ordinea contează: întâi expresiile mai lungi. */
    private val PHRASES: List<Pair<Regex, String>> = listOf(
        "Intervalul se numără de la ultima doză:" to "Interval counted from the last dose:",
        "Ultima doză înregistrată în CSV:" to "Last dose recorded in the CSV:",
        "Cantitate pe doză:" to "Amount per dose:",
        "Se aplică de la:" to "Applies from:",
        "Următoarea doză:" to "Next dose:",
        "Ultimul program:" to "Last schedule:",
        "Instrucțiuni:" to "Instructions:",
        "Program:" to "Schedule:",
        "Început:" to "Start:",
        "Doză:" to "Dose:",
        "Nume:" to "Name:",
        "Tip:" to "Type:",
    ).map { (ro, en) -> Regex(Regex.escape(ro)) to en } + listOf(
        // Sursa importului se păstrează așa cum a fost salvată (și la importurile mai vechi).
        Regex("Ultima doză înregistrată în (\\p{L}+):") to "Last dose recorded in $1:",
        Regex("Importat din (\\p{L}+)") to "Imported from $1",
        Regex("(^|\\n|→ |: )Din ") to "$1From ",
        Regex("La fiecare (\\d+) zile") to "Every $1 days",
        Regex("Zilnic") to "Daily",
        Regex(" · până la ") to " · until ",
        Regex(" la (\\d{2}:\\d{2})") to " at $1",
    )

    private val DAY_LIST = Regex("(?<![\\p{L}])(L|Ma|Mi|J|V|S|D)(?=(, (L|Ma|Mi|J|V|S|D))* at \\d)")

    /** Tipul unei modificări din istoric, în limba interfeței. */
    fun kind(k: String): String = when {
        !isEn -> k
        k.startsWith("Notă (") -> fromEn("Note (CSV)").replace("CSV", k.substringAfter("(").removeSuffix(")"))
        else -> KINDS[k]?.let(::fromEn) ?: k
    }

    /** Locul injecției (salvat în română), în limba interfeței. */
    fun site(s: String): String = if (isEn) SITES[s]?.let(::fromEn) ?: s else s

    /** Unitățile din dozele scrise în română („1 pastilă”), pentru afișare. */
    private val DOSE_WORDS = listOf(
        "pastilă" to "pill", "pastile" to "pills", "capsulă" to "capsule",
        "comprimat" to "tablet", "comprimate" to "tablets", "picătură" to "drop", "picături" to "drops",
        "injecție" to "injection", "injecții" to "injections", "aplicare" to "application", "aplicări" to "applications",
        "puf" to "puff", "pufuri" to "puffs", "unitate" to "unit", "unități" to "units", "fiolă" to "vial", "fiole" to "vials",
    ).map { (ro, en) -> Regex("(?<![\\p{L}])" + Regex.escape(ro) + "(?![\\p{L}])", RegexOption.IGNORE_CASE) to en }

    /** Doza scrisă liber (ex. „1 pastilă”, importată sau scrisă de utilizator), cu unitățile traduse. */
    fun dose(s: String): String {
        if (!isEn || s.isBlank()) return s
        var out = s
        for ((re, en) in DOSE_WORDS) out = re.replace(out) { fromEn(en) }
        return out
    }

    /**
     * Detaliile unei modificări din istoric (salvate în română), în limba interfeței.
     * Traducere aproximativă: în engleză; pentru celelalte limbi se afișează varianta în engleză.
     */
    fun stored(s: String): String {
        if (!isEn || s.isEmpty()) return s
        var out = s
        for ((re, en) in PHRASES) out = re.replace(out, en)
        out = DAY_LIST.replace(out) { DAYS[it.value] ?: it.value }
        for (t in MedType.entries) {
            out = out.replace(": ${t.ro} →", ": ${t.en} →").replace("→ ${t.ro}", "→ ${t.en}")
            out = Regex("(\\d) ${Regex.escape(t.roUnit)}\\b").replace(out, "$1 ${t.enUnit}")
        }
        return out
    }
}

/**
 * Textul în limba interfeței. `{0}`, `{1}`... se înlocuiesc cu `args`
 * (textul englezesc rămâne fix, ca să poată fi găsit în tabelele de traducere).
 */
fun tr(ro: String, en: String, vararg args: Any?): String {
    val s = when (val c = Lang.current) {
        Lang.RO -> ro
        Lang.EN -> en
        else -> Translations.get(c, en) ?: en
    }
    if (args.isEmpty()) return s
    var out = s
    args.forEachIndexed { i, a -> out = out.replace("{$i}", a.toString()) }
    return out
}
