package com.yadone.app

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AColor
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PhoneCallback
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT),
        )
        DayNight.load(this)
        CategoryStore.all(this)
        GiverStore.all(this)
        GiverStore.migrate(this)
        Geo.sync(this)
        // set every alarm again: Android drops them all when an app is force-stopped or its data is restored
        Scheduler.rescheduleAll(this)
        Widgets.refresh(this)
        // not again when the screen is rebuilt or reopened from Recents
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) takeRoute(intent)
        setContent { AppTheme { App() } }
    }

    // leaving the app with an update downloaded: install it now if Android lets us do it without a tap
    override fun onStop() {
        super.onStop()
        Backup.autoBackup(this)
        Updater.installIfQuiet(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeRoute(intent)
    }

    private fun takeRoute(i: Intent?) {
        val id = i?.getLongExtra(EXTRA_ROUTE, -1L) ?: -1L
        if (id != -1L) Route.focus.value = id
        i?.getStringExtra(Open.WHAT)?.let { Open.flow.value = Open.Req(it, i.getLongExtra(Open.ID, 0L)) }
    }

    companion object {
        const val EXTRA_ROUTE = "route"
    }
}

private val timeFmt = DateTimeFormatter.ofPattern("h:mm a")
private val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM")

fun Reminder.whenLabel(): String = when (repeat) {
    Repeat.NONE -> date.format(dateFmt)
    Repeat.WEEKLY -> "Every " + date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
    else -> repeat.label
}

private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

@Composable
fun App() {
    val c = LocalContext.current
    var editing by remember { mutableStateOf<Reminder?>(null) }
    var showSetup by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<Reminder?>(null) }
    var splash by rememberSaveable { mutableStateOf(Route.focus.value == null && Open.flow.value == null) }
    val routeTo by Route.focus.collectAsState()
    // Set destination from an alert: go straight to the map.
    LaunchedEffect(routeTo) { if (routeTo != null) { editing = null; asking = null; showSetup = false; splash = false } }
    BackHandler(enabled = editing != null) { editing = null }
    // First launch: after the splash, ask whether to read the user guide; the setup screen waits until that's done.
    var offerGuide by remember { mutableStateOf(!prefs(c).getBoolean("guide_offered", false)) }
    var guideRequest by remember { mutableIntStateOf(0) }
    var setupAfterGuide by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!prefs(c).getBoolean("onboarded", false)) {
            prefs(c).edit().putBoolean("onboarded", true).apply()
            if (setupMissing(c) > 0) { if (offerGuide) setupAfterGuide = true else showSetup = true }
        }
    }
    fun guideAnswered(read: Boolean) {
        offerGuide = false
        prefs(c).edit().putBoolean("guide_offered", true).apply()
        if (read) guideRequest++
        else if (setupAfterGuide) { setupAfterGuide = false; showSetup = true }
    }

    fun newTask(place: Geo.Place?, giverId: Long?, catId: String?) {
        val t = LocalDateTime.now().plusMinutes(5)
        val draft = Reminder(
            id = System.currentTimeMillis(), callerName = "", hour = t.hour, minute = t.minute, date = t.toLocalDate(),
            placeName = place?.name, lat = place?.lat, lng = place?.lng,
            kind = if (place != null) TaskKind.PLACE else TaskKind.NORMAL,
            trigger = if (place != null) Trigger.ARRIVE else Trigger.TIME,
        )
        val d = draft.copy(catId = catId)
        val g = giverId?.let { id -> GiverStore.get(c, id) }
        when {
            g != null -> editing = d.withGiver(g)                  // made from inside a character's page
            giverId == 0L -> editing = d.mine()                   // made from inside My tasks
            GiverStore.all(c).isEmpty() -> editing = d.mine()     // nobody to pick: it's your own task
            else -> asking = d                                    // ask "who gave you this task?"
        }
    }

    // opened from a widget
    val opened by Open.flow.collectAsState()
    var touched by remember { mutableStateOf(false) } // something was typed or changed in the open editor
    var forMap by remember { mutableStateOf<Open.Req?>(null) }
    LaunchedEffect(opened) {
        val o = opened ?: return@LaunchedEffect
        Open.flow.value = null
        splash = false
        if (editing != null && touched) { // don't throw away what you were typing
            Toast.makeText(c, "Save or close this task first", Toast.LENGTH_SHORT).show(); return@LaunchedEffect
        }
        editing = null; asking = null; showSetup = false
        forMap = o // the map side also closes whatever it had open
        if (o.what == Open.NEW) newTask(null, null, null)
    }

    var lastEditing by remember { mutableStateOf<Reminder?>(null) }
    editing?.let { lastEditing = it }
    Box(Modifier.fillMaxSize()) {
        MapScreen(onEdit = { editing = it }, onNew = { p, g, cat -> newTask(p, g, cat) }, onSetup = { showSetup = true },
            guideRequest = guideRequest, open = forMap, onOpened = { forMap = null },
            onGuideClosed = { if (setupAfterGuide) { setupAfterGuide = false; showSetup = true } })
        AnimatedVisibility(
            editing != null,
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it / 3 } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(240)) { it / 3 } + fadeOut(tween(200)),
        ) {
            lastEditing?.let { r -> key(r.id) { EditScreen(r, onTouched = { touched = it }, onDone = { editing = null }) } }
        }
        if (splash) Splash { splash = false }
        else if (editing == null) UpdateBanner(Modifier.align(Alignment.BottomCenter))
    }
    LaunchedEffect(splash) { if (!splash) Updater.autoCheck(c) }
    // "I have a backup" on the welcome box: pick the file (e.g. Downloads/YaDone) and load it; the app restarts
    val restoreFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            prefs(c).edit().putBoolean("guide_offered", true).commit()
            Backup.restore(c, uri).onFailure { Toast.makeText(c, it.message ?: "Couldn't restore that file.", Toast.LENGTH_LONG).show() }
        }
    }
    if (offerGuide && !splash && routeTo == null) WelcomeGuideDialog(onYes = { guideAnswered(true) }, onNo = { guideAnswered(false) },
        onRestore = { restoreFrom.launch(arrayOf("application/zip", "application/octet-stream")) })
    asking?.let { d ->
        GiverPicker(current = null, onPick = { g -> asking = null; editing = if (g != null) d.withGiver(g) else d.mine() }, onDismiss = { asking = null })
    }
    if (showSetup) SetupDialog { showSetup = false }
}

