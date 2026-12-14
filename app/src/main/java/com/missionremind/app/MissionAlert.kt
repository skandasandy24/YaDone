package com.missionremind.app

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random

/** A drawn night city in the map palette, for screens that can't load the live map (lock screen alert). */
@Composable
fun CityBackdrop(modifier: Modifier = Modifier, seed: Int = 7, drift: Boolean = true) {
    val t = rememberInfiniteTransition(label = "drift")
    val dx by t.animateFloat(0f, if (drift) 60f else 0f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "dx")
    Canvas(modifier.background(Ui.Navy)) {
        val r = Random(seed)
        val w = size.width; val h = size.height
        translate(-dx, -dx * 0.5f) {
            // park
            val park = Path().apply { moveTo(-100f, -100f); lineTo(w * 0.55f, -100f); cubicTo(w * 0.42f, h * 0.08f, w * 0.18f, h * 0.12f, -100f, h * 0.2f); close() }
            drawPath(park, Color(0xFF23705F))
            // blocks
            val g = 64f
            var y = -g
            while (y < h + 2 * g) {
                var x = -g
                while (x < w + 2 * g) {
                    if (r.nextFloat() > 0.3f) {
                        val c = if (r.nextBoolean()) Color(0xFF5B7FE0) else Color(0xFF4565C4)
                        drawRect(c, Offset(x + 8 + r.nextFloat() * 10, y + 8 + r.nextFloat() * 10), Size(12 + r.nextFloat() * 34, 12 + r.nextFloat() * 34))
                    }
                    x += g
                }
                y += g
            }
            // roads
            val road = Color(0xFFDCDEEB)
            var gx = 0f
            while (gx < w + 200) { drawLine(road, Offset(gx, -100f), Offset(gx + 60, h + 100), 7f); gx += g * 3 }
            var gy = 0f
            while (gy < h + 200) { drawLine(road, Offset(-100f, gy), Offset(w + 100, gy - 40), 7f); gy += g * 3 }
            // water
            val river = Path().apply { moveTo(w * 0.7f, -100f); cubicTo(w * 0.55f, h * 0.35f, w * 1.0f, h * 0.55f, w * 0.78f, h + 100) }
            drawPath(river, Color(0xFF6F69E4), style = Stroke(110f))
            // highway
            val hw = Path().apply { moveTo(-100f, h * 0.36f); cubicTo(w * 0.4f, h * 0.22f, w * 0.6f, h * 0.5f, w + 100, h * 0.28f) }
            drawPath(hw, Color(0xFFF0F1F8), style = Stroke(16f, cap = StrokeCap.Round))
        }
        drawRect(Brush.verticalGradient(0f to Color(0x990E1236), 0.5f to Color(0x550E1236), 1f to Color(0xE60E1236)))
    }
}

/**
 * Full-screen task alert (works over the lock screen). While [ringing], a pulsing SILENCE button stops the
 * sound; DONE / SNOOZE always, SKIP only on side tasks (main missions cannot be skipped).
 */
@Composable
fun AlertScreen(
    r: Reminder, ringing: Boolean,
    onSilence: () -> Unit, onDone: () -> Unit, onSnooze: () -> Unit, onSkip: () -> Unit, onGo: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(80); shown = true }
    val pulse = rememberInfiniteTransition(label = "p")
    val ring by pulse.animateFloat(1f, 1.18f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "ring")
    var clock by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); clock = LocalTime.now() } }

    Box(Modifier.fillMaxSize()) {
        CityBackdrop(Modifier.fillMaxSize(), seed = (r.id % 1000).toInt())

        // centre pin
        Box(Modifier.align(Alignment.Center).offset(y = (-120).dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(96.dp).scale(ring).clip(CircleShape).border(3.dp, Color.White.copy(alpha = 0.7f), CircleShape))
            Box(Modifier.size(64.dp).background(if (r.urgent) Ui.Gold else Color(r.giverColor)).border(3.dp, Color.White), contentAlignment = Alignment.Center) {
                Icon(if (r.hasCat) r.cat.icon() else Icons.Filled.Place, null, tint = Color.White, modifier = Modifier.size(38.dp))
            }
        }

        // top: clock + label
        Column(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(20.dp)) {
            Text(clock.format(DateTimeFormatter.ofPattern("h:mm")), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 54.sp, color = Color.White)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).rotate(45f).background(Ui.Gold))
                Spacer(Modifier.width(8.dp))
                Text((if (r.usesPlace && !r.usesTime) "YOU HAVE ARRIVED" else "NEW TASK") + (if (r.isMine) "" else " · FROM " + r.giverName.uppercase()),
                    fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = Ui.Gold, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(end = 20.dp))
            }
        }

        AnimatedVisibility(
            shown,
            enter = slideInVertically(spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)) { it / 2 } + fadeIn(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(14.dp)
        ) {
            Column {
                TaskCard(r, null, onDone = onDone, onSkip = onSkip, onSnooze = onSnooze, onEdit = null, onGo = onGo)
                AnimatedVisibility(ringing, enter = fadeIn(), exit = fadeOut() + shrinkVertically()) {
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.Center) {
                        val pill = androidx.compose.foundation.shape.RoundedCornerShape(50)
                        Row(
                            Modifier.scale(ring * 0.95f).height(60.dp).bouncyClick(pill, strong = true, onClick = onSilence)
                                .background(Ui.Pink, pill).border(2.dp, Color.White, pill).padding(horizontal = 28.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.VolumeOff, null, tint = Color.White, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("SILENCE", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
