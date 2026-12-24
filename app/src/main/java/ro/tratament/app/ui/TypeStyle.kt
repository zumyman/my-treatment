package ro.tratament.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ro.tratament.app.R
import ro.tratament.app.data.MedType

/** Culoare (fundal, pictogramă) pentru fiecare tip; perechi verificate pentru mod luminos și întunecat. */
private data class Tone(val lightBg: Long, val lightFg: Long, val darkBg: Long, val darkFg: Long)

private val TEAL = Tone(0xFFE1F5EE, 0xFF0F6E56, 0xFF085041, 0xFF9FE1CB)
private val PURPLE = Tone(0xFFEEEDFE, 0xFF534AB7, 0xFF3C3489, 0xFFCECBF6)
private val BLUE = Tone(0xFFE6F1FB, 0xFF185FA5, 0xFF0C447C, 0xFFB5D4F4)
private val AMBER = Tone(0xFFFAEEDA, 0xFF854F0B, 0xFF633806, 0xFFFAC775)
private val GRAY = Tone(0xFFF1EFE8, 0xFF5F5E5A, 0xFF444441, 0xFFD3D1C7)

private fun toneOf(t: MedType) = when (t) {
    MedType.PILL, MedType.CAPSULE -> TEAL
    MedType.INJECTION -> PURPLE
    MedType.DROPS, MedType.SYRUP, MedType.INHALER -> BLUE
    MedType.PATCH, MedType.CREAM -> AMBER
    MedType.OTHER -> GRAY
}

private fun iconOf(t: MedType) = when (t) {
    MedType.INJECTION -> R.drawable.ic_type_syringe
    MedType.DROPS, MedType.SYRUP -> R.drawable.ic_type_drop
    else -> R.drawable.ic_stat_pill
}

@Composable
fun typeColors(t: MedType): Pair<Color, Color> {
    val tone = toneOf(t)
    return if (isSystemInDarkTheme()) Color(tone.darkBg) to Color(tone.darkFg)
    else Color(tone.lightBg) to Color(tone.lightFg)
}

/** Momentele zilei: dimineața chihlimbar, la prânz verde-turcoaz, seara indigo. */
private val MOMENT_TONES = listOf(
    Tone(0xFFFFF1D6, 0xFF9A5B00, 0xFF5A3A00, 0xFFFFCF73),
    Tone(0xFFD9F5EC, 0xFF00715E, 0xFF00473B, 0xFF7FE0C7),
    Tone(0xFFE4E2FF, 0xFF3F37B0, 0xFF2A2478, 0xFFC4C0FF),
)

@Composable
fun momentColors(index: Int): Pair<Color, Color> {
    val tone = MOMENT_TONES[index.coerceIn(0, MOMENT_TONES.lastIndex)]
    return if (isSystemInDarkTheme()) Color(tone.darkBg) to Color(tone.darkFg)
    else Color(tone.lightBg) to Color(tone.lightFg)
}

/** onCard: insigna stă pe un card deja colorat în culoarea tipului, deci cercul e alb. */
@Composable
fun TypeBadge(t: MedType, size: Dp = 40.dp, onCard: Boolean = false) {
    val (tint, fg) = typeColors(t)
    val bg = if (onCard) MaterialTheme.colorScheme.surfaceContainerLowest else tint
    Box(Modifier.size(size).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(iconOf(t)), contentDescription = t.label, tint = fg, modifier = Modifier.size(size * 0.5f))
    }
}
