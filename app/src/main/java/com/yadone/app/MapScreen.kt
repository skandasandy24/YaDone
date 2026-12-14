package com.yadone.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import android.view.Gravity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/* ---------------- look of a category ---------------- */


private val tFmt = DateTimeFormatter.ofPattern("h:mm a")

fun Reminder.timeLabel(): String {
    if (!usesTime) return "On arrival"
    val t = LocalTime.of(hour, minute).format(tFmt)
    return when (repeat) {
        Repeat.NONE -> when (date) {
            LocalDate.now() -> t
            LocalDate.now().plusDays(1) -> "Tmrw $t"
            else -> date.format(DateTimeFormatter.ofPattern("d MMM")) + " " + t
        }
        Repeat.DAILY -> "Daily $t"
        Repeat.WEEKDAYS -> "Weekdays $t"
        Repeat.WEEKLY -> date.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() } + " " + t
    }
}

/** Text on the map: white with a dark outline at night, dark ink with a white halo by day. */
private val outline get() = if (DayNight.day) Shadow(Color(0xE6FFFFFF), androidx.compose.ui.geometry.Offset(0f, 0f), 8f)
    else Shadow(Color(0xCC000000), androidx.compose.ui.geometry.Offset(0f, 3f), 6f)
private val OnMap get() = if (DayNight.day) Color(0xFF1B2236) else Color.White

/* ---------------- the map ---------------- */

private val HYDERABAD = LatLng(17.385, 78.4867)

@Composable
fun GameMap(
    modifier: Modifier = Modifier,
    onReady: (MapLibreMap) -> Unit,
    onMove: () -> Unit,
    onTap: (LatLng) -> Unit,
    onLongPress: (LatLng) -> Unit,
    onStyled: () -> Unit = {},
) {
    val styled by rememberUpdatedState(onStyled)
    val c = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember {
        MapLibre.getInstance(c)
        // texture mode: the map is drawn in step with the rest of the screen, so pins on top don't lag behind
        MapView(c, MapLibreMapOptions.createFromAttributes(c).textureMode(true)).also { it.onCreate(null) }
    }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> {}
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); view.onDestroy() }
    }
    val tap by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLongPress)
    val move by rememberUpdatedState(onMove)
    var ready by remember { mutableStateOf<MapLibreMap?>(null) }
    LaunchedEffect(view) {
        view.getMapAsync { map ->
            map.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = true
                attributionGravity = Gravity.BOTTOM or Gravity.START
                setAttributionMargins(12, 0, 0, 24)
                isTiltGesturesEnabled = true
            }
            map.cameraPosition = CameraPosition.Builder().target(HYDERABAD).zoom(12.0).build()
            map.setStyle(Style.Builder().fromUri(mapStyleUri())) { Route.install(map); Pois.install(view.context, map); styled(); move() }
            map.addOnCameraMoveListener { move() }
            map.addOnCameraIdleListener { move() }
            map.addOnMapClickListener { tap(it); true }
            map.addOnMapLongClickListener { long(it); true }
            onReady(map)
            ready = map
        }
    }
    // Day map by day, night map at night: follows the app-wide look.
    val day = DayNight.day
    var applied by remember { mutableStateOf(mapStyleUri()) }
    LaunchedEffect(ready, day) {
        val map = ready ?: return@LaunchedEffect
        val next = mapStyleUri()
        if (next != applied) {
            applied = next
            map.setStyle(Style.Builder().fromUri(next)) { Route.install(map); Pois.install(view.context, map); styled(); move() }
        }
    }
    AndroidView({ view }, modifier)
}

private fun mapStyleUri() = if (DayNight.day) "asset://map_style_day.json" else "asset://map_style.json"

/* ---------------- main screen ---------------- */

private enum class Pane { LIST, COMPLETED, PLACES }