/* ---------------- Setup checks ---------------- */

private data class Check(val title: String, val why: String, val ok: Boolean, val fix: () -> Unit)

@Composable
private fun rememberChecks(): List<Check> {
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
        tick++
    }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++; Geo.sync(c) }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName)))
        tick++; Geo.sync(c)
    }
    val pkg = Uri.parse("package:" + c.packageName)
    return remember(tick) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val pm = c.getSystemService(PowerManager::class.java)
        listOf(
            Check("Notifications", "Needed to show task alerts.",
                c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            Check("Full-screen alerts", "Lets a due task fill the screen, even when locked.",
                Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()) {
                c.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg))
            },
            Check("Exact alarms", "Rings at the exact minute.", Scheduler.canExact(c)) {
                c.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg))
            },
            Check("No battery limits", "Stops the phone from blocking alerts to save battery.",
                pm.isIgnoringBatteryOptimizations(c.packageName)) {
                c.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg))
            },
            Check("Location", "Shows you on the map and measures distance to tasks.", Geo.hasFine(c)) {
                locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            },
            Check("Location all the time", "Needed for \"when I get there\" alerts. Choose \"Allow all the time\".", Geo.hasBackground(c)) {
                if (!Geo.hasFine(c)) locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                else bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            },
        )
    }
}

/** How many setup items are still off (used by the nag at the top of the list). */
fun setupMissing(c: Context): Int {
    val nm = c.getSystemService(NotificationManager::class.java)
    val pm = c.getSystemService(PowerManager::class.java)
    return listOf(
        c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent(),
        Scheduler.canExact(c),
        pm.isIgnoringBatteryOptimizations(c.packageName),
        Geo.hasFine(c),
        Geo.hasBackground(c),
    ).count { !it }
}

