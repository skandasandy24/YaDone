package com.yadone.app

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
    val day = DayNight.day
    Canvas(modifier.background(if (day) Color(0xFF9C9D9F) else Ui.Navy)) {
        val r = Random(seed)
        val w = size.width; val h = size.height
        translate(-dx, -dx * 0.5f) {
            // park
            val park = Path().apply { moveTo(-100f, -100f); lineTo(w * 0.55f, -100f); cubicTo(w * 0.42f, h * 0.08f, w * 0.18f, h * 0.12f, -100f, h * 0.2f); close() }
            drawPath(park, if (day) Color(0xFF317755) else Color(0xFF23705F))
            // blocks
            val g = 64f
            var y = -g
            while (y < h + 2 * g) {
                var x = -g
                while (x < w + 2 * g) {
                    if (r.nextFloat() > 0.3f) {
                        val c = if (day) (if (r.nextBoolean()) Color(0xFF748BAB) else Color(0xFF687D98)) else if (r.nextBoolean()) Color(0xFF5B7FE0) else Color(0xFF4565C4)
                        drawRect(c, Offset(x + 8 + r.nextFloat() * 10, y + 8 + r.nextFloat() * 10), Size(12 + r.nextFloat() * 34, 12 + r.nextFloat() * 34))
                    }
                    x += g
                }
                y += g
            }
            // roads
            val road = if (day) Color(0xFFC4C5C7) else Color(0xFFDCDEEB)
            var gx = 0f
            while (gx < w + 200) { drawLine(road, Offset(gx, -100f), Offset(gx + 60, h + 100), 7f); gx += g * 3 }
            var gy = 0f
            while (gy < h + 200) { drawLine(road, Offset(-100f, gy), Offset(w + 100, gy - 40), 7f); gy += g * 3 }
            // water
            val river = Path().apply { moveTo(w * 0.7f, -100f); cubicTo(w * 0.55f, h * 0.35f, w * 1.0f, h * 0.55f, w * 0.78f, h + 100) }
            drawPath(river, if (day) Color(0xFF1E9CC4) else Color(0xFF6F69E4), style = Stroke(110f))
            // highway
            val hw = Path().apply { moveTo(-100f, h * 0.36f); cubicTo(w * 0.4f, h * 0.22f, w * 0.6f, h * 0.5f, w + 100, h * 0.28f) }
            drawPath(hw, if (day) Color(0xFFDDD2B0) else Color(0xFFF0F1F8), style = Stroke(16f, cap = StrokeCap.Round))
        }
        drawRect(if (day) Brush.verticalGradient(0f to Color(0x8C1B2236), 0.5f to Color(0x401B2236), 1f to Color(0xD91B2236))
            else Brush.verticalGradient(0f to Color(0x990E1236), 0.5f to Color(0x550E1236), 1f to Color(0xE60E1236)))
    }
}

/**
 * Full-screen task alert (works over the lock screen). While [ringing], a pulsing SILENCE button stops the
 * sound; DONE (not on place tasks: those finish on arrival) / SNOOZE always, SKIP only on side tasks (main missions cannot be skipped).
 */