@SuppressLint("MissingPermission")
@Composable
/** onNew(place, giverId, catId): giverId null = ask who gave it, 0 = my own task. */
fun MapScreen(
    onEdit: (Reminder) -> Unit, onNew: (Geo.Place?, Long?, String?) -> Unit, onSetup: () -> Unit,
    guideRequest: Int = 0, onGuideClosed: () -> Unit = {},
) {
    val c = LocalContext.current
    val density = LocalDensity.current
    val list by ReminderStore.flow(c).collectAsState()
    val places by SavedPlaces.flow.collectAsState()
    LaunchedEffect(Unit) { SavedPlaces.all(c) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }

    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var camTick by remember { mutableIntStateOf(0) }
    var me by remember { mutableStateOf<Location?>(null) }
    var centeredOnce by remember { mutableStateOf(false) }
    var panelOpen by remember { mutableStateOf(true) }
    var pane by remember { mutableStateOf(Pane.LIST) }
    // Whose tasks the Tasks screen shows: null = everyone, 0 = mine, otherwise a character's id.
    var who by remember { mutableStateOf<Long?>(null) }
    val cats by CategoryStore.flow.collectAsState()
    val givers by GiverStore.flow.collectAsState()
    var giverEdit by remember { mutableStateOf<Giver?>(null) }
    var giverNew by remember { mutableStateOf(false) }
    LaunchedEffect(givers) { if (who != null && who != 0L && givers.none { it.id == who }) who = null }
    LaunchedEffect(Unit) { CategoryStore.all(c); GiverStore.all(c) }
    var catEdit by remember { mutableStateOf<Category?>(null) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    // the tasks screen's show/hide state: the task card waits until it has fully closed
    val panelState = remember { androidx.compose.animation.core.MutableTransitionState(panelOpen) }
    var tilted by remember { mutableStateOf(false) }
    var dropMode by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var music by remember { mutableStateOf(Sounds.musicOn(c)) }
    var guide by remember { mutableStateOf(false) }
    var appWindow by remember { mutableStateOf(false) }
    var spotsOpen by remember { mutableStateOf(false) }
    // opened from outside (the first-launch "read the guide?" question)
    LaunchedEffect(guideRequest) { if (guideRequest > 0) guide = true }
    fun closeGuide() { guide = false; onGuideClosed() }
    var styleReady by remember { mutableStateOf(false) }
    var styleGen by remember { mutableIntStateOf(0) } // bumps when the day/night map swaps in
    var waypointId by remember { mutableStateOf(Route.activeId(c)) }
    var routeM by remember { mutableStateOf<Double?>(null) }
    fun setWaypoint(id: Long?) { waypointId = id; Route.setActive(c, id) }
    val selected = list.find { it.id == selectedId }
    LaunchedEffect(list) { if (waypointId == null) waypointId = Route.activeId(c) }
    // a route target that isn't a saved task: the test alert's task, or one of your places
    var extraWp by remember { mutableStateOf<Reminder?>(null) }
    // your places: long-press menu, edit dialog, tapped place
    var dropped by remember { mutableStateOf<LatLng?>(null) }
    var droppedName by remember { mutableStateOf("") }
    var placeEdit by remember { mutableStateOf<Pair<SavedPlaces.P?, LatLng>?>(null) }
    var placeOpen by remember { mutableStateOf<SavedPlaces.P?>(null) }
    var addPlace by remember { mutableStateOf(false) }
    val wp = list.find { it.id == waypointId && it.hasPlace && !it.isDone && !it.isFailed }
        ?: extraWp?.takeIf { it.id == waypointId && it.hasPlace }

    // ---- location ----
    var hasLoc by remember { mutableStateOf(Geo.hasFine(c)) }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasLoc = Geo.hasFine(c)
        if (hasLoc) Geo.sync(c)
    }
    LaunchedEffect(Unit) {
        if (!hasLoc) locPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(hasLoc, owner) {
        if (!hasLoc) return@DisposableEffect onDispose {}
        val client = LocationServices.getFusedLocationProviderClient(c)
        val cb = object : LocationCallback() {
            override fun onLocationResult(r: LocationResult) { r.lastLocation?.let { me = it } }
        }
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 4000).setMinUpdateIntervalMillis(2000).build()
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) client.requestLocationUpdates(req, cb, Looper.getMainLooper())
            if (e == Lifecycle.Event.ON_PAUSE) client.removeLocationUpdates(cb)
        }
        owner.lifecycle.addObserver(obs)
        client.lastLocation.addOnSuccessListener { if (it != null && me == null) me = it }
        onDispose { owner.lifecycle.removeObserver(obs); client.removeLocationUpdates(cb) }
    }
    LaunchedEffect(map, me) {
        val m = map ?: return@LaunchedEffect
        val l = me ?: return@LaunchedEffect
        if (!centeredOnce) {
            centeredOnce = true
            m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(l.latitude, l.longitude), 15.0), 1200)
        }
    }

    // ---- waypoint route: refetched when the target changes or you move ~60 m ----
    val meKey = me?.let { "%.4f,%.4f".format(it.latitude, it.longitude) }
    LaunchedEffect(map, styleReady, styleGen, wp?.id, wp?.lat, wp?.lng, meKey) {
        val m = map ?: return@LaunchedEffect
        if (!styleReady) return@LaunchedEffect
        val l = me
        if (wp == null || l == null) { Route.show(m, null); routeM = null; return@LaunchedEffect }
        suspend fun get() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            Route.fetch(l.latitude, l.longitude, wp.lat!!, wp.lng!!)
        }
        var path = get()
        Route.show(m, path)
        routeM = path.meters
        // no server answered: keep the straight line only until a road route comes through
        var tries = 0
        while (!path.road && tries++ < 20) {
            kotlinx.coroutines.delay(15_000)
            path = get()
            if (path.road) { Route.show(m, path); routeM = path.meters }
        }
    }

    // ---- music ----
    DisposableEffect(owner, music) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME && music) Sounds.startMusic(c)
            if (e == Lifecycle.Event.ON_PAUSE) Sounds.pauseMusic()
        }
        owner.lifecycle.addObserver(obs)
        if (music && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) Sounds.startMusic(c) else if (!music) Sounds.pauseMusic()
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    fun flyTo(r: Reminder) {
        val m = map ?: return
        if (r.hasPlace) m.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder().target(LatLng(r.lat!!, r.lng!!)).zoom(16.0).tilt(if (tilted) 55.0 else 0.0).build()
            ), 900
        )
    }

    fun select(r: Reminder?) {
        selectedId = r?.id
        if (r != null) {
            Sounds.sfx(c, Sounds.POP)
            // only tasks with a place go to the map; the rest open over the tasks screen
            if (r.hasPlace) { panelOpen = false; flyTo(r); setWaypoint(r.id) }
        }
    }

    /** Set destination: draw the route in the app and frame you and the place together. */
    fun showRoute(r: Reminder) {
        if (!r.hasPlace) return
        Sounds.sfx(c, Sounds.POP)
        setWaypoint(r.id)
        selectedId = null
        panelOpen = false
        val m = map ?: return
        val l = me
        if (l != null && Geo.distanceM(l.latitude, l.longitude, r.lat!!, r.lng!!) > 150f) {
            val b = LatLngBounds.Builder().include(LatLng(l.latitude, l.longitude)).include(LatLng(r.lat, r.lng)).build()
            m.animateCamera(CameraUpdateFactory.newLatLngBounds(b, 70, 420, 70, 260), 900)
        } else flyTo(r)
    }

    // ---- Set destination from an alert ----
    val routeTo by Route.focus.collectAsState()
    LaunchedEffect(routeTo, list, styleReady, styleGen) {
        val id = routeTo ?: return@LaunchedEffect
        if (!styleReady) return@LaunchedEffect
        val r = list.find { it.id == id } ?: ReminderStore.get(c, id)?.also { extraWp = it }
        Route.focus.value = null
        if (r == null || !r.hasPlace) {
            Toast.makeText(c, "This task has no place to route to", Toast.LENGTH_SHORT).show(); return@LaunchedEffect
        }
        showRoute(r)
    }

    fun recenter() {
        val m = map ?: return
        val l = me
        if (l == null) {
            if (!hasLoc) locPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            else Toast.makeText(c, "Finding you...", Toast.LENGTH_SHORT).show()
            return
        }
        m.animateCamera(CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder().target(LatLng(l.latitude, l.longitude)).zoom(16.0).bearing(0.0).tilt(if (tilted) 55.0 else 0.0).build()), 800)
    }

    fun toggle3d() {
        val m = map ?: return
        tilted = !tilted
        Route.set3d(m, tilted)
        val cp = m.cameraPosition
        m.animateCamera(CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder(cp).tilt(if (tilted) 55.0 else 0.0).zoom(if (tilted) maxOf(cp.zoom, 16.0) else cp.zoom).build()), 700)
    }

    fun dropAt(ll: LatLng) {
        dropMode = false
        Sounds.sfx(c, Sounds.POP)
        dropped = ll; droppedName = ""
        Geo.nameOf(c, ll.latitude, ll.longitude) { name ->
            android.os.Handler(Looper.getMainLooper()).post { if (dropped == ll) droppedName = name }
        }
    }

    fun routeToPlace(p: SavedPlaces.P) {
        val r = Reminder(id = PLACE_ROUTE_ID, callerName = p.name, lat = p.lat, lng = p.lng, placeName = p.name)
        extraWp = r
        showRoute(r)
    }

    fun routeToSpot(s: Spot) {
        val r = Reminder(id = SPOT_ROUTE_ID, callerName = s.name, lat = s.lat, lng = s.lng, placeName = s.name)
        spotsOpen = false
        extraWp = r
        showRoute(r)
    }

    fun finish(r: Reminder, ok: Boolean) {
        if (ok) Missions.complete(c, r.id) else Missions.fail(c, r.id)
        if (r.id == waypointId) setWaypoint(null)
        selectedId = null
        banner = ok to r.title
        Sounds.sfx(c, if (ok) Sounds.PASS else Sounds.FAIL)
    }

    BackHandler(guide) { closeGuide() }
    BackHandler(!guide && (selectedId != null || dropMode || pane != Pane.LIST || !panelOpen)) {
        when {
            dropMode -> dropMode = false
            selectedId != null -> selectedId = null
            pane != Pane.LIST -> pane = Pane.LIST
            else -> panelOpen = true
        }
    }

    val counts = remember(list, now) { Missions.counts(list, now) }

    Box(Modifier.fillMaxSize().background(Ui.Navy)) {
        GameMap(
            Modifier.fillMaxSize(),
            onReady = { map = it },
            onMove = { camTick++ },
            onTap = { ll -> if (dropMode) dropAt(ll) else if (selectedId != null) selectedId = null },
            onLongPress = { ll -> dropAt(ll) },
            onStyled = { styleReady = true; styleGen++; map?.let { Route.set3d(it, tilted) } },
        )

        // ---- pins + me ----
        val m = map
        if (m != null) {
            // Positions are read in the layout step (camTick inside offset{}), so a camera move only re-places
            // the pins instead of rebuilding the whole screen every frame.
            val labels by remember(m) { derivedStateOf { camTick; m.cameraPosition.zoom >= 14.0 } }
            val active = (list + listOfNotNull(extraWp?.takeIf { it.id == waypointId && it.id == ReminderStore.TEST_ID }))
                .filter { it.hasPlace && !it.isDone && !it.isFailed && (it.id == selectedId || it.id == waypointId) }
            // a task at one of your places doesn't get its own pin: the place's icon carries the pulse instead
            fun at(p: SavedPlaces.P, lat: Double?, lng: Double?) =
                lat != null && lng != null && Geo.distanceM(p.lat, p.lng, lat, lng) < 40.0
            val placeRoute = extraWp?.takeIf { it.id == PLACE_ROUTE_ID && it.id == waypointId }
            places.forEach { p ->
                val task = active.find { at(p, it.lat, it.lng) }
                val ring = when {
                    task != null && task.id == waypointId -> Ui.Pink
                    placeRoute != null && at(p, placeRoute.lat, placeRoute.lng) -> Ui.Pink
                    task != null -> Color.White
                    else -> null
                }
                val dist = me?.takeIf { ring != null }?.let { l -> Geo.distanceLabel(Geo.distanceM(l.latitude, l.longitude, p.lat, p.lng)) }
                key(p.name) {
                    PlaceBlip(p, labels, Modifier.offset { camTick; m.screenOf(p.lat, p.lng) }, ring, dist) {
                        if (task != null) select(task) else placeOpen = p
                    }
                }
            }
            active.filter { r -> places.none { at(it, r.lat, r.lng) } }.forEach { r ->
                TaskPin(r, r.id == selectedId, r.id == waypointId, me, Modifier.offset { camTick; m.screenOf(r.lat!!, r.lng!!) }) { select(r) }
            }
            extraWp?.takeIf { it.id == SPOT_ROUTE_ID && it.id == waypointId }?.let { r ->
                TaskPin(r, false, true, me, Modifier.offset { camTick; m.screenOf(r.lat!!, r.lng!!) }) { select(r) }
            }
            me?.let { l -> MeLayer(m, l) { camTick } }
        }

        // ---- map screen: button back to the tasks screen, and Spots under it ----
        AnimatedVisibility(!panelOpen, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 10.dp, top = 8.dp)) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.bouncyClick(RoundedCornerShape(3.dp), pressed = 0.92f) { panelOpen = true; pane = Pane.LIST; Sounds.sfx(c, Sounds.POP) }
                    .shadow(8.dp, RoundedCornerShape(3.dp)).background(PanelBg, RoundedCornerShape(3.dp))
                    .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = Ui.Text, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text("TASKS", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Ui.Text)
            }
            Row(
                Modifier.bouncyClick(RoundedCornerShape(3.dp), pressed = 0.92f) { spotsOpen = true; Sounds.sfx(c, Sounds.POP) }
                    .shadow(8.dp, RoundedCornerShape(3.dp)).background(PanelBg, RoundedCornerShape(3.dp))
                    .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Storefront, null, tint = Ui.Text, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text("SPOTS", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Ui.Text)
            }
          }
        }

        // ---- tasks screen: its own full screen (icon rail + list), no map behind it ----
        panelState.targetState = panelOpen
        AnimatedVisibility(
            visibleState = panelState,
            enter = fadeIn(tween(220)) + slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { -it / 6 },
            exit = fadeOut(tween(180)) + slideOutHorizontally(tween(200)) { -it / 6 },
        ) {
            Box(Modifier.fillMaxSize().background(TasksBg)) {
                CityBackdrop(Modifier.fillMaxSize().graphicsLayer { alpha = 0.18f }, seed = 3, drift = false)
                Column(
                    Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 10.dp)
                        .shadow(10.dp, RoundedCornerShape(3.dp)).background(PanelBg, RoundedCornerShape(3.dp))
                ) {
                    // Title and counters share one row, so a long title can never run under the counters.
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        BasicText(
                            when (pane) { Pane.LIST -> when (who) { null -> "Tasks"; 0L -> "Me"; else -> givers.find { it.id == who }?.name ?: "Tasks" }; Pane.COMPLETED -> "Completed"; Pane.PLACES -> "Your places" }.uppercase(),
                            style = TextStyle(fontFamily = Cond, fontWeight = FontWeight.Bold, color = Ui.Text),
                            maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = 38.sp),
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(14.dp))
                        Counters(counts, inRow = true)
                    }
                    Row(Modifier.weight(1f)) {
                        Rail(
                            who = who, givers = givers, panelOpen = true, music = music, list = list,
                            onMap = { panelOpen = false; pane = Pane.LIST; Sounds.sfx(c, Sounds.POP) },
                            onWho = { id -> who = if (who == id) null else id; pane = Pane.LIST; Sounds.sfx(c, Sounds.POP) },
                            onEditGiver = { giverEdit = it },
                            onAddGiver = { giverNew = true },
                            onMusic = { music = !music; Sounds.setMusic(c, music) },
                            onInfo = { guide = true },
                            onApp = { appWindow = true },
                        )
                        Box(Modifier.fillMaxHeight().weight(1f).padding(end = 10.dp)) {
                            when (pane) {
                                Pane.LIST -> TaskList(
                                    list, cats, who, givers.find { it.id == who }?.name, selectedId, me, now,
                                    onPick = { r -> select(r) },
                                    onNew = { catId -> onNew(null, who, catId) },
                                    onEditCat = { catEdit = it },
                                    onEditTask = { r -> onEdit(r) },
                                    onCompleted = { pane = Pane.COMPLETED },
                                    onPlaces = { pane = Pane.PLACES },
                                    onSetup = onSetup,
                                )
                                Pane.COMPLETED -> CompletedList(list, onBack = { pane = Pane.LIST }, onReopen = { Missions.reopen(c, it) })
                                Pane.PLACES -> PlacesList(places, me, onBack = { pane = Pane.LIST },
                                    onGo = { p ->
                                        panelOpen = false
                                        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(p.lat, p.lng), 16.0), 900)
                                        placeOpen = p
                                    },
                                    onNewHere = { p -> onNew(Geo.Place(p.name, "", p.lat, p.lng), null, null) },
                                    onEdit = { p -> placeEdit = p to LatLng(p.lat, p.lng) })
                            }
                        }
                    }
                }
            }
        }

        catEdit?.let { CategoryDialog(it) { catEdit = null } }
        dropped?.let { ll ->
            DropChoice(droppedName,
                onTask = { dropped = null; onNew(Geo.Place(droppedName.ifBlank { "Dropped pin" }, "", ll.latitude, ll.longitude), null, null) },
                onPlace = { dropped = null; placeEdit = null to ll },
                onDismiss = { dropped = null })
        }
        placeEdit?.let { (old, ll) ->
            PlaceDialog(old, ll.latitude, ll.longitude, if (old == null) droppedName else "") { saved ->
                placeEdit = null
                if (saved != null) Sounds.sfx(c, Sounds.POP)
            }
        }
        if (addPlace) AddPlaceDialog(me,
            onFound = { p ->
                addPlace = false
                map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(p.lat, p.lng), 16.0), 900)
                droppedName = listOf(p.name, p.address).filter { it.isNotBlank() }.distinct().joinToString(" · ")
                placeEdit = null to LatLng(p.lat, p.lng)
            },
            onHere = {
                addPlace = false
                val l = me
                if (l == null) Toast.makeText(c, "Finding you... try again in a moment", Toast.LENGTH_SHORT).show()
                else { droppedName = ""; Geo.nameOf(c, l.latitude, l.longitude) { n -> android.os.Handler(Looper.getMainLooper()).post { droppedName = n } }
                       placeEdit = null to LatLng(l.latitude, l.longitude) }
            },
            onPickOnMap = { addPlace = false; dropMode = true },
            onDismiss = { addPlace = false })
        placeOpen?.let { p ->
            PlaceSheet(p, me?.let { Geo.distanceLabel(Geo.distanceM(it.latitude, it.longitude, p.lat, p.lng)) },
                onRoute = { placeOpen = null; routeToPlace(p) },
                onTask = { placeOpen = null; onNew(Geo.Place(p.name, "", p.lat, p.lng), null, null) },
                onEdit = { placeOpen = null; placeEdit = p to LatLng(p.lat, p.lng) },
                onDismiss = { placeOpen = null })
        }
        if (giverNew || giverEdit != null) GiverDialog(giverEdit) { g ->
            if (giverNew && g != null) who = g.id
            giverNew = false; giverEdit = null
        }

        // ---- top right counters ----
        if (!panelOpen) Counters(counts, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 10.dp, end = 14.dp))

        // ---- bottom right hints (map mode) ----
        AnimatedVisibility(
            !panelOpen && selected == null,
            enter = fadeIn() + slideInHorizontally { it / 3 }, exit = fadeOut() + slideOutHorizontally { it / 3 },
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 14.dp, bottom = 18.dp)
        ) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (wp != null) Hint("Clear waypoint", Icons.Filled.WrongLocation) { setWaypoint(null) }
                Hint("Add place", Icons.Filled.AddLocationAlt) { addPlace = true }
                Hint("Legend", Icons.Filled.Map) { pane = Pane.PLACES; panelOpen = true }
                Hint("Recenter", Icons.Filled.MyLocation) { recenter() }
                Hint(if (tilted) "2D view" else "3D view", Icons.Filled.ViewInAr) { toggle3d() }
                Hint(if (dropMode) "Cancel marker" else "Add marker", if (dropMode) Icons.Filled.Close else Icons.Filled.AddLocationAlt) {
                    dropMode = !dropMode
                }
            }
        }

        // ---- active waypoint chip ----
        AnimatedVisibility(wp != null && !panelOpen && selected == null, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 150.dp, start = 16.dp, end = 16.dp)) {
            var lastWp by remember { mutableStateOf<Reminder?>(null) }
            wp?.let { lastWp = it }
            lastWp?.let { w ->
                val d = routeM?.toFloat() ?: me?.let { Geo.distanceM(it.latitude, it.longitude, w.lat!!, w.lng!!) }
                Row(
                    Modifier.bouncyClick(RoundedCornerShape(3.dp), pressed = 0.95f) { select(w) }.background(Ui.Card.copy(alpha = 0.92f))
                        .border(1.dp, Ui.Pink, RoundedCornerShape(3.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Place, null, tint = Ui.Pink, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(w.title.uppercase(), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Ui.Text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 170.dp))
                    if (d != null) Text("  " + Geo.distanceLabel(d), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Ui.Pink)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(28.dp).bouncyClick(CircleShape, pressed = 0.85f) { setWaypoint(null) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Close, "Clear waypoint", tint = Ui.Text, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // ---- drop-a-marker tip ----
        AnimatedVisibility(dropMode, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 204.dp, start = 16.dp, end = 16.dp)) {
            Text("TAP THE MAP TO DROP A MARKER", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Ui.Text,
                modifier = Modifier.background(Ui.Panel).border(0.dp, Color.Transparent).padding(horizontal = 16.dp, vertical = 8.dp))
        }

        // ---- selected task card ----
        AnimatedVisibility(
            selected?.hasPlace == true && !panelOpen && panelState.isIdle && !panelState.currentState,
            enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)
        ) {
            var last by remember { mutableStateOf<Reminder?>(null) }
            selected?.let { last = it }
            last?.let { r -> Box {
                TaskCard(
                    r, me,
                    onDone = { finish(r, true) },
                    onSkip = { finish(r, false) },
                    onSnooze = {
                        Scheduler.snooze(c, r.id, 10); selectedId = null
                        Toast.makeText(c, "Snoozed: I'll alert you again in 10 minutes", Toast.LENGTH_SHORT).show()
                    },
                    onEdit = null, // editing lives in the character sections
                    onGo = { showRoute(r) },
                )
            } }
        }

        // ---- card for a task with no place: over the tasks screen, no map ----
        val plainSel = selected?.takeIf { !it.hasPlace && panelOpen }
        AnimatedVisibility(plainSel != null, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000))
                .clickable(interactionSource = null, indication = null) { selectedId = null })
        }
        AnimatedVisibility(
            plainSel != null,
            enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)
        ) {
            var last by remember { mutableStateOf<Reminder?>(null) }
            plainSel?.let { last = it }
            last?.let { r ->
                TaskCard(
                    r, me,
                    onDone = { finish(r, true) },
                    onSkip = { finish(r, false) },
                    onSnooze = {
                        Scheduler.snooze(c, r.id, 10); selectedId = null
                        Toast.makeText(c, "Snoozed: I'll alert you again in 10 minutes", Toast.LENGTH_SHORT).show()
                    },
                    onEdit = null, // editing lives in the character sections
                    onGo = {},
                )
            }
        }

        // ---- TASK COMPLETE / FAILED ----
        banner?.let { (ok, title) ->
            ResultBanner(ok, title, counts) { banner = null }
        }

        // ---- spots ----
        androidx.compose.animation.AnimatedVisibility(spotsOpen, enter = fadeIn() + slideInVertically { it / 8 }, exit = fadeOut()) {
            SpotsScreen(me, onClose = { spotsOpen = false }, onPick = { routeToSpot(it) })
        }

        // ---- user guide ----
        androidx.compose.animation.AnimatedVisibility(guide, enter = fadeIn() + slideInVertically { it / 6 }, exit = fadeOut()) {
            UserGuide { closeGuide() }
        }
        if (appWindow) AppSettingsDialog { appWindow = false }
    }
}