@Composable
private fun CheckRows(checks: List<Check>) {
    checks.forEach { ck ->
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (ck.ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline, null,
                tint = if (ck.ok) Ui.Good else Color(0xFFD9480F))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(ck.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Ui.Text)
                Text(ck.why, fontSize = 13.sp, color = Ui.Muted)
            }
            if (!ck.ok) {
                Box(
                    Modifier.bouncyClick { runCatching { ck.fix() } }.clip(RoundedCornerShape(50)).background(Ui.Purple)
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) { Text("ALLOW", color = Color.White, fontSize = 17.sp, fontFamily = Cond, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
fun SetupBanner(onOpen: () -> Unit) {
    val checks = rememberChecks()
    val missing = checks.count { !it.ok }
    if (missing == 0) return
    Spacer(Modifier.height(12.dp))
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ui.Warn).clickable(onClick = onOpen).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.ErrorOutline, null, tint = Color(0xFFD9480F))
        Spacer(Modifier.width(10.dp))
        Text("$missing setting${if (missing > 1) "s" else ""} could stop calls from ringing. Tap to fix.",
            fontSize = 14.sp, color = Ui.Text, modifier = Modifier.weight(1f))
    }
}

@Composable
fun SetupDialog(onDismiss: () -> Unit) {
    val checks = rememberChecks()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Ui.Sheet,
        title = { Text(if (checks.all { it.ok }) "ALL SET" else "FINISH SETUP", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 30.sp) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { CheckRows(checks) } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

/* ---------------- Editor ---------------- */

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditScreen(initial: Reminder, onTouched: (Boolean) -> Unit = {}, onDone: () -> Unit) {
    DisposableEffect(Unit) { onDispose { AlertSounds.stopPreview() } }
    val c = LocalContext.current
    var r by remember { mutableStateOf(initial) }
    val isNew = remember { ReminderStore.get(c, initial.id) == null }
    var showTime by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var itemDraft by remember { mutableStateOf("") }
    LaunchedEffect(r, itemDraft) { onTouched(r != initial || itemDraft.isNotBlank()) }
    fun withDraft(x: Reminder) = if (x.kind == TaskKind.CHECKLIST && itemDraft.isNotBlank()) x.copy(items = x.items + CheckItem(itemDraft.trim())) else x

    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Geo.sync(c)
        if (!granted) {
            Toast.makeText(c, "Set location to \"Allow all the time\" so arrival alerts work", Toast.LENGTH_LONG).show()
            c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName)))
        }
    }

    fun save() {
        if (r.callerName.isBlank()) {
            Toast.makeText(c, "Give the task a title", Toast.LENGTH_SHORT).show(); return
        }
        // what happened to the task while the editor was open (it rang, got done) stays, unless its time changed
        val live = if (isNew) null else ReminderStore.get(c, initial.id) ?: initial
        val n = withDraft(r).copy(enabled = true, callerName = r.callerName.trim(), status = Status.PENDING).tidied().let { x ->
            val sameTrip = live != null && x.isLeave && live.isLeave && x.travel == live.travel && x.readyMin == live.readyMin && x.lat == live.lat && x.lng == live.lng
            if (live == null) x else x.copy(doneAt = live.doneAt, skippedAt = live.skippedAt, rangAt = live.rangAt, since = live.since,
                leftFor = if (sameTrip && x.sameTimes(live)) live.leftFor else 0L)
        }.retimed(live)
        val sameTime = live != null && n.sameTimes(live)
        if (n.kind == TaskKind.CHECKLIST && n.items.isEmpty()) {
            Toast.makeText(c, "Add at least one item to the checklist", Toast.LENGTH_SHORT).show(); return
        }
        if ((n.kind == TaskKind.PLACE || n.isLeave) && !n.hasPlace) {
            Toast.makeText(c, "Choose the place, or make it a Normal task", Toast.LENGTH_SHORT).show(); return
        }
        if (n.kind == TaskKind.MULTI && n.stops.size < 2) {
            Toast.makeText(c, "Add at least 2 places, or make it a Location task", Toast.LENGTH_SHORT).show(); return
        }
        val at = if (n.usesTime) n.nextAt() else null
        if (at == null && sameTime && live!!.status == Status.PENDING) {
            // its time has passed and you only changed the words: keep it on the list as it is
            ReminderStore.save(c, n.copy(enabled = live.enabled)); Geo.sync(c); AlertSounds.stopPreview()
            Toast.makeText(c, "Saved", Toast.LENGTH_SHORT).show()
            onDone(); return
        }
        if (n.usesTime && at == null) {
            Toast.makeText(c, "That time has already passed. Pick a later time.", Toast.LENGTH_SHORT).show()
            return
        }
        if (initial.photo != null && initial.photo != n.photo) File(initial.photo).delete()
        ReminderStore.save(c, n)
        Scheduler.schedule(c, n, keepWaiting = sameTime) // a running snooze or check-in survives a change of words
        if (n.isLeave) Leave.refresh(c, n.id)
        Geo.sync(c)
        if (n.hasPlace && Route.activeId(c) == null) Route.setActive(c, n.id)
        AlertSounds.stopPreview()
        val whenText = at?.let {
            LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE h:mm a"))
        }
        Toast.makeText(c, if (n.isLeave) {
            val go = n.leaveAt(at!!)
            if (go <= System.currentTimeMillis()) "Task set. You need to leave now!" else "Task set. Leave about ${AskLater.label(go)}"
        } else when (n.trigger) {
            Trigger.TIME -> "Task set. Alert $whenText"
            Trigger.ARRIVE -> if (n.isMulti) "Task set. Alert $whenText; done after all ${n.stops.size} places"
                else "Task set. Alert $whenText; done when you reach ${n.placeName ?: "the place"}"
            Trigger.BOTH -> "Task set. Done $whenText or when you reach ${n.placeName ?: "the place"}"
        }, Toast.LENGTH_SHORT).show()
        if (n.usesPlace && !Geo.hasBackground(c)) {
            if (Geo.hasFine(c)) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            else Toast.makeText(c, "Allow location in setup so arriving can mark tasks done", Toast.LENGTH_LONG).show()
        }
        onDone()
    }

    Box(Modifier.fillMaxSize().background(Ui.Sheet).imePadding()) {
    Column(Modifier.fillMaxSize().background(Ui.Sheet).verticalScroll(rememberScrollState())) {
        HeroBackground(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 52.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircleIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onDone)
                    Spacer(Modifier.width(12.dp))
                    Text(if (isNew) "NEW TASK" else "EDIT TASK", color = Ui.Text, fontSize = 28.sp, fontFamily = Cond,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (!isNew) CircleIconButton(Icons.Filled.Delete, "Delete", {
                        Scheduler.cancel(c, r.id); ReminderStore.delete(c, r.id)
                        RingService.settled(c, r.id, ringOn = false); Geo.sync(c); onDone()
                    })
                }
                Spacer(Modifier.height(28.dp))
                if (!r.usesTime) {
                    Text("Alerts you on arrival at", color = Ui.Text.copy(alpha = 0.7f), fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp))
                    Text((r.placeName ?: "a place").uppercase(), color = Ui.Text, fontSize = 44.sp, lineHeight = 46.sp, fontFamily = Cond,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                } else {
                Text(if (r.isLeave) "Be there by" else "Alert at", color = Ui.Text.copy(alpha = 0.7f), fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp))
                AnimatedContent(
                    targetState = LocalTime.of(r.hour, r.minute).format(timeFmt),
                    transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
                    label = "heroTime"
                ) { t ->
                    Text(
                        t, color = Ui.Text, fontSize = 72.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.bouncyClick(RoundedCornerShape(12.dp), pressed = 0.96f) { showTime = true }.padding(horizontal = 4.dp),
                        fontFamily = Cond
                    )
                }
                if (r.repeat == Repeat.NONE) {
                    Text(r.date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")), color = Ui.Text.copy(alpha = 0.8f),
                        fontSize = 16.sp, modifier = Modifier.padding(start = 4.dp))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 4.dp)) {
                    if (r.repeat == Repeat.NONE || r.repeat == Repeat.WEEKLY) {
                        Row(
                            Modifier.height(34.dp).bouncyClick(RoundedCornerShape(8.dp)) { showDate = true }.background(Ui.Pink)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Event, null, tint = Ui.Text, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (r.repeat == Repeat.NONE) r.date.format(dateFmt)
                                else r.date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() } + "s",
                                color = Ui.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Box(
                        Modifier.height(34.dp).bouncyClick(RoundedCornerShape(8.dp)) { showTime = true }.background(Ui.Ink.copy(alpha = 0.7f))
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) { Text("Change time", color = Ui.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                }
                }
            }
        }

        // White sheet
        Box(Modifier.fillMaxWidth().background(Ui.HeroEnd)) {
            Column(
                // background, not clip: a clip with two round corners stops taps from landing more than 8192 px down the page
                Modifier.fillMaxWidth().background(Ui.Sheet, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                KindSection(r, onChange = { r = it })
                CallerSection(r, onChange = { r = it })
                Column {
                    SectionLabel("Description")
                    SheetField(r.message, { r = r.copy(message = it.take(600)) }, "What needs doing? Notes, steps, what to bring...",
                        singleLine = false, minLines = 3,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                    Text("Optional. Shows on the task card, the alert and the notification.  ${r.message.length}/600",
                        fontSize = 13.sp, color = Ui.Muted, modifier = Modifier.padding(top = 6.dp))
                }
                if (r.kind == TaskKind.CHECKLIST) ChecklistSection(r, itemDraft, { itemDraft = it }, onChange = { r = it })
                if (r.kind != TaskKind.NORMAL && r.kind != TaskKind.CHECKLIST) PlaceSection(r, onChange = { r = it })
                MissionSection(r, onChange = { r = it })

                if (r.usesTime) Column {
                    SectionLabel("Repeat")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Repeat.entries.forEach { rp -> Pill(rp.label, r.repeat == rp) { r = r.copy(repeat = rp) } }
                    }
                }

                if (r.usesTime) Column(Modifier.animateContentSize(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))) {
                    SectionLabel("When")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AnimatedVisibility(
                            visible = r.repeat == Repeat.NONE || r.repeat == Repeat.WEEKLY,
                            modifier = Modifier.weight(1f),
                            enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()
                        ) {
                            WhenTile(
                                Icons.Filled.Event,
                                if (r.repeat == Repeat.WEEKLY) "Day" else "Date",
                                if (r.repeat == Repeat.WEEKLY) r.date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() } + "s"
                                else r.date.format(DateTimeFormatter.ofPattern("EEE, d MMM")),
                            ) { showDate = true }
                        }
                        WhenTile(Icons.Filled.Schedule, "Time", LocalTime.of(r.hour, r.minute).format(timeFmt), Modifier.weight(1f)) { showTime = true }
                    }
                    Spacer(Modifier.height(10.dp))
                    val next = r.retimed(if (isNew) null else initial).nextAt()
                    val kept = next == null && !isNew && r.sameTimes(initial)
                    AnimatedContent(
                        targetState = when {
                            kept -> "Its time has passed. You can still save other changes, or pick a later time to be alerted again."
                            next == null -> "That time has already passed. Pick a later date or time."
                            r.isLeave -> r.leaveAt(next).let { go ->
                                if (!r.hasPlace || r.travelMin == 0) "Choose the place and I'll work out when to leave."
                                else if (go <= System.currentTimeMillis()) "You'd need to leave now to make it."
                                else "Leave about ${AskLater.label(go)}. I check again as it gets closer." +
                                    (if (r.repeat != Repeat.NONE) " ${r.repeat.label}." else "") }
                            else -> "Alerts you " + LocalDateTime.ofInstant(Instant.ofEpochMilli(next), ZoneId.systemDefault())
                                .format(DateTimeFormatter.ofPattern("EEEE, d MMMM 'at' h:mm a")) +
                                (if (r.repeat != Repeat.NONE) ", then ${r.repeat.label.lowercase()}" else "")
                        },
                        transitionSpec = { (fadeIn(tween(220)) + slideInVertically { it / 2 }) togetherWith fadeOut(tween(120)) },
                        label = "summary"
                    ) { txt ->
                        Text(txt, fontSize = 14.sp, color = if (next == null && !kept) Color(0xFFD9480F) else Ui.Muted)
                    }
                }
                Column {
                    var pickGiver by remember { mutableStateOf(false) }
                    SectionLabel("Given by")
                    Row(
                        Modifier.fillMaxWidth().bouncyClick(RoundedCornerShape(16.dp), pressed = 0.97f) { pickGiver = true }
                            .background(Ui.Tile, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GiverBadge(r.giverLabel, r.giverInitials, r.giverColor, size = 40)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.giverLabel, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ui.Text,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (r.isMine) "My own task" else "Gave you this task", fontSize = 13.sp, color = Ui.Muted)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("CHANGE", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Ui.Pink)
                    }
                    if (pickGiver) GiverPicker(current = r.giverId, onPick = { g -> r = if (g != null) r.withGiver(g) else r.mine(); pickGiver = false },
                        onDismiss = { pickGiver = false })
                }
                Column {
                    SectionLabel("Alert sound")
                    SoundPicker(r.sound) { r = r.copy(sound = it) }
                    Spacer(Modifier.height(6.dp))
                    Text("Tap ▶ to listen, tap a row to choose it. It rings until you act on the alert.", fontSize = 13.sp, color = Ui.Muted)
                }
                Column {
                    SectionLabel("If I miss the alert")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Pill("Don't alert again", r.retries == 0) { r = r.copy(retries = 0) }
                        Pill("Alert 2 more times", r.retries == 2) { r = r.copy(retries = 2) }
                        Pill("Keep trying (5)", r.retries == 5) { r = r.copy(retries = 5) }
                    }
                    AnimatedVisibility(r.retries > 0, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        Column(Modifier.padding(top = 20.dp)) {
                            SectionLabel("Alert again after")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                listOf(2, 5, 10).forEach { m -> Pill("$m minutes", r.retryGapMin == m) { r = r.copy(retryGapMin = m) } }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("Save task", ::save)
                    BigButton("Test alert in 5 seconds", {
                        ReminderStore.setTest(c, withDraft(r).copy(callerName = r.callerName.ifBlank { "Test task" }).tidied())
                        Scheduler.testIn(c, 5)
                        Toast.makeText(c, "Test alert in 5 seconds. Lock the phone to see the full screen.", Toast.LENGTH_LONG).show()
                    }, dark = false, icon = Icons.Filled.NotificationsActive)
                }
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
    // dark strip behind the status bar so its icons stay readable while scrolling
    Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Ui.Ink))
    }

    if (showTime) {
        TimeDialog(r.hour, r.minute, title = if (r.isLeave) "Be there by" else "Set the alert time", onDismiss = { showTime = false }) { h, m -> r = r.copy(hour = h, minute = m); showTime = false }
    }
    if (showDate) {
        val todayUtc = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val ds = rememberDatePickerState(
            initialSelectedDateMillis = maxOf(todayUtc, r.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtc
                override fun isSelectableYear(year: Int) = year >= LocalDate.now().year
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    ds.selectedDateMillis?.let { ms -> r = r.copy(date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()) }
                    showDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } }
        ) { DatePicker(state = ds) }
    }
}

