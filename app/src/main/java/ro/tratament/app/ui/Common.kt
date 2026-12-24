package ro.tratament.app.ui

import ro.tratament.app.data.tr
import ro.tratament.app.data.Repo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ro.tratament.app.data.Schedule
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val dynamic by Repo.get(ctx).settings.collectAsState()
    val scheme = when {
        dynamic.dynamicColor && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> BrandDark
        else -> BrandLight
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Culorile aplicației: mov (ca iconița), cu galben și verde-turcoaz ca accente. */
private val BrandLight = lightColorScheme(
    primary = Color(0xFF6B4BD8), onPrimary = Color.White,
    primaryContainer = Color(0xFFE9E3FF), onPrimaryContainer = Color(0xFF23005C),
    secondary = Color(0xFF8A5A00), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE6A8), onSecondaryContainer = Color(0xFF2B1A00),
    tertiary = Color(0xFF007A66), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC6F3E7), onTertiaryContainer = Color(0xFF00201A),
    background = Color(0xFFFCF9FF), surface = Color(0xFFFCF9FF),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F2FC),
    surfaceContainer = Color(0xFFF0ECF8), surfaceContainerHigh = Color(0xFFEAE6F3),
    surfaceContainerHighest = Color(0xFFE5E0ED),
    outlineVariant = Color(0xFFD9D2EA),
)

private val BrandDark = darkColorScheme(
    primary = Color(0xFFCABEFF), onPrimary = Color(0xFF34138F),
    primaryContainer = Color(0xFF4E33B0), onPrimaryContainer = Color(0xFFE9E3FF),
    secondary = Color(0xFFFFD34E), onSecondary = Color(0xFF3F2E00),
    secondaryContainer = Color(0xFF5B4300), onSecondaryContainer = Color(0xFFFFE6A8),
    tertiary = Color(0xFF6EE0C5), onTertiary = Color(0xFF00382E),
    tertiaryContainer = Color(0xFF005144), onTertiaryContainer = Color(0xFFC6F3E7),
    background = Color(0xFF141218), surface = Color(0xFF141218),
    surfaceContainerLowest = Color(0xFF0F0D13), surfaceContainerLow = Color(0xFF1D1B22),
    surfaceContainer = Color(0xFF211F26), surfaceContainerHigh = Color(0xFF2B2930),
    surfaceContainerHighest = Color(0xFF36343B),
)

/** Ce înseamnă „aderență”: explicație scurtă, deschisă din ecranul Azi și din Istoric. */
@Composable
fun AdherenceInfoDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Ce este aderența?", "What is adherence?")) },
        text = {
            Text(
                tr(
                    "Cât din tratament ai urmat: dozele luate, împărțite la dozele programate. " +
                        "Dozele sărite sau neconfirmate scad procentul.\n\n" +
                        "Exemplu: 3 pastile pe zi, 30 de zile = 90 de doze. Dacă ai luat 87, aderența e 97%.\n\n" +
                        "Medicii o folosesc ca să vadă dacă tratamentul e urmat corect; o găsești și în raportul PDF.",
                    "How much of your treatment you followed: doses taken divided by doses scheduled. " +
                        "Skipped or unconfirmed doses lower the percentage.\n\n" +
                        "Example: 3 pills a day for 30 days = 90 doses. If you took 87, adherence is 97%.\n\n" +
                        "Doctors use it to see whether the treatment is followed correctly; it is also in the PDF report.",
                ),
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Header(title: String, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(title = { Text(title) }, actions = actions, windowInsets = WindowInsets(0, 0, 0, 0))
}

@Composable
fun SectionTitle(t: String) {
    Text(
        t,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

@Composable
fun EmptyState(t: String) {
    Text(
        t,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
    )
}

fun parseNum(s: String): Double? = s.replace(',', '.').trim().toDoubleOrNull()

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

fun pickTime(ctx: Context, initial: String?, onPick: (String) -> Unit) {
    val t = initial?.let { Schedule.parseTime(it) } ?: LocalTime.of(8, 0)
    TimePickerDialog(ctx, { _, h, m -> onPick(String.format("%02d:%02d", h, m)) }, t.hour, t.minute, true).show()
}

fun pickDate(ctx: Context, initialIso: String?, onPick: (String) -> Unit) {
    val d = Schedule.parseDate(initialIso) ?: LocalDate.now()
    DatePickerDialog(ctx, { _, y, mo, day -> onPick(LocalDate.of(y, mo + 1, day).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
}