/* ---------------- pieces ---------------- */

private val PanelBg get() = Ui.Panel2
private val TasksBg get() = Ui.Screen
private val Lavender get() = if (DayNight.day) Color(0xFF8A63D2) else Color(0xFFB48CF2)

@Composable
private fun Rail(
    who: Long?, givers: List<Giver>, panelOpen: Boolean, music: Boolean, list: List<Reminder>,
    onMap: () -> Unit, onWho: (Long) -> Unit, onEditGiver: (Giver) -> Unit, onAddGiver: () -> Unit,
    onMusic: () -> Unit, onInfo: () -> Unit, onApp: () -> Unit = {},
) {
    // People with open tasks are lit; the rest are dimmed.
    val busy = list.filter { !it.isDone && !it.isFailed }.map { it.giverId }.toSet()
    Column(
        Modifier.fillMaxHeight().width(60.dp).padding(top = if (panelOpen) 0.dp else 12.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RailIcon(Icons.Filled.Navigation, "Map", selected = !panelOpen, bar = null, diamond = false, onClick = onMap)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            RailBadge("ME", 0xFFFF4F9A, "My own tasks", selected = who == 0L && panelOpen, active = 0L in busy, onLong = null) { onWho(0L) }
            givers.forEach { g ->
                RailBadge(g.initials, g.color, g.name, selected = who == g.id && panelOpen, active = g.id in busy,
                    onLong = { onEditGiver(g) }) { onWho(g.id) }
            }
            RailIcon(Icons.Filled.PersonAdd, "New character", selected = false, bar = null, diamond = false, dashed = true, onClick = onAddGiver)
        }
        // App window (updates, backup); pink when an update is waiting
        val upd by Updater.state.collectAsState()
        val pending = upd is Updater.State.Available || upd is Updater.State.Ready
        RailIcon(Icons.Filled.Settings, if (pending) "App: update ready" else "App", selected = false, bar = null, diamond = pending,
            tint = if (pending) Ui.Pink else Ui.Text, onClick = onApp)
        RailIcon(Icons.Filled.Info, "User guide", selected = false, bar = null, diamond = false, onClick = onInfo)
        RailIcon(if (music) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, if (music) "Sound on" else "Sound off",
            selected = false, bar = null, diamond = false, onClick = onMusic)
    }
}