/* ---------------- When: date + time tiles ---------------- */

@Composable
fun WhenTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.fillMaxWidth().bouncyClick(RoundedCornerShape(18.dp), pressed = 0.95f, onClick = onClick).background(Ui.Tile)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(Ui.Purple), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(label.uppercase(), style = Caps, color = Ui.Muted)
        }
        Spacer(Modifier.height(10.dp))
        AnimatedContent(value, transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith fadeOut() }, label = "when") { v ->
            Text(v, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ui.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("Tap to change", fontSize = 12.sp, color = Ui.Muted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(hour: Int, minute: Int, title: String = "Set the alert time", onDismiss: () -> Unit, onSet: (Int, Int) -> Unit) {
    val st = rememberTimePickerState(hour, minute, is24Hour = false)
    var typing by remember { mutableStateOf(false) }
    val view = LocalView.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(28.dp), color = Ui.Sheet, modifier = Modifier.padding(16.dp).widthIn(max = 420.dp)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title.uppercase(), fontSize = 26.sp, fontFamily = Cond, fontWeight = FontWeight.Bold, color = Ui.Text,
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(18.dp))
                AnimatedContent(typing, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "tp") { t ->
                    val colors = TimePickerDefaults.colors(
                        clockDialColor = Ui.Tile, selectorColor = Ui.Purple, timeSelectorSelectedContainerColor = Ui.Purple,
                        timeSelectorSelectedContentColor = Color.White, timeSelectorUnselectedContainerColor = Ui.Tile,
                        periodSelectorSelectedContainerColor = Ui.Purple, periodSelectorSelectedContentColor = Color.White,
                    )
                    if (t) TimeInput(state = st, colors = colors) else TimePicker(state = st, colors = colors)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CircleIconButton(if (typing) Icons.Filled.Schedule else Icons.Filled.Keyboard,
                        if (typing) "Use clock" else "Type the time", { typing = !typing }, light = false)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Cancel", color = Ui.Muted, fontSize = 16.sp) }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier.bouncyClick(strong = true) { onSet(st.hour, st.minute) }.clip(RoundedCornerShape(50))
                            .background(Ui.Purple).padding(horizontal = 22.dp, vertical = 12.dp)
                    ) { Text("Set", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

/* ---------------- Caller name + photo ---------------- */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CallerSection(r: Reminder, onChange: (Reminder) -> Unit) {
    Column {
        SectionLabel("Task")
        SheetField(r.callerName, { onChange(r.copy(callerName = it)) }, "Task title, e.g. Pay electricity bill",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
    }
}

