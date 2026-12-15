package com.yadone.app

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

private fun mb(bytes: Long) = if (bytes <= 0) "" else " (%.0f MB)".format(bytes / 1_048_576.0)

/** One line for the current update state, used in the banner and the App window. */
private fun Updater.State.line(): String = when (this) {
    Updater.State.Idle -> "Updates are checked each time you open the app."
    Updater.State.Checking -> "Checking for updates…"
    is Updater.State.UpToDate -> "You're on the latest version."
    is Updater.State.Available -> "Version ${rel.name} is out${mb(rel.sizeBytes)}."
    is Updater.State.Downloading -> "Downloading ${rel.name}… ${(progress * 100).toInt()}%"
    is Updater.State.Ready -> "Version ${rel.name} is ready to install."
    is Updater.State.Installing -> "Installing ${rel.name}… the app will close and update."
    is Updater.State.Failed -> message
}

/** Floating card at the bottom when there's an update to get or install. */
@Composable
fun UpdateBanner(modifier: Modifier = Modifier) {
    val c = LocalContext.current
    val st by Updater.state.collectAsState()
    var hidden by remember { mutableStateOf<Updater.State?>(null) }
    val show = (st is Updater.State.Available || st is Updater.State.Ready || st is Updater.State.Downloading) && hidden != st
    AnimatedVisibility(show, modifier.navigationBarsPadding().padding(12.dp),
        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        Row(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().shadow(14.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp)).background(Ui.Card).padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DownloadGlyph(st is Updater.State.Downloading, Modifier.size(30.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("UPDATE", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Ui.Pink)
                Text(st.line(), fontSize = 14.sp, color = Ui.Text)
                (st as? Updater.State.Downloading)?.let {
                    DownloadBar(it.progress, Modifier.fillMaxWidth().padding(top = 7.dp))
                }
            }
            when (val s = st) {
                is Updater.State.Available -> Text("GET", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Ui.Pink,
                    modifier = Modifier.clip(RoundedCornerShape(50)).bouncyClick { Updater.download(c, s.rel) }.padding(horizontal = 12.dp, vertical = 8.dp))
                is Updater.State.Ready -> Text("INSTALL", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Ui.Pink,
                    modifier = Modifier.clip(RoundedCornerShape(50)).bouncyClick { Updater.install(c) }.padding(horizontal = 12.dp, vertical = 8.dp))
                else -> Unit
            }
            if (st !is Updater.State.Downloading)
                Icon(Icons.Filled.Close, "Later", tint = Ui.Muted, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(50))
                    .bouncyClick { hidden = st }.padding(10.dp))
        }
    }
}