/** A character on the left bar: initials badge in their colour; dimmed when they have no open tasks. */
@Composable
private fun RailBadge(text: String, color: Long, desc: String, selected: Boolean, active: Boolean, onLong: (() -> Unit)?, onClick: () -> Unit) {
    val barH by animateDpAsState(if (selected || active) 40.dp else 0.dp, spring(dampingRatio = 0.6f), label = "bar")
    val dim by animateFloatAsState(if (active || selected) 0f else 1f, tween(300), label = "dim")
    Box(Modifier.size(width = 60.dp, height = 52.dp)) {
        Box(Modifier.align(Alignment.CenterStart).width(4.dp).height(barH).background(if (selected) Ui.Pink else Lavender))
        Box(
            Modifier.align(Alignment.Center).size(42.dp).clip(RoundedCornerShape(3.dp))
                .combinedClickable(onLongClick = onLong, onClickLabel = desc, onClick = onClick)
                .then(if (selected) Modifier.background(Ui.selBrush) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            val base = Color(color)
            val fill = androidx.compose.ui.graphics.lerp(base, Ui.Chip, 0.62f * dim)
            Box(Modifier.size(33.dp).background(fill, CircleShape)
                .border(2.dp, if (selected) Ui.OnSel else if (DayNight.day) Color.Black else androidx.compose.ui.graphics.lerp(fill, Color.White, 0.45f), CircleShape),
                contentAlignment = Alignment.Center) {
                Text(text, fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    color = androidx.compose.ui.graphics.lerp(Color(0xFF15172A), Color(0xFF8C8FB0), dim), maxLines = 1)
            }
        }
        if (active) Box(
            Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = 3.dp).size(11.dp).rotate(45f)
                .background(Ui.Gold).border(1.dp, Color(0xFF8A6A12))
        )
    }
}

