@file:OptIn(ExperimentalTextApi::class)

package com.yadone.app

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Two looks: night (navy ground, blue blocks, lavender water) and day (light gray, slate-blue, teal).
 *  Every colour reads [DayNight.day], so screens recolour by themselves when the look changes. */
object Ui {
    private fun dn(day: Long, night: Long) = Color(if (DayNight.day) day else night)

    val Ink get() = dn(0xFFC4C9D2, 0xFF0E1236)
    val Navy get() = dn(0xFFD6DAE2, 0xFF1B2152)
    val Blue get() = dn(0xFF4A64A8, 0xFF4565C4)
    val Sky get() = dn(0xFF5A78C8, 0xFF7598EF)
    val Violet get() = dn(0xFF5B55C9, 0xFF6F69E4)
    /** The accent used for every selected thing, main buttons and the card's top line. */
    val Purple get() = dn(0xFFF0397F, 0xFFFF4F9A)
    val Pink get() = Purple
    val Gold get() = dn(0xFFE9B21C, 0xFFF6C945)
    val Green get() = dn(0xFF119A66, 0xFF4FE0A6)
    val Red get() = dn(0xFFDC3E3E, 0xFFFF5A5A)
    val Sheet get() = dn(0xFFEEF0F4, 0xFF161A42)
    val Panel get() = dn(0xEAF2F3F6, 0xE6161A40)
    val Text get() = dn(0xFF1B2236, 0xFFF3F4FF)
    val Muted get() = dn(0xFF5B6480, 0xFFA9ACD6)
    val Tile get() = dn(0xFFDDE1E9, 0xFF242A62)
    val Line get() = dn(0x381B2236, 0x38FFFFFF)
    val SearchBg get() = dn(0xFFE3E6EC, 0xFF1A1B22)
    val Good get() = Green
    /** Gold for words: deeper by day so it reads on light grey. */
    val GoldText get() = dn(0xFFA87800, 0xFFF6C945)
    /** Rim of icon tiles and character badges: black by day, a lighter tint of their own colour at night. */
    fun rim(color: Color): Color = if (DayNight.day) Color.Black else androidx.compose.ui.graphics.lerp(color, Color.White, 0.45f)
    /** Plain white rim at night, black by day. */
    val RimW get() = if (DayNight.day) Color.Black else Color.White
    val Warn get() = dn(0xFFFFEFC8, 0xFF3A2A12)

    /** Full-screen ground behind the tasks panel. */
    val Screen get() = dn(0xFFC3C8D1, 0xFF121430)
    /** The tasks panel and floating buttons on the map. */
    val Panel2 get() = dn(0xF5F4F5F8, 0xF01D1F35)
    /** Cards and boxes inside panels. */
    val Card get() = dn(0xFFF8F9FB, 0xFF141630)
    /** Off chips and dimmed fills. */
    val Chip get() = dn(0xFFD3D8E1, 0xFF2A2D4A)
    /** Lower end of the header gradient. */
    val HeroEnd get() = dn(0xFFB7C2DA, 0xFF2A3280)
    /** Body copy, a little softer than Text. */
    val Body get() = dn(0xFF3A4258, 0xFFC9CBEB)
    /** Thin lines and faint fills: white at night, ink by day. */
    fun hair(alpha: Int) = (if (DayNight.day) Color(0xFF1B2236) else Color.White).copy(alpha = alpha / 255f)

    /** Selected things are a light plate at night and a dark plate by day. */
    val SelBg get() = dn(0xFF1B2236, 0xFFFFFFFF)
    val OnSel get() = dn(0xFFFFFFFF, 0xFF15172A)
    val OnSelMuted get() = dn(0xFFB8BED0, 0xFF555A8A)
    val OnSelGreen get() = dn(0xFF4FE0A6, 0xFF1E8F5E)
    val selBrush: Brush get() = Brush.linearGradient(
        if (DayNight.day) listOf(Color(0xFF2E3854), Color(0xFF1B2236)) else listOf(Color.White, Color(0xFFC9CAD6)))
    val selBrushH: Brush get() = Brush.horizontalGradient(
        if (DayNight.day) listOf(Color(0xFF2E3854), Color(0xFF1B2236)) else listOf(Color.White, Color(0xFFD4D5E0)))
}

private fun inter(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Inter = FontFamily(inter(300), inter(400), inter(500), inter(600), inter(700))

private fun nunito(w: Int) = Font(R.font.nunito, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

/** Rounded body face for list rows and descriptions. */
val Body = FontFamily(nunito(500), nunito(600), nunito(700), nunito(800))

/** Tall condensed caps for titles, counters and button hints. */
val Cond = FontFamily(
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)
val Narrow = FontFamily(
    Font(R.font.archivo_narrow, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)

private fun Typography.withFont(f: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f),
    displaySmall = displaySmall.copy(fontFamily = f), headlineLarge = headlineLarge.copy(fontFamily = f),
    headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f),
    titleSmall = titleSmall.copy(fontFamily = f), bodyLarge = bodyLarge.copy(fontFamily = f),
    bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f),
    labelSmall = labelSmall.copy(fontFamily = f),
)