/** The App window: version and updates, and your data (backup / restore). */
@Composable
fun AppSettingsDialog(onDismiss: () -> Unit) {
    val c = LocalContext.current
    val st by Updater.state.collectAsState()
    var confirmRestore by remember { mutableStateOf<android.net.Uri?>(null) }
    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) Backup.export(c, uri).fold(
            { n -> Toast.makeText(c, "Backed up ($n files). Keep this file safe.", Toast.LENGTH_LONG).show() },
            { Toast.makeText(c, "Backup failed: ${it.message}", Toast.LENGTH_LONG).show() })
    }
    val openFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> confirmRestore = uri }

    GameDialog(onDismiss) { Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
        DialogTitle("YaDone")
        Text("Version ${Updater.currentName}", fontSize = 14.sp, color = Ui.Muted)

        Spacer(Modifier.height(16.dp))
        SectionLabel("Look")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(DayNight.AUTO to "Auto", DayNight.DAY to "Day", DayNight.NIGHT to "Night").forEach { (m, label) ->
                Pill(label, DayNight.mode == m) { DayNight.set(c, m) }
            }
        }
        Text("Auto: day look from 6 am, night look from 5 pm.", fontSize = 13.sp, color = Ui.Muted, modifier = Modifier.padding(top = 6.dp))

        Spacer(Modifier.height(16.dp))
        SectionLabel("Silent mode")
        LaunchedEffect(Unit) { AlertPrefs.load(c) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Ring anyway", AlertPrefs.bypassSilent) { AlertPrefs.setBypassSilent(c, true) }
            Pill("Stay quiet", !AlertPrefs.bypassSilent) { AlertPrefs.setBypassSilent(c, false) }
        }
        Text(if (AlertPrefs.bypassSilent) "Task alerts ring even when your phone is on silent or vibrate, at alarm volume."
            else "When your phone is on silent, task alerts show on screen without sound.",
            fontSize = 13.sp, color = Ui.Muted, modifier = Modifier.padding(top = 6.dp))

        Spacer(Modifier.height(16.dp))
        SectionLabel("Home screen widgets")
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Upcoming task" to UpcomingWidget::class.java, "Today's tasks" to TodayWidget::class.java, "Characters" to CharactersWidget::class.java)
                .forEach { (label, k) ->
                    Pill(label, false) {
                        if (!Widgets.pin(c, k)) Toast.makeText(c, "Long-press your home screen, choose Widgets, then YaDone.", Toast.LENGTH_LONG).show()
                    }
                }
        }
        Text("Tap one to add it, or long-press your home screen and choose Widgets.", fontSize = 13.sp, color = Ui.Muted,
            modifier = Modifier.padding(top = 6.dp))

        Spacer(Modifier.height(16.dp))
        SectionLabel("Updates")
        Text(st.line(), fontSize = 14.sp, color = Ui.Text)
        (st as? Updater.State.Downloading)?.let {
            DownloadBar(it.progress, Modifier.fillMaxWidth().padding(top = 9.dp))
        }
        Spacer(Modifier.height(10.dp))
        val busy = st is Updater.State.Checking || st is Updater.State.Downloading || st is Updater.State.Installing
        when (val s = st) {
            is Updater.State.Available -> BigButton("Download ${s.rel.name}", { Updater.download(c, s.rel) }, icon = Icons.Filled.Download)
            is Updater.State.Ready -> BigButton("Install ${s.rel.name}", { Updater.install(c) }, icon = Icons.Filled.SystemUpdate)
            else -> BigButton(if (busy) "Please wait…" else "Check for updates", { if (!busy) Updater.check(c) }, icon = Icons.Filled.Refresh)
        }
        Spacer(Modifier.height(8.dp))
        BigButton("Reinstall update", { if (!busy) Updater.reinstall(c) }, dark = false, icon = Icons.Filled.Replay)
        Text("Downloads the newest version again and installs it over this one. Use it if the app acts up after an update. " +
            "Your tasks are kept.", fontSize = 12.sp, color = Ui.Muted, modifier = Modifier.padding(top = 6.dp))

        Spacer(Modifier.height(18.dp))
        SectionLabel("Your data")
        Text("Updates never erase your tasks. Your data is also kept safe from uninstalling in three ways:", fontSize = 13.sp, color = Ui.Muted)
        Text("• A copy is saved every day to Downloads/YaDone on your phone. That folder stays even if the app is deleted.\n" +
            "• Android's Google backup brings it back when you install again (if Google backup is on).\n" +
            "• Back up below saves a file wherever you like.", fontSize = 13.sp, lineHeight = 18.sp, color = Ui.Muted,
            modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Back up", { saveTo.launch("YaDone backup ${LocalDate.now()}.zip") }, Modifier.weight(1f), icon = Icons.Filled.Backup)
            BigButton("Restore", { openFrom.launch(arrayOf("application/zip", "application/octet-stream")) }, Modifier.weight(1f),
                dark = false, icon = Icons.Filled.Restore)
        }
        Spacer(Modifier.height(14.dp))
        BigButton("Close", onDismiss, dark = false)
    } }

    confirmRestore?.let { uri ->
        GameDialog({ confirmRestore = null }) {
            DialogTitle("Restore backup?")
            Spacer(Modifier.height(8.dp))
            Text("Everything in the app now is replaced by the backup: tasks, characters, places and settings. The app restarts.",
                fontSize = 15.sp, color = Ui.Text)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Cancel", { confirmRestore = null }, Modifier.weight(1f), dark = false)
                BigButton("Restore", {
                    confirmRestore = null
                    Backup.restore(c, uri).onFailure { Toast.makeText(c, it.message ?: "Couldn't restore that file.", Toast.LENGTH_LONG).show() }
                }, Modifier.weight(1f))
            }
        }
    }
}