@Composable
private fun RailIcon(
    icon: ImageVector, desc: String, selected: Boolean, bar: Color?, diamond: Boolean,
    tint: Color = Ui.Text, dashed: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit,
) {
    val barH by animateDpAsState(if (bar != null) 40.dp else 0.dp, spring(dampingRatio = 0.6f), label = "bar")
    Box(Modifier.size(width = 60.dp, height = 52.dp)) {
        Box(Modifier.align(Alignment.CenterStart).width(4.dp).height(barH).background(bar ?: Color.Transparent))
        Box(
            Modifier.align(Alignment.Center).size(42.dp)
                .then(
                    if (onLong != null) Modifier.clip(RoundedCornerShape(3.dp)).combinedClickable(onLongClick = onLong, onClick = onClick)
                    else Modifier.bouncyClick(RoundedCornerShape(3.dp), pressed = 0.86f, onClick = onClick)
                )
                .then(if (dashed) Modifier.border(1.5.dp, Ui.hair(0x66), RoundedCornerShape(3.dp)) else Modifier)
                .then(
                    if (selected) Modifier.background(Ui.selBrush, RoundedCornerShape(3.dp))
                    else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, desc, tint = if (selected) Ui.OnSel else if (dashed) Ui.hair(0xAA) else tint, modifier = Modifier.size(25.dp))
        }
        if (diamond) Box(
            Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = 3.dp).size(11.dp).rotate(45f)
                .background(Ui.Gold).border(1.dp, Color(0xFF8A6A12))
        )
    }
}

@Composable
fun Badge(r: Reminder, size: Int = 28, ownIcon: Boolean = false) {
    // Every task shows its own icon on a rounded square; in the all-tasks list a small chip says who gave it.
    val look = taskLook(r)
    Box(Modifier.size((size + 6).dp)) {
        TaskIcon(look.first, look.second, size,
            Modifier.align(Alignment.BottomStart))
        if (!ownIcon) Box(
            Modifier.align(Alignment.TopEnd).size((size * 0.5).dp).clip(CircleShape).background(Color(r.giverColor))
                .border(1.dp, Color(0xFF15172A), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(r.giverInitials.take(1), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = (size * 0.32).sp,
                color = Color(0xFF15172A), lineHeight = (size * 0.32).sp)
        }
    }
}

/** App-icon style tile: rounded square in [color], a lighter rim, a soft glow, white glyph. */
@Composable
fun TaskIcon(icon: ImageVector, color: Color, size: Int = 28, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape((size * 0.26f).dp)
    val rim = Ui.rim(color)
    Box(
        modifier.size(size.dp)
            .shadow((size * 0.22f).dp, shape, ambientColor = color, spotColor = color)
            .background(color, shape)
            .border((size * 0.06f).coerceAtLeast(1.5f).dp, rim, shape),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size((size * 0.58f).dp)) }
}

/** A task's own icon and colour: what you chose, else its category, else the saved place it points at, else a pin or a task mark. */
@Composable
fun taskLook(r: Reminder): Pair<ImageVector, Color> {
    val places by SavedPlaces.flow.collectAsState()
    val p = if (r.hasPlace) places.find { it.lat == r.lat && it.lng == r.lng } ?: places.find { it.name == r.placeName } else null
    val base = when {
        r.hasCat -> r.cat.icon() to Color(r.cat.color)
        p != null -> p.iconVec() to Color(p.color)
        r.hasPlace -> Icons.Filled.Place to Color(r.giverColor)
        else -> Icons.Filled.TaskAlt to Color(r.giverColor)
    }
    val own = r.icon?.let { CatIcons.byKey[it] }
    return (own ?: base.first) to (r.iconColor?.let { Color(it) } ?: base.second)
}

@Composable
private fun TaskList(
    list: List<Reminder>, cats: List<Category>, who: Long?, whoName: String?, selectedId: Long?, me: Location?, now: Long,
    onPick: (Reminder) -> Unit, onNew: (String?) -> Unit, onEditCat: (Category) -> Unit,
    onEditTask: (Reminder) -> Unit,
    onCompleted: () -> Unit, onPlaces: () -> Unit, onSetup: () -> Unit,
) {
    // Character -> categories -> tasks, each category in time-of-day order (done ones last).
    // repeating tasks stay listed after you finish them for today (dimmed, DONE TODAY) so they don't seem to vanish
    val open = list.filter { !it.isFailed && (!it.isDone || it.repeat != Repeat.NONE) && (who == null || it.giverId == who) }
    val known = cats.map { it.id }.toSet()
    val byCat = open.groupBy { it.catId?.takeIf { id -> id in known } }
    val order: List<String?> = cats.map { it.id }.filter { it in byCat } + (if (null in byCat) listOf(null) else emptyList())
    val showHeaders = order.size > 1 || (order.size == 1 && order[0] != null)
    var folded by remember { mutableStateOf(setOf<String>()) }
    val doneCount = list.count { (it.isDone || it.isFailed) && (who == null || it.giverId == who) }

    // the task list scrolls; New task / Completed / Your places stay pinned at the bottom
    Column(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(top = 0.dp, bottom = 12.dp)) {
        item { SetupNag(onSetup) }
        if (open.isEmpty()) item {
            Text(
                when (who) {
                    null -> "No tasks yet. Add one below or long-press the map to pin a task to a place."
                    0L -> "No tasks of your own right now."
                    else -> "${whoName ?: "They"} hasn't given you any tasks right now."
                },
                color = Ui.Muted, fontSize = 15.sp, modifier = Modifier.padding(start = 8.dp, top = 10.dp, end = 12.dp, bottom = 12.dp)
            )
        }
        order.forEach { catId ->
            val cat = cats.find { it.id == catId }
            val key = catId ?: "_other"
            val rows = byCat[catId].orEmpty().sortedWith(compareBy<Reminder> { it.isDone }.thenBy { it.hour * 60 + it.minute }.thenBy { it.title.lowercase() })
            val isFolded = key in folded
            if (showHeaders) item(key = "h_$key") {
                CategoryHeader(cat, rows.size, isFolded,
                    onToggle = { folded = if (isFolded) folded - key else folded + key },
                    onLong = cat?.let { { onEditCat(it) } },
                    onAdd = { onNew(catId) })
            }
            if (!isFolded) items(rows, key = { it.id }) { r -> TaskRow(r, r.id == selectedId, me, now, ownIcon = who != null, onEdit = if (who == null) ({ onEditTask(r) }) else null) { onPick(r) } }
        }
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Box(Modifier.fillMaxWidth().padding(bottom = 6.dp).height(1.dp).background(Ui.hair(0x33)))
        ArrowRow(Icons.Filled.Add, if (who == null || who == 0L) "New task" else "New task from ${whoName ?: "them"}", accent = true) { onNew(null) }
        ArrowRow(Icons.Filled.TaskAlt, "Completed  ($doneCount)", onClick = onCompleted)
        ArrowRow(Icons.Filled.Place, "Your places", onClick = onPlaces)
    }
    }
}