private fun scheme(day: Boolean) = (if (day) lightColorScheme() else darkColorScheme()).copy(
    primary = Ui.Purple, onPrimary = Color.White,
    primaryContainer = Ui.Tile, onPrimaryContainer = Ui.Text,
    secondary = Ui.Blue, onSecondary = Color.White,
    secondaryContainer = Ui.Tile, onSecondaryContainer = Ui.Text,
    tertiary = Ui.Violet,
    background = Ui.Sheet, onBackground = Ui.Text,
    surface = Ui.Sheet, onSurface = Ui.Text,
    surfaceVariant = Ui.Tile, onSurfaceVariant = Ui.Muted,
    surfaceContainerHigh = Ui.Sheet, surfaceContainerHighest = Ui.Tile, surfaceContainer = Ui.Sheet,
    surfaceContainerLow = Ui.Sheet, surfaceContainerLowest = Ui.Ink,
    outline = if (day) Color(0xFF8A92AA) else Color(0xFF5A5F9E), outlineVariant = Ui.Line,
)

@Composable
fun AppTheme(darkBars: Boolean = false, content: @Composable () -> Unit) {
    // keep the look in step with the clock (6 am day, 5 pm night)
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { DayNight.tick(); kotlinx.coroutines.delay(30_000) } }
    // status bar icons: dark on the light look, white on the night look
    val view = LocalView.current
    val lightBars = DayNight.day && !darkBars
    androidx.compose.runtime.SideEffect {
        (view.context as? android.app.Activity)?.window?.let { w ->
            androidx.core.view.WindowCompat.getInsetsController(w, view).isAppearanceLightStatusBars = lightBars
        }
    }
    MaterialTheme(colorScheme = scheme(DayNight.day), typography = Typography().withFont(Body), content = content)
}

/** The glowing header: dark navy into electric blue, a soft white bloom and a violet haze. */
val heroBrush: Brush
    get() = Brush.verticalGradient(0f to Ui.Ink, 0.6f to Ui.Navy, 1f to Ui.HeroEnd)

@Composable
fun HeroBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.background(heroBrush)) {
        Box(Modifier.matchParentSize().background(
            Brush.radialGradient(listOf(Ui.Pink.copy(alpha = 0.22f), Color.Transparent), center = Offset(950f, 500f), radius = 700f)
        ))
        content()
    }
}

/* ---------- Press feel: springy squash + a light tick, used by every tappable thing ---------- */

/** Scales the element down while pressed and springs it back with a little overshoot. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource, pressed: Float = 0.93f): Modifier {
    val isPressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (isPressed) pressed else 1f,
        spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow), label = "press"
    )
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

fun View.tick(strong: Boolean = false) {
    performHapticFeedback(if (strong) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
}

/**
 * clickable() with the bounce and haptic tick built in. The touch area and its press glow are clipped
 * to [shape], so a pill presses as a pill (no rectangular highlight around it).
 */
@Composable
fun Modifier.bouncyClick(
    shape: Shape = RoundedCornerShape(50),
    strong: Boolean = false,
    pressed: Float = 0.93f,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val view = LocalView.current
    return this
        .pressScale(source, pressed)
        .clip(shape)
        .clickable(interactionSource = source, indication = ripple(color = Ui.Text)) {
            view.tick(strong); onClick()
        }
}

val Caps = TextStyle(fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 0.4.sp)

@Composable
fun SectionLabel(text: String) {
    Text(text.uppercase(), style = Caps, color = Ui.Muted, modifier = Modifier.padding(bottom = 8.dp))
}

/** Selectable pill: black when chosen, soft grey otherwise. */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Ui.Purple else Ui.Tile, tween(220), label = "pillBg")
    val fg by animateColorAsState(if (selected) Color.White else Ui.Text, tween(220), label = "pillFg")
    Box(
        Modifier.bouncyClick(onClick = onClick).clip(RoundedCornerShape(50)).background(bg)
            .heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** Big rounded primary button, like "Become a Customer". */
@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, dark: Boolean = true, icon: ImageVector? = null) {
    Row(
        modifier.fillMaxWidth().height(56.dp).bouncyClick(strong = dark, pressed = 0.96f, onClick = onClick)
            .clip(RoundedCornerShape(50))
            .then(if (dark) Modifier.background(Ui.Purple) else Modifier.border(1.5.dp, Ui.Purple, RoundedCornerShape(50))),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (dark) Color.White else Ui.Purple, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text.uppercase(), color = if (dark) Color.White else Ui.Purple, fontSize = 20.sp, fontFamily = Cond, fontWeight = FontWeight.Bold)
    }
}

/** Square action tile: small black icon square top-left, caps label bottom-left. */
@Composable
fun ActionTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.height(86.dp).bouncyClick(RoundedCornerShape(14.dp), pressed = 0.9f, onClick = onClick)
            .background(Ui.Tile).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(Ui.Purple), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(15.dp))
        }
        Text(label.uppercase(), style = Caps, color = Ui.Text, maxLines = 1)
    }
}

/** Filled text field on the white sheet. */
@Composable
fun SheetField(
    value: String, onValueChange: (String) -> Unit, label: String,
    singleLine: Boolean = true, minLines: Int = 1,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
) {
    TextField(
        value = value, onValueChange = onValueChange, label = { Text(label) },
        singleLine = singleLine, minLines = minLines, keyboardOptions = keyboardOptions,
        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Ui.Tile, unfocusedContainerColor = Ui.Tile,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedLabelColor = Ui.Muted, unfocusedLabelColor = Ui.Muted, cursorColor = Ui.Purple,
        )
    )
}

@Composable
fun CircleIconButton(icon: ImageVector, desc: String, onClick: () -> Unit, light: Boolean = true) {
    Box(
        Modifier.size(42.dp).bouncyClick(CircleShape, pressed = 0.85f, onClick = onClick)
            .background(if (light) Ui.hair(0x1F) else Ui.Tile),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = Ui.Text, modifier = Modifier.size(20.dp)) }
}