/**
 * Download mark: arrows drop one after another into a tray while downloading; a single arrow
 * bobs gently when an update is waiting.
 */
@Composable
fun DownloadGlyph(active: Boolean, modifier: Modifier = Modifier, color: Color = Ui.Pink) {
    val t = rememberInfiniteTransition(label = "dl")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(if (active) 900 else 1600, easing = LinearEasing)), label = "p")
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width; val h = size.height
        val sw = w * 0.11f
        // tray
        val trayY = h * 0.86f
        val tray = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.14f, h * 0.66f); lineTo(w * 0.14f, trayY); lineTo(w * 0.86f, trayY); lineTo(w * 0.86f, h * 0.66f)
        }
        drawPath(tray, color, style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round))
        val top = -h * 0.55f; val bottom = h * 0.30f      // arrow travel, in its own frame
        fun arrow(p: Float, alpha: Float) {
            val y = top + (bottom - top) * p
            val cx = w / 2f
            val len = h * 0.46f
            val head = w * 0.2f
            val a = color.copy(alpha = alpha)
            val st = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round)
            drawLine(a, androidx.compose.ui.geometry.Offset(cx, y), androidx.compose.ui.geometry.Offset(cx, y + len), sw,
                cap = androidx.compose.ui.graphics.StrokeCap.Round)
            val tip = y + len
            drawPath(androidx.compose.ui.graphics.Path().apply {
                moveTo(cx - head, tip - head); lineTo(cx, tip); lineTo(cx + head, tip - head)
            }, a, style = st)
        }
        clipRect(0f, 0f, w, trayY - sw * 0.2f) {
            if (active) {
                // two arrows, half a cycle apart: one dropping in, the next right behind it
                for (k in 0..1) {
                    val p = (phase + k * 0.5f) % 1f
                    val fade = when { p < 0.15f -> p / 0.15f; p > 0.8f -> (1f - p) / 0.2f; else -> 1f }
                    arrow(p, fade.coerceIn(0f, 1f))
                }
            } else {
                val bob = (kotlin.math.sin(phase * 2 * Math.PI).toFloat() + 1f) / 2f
                arrow(0.55f + bob * 0.12f, 1f)
            }
        }
    }
}

/** Progress line: glides to each new value, with a light sweep running along the filled part and a glowing head. */
@Composable
fun DownloadBar(progress: Float, modifier: Modifier = Modifier, color: Color = Ui.Pink) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(450, easing = FastOutSlowInEasing), label = "bar")
    val t = rememberInfiniteTransition(label = "sweep")
    val sweep by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "s")
    val pulse by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "g")
    androidx.compose.foundation.Canvas(modifier.height(8.dp)) {
        val h = size.height; val r = androidx.compose.ui.geometry.CornerRadius(h / 2f)
        drawRoundRect(Ui.hair(0x33), cornerRadius = r)
        val fw = (size.width * p).coerceAtLeast(h)
        drawRoundRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFFB03AE0), color), endX = fw),
            size = androidx.compose.ui.geometry.Size(fw, h), cornerRadius = r)
        // moving highlight inside the filled part
        clipRect(0f, 0f, fw, h) {
            val band = h * 6f
            val x = -band + (fw + band * 2) * sweep
            drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), startX = x, endX = x + band))
        }
        // glowing head
        val c = androidx.compose.ui.geometry.Offset(fw - h / 2f, h / 2f)
        drawCircle(color.copy(alpha = 0.35f * pulse), radius = h * 1.4f, center = c)
        drawCircle(Color.White.copy(alpha = 0.9f), radius = h * 0.42f, center = c)
    }
}