/** Category heading inside a character's list: icon, name, count; tap folds, + adds a task here. */
@Composable
private fun CategoryHeader(cat: Category?, count: Int, folded: Boolean, onToggle: () -> Unit, onLong: (() -> Unit)?, onAdd: () -> Unit) {
    val turn by animateFloatAsState(if (folded) -90f else 0f, label = "fold")
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(3.dp))
            .combinedClickable(onLongClick = onLong, onClick = onToggle).padding(start = 4.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(cat?.icon() ?: Icons.AutoMirrored.Filled.Notes, null, tint = cat?.color() ?: Ui.Muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text((cat?.label ?: "Other").uppercase(), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 23.sp, color = Ui.Text,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Text("  $count", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Ui.Muted)
        Icon(Icons.Filled.KeyboardArrowDown, if (folded) "Open" else "Fold", tint = Ui.Muted, modifier = Modifier.size(22.dp).rotate(turn))
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(34.dp).bouncyClick(CircleShape, onClick = onAdd), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Add, "New task in ${cat?.label ?: "Other"}", tint = Ui.Pink, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
/** onEdit: a pencil on the row (and a long-press) opens the editor. Only the main Tasks list edits; character sections don't. */
private fun TaskRow(r: Reminder, sel: Boolean, me: Location?, now: Long, ownIcon: Boolean = false,
                    onEdit: (() -> Unit)? = null, onClick: () -> Unit) {
    val overdue = r.isOverdue(now)
    val fg = if (sel) Ui.OnSel else Ui.Text
    val doneToday = r.isDone && r.repeat != Repeat.NONE
    Column(Modifier.fillMaxWidth().alpha(if (doneToday && !sel) 0.55f else 1f)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(3.dp))
                .combinedClickable(onLongClick = onEdit, onClick = onClick)
                .then(if (sel) Modifier.background(Ui.selBrushH, RoundedCornerShape(3.dp)) else Modifier)
                .padding(start = 6.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Badge(r, ownIcon = ownIcon)
            Spacer(Modifier.width(8.dp))
            // on a character's page the description shows under the title; in the full list just a notes mark
            val showDesc = ownIcon && r.message.isNotBlank()
            Column(Modifier.weight(1f)) {
                if (doneToday) Text("COMPLETED", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 14.sp,
                    letterSpacing = 0.6.sp, color = if (sel) Ui.OnSelGreen else Ui.Green)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (r.urgent) {
                        Box(Modifier.size(9.dp).rotate(45f).background(Ui.Gold))
                        Spacer(Modifier.width(7.dp))
                    }
                    Text(r.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        softWrap = false, modifier = Modifier.weight(1f, fill = false))
                    if (r.message.isNotBlank() && !showDesc) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Filled.Notes, "Has a description", tint = if (sel) Ui.OnSelMuted else Ui.Muted, modifier = Modifier.size(16.dp))
                    }
                    // tiny weight: the title gets nearly all the free space, this only pushes the tags to the right
                    Spacer(Modifier.weight(0.001f))
                    if (overdue) Text(" LATE", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Ui.Red)
                }
                if (showDesc) Text(r.message, fontSize = 14.sp, lineHeight = 18.sp, color = if (sel) Ui.OnSelMuted else Ui.Muted,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
            }
            if (onEdit != null) {
                Spacer(Modifier.width(6.dp))
                Box(Modifier.size(38.dp).bouncyClick(CircleShape, pressed = 0.85f, onClick = onEdit), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Edit, "Edit ${r.title}", tint = if (sel) Ui.OnSelMuted else Ui.Muted, modifier = Modifier.size(20.dp))
                }
            }
        }
        Box(Modifier.padding(start = 6.dp).fillMaxWidth().height(1.dp).background(if (sel) Color.Transparent else Ui.hair(0x2E)))
    }
}

@Composable
private fun ArrowRow(icon: ImageVector, text: String, accent: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().bouncyClick(RoundedCornerShape(2.dp), pressed = 0.97f, onClick = onClick)) {
        Row(Modifier.padding(start = 6.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (accent) Ui.Pink else Ui.Text, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (accent) Ui.Pink else Ui.Text, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Ui.Text)
        }
        Box(Modifier.padding(start = 6.dp).fillMaxWidth().height(1.dp).background(Ui.hair(0x2E)))
    }
}

@Composable
private fun PaneHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.padding(start = 4.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).bouncyClick(CircleShape, onClick = onBack), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ArrowBack, "Back", tint = Ui.Text)
        }
        Text("BACK", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Ui.Muted)
    }
}

@Composable
private fun CompletedList(list: List<Reminder>, onBack: () -> Unit, onReopen: (Reminder) -> Unit) {
    val done = list.filter { it.isDone || it.isFailed }.sortedByDescending { it.doneAt }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item { PaneHeader("Completed", onBack) }
        if (done.isEmpty()) item { Text("Finished tasks land here.", color = Ui.Muted, modifier = Modifier.padding(8.dp)) }
        items(done, key = { it.id }) { r ->
            Column {
                Row(Modifier.padding(start = 8.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Badge(r)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ui.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (r.isFailed) "FAILED" else "PASSED", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                            color = if (r.isFailed) Ui.Red else Ui.Green)
                    }
                    if (r.repeat == Repeat.NONE) Text("REPLAY", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Ui.Pink,
                        modifier = Modifier.bouncyClick(RoundedCornerShape(50)) { onReopen(r) }.padding(horizontal = 10.dp, vertical = 6.dp))
                }
                Box(Modifier.padding(start = 8.dp).fillMaxWidth().height(1.dp).background(Ui.Line))
            }
        }
    }
}