@Composable
fun AlertScreen(
    r: Reminder, ringing: Boolean,
    onSilence: () -> Unit, onAskLater: (Long) -> Unit, onSnooze: () -> Unit, onSkip: () -> Unit, onGo: () -> Unit,
    picking: Boolean = false, onPicking: (Boolean) -> Unit = {},
    /** The last item of a checklist got ticked. */
    onAllTicked: () -> Unit = {},
) {
    if (picking) AskLaterDialog(r.id, onPick = { onPicking(false); onAskLater(it) }, onDismiss = { onPicking(false) })
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(80); shown = true }
    val pulse = rememberInfiniteTransition(label = "p")
    val ring by pulse.animateFloat(1f, 1.18f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "ring")
    var clock by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); clock = LocalTime.now() } }

    Box(Modifier.fillMaxSize()) {
        TaskBackdrop(r)

        // centre pin
        Box(Modifier.align(Alignment.Center).offset(y = (-120).dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(96.dp).scale(ring).clip(CircleShape).border(3.dp, Color.White.copy(alpha = 0.7f), CircleShape))
            Box(Modifier.size(64.dp).background(if (r.urgent) Ui.Gold else Color(r.giverColor)).border(3.dp, Color.White), contentAlignment = Alignment.Center) {
                Icon(taskLook(r).first, null, tint = Color.White, modifier = Modifier.size(38.dp))
            }
        }

        // top: clock + label
        Column(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(20.dp)) {
            Text(clock.format(DateTimeFormatter.ofPattern("h:mm")), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 54.sp, color = Color.White)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).rotate(45f).background(Ui.Gold))
                Spacer(Modifier.width(8.dp))
                Text((if (r.isLeave) "TIME TO LEAVE" else "NEW TASK") + (if (r.isMine) "" else " · FROM " + r.giverName.uppercase()),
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
                TaskCard(r, null, onDone = onAllTicked, onSkip = onSkip, onSnooze = onSnooze, onEdit = null, onGo = onGo,
                    onAskLater = { onSilence(); onPicking(true) })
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


/** "Time needed": how long the task will take (seconds, minutes or hours); when it's up the app asks whether it got done. */
@Composable
fun AskLaterDialog(taskId: Long, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val last = remember { AskLater.lastPick(ctx, taskId) }
    val units = listOf(Triple("Seconds", 1_000L, listOf(10, 30, 45)), Triple("Minutes", 60_000L, listOf(5, 15, 30, 45)),
        Triple("Hours", 3_600_000L, listOf(1, 2, 3, 6)))
    var unit by remember { mutableIntStateOf(last.first.coerceIn(0, 2)) }
    var amount by remember { mutableIntStateOf(last.second.coerceIn(1, 999)) }
    val ms = amount * units[unit].second
    GameDialog(onDismiss) {
        DialogTitle("Time needed")
        Text("How long will it take you? When the time is up, I'll check if you finished it.", fontSize = 15.sp, color = Ui.Muted)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            units.forEachIndexed { i, u ->
                Pill(u.first, unit == i) { if (unit != i) { unit = i; amount = u.third[1] } }
            }
        }
        Spacer(Modifier.height(16.dp))
        // amount: minus, big number, plus
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            CircleIconButton(Icons.Filled.Remove, "Less", { if (amount > 1) amount-- }, light = false)
            Text("$amount", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 56.sp, color = Ui.Text,
                modifier = Modifier.widthIn(min = 110.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            CircleIconButton(Icons.Filled.Add, "More", { if (amount < 999) amount++ }, light = false)
        }
        Text(units[unit].first.lowercase(), fontSize = 15.sp, color = Ui.Muted,
            modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            units[unit].third.forEach { n -> Pill("$n", amount == n) { amount = n } }
        }
        Spacer(Modifier.height(14.dp))
        Text("Done by ${AskLater.label(System.currentTimeMillis() + ms)}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ui.Text)
        Spacer(Modifier.height(16.dp))
        BigButton("Start", { AskLater.savePick(ctx, taskId, unit, amount); onPick(ms) }, icon = Icons.Filled.Timer)
        Spacer(Modifier.height(8.dp))
        BigButton("Cancel", onDismiss, dark = false)
    }
}

/** The check-in: "Did you finish it?" YES passes the task, NO fails it. */
@Composable
fun CheckInScreen(r: Reminder, onYes: () -> Unit, onNo: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(80); shown = true }
    Box(Modifier.fillMaxSize()) {
        TaskBackdrop(r)
        Box(Modifier.align(Alignment.Center).offset(y = (-120).dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(64.dp).background(Color(r.giverColor)).border(3.dp, Color.White), contentAlignment = Alignment.Center) {
                Icon(taskLook(r).first, null, tint = Color.White, modifier = Modifier.size(38.dp))
            }
        }
        Row(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).rotate(45f).background(Ui.Gold))
            Spacer(Modifier.width(8.dp))
            Text("CHECK-IN", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = Ui.Gold)
        }
        AnimatedVisibility(shown,
            enter = slideInVertically(spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)) { it / 2 } + fadeIn(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(14.dp)) {
            Column(Modifier.fillMaxWidth().widthIn(max = 560.dp).background(Ui.Card)) {
                Box(Modifier.fillMaxWidth().height(4.dp).background(Ui.Pink))
                Column(Modifier.padding(18.dp)) {
                    Text("DID YOU FINISH IT?", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Ui.Muted)
                    Text(r.title.uppercase(), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 38.sp,
                        color = Ui.Text, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    if (r.message.isNotBlank()) Text(r.message, fontSize = 16.sp, color = Ui.Body, maxLines = 3,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(18.dp))
                    BigButton("Yes, passed", onYes, icon = Icons.Filled.Check)
                    Spacer(Modifier.height(10.dp))
                    BigButton("No, failed", onNo, dark = false, icon = Icons.Filled.Close)
                }
            }
        }
    }
}


/** Behind the alert: the drawn city for tasks with a place; a plain glow in the task's colour for the rest. */
@Composable
fun TaskBackdrop(r: Reminder) {
    if (r.hasPlace) { CityBackdrop(Modifier.fillMaxSize(), seed = (r.id % 1000).toInt()); return }
    val tint = if (r.urgent) Ui.Gold else Color(r.giverColor)
    Box(Modifier.fillMaxSize()
        .background(Brush.verticalGradient(listOf(Color(0xFF151935), Color(0xFF1E2450), Color(0xFF0E1124))))
        .background(Brush.radialGradient(listOf(tint.copy(alpha = 0.35f), Color.Transparent), center = Offset(540f, 760f), radius = 900f)))
}