@Composable
private fun PlacesList(
    places: List<SavedPlaces.P>, me: Location?, onBack: () -> Unit, onGo: (SavedPlaces.P) -> Unit,
    onNewHere: (SavedPlaces.P) -> Unit, onEdit: (SavedPlaces.P) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item { PaneHeader("Your places", onBack) }
        if (places.isEmpty()) item {
            Text("Long-press the map (or use ADD MARKER) and pick Save a place here. Name it Office, Barber, Gym... and it shows on the map as an icon.",
                color = Ui.Muted, modifier = Modifier.padding(8.dp))
        }
        items(places, key = { it.name }) { p ->
            Column {
                Row(Modifier.fillMaxWidth().bouncyClick(RoundedCornerShape(2.dp), pressed = 0.97f) { onGo(p) }
                    .padding(start = 8.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).background(Color(p.color), RoundedCornerShape(8.dp)).border(1.5.dp, Ui.RimW, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center) { Icon(p.iconVec(), null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ui.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (me != null) Text(Geo.distanceLabel(Geo.distanceM(me.latitude, me.longitude, p.lat, p.lng)) + " away",
                            fontSize = 13.sp, color = Ui.Muted)
                    }
                    Box(Modifier.size(40.dp).bouncyClick(CircleShape) { onNewHere(p) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.AddTask, "New task here", tint = Ui.Text)
                    }
                    Box(Modifier.size(40.dp).bouncyClick(CircleShape) { onEdit(p) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Edit, "Edit place", tint = Ui.Muted)
                    }
                }
                Box(Modifier.padding(start = 8.dp).fillMaxWidth().height(1.dp).background(Ui.Line))
            }
        }
    }
}

/** One of your places on the map: a small coloured icon, with its name once you zoom in. Anchored at its centre. */
@Composable
private fun PlaceBlip(p: SavedPlaces.P, label: Boolean, modifier: Modifier, ring: Color? = null, dist: String? = null, onClick: () -> Unit) {
    Column(
        modifier.layout { m, cons ->
            val pl = m.measure(cons.copy(minWidth = 0, minHeight = 0))
            layout(0, 0) { pl.place(-pl.width / 2, -15.dp.roundToPx()) }
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            // active task or route here: the pulsing circle sits on the place itself (overflows the 30 dp box, stays centred)
            if (ring != null) {
                val pulse = rememberInfiniteTransition(label = "blip")
                val k by pulse.animateFloat(0.9f, 1.25f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "ring")
                Box(Modifier.requiredSize(44.dp).scale(k).border(3.dp, ring, CircleShape))
            }
            Box(
                Modifier.size(30.dp).bouncyClick(RoundedCornerShape(8.dp), pressed = 0.85f, onClick = onClick)
                    .shadow(4.dp, RoundedCornerShape(8.dp)).background(Color(p.color), RoundedCornerShape(8.dp))
                    .border(1.5.dp, Ui.RimW, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) { Icon(p.iconVec(), p.name, tint = Color.White, modifier = Modifier.size(18.dp)) }
        }
        if (ring != null) Spacer(Modifier.height(6.dp))
        if (dist != null) Text(dist, fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = OnMap,
            style = TextStyle(shadow = outline), softWrap = false)
        if (label || ring != null) Text(p.name.uppercase(), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = OnMap,
            style = TextStyle(shadow = outline), maxLines = 1, softWrap = false, modifier = Modifier.widthIn(max = 140.dp),
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Counters(k: Missions.Counts, modifier: Modifier = Modifier, inRow: Boolean = false) {
    val rows = @Composable {
        CounterRow(k.done, "done", Icons.Filled.Check, Ui.Green, inRow)
        CounterRow(k.left, "left", Icons.Filled.Flag, Ui.Pink, inRow)
        if (k.overdue > 0) CounterRow(k.overdue, "late", Icons.Filled.PriorityHigh, Ui.Gold, inRow)
    }
    if (inRow) Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { rows() }
    else Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) { rows() }
}

@Composable
private fun CounterRow(n: Int, label: String, icon: ImageVector, color: Color, onPanel: Boolean = false) {
    // on the panel by day: dark ink without the outline; on the map: white with a dark outline
    val plain = onPanel && DayNight.day
    val fg = if (plain) Ui.Text else OnMap
    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(n, transitionSpec = {
            (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut())
        }, label = "cnt") { v ->
            Text("$v", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = fg,
                style = TextStyle(shadow = if (plain) null else outline))
        }
        Text(" ${label.uppercase()}", fontFamily = Cond, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = fg.copy(alpha = 0.85f),
            style = TextStyle(shadow = if (plain) null else outline))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(26.dp).clip(CircleShape).border(2.dp, color, CircleShape).background(if (plain) Color.Transparent else if (DayNight.day) Color(0x99FFFFFF) else Color(0x66000000)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
        }
    }
}

/** Controller-style hint: CAPS label then a round glyph, tappable. */
@Composable
fun Hint(text: String, icon: ImageVector, light: Boolean = true, onClick: () -> Unit) {
    val onMap = light
    @Suppress("NAME_SHADOWING") val light = light && !DayNight.day
    Row(
        Modifier.bouncyClick(RoundedCornerShape(50), pressed = 0.9f, onClick = onClick).padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text.uppercase(), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 21.sp,
            color = if (light) Color.White else Ui.Text, style = TextStyle(shadow = if (light || onMap) outline else null))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(30.dp).clip(CircleShape).border(2.dp, if (light) Color.White else Ui.Text, CircleShape)
            .background(if (light) Color(0x55000000) else Ui.hair(0x26)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (light) Color.White else Ui.Text, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun TaskPin(r: Reminder, sel: Boolean, waypoint: Boolean, me: Location?, modifier: Modifier, onClick: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "pin")
    val ring by pulse.animateFloat(0.9f, 1.25f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "ring")
    val col = if (r.urgent) Ui.Gold else Color(r.giverColor)
    // anchor: the pin's point sits on the place
    Box(modifier.offset((-24).dp, (-58).dp).size(width = 48.dp, height = 76.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(contentAlignment = Alignment.Center) {
                if (sel || waypoint) Box(Modifier.size(52.dp).scale(ring).border(3.dp, if (waypoint) Ui.Pink else Color.White, CircleShape))
                Box(
                    Modifier.size(40.dp).bouncyClick(RoundedCornerShape(10.dp), pressed = 0.85f, onClick = onClick)
                        .shadow(6.dp, RoundedCornerShape(10.dp)).background(col, RoundedCornerShape(10.dp))
                        .border(2.dp, Ui.RimW, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) { Icon(if (r.hasCat) r.cat.icon() else Icons.Filled.Place, r.title, tint = Color.White, modifier = Modifier.size(24.dp)) }
            }
            Box(Modifier.size(10.dp).offset(y = (-6).dp).rotate(45f).background(Color.White))
            if ((sel || waypoint) && me != null) {
                Text(Geo.distanceLabel(Geo.distanceM(me.latitude, me.longitude, r.lat!!, r.lng!!)), fontFamily = Cond,
                    fontWeight = FontWeight.Bold, fontSize = 18.sp, color = OnMap, style = TextStyle(shadow = outline),
                    softWrap = false, modifier = Modifier.wrapContentWidth(unbounded = true))
            }
        }
    }
}

@Composable
private fun MePuck(l: Location, mapBearing: Float, modifier: Modifier) {
    Box(modifier.offset((-16).dp, (-16).dp).size(32.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0x33FFFFFF)))
        Icon(Icons.Filled.Navigation, "You", tint = Color.White,
            modifier = Modifier.size(26.dp).rotate(if (l.hasBearing()) l.bearing - mapBearing else -mapBearing))
    }
}

@Composable
fun TaskCard(
    r: Reminder, me: Location?, onDone: () -> Unit, onSkip: () -> Unit, onSnooze: () -> Unit,
    onEdit: (() -> Unit)?, onGo: () -> Unit,
    /** Set on the alert: instead of Done, choose when to be asked whether it got done. */
    onAskLater: (() -> Unit)? = null,
) {
    val askAt = AskLater.get(LocalContext.current, r.id)
    val photo = remember(r.photo) { Photos.load(r.photo)?.asImageBitmap() }
    Column(
        Modifier.fillMaxWidth().widthIn(max = 560.dp).shadow(16.dp).background(Ui.Card)
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).background(Ui.Pink))
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).background(Color(r.giverColor)).border(2.dp, if (DayNight.day) Color.Black else Color(0xFFFFD0E4)), contentAlignment = Alignment.Center) {
                    if (photo != null) Image(photo, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Text(r.giverInitials, fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = Color(0xFF15172A))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    if (r.urgent) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 2.dp)) {
                        Box(Modifier.size(9.dp).rotate(45f).background(Ui.Gold))
                        Text("  MAIN MISSION", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Ui.GoldText)
                    }
                    Text(r.title.uppercase(), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 30.sp,
                        color = Ui.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val sub = listOfNotNull(
                        r.timeLabel().takeIf { r.usesTime },
                        r.placeName,
                        if (r.hasPlace && me != null) Geo.distanceLabel(Geo.distanceM(me.latitude, me.longitude, r.lat!!, r.lng!!)) else null,
                    ).joinToString("  ·  ")
                    if (sub.isNotBlank()) Text(sub, color = Ui.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (r.message.isNotBlank()) {
                // Long descriptions show 4 lines; tap to read the rest.
                var open by remember(r.id) { mutableStateOf(false) }
                var long by remember(r.id) { mutableStateOf(false) }
                Spacer(Modifier.height(10.dp))
                Column(Modifier.fillMaxWidth().animateContentSize().then(
                    if (long || open) Modifier.clickable(interactionSource = null, indication = null) { open = !open } else Modifier)) {
                    Text(r.message, color = Ui.Text, fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = if (open) 40 else 4, overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (!open) long = it.hasVisualOverflow })
                    if (long || open) Text(if (open) "SHOW LESS" else "READ MORE", fontFamily = Cond, fontWeight = FontWeight.Bold,
                        fontSize = 16.sp, color = Ui.Pink, modifier = Modifier.padding(top = 4.dp))
                }
            }
            if (askAt != null) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Schedule, null, tint = Ui.Pink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("I'LL ASK IF YOU FINISHED IT AT ${AskLater.label(askAt).uppercase()}",
                        fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Ui.Pink, letterSpacing = 0.4.sp)
                }
            }
            // Place tasks finish by themselves when you reach the area, so they have no Done button.
            if (r.usesPlace) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Place, null, tint = Ui.Green, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("COMPLETES WHEN YOU'RE WITHIN ${if (r.radiusM < 1000) "${r.radiusM} m" else "1 km"}",
                        fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Ui.Green, letterSpacing = 0.4.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (onAskLater != null) Hint("Ask me later", Icons.Filled.Schedule, light = !DayNight.day, onClick = onAskLater)
                else if (!r.usesPlace) Hint("Done", Icons.Filled.Check, light = !DayNight.day, onClick = onDone)
                if (r.usesTime) Hint("Snooze", Icons.Filled.Snooze, light = !DayNight.day, onClick = onSnooze)
                if (!r.urgent) Hint("Skip", Icons.Filled.Close, light = !DayNight.day, onClick = onSkip)
                if (r.hasPlace) Hint("Set destination", Icons.Filled.Navigation, light = !DayNight.day, onClick = onGo)
                if (onEdit != null) Hint("Edit", Icons.Filled.Edit, light = !DayNight.day, onClick = onEdit)
            }
        }
    }
}

@Composable
fun ResultBanner(ok: Boolean, title: String, counts: Missions.Counts?, onGone: () -> Unit) {
    // The words appear and vanish at once; the glow grows in from every edge, then shrinks back out.
    val grow = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        grow.animateTo(1f, tween(380, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        delay(1300)
        grow.animateTo(0f, tween(380, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        onGone()
    }
    val glow = if (ok) Color(0xFF2BFF88) else Color(0xFFFF3B4E)
    Box(
        Modifier.fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, null) { onGone() }
            .drawBehind {
                val w = size.width; val h = size.height; val d = 120.dp.toPx() * grow.value
                if (d < 1f) return@drawBehind
                val edge = glow.copy(alpha = 0.85f); val mid = glow.copy(alpha = 0.28f)
                drawRect(Brush.verticalGradient(0f to edge, 0.35f to mid, 1f to Color.Transparent, startY = 0f, endY = d), size = androidx.compose.ui.geometry.Size(w, d))
                drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.65f to mid, 1f to edge, startY = h - d, endY = h),
                    topLeft = androidx.compose.ui.geometry.Offset(0f, h - d), size = androidx.compose.ui.geometry.Size(w, d))
                drawRect(Brush.horizontalGradient(0f to edge, 0.35f to mid, 1f to Color.Transparent, startX = 0f, endX = d), size = androidx.compose.ui.geometry.Size(d, h))
                drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.65f to mid, 1f to edge, startX = w - d, endX = w),
                    topLeft = androidx.compose.ui.geometry.Offset(w - d, 0f), size = androidx.compose.ui.geometry.Size(d, h))
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.2f to Color(0xB3000000), 0.8f to Color(0xB3000000), 1f to Color.Transparent))
                .padding(vertical = 26.dp, horizontal = 20.dp)
        ) {
            Text(if (ok) "TASK COMPLETE" else "TASK FAILED", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 58.sp,
                color = glow, letterSpacing = 1.sp,
                style = TextStyle(shadow = Shadow(glow.copy(alpha = 0.7f), androidx.compose.ui.geometry.Offset.Zero, 28f)))
            Spacer(Modifier.height(2.dp))
            Text(title.uppercase(), fontFamily = Cond, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = Color.White,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                style = TextStyle(shadow = Shadow(Color.Black, androidx.compose.ui.geometry.Offset(0f, 3f), 8f)))
        }
    }
}

/** Small nag at the top of the list when a setting would stop calls or place alerts. */
@Composable
private fun SetupNag(onOpen: () -> Unit) {
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val missing = remember(tick) { setupMissing(c) }
    if (missing == 0) return
    Row(
        Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp).fillMaxWidth().bouncyClick(RoundedCornerShape(6.dp), pressed = 0.97f, onClick = onOpen)
            .background(Ui.Warn).border(1.dp, Ui.Gold.copy(alpha = 0.6f), RoundedCornerShape(6.dp)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(10.dp).rotate(45f).background(Ui.Gold))
        Spacer(Modifier.width(10.dp))
        Text("$missing setting${if (missing > 1) "s" else ""} could stop alerts. Tap to fix.", color = Ui.Text, fontSize = 14.sp,
            fontWeight = FontWeight.Bold)
    }
}


private const val PLACE_ROUTE_ID = -2L
private const val SPOT_ROUTE_ID = -3L

private fun MapLibreMap.screenOf(lat: Double, lng: Double): IntOffset =
    projection.toScreenLocation(LatLng(lat, lng)).let { IntOffset(it.x.toInt(), it.y.toInt()) }

/** The you-arrow: follows the map in the layout step; only recomposes when the map's rotation changes. */
@Composable
private fun MeLayer(m: MapLibreMap, l: Location, tick: () -> Int) {
    val bearing by remember(m) { derivedStateOf { tick(); m.cameraPosition.bearing.toFloat() } }
    MePuck(l, bearing, Modifier.offset { tick(); m.screenOf(l.latitude, l.longitude) })
}
